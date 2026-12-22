package io.github.mangi.eta.agent.operate

import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentMessage
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.model.AgentProviderClient
import io.github.mangi.eta.agent.model.AgentToolSchema
import io.github.mangi.eta.agent.model.ProviderClientFactory
import io.github.mangi.eta.agent.model.ProviderEvent
import io.github.mangi.eta.agent.model.ProviderRequest
import io.github.mangi.eta.agent.model.ProviderRequestPurpose
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.AgentTokenUsage
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.model.ReasoningEffort
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 33 号方案「边看边点」：屏幕操作的默认做法。
 *
 * 主会话的大模型用 [NAME] 把一件事交出去，[ScreenLoop] 在手机上一屏一屏地做：每步发一个小请求（用同一个模型、不带聊天记录、
 * 能不思考就不思考），比每点一下都走一整轮快得多。做完或该停时把做过的步骤和最后一屏交回，由大模型核对、接着做。
 */
internal object ScreenOperator {
    const val NAME = "operate_screen"

    /** 主会话系统提示里的用法。 */
    const val GUIDE =
        "要在手机界面上做的事（开应用、进设置、搜索、填写、翻找、切换），直接用 operate_screen 把整件事一次交出去，手机会自己边看边点，比逐步 tap_element 快；" +
            "不用先查包名、打开应用、拉快捷面板或看屏幕。goal 用一句短话写清对象、要写的原文、做到哪里停，它看不到聊天记录；不写怎么点。发送、付款也照原话写进 goal，它做到那个按钮会停下，把按钮放在 next 里交给你按。几件互不相干的事分几次交。" +
            "交回时带着当前屏幕和做过的步骤：completed=true 就看 screen 核对后直接回答；没做完的看 reason，该你决定的一两下用 tap_element 等单步工具补上，" +
            "补完还有不少步再交一次，goal 只写剩下的，不要从头重来。" +
            "只有一两下、或者交回后细调时才直接用单步工具。"

    fun schema(): JSONObject = AgentToolSchema.function(
        name = NAME,
        description = "在手机界面上做成一件事：你给目标，手机自己一屏一屏地看、点、滑、写字，直到做成。操作界面默认用它。" +
            "付款、发送、删除、下单、呼叫、登录、提交这类按钮不会代按：做到那一步就停下交回，next 是要按的那个，由你核对后用 tap_element 按。" +
            "返回 completed、result（它看到的结果）、steps（做过的步骤）、notes（途中记下的内容）、screen（当前这一屏，带 observation_id，可直接接着用，不必再 observe_screen）；" +
            "没做完时 stopped 和 reason 说明停在哪。",
        parameters = JSONObject()
            .put("type", "object")
            .put("properties", JSONObject()
                .put("goal", text("要做成什么，一句短话说全：对谁或对什么、要写的字的原文、要查的内容、做到哪里停。它看不到聊天记录，也不会替你补全。"))
                .put("app", text("在哪个应用里做，写应用名就行（系统开关、手机信息写「设置」），知道包名也可以写；后台执行时必须写包名。只有就在当前这一屏上接着做时才省略。"))
                .put("done_when", text("可选：看到什么就算做成。"))
                .put("execution_location", JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray().put("foreground").put("background"))
                    .put("description", "执行位置；省略沿用本任务位置。")))
            .put("required", JSONArray().put("goal")),
    )

    private fun text(description: String) = JSONObject().put("type", "string").put("description", description)

    /** 对话里那一行和操作胶囊共用的进度：「第 3 步 · 点「蓝牙」」。写的字不显示。 */
    fun progress(number: Int, act: ScreenAct, target: String): String {
        val name = target.take(NAME_CHARS)
        val what = when (act) {
            is ScreenAct.Open -> AppStrings.get(R.string.trace_operate_open, "打开「%1\$s」", name)
            is ScreenAct.Point -> if (act.text != null) AppStrings.get(R.string.trace_operate_type, "输入文字")
                else AppStrings.get(R.string.trace_operate_tap, "点「%1\$s」", name)
            is ScreenAct.Tap, is ScreenAct.Turn -> if (name.isBlank()) AppStrings.get(R.string.trace_operate_tap_plain, "点一下")
                else AppStrings.get(R.string.trace_operate_tap, "点「%1\$s」", name)
            is ScreenAct.LongPress -> AppStrings.get(R.string.trace_operate_long, "长按「%1\$s」", name)
            is ScreenAct.Type -> AppStrings.get(R.string.trace_operate_type, "输入文字")
            is ScreenAct.Scroll -> AppStrings.get(R.string.trace_operate_scroll, "滑动")
            ScreenAct.Back -> AppStrings.get(R.string.trace_operate_back, "返回上一页")
            else -> AppStrings.get(R.string.trace_operate_wait, "等页面加载")
        }
        return AppStrings.get(R.string.trace_operate_step, "第 %1\$d 步 · %2\$s", number, what)
    }

    private const val NAME_CHARS = 16
}

