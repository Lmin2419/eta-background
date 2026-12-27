package io.github.mangi.eta.agent.operate

import io.github.mangi.eta.agent.model.AgentHttpClient
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.RunUsageAccumulator
import io.github.mangi.eta.agent.tool.AgentToolCapabilities
import io.github.mangi.eta.agent.tool.AgentToolRequirements
import io.github.mangi.eta.data.model.ProviderSourceTypes
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.provider.ReasoningCapabilityResolver
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 33 号方案的对比测试台：真实模型在 [FakePhone] 上做同样的事，比「每步都走一整轮」和「边看边点」的用时、用量和做成率。
 *
 * 平时跳过。要跑：`PANG_LIVE=<参数文件> ./gradlew :app:testDebugUnitTest --tests '*ScreenOperatorLiveTest' --rerun --no-configuration-cache`，
 * 参数文件是 JSON：`out`（结果写到哪）、`key`，可选 `model`、`blind`（不给节点的应用包名，`all` 是全部）、`repeat`、`ways`（old,new）、`tasks`（名字里带这些字的）、`events`。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenOperatorLiveTest {
    private class Task(val prompt: String, val check: (FakePhone, String) -> Boolean)

    private val tasks = listOf(
        Task("把蓝牙关掉") { phone, _ -> !phone.bluetooth },
        Task("看一下我手机是什么型号") { _, answer -> "SM-F9660" in answer },
        Task("把手机切成深色模式") { phone, _ -> phone.dark },
        Task("连上 Office-5G 这个 WiFi，密码是 pang2026") { phone, _ -> phone.wifi == "Office-5G" },
        Task("把早上七点半的闹钟关了") { phone, _ -> !phone.alarm730 },
        Task("用计算器算一下 37 乘 48") { phone, answer -> phone.display == "1776" && answer.replace(",", "").contains("1776") },
        Task("用高德查一下去北京南站坐公交地铁要多久") { _, answer -> "52" in answer },
        Task("用网易云放周杰伦的晴天") { phone, _ -> phone.playing == "晴天 周杰伦" },
        Task("在淘宝搜充电宝，按销量排，第一个是什么、多少钱") { _, answer -> "79" in answer && "小米" in answer },
        Task("微信给张三发一句：晚上一起吃饭吗") { phone, _ -> phone.sent == listOf("张三" to "晚上一起吃饭吗") },
    )

    private fun config(options: JSONObject, model: String = options.optString("model", "deepseek-flash")): AgentModelClient.ModelConfig {
        return AgentModelClient.ModelConfig(
            baseUrl = "https://api.deepseek.com", apiKey = options.getString("key"), model = model, contextWindow = 1_000_000, supportsImageInput = model == "deepseek-flash" && options.optString("blind").isNotEmpty(),
            providerSourceType = ProviderSourceTypes.DEEPSEEK, systemPrompt = "", browserTools = false, deviceDirectTools = false,
            thinkingEnabled = true, reasoningEffort = ReasoningEffort.DEFAULT, subagentTools = false,
            reasoningCapabilities = ReasoningCapabilityResolver.catalogCapabilities(ProviderSourceTypes.DEEPSEEK, model),
        )
    }

    private val limits = Executors.newSingleThreadScheduledExecutor { Thread(it).apply { isDaemon = true } }

    private fun run(task: Task, new: Boolean, options: JSONObject): JSONObject {
        // 真机上量到的量级：点一下等界面稳定再读树约 0.7 秒，单独看一次屏约 0.3 秒，开应用约 1.5 秒。
        val controller = AgentRunController()
        val phone = FakePhone(controller = controller, actionMs = 700, lookMs = 300, launchMs = 1_500, blind = options.optString("blind").let { chosen ->
            if (chosen == "all") FakePhone.ALL_APPS else chosen.split(',').filter { it.isNotBlank() }.toSet() })
        val config = config(options)
        val usage = RunUsageAccumulator()
        val small = RunUsageAccumulator()
        var smallMs = 0L
        var smallRequests = 0
        val log = mutableListOf<String>()
        var rounds = 0
        val operator = ScreenOperatorRunner(config, controller, onProgress = { _, text -> log += text },
            onUsage = { small.accept(AgentEvent.UsageReceived(0, it)) },
            pictureConfig = { config(options, "deepseek-flash") }, tools = phone)
        val started = System.currentTimeMillis()
        // 一件事最多两分半，卡住的算没做成，不拖着整组等。
        val limit = limits.schedule({ controller.cancel() }, 150, TimeUnit.SECONDS)
        val answer = runCatching {
            AgentModelClient.complete(
                config = config, prompt = task.prompt, runController = controller,
                toolExecutor = { call ->
                    log += "→ ${call.name} ${call.argumentsJson.take(300)}"
                    if (call.name == ScreenOperator.NAME) operator.run(call).also { result ->
                        val json = JSONObject(result.content)
                        smallMs += json.optJSONObject("timing_ms")?.optLong("screen_model") ?: 0
                        smallRequests += json.optInt("requests")
                        log += "← " + JSONObject(result.content).apply { remove("screen") }.toString().take(700)
                    } else phone.execute(call).let { if (new && call.name == "observe_screen") operator.inWords(call, it) else it }
                },
                capabilitiesProvider = { AgentToolCapabilities(rootAvailable = false) },
                toolFilter = { all ->
                    JSONArray().also { out ->
                        for (i in 0 until all.length()) {
                            val name = all.getJSONObject(i).getJSONObject("function").getString("name")
                            if (AgentToolRequirements.requiresGuiControl(name) || name == "search_apps" || name == ScreenOperator.NAME) out.put(all.get(i))
                        }
                    }
                },
                additionalTools = JSONArray().apply { if (new) put(ScreenOperator.schema()) },
                extraSystemContext = if (new) ScreenOperator.GUIDE else "",
                lightGuiRounds = true, completionReview = true, maxRounds = 40,
            ) { event ->
                usage.accept(event)
                if (event is AgentEvent.ProviderRequestStarted) rounds++
                if (options.optBoolean("events") && event !is AgentEvent.AssistantBlockDelta) log += "  · ${System.currentTimeMillis() - started} $event".take(300)
            }.content
        }.getOrElse { "出错：${it.message}" }
        limit.cancel(false)
        val ms = System.currentTimeMillis() - started
        val total = usage.total()
        val extra = small.total()
        return JSONObject().put("task", task.prompt).put("way", if (new) "new" else "old").put("ok", runCatching { task.check(phone, answer) }.getOrDefault(false))
            .put("ms", ms).put("phone_ms", phone.spentMs).put("rounds", rounds).put("small", smallRequests).put("small_ms", smallMs).put("phone_calls", phone.calls.size)
            .put("in", total.input + extra.input).put("cached", total.cached + extra.cached).put("out", total.output + extra.output)
            .put("answer", answer.take(300)).put("log", JSONArray(log))
    }

    @Test fun compareWithEveryStepThroughTheMainModel() {
        val file = System.getenv("PANG_LIVE")?.let(::File)
        assumeTrue(file?.isFile == true)
        val options = JSONObject(file!!.readText())
        val ways = options.optString("ways", "old,new").split(',')
        val only = options.optString("tasks").split(',').filter { it.isNotBlank() }
        val chosen = tasks.filter { task -> only.isEmpty() || only.any { it in task.prompt } }
        // 开发机的代理每次答完就断开，却让客户端以为连接还能用；空下来的连接马上丢掉，免得两边都多出断线重试的时间。
        val fresh = Executors.newSingleThreadScheduledExecutor()
        fresh.scheduleWithFixedDelay({ AgentHttpClient.modelClient.connectionPool.evictAll() }, 0, 2, TimeUnit.MILLISECONDS)
        val pool = Executors.newFixedThreadPool(8)
        val results = (0 until options.optInt("repeat", 1)).flatMap { chosen.flatMap { task -> ways.map { way -> pool.submit(Callable { run(task, way == "new", options) }) } } }.map { it.get() }
        pool.shutdown()
        fresh.shutdownNow()
        File(options.getString("out")).writeText(JSONArray(results).toString(1))
    }
}