/**
 * 运行时里每次 `operate_screen` 新建一个 [ScreenLoop]。[tools] 是本任务带安全闸的工具执行器；
 * [onProgress] 报「第几步、在做什么」；[onUsage] 报小请求用掉的 token（记账用）。
 */
internal class ScreenOperatorRunner(
    private val config: AgentModelClient.ModelConfig,
    private val controller: AgentRunController,
    private val provider: AgentProviderClient = ProviderClientFactory.getClient(config),
    private val onProgress: (call: AgentModelClient.ToolCall, text: String) -> Unit = { _, _ -> },
    private val onUsage: (AgentTokenUsage) -> Unit = {},
    /** 主会话的模型不能看图时，借来看截图的模型；没有为 null。 */
    private val pictureConfig: () -> AgentModelClient.ModelConfig? = { null },
    private val clientFor: (AgentModelClient.ModelConfig) -> AgentProviderClient = ProviderClientFactory::getClient,
    private val tools: AgentModelClient.ToolExecutor,
) {
    private val borrowed by lazy { if (config.supportsImageInput) null else runCatching(pictureConfig).getOrNull()?.takeIf { it.supportsImageInput } }

    /**
     * 主会话的模型看不了图、又自己去看屏幕时：读不出节点（或者要了截图）的那一屏，让借来的模型读成文字放进结果。
     * 没有这一步，它看到的是空的，会一遍遍重看、猜着位置点。
     */
    fun inWords(call: AgentModelClient.ToolCall, result: AgentModelClient.ToolResult): AgentModelClient.ToolResult {
        val nodes = runCatching { JSONObject(result.content) }.getOrNull()?.takeIf { it.optBoolean("ok", true) }?.optJSONArray("ui_nodes")
        if (nodes == null && result.images.isEmpty()) return result
        if (result.images.isEmpty() && !ScreenLoop.unreadable(requireNotNull(nodes))) return result
        val viewer = borrowed ?: return result
        val shown = if (result.images.isNotEmpty()) result else {
            val args = runCatching { JSONObject(call.argumentsJson.ifBlank { "{}" }) }.getOrNull() ?: JSONObject()
            tools.execute(call.copy(id = "${call.id}-picture", argumentsJson = args.put("include_screenshot", true).toString()))
                .takeIf { it.images.isNotEmpty() } ?: return result
        }
        val json = runCatching { JSONObject(shown.content) }.getOrNull() ?: return result
        val model = QuickScreenModel(viewer, clientFor(viewer), controller, ScreenStepMeter(onUsage))
        return shown.copy(content = json.put("picture_text", ScreenPicture.inWords(shown.images.first(), model::ask)).toString(), images = emptyList())
    }

    fun run(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val sees = config.supportsImageInput || borrowed != null
        val meter = ScreenStepMeter(onUsage)
        val model = QuickScreenModel(config, provider, controller, meter)
        // 只有带截图的那几步用借来的模型，看得到节点的照旧用主会话的。
        val viewer = borrowed?.let { QuickScreenModel(it, clientFor(it), controller, meter) } ?: model
        return ScreenLoop(
            tools = tools,
            ask = { system, user, images -> (if (images.isEmpty()) model else viewer).ask(system, user, images) },
            sees = sees,
            attachImages = config.supportsImageInput,
            checkpoint = controller::throwIfCancelled,
            interrupted = { controller.hasPendingSteering },
            sleep = controller::awaitRetryDelay,
            onStep = { number, act, target -> onProgress(call, ScreenOperator.progress(number, act, target)) },
        ).execute(call)
    }
}

/** 一次交办里所有小请求的用量，按「累计到现在」报，记账时才不会漏、不会重。 */
internal class ScreenStepMeter(private val onUsage: (AgentTokenUsage) -> Unit = {}) {
    private var asked = 0
    private var totals = AgentTokenUsage()

    fun add(usage: AgentTokenUsage?) {
        asked++
        fun sum(a: Int?, b: Int?) = if (a == null && b == null) null else (a ?: 0) + (b ?: 0)
        totals = AgentTokenUsage(
            inputTokens = sum(totals.inputTokens, usage?.inputTokens),
            outputTokens = sum(totals.outputTokens, usage?.outputTokens),
            reasoningTokens = sum(totals.reasoningTokens, usage?.reasoningTokens),
            cachedTokens = sum(totals.cachedTokens, usage?.cachedTokens),
            requestKind = AgentTokenUsage.REQUEST_KIND_SCREEN_STEP,
            stepCount = asked,
        )
        runCatching { onUsage(totals) }
    }
}

/**
 * 小请求：主会话的模型和服务商，两条消息、不带工具，思考能关就关、不能关用最低档。
 * 一次最多等 [timeoutMs]，超时只断这一个请求；停止任务时跟着断。
 */
internal class QuickScreenModel(
    config: AgentModelClient.ModelConfig,
    private val provider: AgentProviderClient,
    private val controller: AgentRunController,
    private val meter: ScreenStepMeter = ScreenStepMeter(),
    private val timeoutMs: Long = TIMEOUT_MS,
) {
    private val config = quick(config)

    fun ask(system: String, user: String, images: List<AgentModelClient.ModelImage>): String {
        val child = AgentRunController()
        val binding = controller.linkChild(child)
        val timer = timers.schedule({ child.cancel() }, timeoutMs, TimeUnit.MILLISECONDS)
        var usage: AgentTokenUsage? = null
        try {
            val response = provider.complete(
                ProviderRequest(
                    config = config,
                    messages = listOf(AgentMessage.system(system), AgentMessage.user(user, images)),
                    purpose = ProviderRequestPurpose.SCREEN_STEP,
                ),
                child,
            ) { event -> if (event is ProviderEvent.Usage) usage = event.usage }
            return response.assistantMessage.textContent
        } catch (error: Exception) {
            controller.throwIfCancelled()
            if (child.isCancelled) throw IOException("等了 ${timeoutMs / 1000} 秒没有回复")
            throw error
        } finally {
            timer.cancel(false)
            binding.close()
            meter.add(usage)
        }
    }

    internal companion object {
        const val TIMEOUT_MS = 25_000L
        /** 不思考时回一个短 JSON 就够；关不掉思考的模型要给思考留地方。 */
        private const val PLAIN_TOKENS = 900
        private const val THINKING_TOKENS = 4_096

        private val timers = Executors.newSingleThreadScheduledExecutor { task ->
            Thread(task, "screen-step-timeout").apply { isDaemon = true }
        }

        fun quick(config: AgentModelClient.ModelConfig): AgentModelClient.ModelConfig {
            // 不知道档位的模型不猜，照主会话的设置来。
            val effort = config.reasoningCapabilities?.selectableEfforts
                ?.let { selectable -> QUICK_ORDER.firstOrNull { it in selectable } ?: ReasoningEffort.DEFAULT }
                ?: config.effectiveReasoningEffort
            val limit = if (effort == ReasoningEffort.OFF) PLAIN_TOKENS else THINKING_TOKENS
            return config.copy(
                thinkingEnabled = effort != ReasoningEffort.OFF,
                reasoningEffort = effort,
                maxOutputTokens = config.knownMaxOutputTokens?.coerceAtMost(limit) ?: limit,
            )
        }

        private val QUICK_ORDER = listOf(ReasoningEffort.OFF, ReasoningEffort.MINIMAL, ReasoningEffort.LOW)
    }
}
