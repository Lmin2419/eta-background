package io.github.mangi.eta.agent.tool

import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.context.PersonalSearchTools
import io.github.mangi.eta.agent.media.ModelImageBudget
import io.github.mangi.eta.agent.model.AgentPhoneToolCatalog
import io.github.mangi.eta.agent.operate.ScreenLoop
import io.github.mangi.eta.agent.runtime.ScreenSparseness
import io.github.mangi.eta.agent.safety.ActionTarget
import io.github.mangi.eta.agent.terminal.TerminalRuntime
import java.security.MessageDigest
import java.util.concurrent.Callable
import org.json.JSONException
import io.github.mangi.eta.core.compat.activitiesCompat
import android.content.Context
import android.graphics.Rect
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import io.github.mangi.eta.agent.browser.AgentBrowserSession
import io.github.mangi.eta.agent.device.DeviceControlUnavailableException
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.device.RootShellDeviceController
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.model.AgentHttpClient
import io.github.mangi.eta.agent.device.LocalNetworkPermission
import io.github.mangi.eta.agent.web.AgentWebTools
import io.github.mangi.eta.agent.web.WebHttpTransport
import io.github.mangi.eta.agent.web.ScraplingRuntime
import io.github.mangi.eta.agent.web.WebFetchRoute
import io.github.mangi.eta.agent.web.WebRequestException
import io.github.mangi.eta.agent.model.AgentScreenObservationContract
import io.github.mangi.eta.agent.model.AgentSensitiveToolPolicy
import io.github.mangi.eta.agent.model.AgentTerminalToolCatalog
import io.github.mangi.eta.agent.model.AgentFileToolCatalog
import io.github.mangi.eta.agent.overlay.AgentHapticFeedback
import io.github.mangi.eta.agent.overlay.AgentOverlayClearance
import io.github.mangi.eta.agent.overlay.GestureIndicator
import io.github.mangi.eta.agent.runtime.AgentAppContext
import io.github.mangi.eta.agent.runtime.AgentRunCancelledException
import io.github.mangi.eta.agent.runtime.GuiControlCoordinator
import io.github.mangi.eta.agent.skill.SkillIndexService
import io.github.mangi.eta.agent.skill.SkillLoader
import io.github.mangi.eta.agent.skill.SkillPackageInstaller
import io.github.mangi.eta.agent.skill.SkillResourceReader
import io.github.mangi.eta.agent.skill.PublicGitHubSkillSource
import io.github.mangi.eta.agent.terminal.TerminalExecutionContext
import io.github.mangi.eta.agent.terminal.DetachedTaskSupervisor
import io.github.mangi.eta.agent.terminal.LinuxEnvironmentPaths
import io.github.mangi.eta.agent.terminal.terminalEnvironment
import io.github.mangi.eta.agent.terminal.RootShellTerminalController
import io.github.mangi.eta.agent.terminal.SharedFolderMounts
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AgentLogger
import io.github.mangi.eta.core.HookSupport
import io.github.mangi.eta.data.repository.AgentMemoryException
import io.github.mangi.eta.data.repository.AgentMemoryMutation
import io.github.mangi.eta.data.repository.AgentMemoryRepository
import io.github.mangi.eta.data.repository.AgentMemoryWriteResult
import io.github.mangi.eta.data.repository.WebToolsSettingsRepository
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.runBlocking

internal class AgentLocalTools(
    private val context: Context,
    private val logger: AgentLogger,
    private val browserRunId: String = "",
    private val browserToolsEnabled: () -> Boolean = {
        Prefs.isEnabled(Prefs.Keys.AGENT_BROWSER_TOOLS)
    },
    private val terminalToolsEnabled: () -> Boolean = {
        Prefs.isEnabled(Prefs.Keys.AGENT_TERMINAL_TOOLS)
    },
    private val deviceDirectToolsEnabled: () -> Boolean = {
        Prefs.isEnabled(Prefs.Keys.AGENT_DEVICE_DIRECT_TOOLS)
    },
    private val deviceSensitiveReadToolsEnabled: () -> Boolean = {
        Prefs.isEnabled(Prefs.Keys.AGENT_DEVICE_SENSITIVE_READ_TOOLS)
    },
    private val deviceSensitiveActionToolsEnabled: () -> Boolean = {
        Prefs.isEnabled(Prefs.Keys.AGENT_DEVICE_SENSITIVE_ACTION_TOOLS)
    },
    /** 当前模型能不能看图；纯文本模型不自动附截图（上游 43df5196）。 */
    private val supportsImageInput: () -> Boolean = { true },
    private val memoryToolsEnabled: () -> Boolean = {
        runBlocking { AgentMemoryRepository.isEnabled() }
    },
    private val memoryWritable: Boolean = true,
    private val commonTasksWritable: Boolean = true,
    private val screenshotExcludedPackages: () -> Set<String> = { emptySet() },
    private val screenObservationProvider: (
        (AgentScreenObservationContract.Options) -> RootShellDeviceController.Observation
    )? = null,
    private val beforeToolExecution: (String) -> ToolExecutionDecision = {
        ToolExecutionDecision.Allow
    },
    skillIndexService: SkillIndexService? = null,
    skillLoader: SkillLoader? = null,
    skillResourceReader: SkillResourceReader? = null,
    githubSkillSource: PublicGitHubSkillSource? = null,
    skillPackageInstaller: SkillPackageInstaller? = null,
    runAvailableSkillIds: Set<String> = emptySet(),
    pendingSkillConflict: PendingSkillConflictCapability? = null,
    private val rootAvailable: () -> Boolean = { RootAccess.isGranted },
    private val isToolEnabled: (String) -> Boolean = {
        Prefs.isToolEnabled(it)
    },
    private val guiControl: GuiControlCoordinator.RunControl? = null,
    private val imageBudgetProvider: () -> ModelImageBudget = {
        ModelImageBudget.DEFAULT
    },
    browserSession: AgentBrowserSession? = null,
    browserSessionProvider: (() -> AgentBrowserSession)? = null,
    terminalExecutionContextOverride: TerminalExecutionContext? = null,
) : AgentModelClient.ToolExecutor, AutoCloseable {

    private val closed = AtomicBoolean(false)
    private val browserSessionRef = lazy {
        browserSessionProvider?.invoke() ?: browserSession ?: AgentBrowserSession()
    }
    private val deviceController = RootShellDeviceController(logger, screenshotExcludedPackages, rootAvailable, context)
    private val rootCommandExecutor = BoundedRootCommandExecutor(logger, rootAvailable = rootAvailable)
    private val structuredDeviceTools = AgentStructuredDeviceTools(
        context = context,
        logger = logger,
        root = rootCommandExecutor,
        rootAvailable = rootAvailable,
        foregroundAction = ::executeForegroundIntent,
    )
    private val imageTools = AgentImageTools(context, rootCommandExecutor, rootAvailable, imageBudgetProvider)
    private val commonTaskTools by lazy { AgentCommonTaskTools(context, commonTasksWritable) }
    private val webTools = AgentWebTools(
        transport = WebHttpTransport(AgentHttpClient.client),
        localNetworkAccess = { LocalNetworkPermission.accessState(context).name.lowercase(Locale.ROOT) },
        runtimeConfig = { runBlocking { WebToolsSettingsRepository.resolveRuntimeConfig(context) } },
        enhancedFetch = { request ->
            checkWebCancellation()
            if (request.preferredRoute == WebFetchRoute.HTTP_FINGERPRINT) {
                scraplingRuntimeRef.value.read(request)
            } else WebBrowserWork.run(request.timeoutMillis, ::checkWebCancellation) { remaining ->
                if (request.preferredRoute == WebFetchRoute.BROWSER) {
                    BrowserFetchSnapshot.decode(browserSessionRef.value.fetchReadable(
                        context, request.url, browserRunId, "", maxChars = 200_000,
                        timeoutMs = remaining, checkCancellation = ::checkWebCancellation,
                    ).content)
                } else scraplingRuntimeRef.value.read(request.copy(timeoutMillis = remaining))
            }
        },
    )
    val terminalExecutionContext = terminalExecutionContextOverride ?: TerminalExecutionContext.capture(context)
    private val terminalController = RootShellTerminalController(
        logger = logger,
        rootAvailable = rootAvailable,
        executionContext = terminalExecutionContext,
        backgroundJobs = TerminalRuntime.backgroundJobs(context),
        detachedSupervisor = DetachedTaskSupervisor(
            logger = logger,
            recordsFile = DetachedTaskSupervisor.defaultRecordsFile(context),
            linuxRootfsPath = terminalExecutionContext.linuxRootfsPath,
            linuxSharedMountsProvider = { SharedFolderMounts.current() },
            rootAvailable = rootAvailable,
        ),
        linuxSharedMountsProvider = { SharedFolderMounts.current() },
    )
    private val scraplingRuntimeRef = lazy {
        ScraplingRuntime(context, terminalExecutionContext, logger, rootAvailable, ownerCancelled = closed::get)
    }

    private fun checkWebCancellation() {
        if (closed.get()) throw AgentRunCancelledException()
    }

    private val publishedObservation = AtomicReference(PublishedObservation())
    private val repeatGuard = ActionRepeatGuard(SystemClock::uptimeMillis)
    private val skills = RunSkillTools(
        skillIndexService, skillLoader, skillResourceReader, githubSkillSource, skillPackageInstaller,
        runAvailableSkillIds, pendingSkillConflict, closed, ::errorResult,
    )

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        publishedObservation.set(PublishedObservation())
        GuiActionFeedback.clearOwner(feedbackOwner)
        if (browserSessionRef.isInitialized()) browserSessionRef.value.interruptAgentAction(browserRunId)
        webTools.close()
        if (scraplingRuntimeRef.isInitialized()) scraplingRuntimeRef.value.close()
        terminalController.interruptAll()
        deviceController.close()
        rootCommandExecutor.close()
        skills.close()
        guiControl?.close()
    }

    /** 后台屏的截图：引擎把图放在回复里（e56 起），PANG 不用去读它的文件，有没有 Root 都一样。 */
    internal fun readBackgroundScreenshot(shot: JSONObject): AgentModelClient.ToolResult =
        imageTools.readEngineShot(shot)

    internal fun isRootAvailable(): Boolean = rootAvailable()

    /**
     * 17.2：这次点按要点的元素（只读最近一次发布的观察，不碰屏幕）。点元素按 index 找；点坐标找包含这个点的最小元素。
     * 找不到时返回 null（不拦）。
     */
    internal fun describeTarget(name: String, args: JSONObject): ActionTarget? {
        val observation = publishedObservation.get().elements ?: return null
        val node = when (name) {
            "tap_element", "long_press_element" -> observation.nodes.firstOrNull { it.index == args.optInt("index", -1) }
            "tap", "long_press" -> {
                if (!args.has("x") || !args.has("y")) return null
                val point = runCatching { convertPoint(args.getInt("x"), args.getInt("y"), args.optString("coordinate_space")) }
                    .getOrNull() ?: return null
                observation.nodes.filter { it.bounds.contains(point.x, point.y) && (it.text.isNotBlank() || it.desc.isNotBlank()) }
                    .minByOrNull { it.bounds.width().toLong() * it.bounds.height().toLong() }
            }
            else -> null
        } ?: return null
        return ActionTarget(
            node.text, node.desc, node.packageName.ifBlank { observation.packageName }, node.password || node.editable,
        )
    }

    override fun execute(toolCall: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        if (closed.get()) throw AgentRunCancelledException()
        if (ContainerScreenPolicy.applies(toolCall.name) && HarmonyContainer.active(context)) {
            return ContainerScreenPolicy.denied()
        }
        val control = guiControl
        return if (control != null && AgentToolRequirements.requiresGuiControl(toolCall.name)) {
            control.withAction { generation -> executeLocal(toolCall, generation) }
        } else {
            executeLocal(toolCall, null)
        }
    }

    private fun executeLocal(
        toolCall: AgentModelClient.ToolCall,
        guiGeneration: Long?,
    ): AgentModelClient.ToolResult =
        runCatching {
            if (closed.get()) throw AgentRunCancelledException()
            val rawArgs = JSONObject(toolCall.argumentsJson.ifBlank { "{}" })
            val resolved = when (val resolution = AgentConsolidatedTools.resolve(toolCall.name, rawArgs)) {
                is AgentConsolidatedTools.Resolution.Matched -> resolution
                is AgentConsolidatedTools.Resolution.InvalidSelector -> {
                    if (!isToolEnabled(toolCall.name)) {
                        return@runCatching AgentModelClient.ToolResult(
                            content = errorResult("TOOL_DISABLED", "工具 ${toolCall.name} 已在工具列表中关闭，本次未执行"),
                        )
                    }
                    return@runCatching textResult(errorResult("INVALID_ARGUMENT", resolution.message))
                }
            }
            val effectiveName = resolved.legacyName
            val args = resolved.legacyArgs
            if (AgentToolRequirements.find(effectiveName) != null &&
                AgentToolRequirements.rootDenied(effectiveName, args, rootAvailable(), ShellSwitches.available())
            ) {
                return@runCatching textResult(errorResult("ROOT_REQUIRED", "此操作需要 Root 授权，本次未执行"))
            }
            if (!isToolEnabled(toolCall.name) || (effectiveName != toolCall.name && !isToolEnabled(effectiveName))) {
                return@runCatching AgentModelClient.ToolResult(
                    content = errorResult("TOOL_DISABLED", "工具 ${toolCall.name} 已在工具列表中关闭，本次未执行"),
                    sensitive = AgentSensitiveToolPolicy.isSensitive(toolCall.name, toolCall.argumentsJson),
                )
            }
            deviceToolPermissionError(effectiveName)?.let { return@runCatching it }
            memoryToolPermissionError(effectiveName)?.let { return@runCatching it }
            if (guiGeneration != null && publishedObservation.get().generation != guiGeneration) {
                publishedObservation.set(PublishedObservation())
                if (AgentToolRequirements.requiresFreshObservation(effectiveName)) {
                    return@runCatching textResult(errorResult(
                        "NO_OBSERVATION", "手机操作权已变化，请先调用 observe_screen 重新观察，再操作当前页面",
                    ))
                }
            }
            val preparation = if (AgentToolRequirements.hasForegroundIntentFallback(effectiveName)) {
                ToolExecutionDecision.Allow
            } else {
                beforeToolExecution(effectiveName)
            }
            when (val decision = preparation) {
                ToolExecutionDecision.Allow -> Unit
                is ToolExecutionDecision.Reject -> {
                    if (decision.code.startsWith("ACCESSIBILITY_")) publishedObservation.set(PublishedObservation())
                    return@runCatching textResult(
                        errorResult(
                            code = decision.code,
                            message = decision.message,
                        ),
                    )
                }
            }
            when (effectiveName) {
                "get_current_context" -> textResult(DeviceContextTool.current(context))
                "search_apps" -> textResult(searchApps(args))
                "launch_app" -> {
                    publishedObservation.set(PublishedObservation())
                    textResult(launchApp(args))
                }
                "open_uri" -> {
                    publishedObservation.set(PublishedObservation())
                    textResult(openUri(args))
                }
                "browser_use" -> browserUse(args, toolCall.id)
                "web_search", "fetch_url" -> {
                    if (!browserToolsEnabled()) textResult(errorResult("BROWSER_TOOLS_DISABLED", "请先启用网页搜索、读取与浏览器工具"))
                    else textResult(webTools.execute(effectiveName, args))
                }
                "observe_screen" -> observeScreen(args, guiGeneration)
                "release_gui" -> {
                    publishedObservation.set(PublishedObservation())
                    GuiActionFeedback.clearOwner(feedbackOwner)
                    repeatGuard.clear()
                    guiControl?.release()
                    textResult(JSONObject().put("ok", true).put("tool", "release_gui").toString())
                }
                "tap" -> afterAction(toolCall.name, args) { tap(args) }
                "tap_area" -> afterAction(toolCall.name, args) { tapArea(args) }
                "tap_element" -> afterAction(toolCall.name, args) { tapElement(args) }
                "long_press" -> afterAction(toolCall.name, args) { longPress(args) }
                "long_press_element" -> afterAction(toolCall.name, args) { longPressElement(args) }
                "swipe" -> afterAction(toolCall.name, args) { swipe(args) }
                "scroll" -> afterAction(toolCall.name, args) {
                    deviceController.scroll(
                        direction = args.optString("direction"),
                        amount = args.optString("amount"),
                        onScrollDispatch = ::showScrollFeedback,
                    )
                }
                "scroll_element" -> afterAction(toolCall.name, args) { scrollElement(args) }
                "type_text" -> afterAction(toolCall.name, args) { typeText(args) }
                "set_clipboard" -> textResult(setClipboard(args))
                "get_clipboard" -> textResult(getClipboard())
                "press_key" -> afterAction(toolCall.name, args) { deviceController.pressKey(args.optString("button")) }
                "wait" -> textResult(deviceController.waitMs(args.optInt("duration_ms", 1_000)))
                "wait_for_text" -> textResult(waitForText(args))
                "wait_for_package" -> textResult(waitForPackage(args))
                "open_system_panel" -> {
                    publishedObservation.set(PublishedObservation())
                    textResult(deviceController.openSystemPanel(args.optString("panel")))
                }
                in DEVICE_TOOL_NAMES ->
                    structuredDeviceTools.execute(effectiveName, args)
                        ?: textResult(errorResult("UNKNOWN_TOOL", "未知设备工具"))
                "read_image" -> fileVisionTool { imageTools.readImage(args) }
                in AgentTerminalToolCatalog.names -> textResult(terminalTool {
                    if (effectiveName == "terminal" && args.optString("action").equals("check_root", ignoreCase = true)) checkRoot()
                    else terminalController.executeTool(effectiveName, args)
                })
                in AgentFileToolCatalog.names -> terminalToolResult { terminalController.fileToolResult(effectiveName, args) }
                "memory_get" -> textResult(memoryGet(args))
                "memory_write" -> textResult(memoryWrite(args))
                "common_task" -> textResult(commonTaskTools.execute(args))
                PlanTool.NAME -> textResult(PlanTool.execute(args))
                "skills_list" -> textResult(skills.skillsList(args))
                "skills_read" -> textResult(skills.skillsRead(args))
                "skills_read_resource" -> textResult(skills.skillsReadResource(args))
                "skills_list_curated" -> textResult(skills.skillsListCurated())
                "skills_inspect_github" -> textResult(skills.skillsInspectGitHub(args))
                "skills_install_from_github" -> textResult(skills.skillsInstallFromGitHub(args))
                else -> textResult(
                    errorResult(
                        code = "UNKNOWN_TOOL",
                        message = "未知工具：${toolCall.name}"
                    )
                )
            }
        }.getOrElse { throwable ->
            if (throwable is AgentRunCancelledException) throw throwable
            if (throwable is StaleCoordinateObservationException) return@getOrElse textResult(
                JSONObject(errorResult("STALE_OBSERVATION", throwable.message.orEmpty()))
                    .put("reason", "SCREENSHOT_ALREADY_USED").put("operationMayHaveRun", false).toString(),
            )
            textResult(
                errorResult(
                    code = when (throwable) {
                        is InvalidToolArgumentException, is JSONException -> "INVALID_ARGUMENT"
                        is DeviceControlUnavailableException -> "ACCESSIBILITY_UNAVAILABLE"
                        is WebRequestException -> throwable.code
                        else -> "TOOL_ERROR"
                    },
                    message = throwable.message ?: throwable.javaClass.simpleName
                )
            )
        }.let { result ->
            if (result.sensitive || !AgentSensitiveToolPolicy.isSensitive(toolCall.name, toolCall.argumentsJson)) {
                result
            } else {
                result.copy(sensitive = true)
            }
        }

    private fun executeForegroundIntent(toolName: String, action: () -> JSONObject): JSONObject {
        fun execute(): JSONObject {
            if (closed.get()) throw AgentRunCancelledException()
            if (!isToolEnabled(toolName)) {
                return JSONObject(errorResult("TOOL_DISABLED", "工具 $toolName 已在工具列表中关闭，本次未执行"))
            }
            deviceToolPermissionError(toolName)?.let { return JSONObject(it.content) }
            return when (val decision = beforeToolExecution(toolName)) {
                ToolExecutionDecision.Allow -> {
                    publishedObservation.set(PublishedObservation())
                    action()
                }
                is ToolExecutionDecision.Reject -> JSONObject(errorResult(decision.code, decision.message))
            }
        }
        return guiControl?.withAction { execute() } ?: execute()
    }

    private fun deviceToolPermissionError(
        toolName: String,
    ): AgentModelClient.ToolResult? {
        val error = when {
            toolName in DEVICE_DIRECT_TOOL_NAMES && !deviceDirectToolsEnabled() ->
                "DEVICE_DIRECT_TOOLS_DISABLED" to "请先启用设备直达工具"
            toolName in DEVICE_SENSITIVE_READ_TOOL_NAMES && !deviceSensitiveReadToolsEnabled() ->
                "DEVICE_SENSITIVE_READ_TOOLS_DISABLED" to "请先允许读取敏感设备信息"
            toolName in DEVICE_SENSITIVE_ACTION_TOOL_NAMES && !deviceSensitiveActionToolsEnabled() ->
                "DEVICE_SENSITIVE_ACTION_TOOLS_DISABLED" to "请先允许敏感设备操作"
            else -> null
        } ?: return null
        return AgentModelClient.ToolResult(
            content = errorResult(error.first, error.second),
            sensitive = toolName in DEVICE_SENSITIVE_READ_TOOL_NAMES ||
                toolName in DEVICE_SENSITIVE_ACTION_TOOL_NAMES,
        )
    }

    private fun terminalTool(block: () -> String): String {
        if (!terminalToolsEnabled()) {
            return errorResult("TERMINAL_TOOLS_DISABLED", "请先启用终端/文件工具")
        }
        return block()
    }

    private fun terminalToolResult(block: () -> AgentModelClient.ToolResult): AgentModelClient.ToolResult {
        if (!terminalToolsEnabled()) {
            return textResult(errorResult("TERMINAL_TOOLS_DISABLED", "请先启用终端/文件工具"))
        }
        return block()
    }

    private fun fileVisionTool(block: () -> AgentModelClient.ToolResult): AgentModelClient.ToolResult {
        if (!terminalToolsEnabled()) {
            return textResult(errorResult("TERMINAL_TOOLS_DISABLED", "请先启用终端/文件工具"))
        }
        return block()
    }

    private fun memoryToolPermissionError(toolName: String): AgentModelClient.ToolResult? {
        if (toolName == "memory_write" && !memoryWritable) {
            return AgentModelClient.ToolResult(
                content = errorResult("REAL_MEMORY_READ_ONLY", "角色会话的现实记忆只读；剧情请使用角色记忆工具"),
                sensitive = true,
            )
        }
        if (toolName !in MEMORY_TOOL_NAMES || memoryToolsEnabled()) return null
        return AgentModelClient.ToolResult(
            content = errorResult("MEMORY_DISABLED", "记忆已在设置中关闭"),
            sensitive = true,
        )
    }

    private fun memoryGet(args: JSONObject): String = try {
        val result = AgentMemoryRepository.read(
            query = args.optString("query").takeIf(String::isNotBlank),
            startLine = args.optInt("start_line", 1),
            maxChars = args.optInt("max_chars", 12_000),
        )
        JSONObject()
            .put("ok", true)
            .put("revision", result.snapshot.revision)
            .put("bytes", result.snapshot.byteSize)
            .put("line_count", result.snapshot.lineCount)
            .put("start_line", result.startLine ?: JSONObject.NULL)
            .put("end_line", result.endLine ?: JSONObject.NULL)
            .put("matched_lines", result.matchedLines)
            .put("has_more", result.hasMore)
            .put("content", result.content)
            .toString()
    } catch (failure: AgentMemoryException) {
        errorResult(failure.code, failure.message ?: "记忆读取失败")
    }

    private fun memoryWrite(args: JSONObject): String = try {
        val revision = args.getString("revision")
        val mutation = when (args.getString("mode")) {
            "replace_range" -> AgentMemoryMutation.ReplaceRange(
                revision = revision,
                startLine = args.getInt("start_line"),
                endLine = args.getInt("end_line"),
                content = args.requiredText("content"),
            )
            "append" -> AgentMemoryMutation.Append(
                revision = revision,
                content = args.requiredText("content"),
            )
            "clear" -> AgentMemoryMutation.Clear(revision)
            else -> error("不支持的记忆写入模式")
        }
        when (val result = AgentMemoryRepository.mutate(mutation)) {
            is AgentMemoryWriteResult.Success -> JSONObject()
                .put("ok", true)
                .put("revision", result.snapshot.revision)
                .put("bytes", result.snapshot.byteSize)
                .put("line_count", result.snapshot.lineCount)
                .toString()
            is AgentMemoryWriteResult.Conflict -> JSONObject()
                .put("ok", false)
                .put("code", "MEMORY_CONFLICT")
                .put("message", "记忆已发生变化，请先调用 memory_get 获取最新内容")
                .put("revision", result.snapshot.revision)
                .put("bytes", result.snapshot.byteSize)
                .put("line_count", result.snapshot.lineCount)
                .toString()
        }
    } catch (failure: AgentMemoryException) {
        errorResult(failure.code, failure.message ?: "记忆写入失败")
    }

    private fun browserUse(args: JSONObject, toolCallId: String): AgentModelClient.ToolResult {
        if (!browserToolsEnabled()) {
            return textResult(errorResult("BROWSER_TOOLS_DISABLED", "请先启用网页浏览工具"))
        }
        val result = WebBrowserWork.run(args.optLong("timeout_ms", 30_000), ::checkWebCancellation) { remaining ->
            browserSessionRef.value.execute(
            context = context,
            args = JSONObject(args.toString()).put("timeout_ms", remaining),
            runId = browserRunId,
            toolCallId = toolCallId,
            checkCancellation = { if (closed.get()) throw AgentRunCancelledException() },
            )
        }
        return AgentModelClient.ToolResult(
            content = result.content,
            images = result.images.map { image ->
                AgentModelClient.ModelImage(
                    reference = image.dataUrl,
                    mimeType = image.mimeType,
                    bytes = image.bytes,
                    width = image.width,
                    height = image.height,
                    source = "agent_browser",
                    preserveOriginal = true,
                )
            },
        )
    }

    private fun observeScreen(args: JSONObject, generation: Long?): AgentModelClient.ToolResult {
        if (args.optBoolean("status_only")) return textResult(errorResult(
            "INVALID_ARGUMENT", "status_only 只用于后台屏幕状态，请指定 execution_location=background",
        ))
        publishedObservation.set(PublishedObservation())
        val startedAt = SystemClock.elapsedRealtime()
        val options = AgentScreenObservationContract.resolve(args)
        var observation = screenObservationProvider?.invoke(options)
            ?: deviceController.observe(
                includeScreenshot = options.includeScreenshot,
                includeUiTree = options.includeUiTree,
                maxNodes = options.maxNodes,
            )
        // 程序自己决定要不要截图（11 号方案）：树里几乎读不出内容（网页、Flutter、游戏这类）时，
        // 这一次就顺带截图，不再让模型先看空树、再自己要一次带图的观察。
        if (!options.includeScreenshot && options.includeUiTree && observation.image == null && supportsImageInput()) {
            val elements = observation.elementObservation
            val content = runCatching { JSONObject(observation.content) }.getOrNull()
            if (content?.optBoolean("ok") == true && elements != null && sparseTree(elements, content)) {
                val withShot = options.copy(includeScreenshot = true)
                runCatching {
                    screenObservationProvider?.invoke(withShot) ?: deviceController.observe(
                        includeScreenshot = true, includeUiTree = true, maxNodes = options.maxNodes)
                }.getOrNull()?.takeIf { it.image != null }?.let { second ->
                    observation = second.copy(content = runCatching {
                        JSONObject(second.content).put("screenshot_reason", "sparse_ui_tree").toString()
                    }.getOrDefault(second.content))
                }
            }
        }
        publishedObservation.set(
            PublishedObservation(
                elements = observation.elementObservation,
                coordinateSpace = observation.coordinateSpace,
                visualCoordinatesValid = observation.image != null && observation.coordinateSpace != null,
                inputLayout = observation.inputLayout,
                generation = generation.takeIf { JSONObject(observation.content).optBoolean("ok") },
            ),
        )
        logger.debug {
            "Agent local tool action=observe_screen outcome=completed " +
                "observation=${observation.elementObservation?.id} " +
                "nodes=${observation.elementObservation?.nodes?.size ?: 0} " +
                "image=${observation.image?.bytes ?: 0} elapsed_ms=${SystemClock.elapsedRealtime() - startedAt} " +
                "coordinate=${observation.coordinateSpace?.summary()}"
        }
        return AgentModelClient.ToolResult(
            content = observation.content,
            images = listOfNotNull(observation.image)
        )
    }

    private fun sparseTree(elements: RootShellDeviceController.ElementObservation, content: JSONObject): Boolean {
        val screen = content.optJSONObject("screen")
        val width = screen?.optInt("width") ?: 0
        val height = screen?.optInt("height") ?: 0
        val views = elements.nodes.map { node ->
            ScreenSparseness.View(node.className,
                node.text.isNotBlank() || node.desc.isNotBlank(), node.bounds.width().toLong() * node.bounds.height().toLong())
        }
        return ScreenSparseness.needsScreenshot(views,
            width.takeIf { it > 0 } ?: elements.nodes.maxOfOrNull { it.bounds.right } ?: 0,
            height.takeIf { it > 0 } ?: elements.nodes.maxOfOrNull { it.bounds.bottom } ?: 0)
    }

    private val feedbackOwner: String get() = browserRunId.ifBlank { "foreground-${hashCode()}" }

    /** Arm before dispatch so short feedback survives the action's settle/observation wait. */
    private fun afterAction(name: String, args: JSONObject, action: () -> String): AgentModelClient.ToolResult {
        if (closed.get()) throw AgentRunCancelledException()
        val before = publishedObservation.get().elements
        val target = repeatTarget(name, args, before)
        val state = repeatState(before)
        val feedbackWindow = if (before == null) AgentAccessibilityService.current()
            ?.foregroundFeedbackWindow() else before.windowId?.let { before.packageName to it }
        GuiActionFeedback.beforeInput(feedbackOwner, feedbackWindow?.first.orEmpty(), 0,
            feedbackWindow?.second ?: -1)?.let { late ->
            publishedObservation.set(PublishedObservation())
            return feedbackToolResult(late)
        }
        if (repeatGuard.blocked(target, state)) return textResult(JSONObject().put("ok", false)
            .put("code", "NO_PROGRESS").put("operationMayHaveRun", false)
            .put("message", "同一目标已提交两次但未确认结果，本次未再次点击。请检查短提示、输入值或最终结果，勿改用坐标/长按重复提交。")
            .toString())
        val feedback = GuiActionFeedback.begin(feedbackOwner,
            feedbackWindow?.first.orEmpty(), 0, feedbackWindow?.second ?: -1)
        feedback.use {
            if (name in FEEDBACK_IMAGE_ACTIONS && feedbackWindow != null) {
                feedback.startFrames(Callable {
                    if (closed.get()) null else deviceController.captureFeedbackFrame(feedbackWindow.first, feedbackWindow.second)
                })
            }
            val raw = action()
            val result = runCatching { JSONObject(raw) }.getOrNull() ?: return textResult(raw)
            val dispatched = result.optBoolean("ok") || result.optBoolean("operationMayHaveRun") ||
                result.optString("code") == "ACTION_OUTCOME_UNKNOWN"
            if (result.optString("code") == "ACTION_OUTCOME_UNKNOWN") result.put("operationMayHaveRun", true)
            var changed = false
            if (dispatched) {
                // The after-action node tree is not a replacement screenshot. Invalidate even
                // when the dispatch outcome is uncertain or the following observation fails.
                publishedObservation.updateAndGet { it.copy(visualCoordinatesValid = false) }
                result.put("screenshot_coordinates_valid", false)
                // 边看边点（33 号方案）要整屏、带位置的节点来决定下一步（省掉一次单独观察）；平时只给大模型精简的 30 个。
                val fullNodes = args.optInt(ScreenLoop.AFTER_NODES, 0)
                val options = if (fullNodes > 0) AFTER_ACTION_OPTIONS.copy(maxNodes = fullNodes) else AFTER_ACTION_OPTIONS
                val after = runCatching {
                    screenObservationProvider?.invoke(options) ?: deviceController.observe(
                        includeScreenshot = false, includeUiTree = true, maxNodes = options.maxNodes)
                }.getOrNull()
                after?.elementObservation?.let { elements ->
                    // The observation is fresh even if the action outcome is unknown. Never change its error code.
                    publishedObservation.set(publishedObservation.get().copy(elements = elements, inputLayout = after.inputLayout))
                    val summary = AgentAfterActionSummary.build(before, elements)
                    after.content.let { runCatching { JSONObject(it).optJSONObject("keyboard") }.getOrNull() }
                        ?.let { summary.put("keyboard", it) }
                    if (fullNodes > 0) runCatching { JSONObject(after.content) }.getOrNull()?.let { full ->
                        listOf("ui_nodes", "focus", "coordinate_contract", "screenshot").forEach { key ->
                            full.opt(key)?.let { summary.put(key, it) }
                        }
                    }
                    result.put("after", summary)
                    changed = before != null && repeatState(elements) != state
                }
            }
            repeatGuard.record(target, state, dispatched, changed)
            if (closed.get()) throw AgentRunCancelledException()
            return feedbackToolResult(feedback.finish(result, changed))
        }
    }

    private fun repeatState(observation: RootShellDeviceController.ElementObservation?): String =
        observation?.let { obs ->
            // Both full observations and the compact after-action tree share this prefix.
            "${obs.packageName}:${obs.windowId}:" + obs.nodes.take(AFTER_ACTION_OPTIONS.maxNodes).joinToString("|") {
                "${it.bounds}:${it.text}:${it.desc}:${it.enabled}:${it.checked}:${it.selected}:${it.focused}"
            }
        }.orEmpty().let { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }

    private fun repeatTarget(name: String, args: JSONObject, before: RootShellDeviceController.ElementObservation?): String? {
        if (before == null || name !in setOf("tap", "tap_area", "tap_element", "long_press", "long_press_element")) return null
        val bounds = runCatching {
            val node = if (args.has("index")) before.nodes.firstOrNull { it.index == args.optInt("index") } else {
                val point = if (name == "tap_area") convertPoint(
                    ((args.getInt("x1").toLong() + args.getInt("x2")) / 2).toInt(),
                    ((args.getInt("y1").toLong() + args.getInt("y2")) / 2).toInt(), args.optString("coordinate_space"))
                else convertPoint(args.getInt("x"), args.getInt("y"), args.optString("coordinate_space"))
                before.nodes.filter { it.clickable && it.bounds.contains(point.x, point.y) }
                    .minByOrNull { it.bounds.width().toLong() * it.bounds.height() }
            }
            node?.bounds?.toShortString()
        }.getOrNull() ?: return null
        return "${before.packageName}:${before.windowId}:$bounds"
    }

    private fun tap(args: JSONObject): String {
        val point = convertPoint(
            x = args.getInt("x"),
            y = args.getInt("y"),
            coordinateSpace = args.optString("coordinate_space")
        )
        return clearOverlay(point) {
            guardedCoordinateInput {
                AgentHapticFeedback.perform(context, AgentHapticFeedback.Type.TAP)
                showTap(point.x, point.y)
                deviceController.tap(point.x, point.y)
            }
        }
    }

    private fun tapArea(args: JSONObject): String {
        val x1 = args.getInt("x1")
        val y1 = args.getInt("y1")
        val x2 = args.getInt("x2")
        val y2 = args.getInt("y2")
        val coordinateSpace = args.optString("coordinate_space")
        val first = convertPoint(x1, y1, coordinateSpace)
        val second = convertPoint(x2, y2, coordinateSpace)
        val point = ScreenPoint(
            x = ((first.x.toLong() + second.x.toLong()) / 2L).toInt(),
            y = ((first.y.toLong() + second.y.toLong()) / 2L).toInt(),
        )
        return clearOverlay(point) {
            guardedCoordinateInput {
                AgentHapticFeedback.perform(context, AgentHapticFeedback.Type.TAP)
                showTap(point.x, point.y)
                deviceController.tap(point.x, point.y)
            }
        }
    }

    private fun tapElement(args: JSONObject): String {
        val index = args.optInt("index", -1)
        val observation = requireElementObservation(args) ?: return observationError(args)
        val node = observation.nodes.firstOrNull { it.index == index }
        if (node == null) {
            return errorResult("INVALID_NODE_INDEX", "观察快照中不存在节点 index=$index")
        }
        // 上游 43df5196：震动和涟漪在点按真正派发的那一刻出，不再等动作和界面稳定之后。
        return clearOverlay(ScreenPoint(node.centerX, node.centerY)) {
            deviceController.tapElement(observation, index) { bounds ->
                AgentHapticFeedback.perform(context, AgentHapticFeedback.Type.TAP)
                showTap(bounds.centerX(), bounds.centerY())
            }
        }
    }

    private fun longPressElement(args: JSONObject): String {
        val index = args.optInt("index", -1)
        val observation = requireElementObservation(args) ?: return observationError(args)
        val node = observation.nodes.firstOrNull { it.index == index }
        val durationMs = args.optInt("duration_ms", 800)
        if (node == null) {
            return errorResult("INVALID_NODE_INDEX", "观察快照中不存在节点 index=$index")
        }
        return clearOverlay(ScreenPoint(node.centerX, node.centerY)) {
            deviceController.longPressElement(observation, index, durationMs) { bounds, visualHoldMs ->
                AgentHapticFeedback.perform(context, AgentHapticFeedback.Type.LONG_PRESS)
                showLongPress(bounds.centerX(), bounds.centerY(), visualHoldMs)
            }
        }
    }

    private fun longPress(args: JSONObject): String {
        val point = convertPoint(
            x = args.getInt("x"),
            y = args.getInt("y"),
            coordinateSpace = args.optString("coordinate_space")
        )
        val durationMs = args.optInt("duration_ms", 800).coerceIn(300, 3_000)
        return clearOverlay(point) {
            guardedCoordinateInput {
                AgentHapticFeedback.perform(context, AgentHapticFeedback.Type.LONG_PRESS)
                showLongPress(point.x, point.y, durationMs)
                deviceController.longPress(point.x, point.y, durationMs)
            }
        }
    }

    private fun swipe(args: JSONObject): String {
        if (args.has("hold_ms") && (args.opt("hold_ms") !is Int || args.getInt("hold_ms") !in 0..3_000)) {
            return errorResult("INVALID_ARGUMENT", "hold_ms 必须是 0–3000 的整数")
        }
        if (args.optInt("hold_ms", 0) > 0) {
            return errorResult("UNSUPPORTED_OPERATION", "前台暂不支持按住后拖动；本次未发送手势")
        }
        val start = convertPoint(
            x = args.getInt("x1"),
            y = args.getInt("y1"),
            coordinateSpace = args.optString("coordinate_space")
        )
        val end = convertPoint(
            x = args.getInt("x2"),
            y = args.getInt("y2"),
            coordinateSpace = args.optString("coordinate_space")
        )
        val durationMs = args.optInt("duration_ms", 500).coerceIn(100, 2_000)
        return clearOverlay(start, end) {
            guardedCoordinateInput {
                AgentHapticFeedback.perform(context, AgentHapticFeedback.Type.SWIPE)
                showSwipe(start.x, start.y, end.x, end.y, durationMs)
                deviceController.swipe(start.x, start.y, end.x, end.y, durationMs)
            }
        }
    }

    private fun scrollElement(args: JSONObject): String {
        val observation = requireElementObservation(args) ?: return observationError(args)
        val index = args.optInt("index", -1)
        val direction = args.optString("direction")
        val execute: () -> String = {
            deviceController.scrollElement(
                observation = observation,
                index = index,
                direction = direction,
                amount = args.optString("amount"),
                onScrollDispatch = ::showScrollFeedback,
            )
        }
        val node = observation.nodes.firstOrNull { it.index == index } ?: return execute()
        // 滚动轨迹经过状态胶囊时让它让开：按容器沿滚动方向的两端算。
        val horizontal = direction.trim().lowercase(Locale.ROOT).let { it == "left" || it == "right" }
        val sweepStart = if (horizontal) ScreenPoint(node.bounds.left, node.centerY) else ScreenPoint(node.centerX, node.bounds.top)
        val sweepEnd = if (horizontal) ScreenPoint(node.bounds.right, node.centerY) else ScreenPoint(node.centerX, node.bounds.bottom)
        return clearOverlay(sweepStart, sweepEnd, gesture = execute)
    }

    /** 滚动派发那一刻出震动和轨迹（上游 43df5196）。 */
    private fun showScrollFeedback(hint: AgentAccessibilityService.ScrollVisualHint) {
        AgentHapticFeedback.perform(context, AgentHapticFeedback.Type.SWIPE)
        GestureIndicator.showScroll(context, hint.startX, hint.startY, hint.endX, hint.endY, hint.durationMs, hint.isNodeAction)
    }

    /**
     * 统一的文本输入：replace（默认）整体替换为 text，text 为空即清空；append 在光标处插入。
     * 指定 index 时先确认节点来自最近一次观察；不指定时作用于当前输入焦点。
     * submit=true 在写入成功后按输入法回车，用于搜索、发送等提交动作。
     */
    private fun typeText(args: JSONObject): String {
        val text = args.requiredText("text")
        val mode = args.optString("mode", "replace").trim().lowercase(Locale.ROOT).ifBlank { "replace" }
        val written = when (mode) {
            "replace" -> replaceText(args)
            "append" -> {
                if (text.isEmpty()) return errorResult("INVALID_ARGUMENT", "append 模式的 text 不能为空")
                if (args.optNullableInt("index") != null) {
                    return errorResult("INVALID_ARGUMENT", "append 只作用于当前输入焦点；要写入指定输入框请用 mode=replace")
                }
                // 长文本走选区插入加粘贴回退，比逐字键入更稳定。
                if (text.length > TYPE_TEXT_INCREMENTAL_CHARS) pasteText(args) else deviceController.inputText(text)
            }
            else -> return errorResult("INVALID_ARGUMENT", "mode 只能是 replace 或 append")
        }
        val json = runCatching { JSONObject(written) }.getOrNull() ?: return written
        json.put("tool", "type_text").put("mode", mode)
        if (!json.optBoolean("ok") || !args.optBoolean("submit")) return json.toString()
        val submitted = runCatching { JSONObject(deviceController.pressKey("ENTER")) }.getOrNull()
        json.put("submitted", submitted?.optBoolean("ok") == true)
        if (submitted?.optBoolean("ok") != true) {
            // 文本已写入但提交失败：整体仍算成功，避免模型重复输入；由 submitted=false 提示单独补按回车或点按钮。
            json.put("submit_error", submitted?.optString("code").orEmpty().ifBlank { "SUBMIT_FAILED" })
        }
        return json.toString()
    }

    private fun replaceText(args: JSONObject): String {
        val index = args.optNullableInt("index")
        val observation = if (index != null) {
            requireElementObservation(args) ?: return observationError(args)
        } else {
            null
        }
        return deviceController.replaceText(
            text = args.requiredText("text"),
            index = index,
            observation = observation,
        )
    }

    private fun setClipboard(args: JSONObject): String =
        deviceController.clipboardSet(requireContext(), args.requiredText("text"))

    private fun getClipboard(): String =
        deviceController.clipboardGet(requireContext())

    private fun pasteText(args: JSONObject): String =
        deviceController.pasteText(args.requiredText("text"))

    private fun waitForText(args: JSONObject): String =
        deviceController.waitForText(
            text = args.requiredText("text"),
            timeoutMs = args.optInt("timeout_ms", 10_000),
            includeDesc = args.optBoolean("include_desc", true),
            matchMode = args.optString("match", "contains")
        )

    private fun waitForPackage(args: JSONObject): String =
        deviceController.waitForPackage(
            packageName = args.optString("package_name"),
            timeoutMs = args.optInt("timeout_ms", 10_000)
        )

    /**
     * 坐标系必须显式声明。旧版按"上一次观察是否带截图"隐式切换默认值，模型无从得知，
     * 经常把截图像素当成屏幕像素；缺省时直接报参数错误，让模型在下一步改正。
     */
    private fun convertPoint(x: Int, y: Int, coordinateSpace: String): ScreenPoint {
        val published = publishedObservation.get()
        val space = published.coordinateSpace
        val requestedSpace = coordinateSpace.trim().lowercase(Locale.ROOT)
        if (requestedSpace.isBlank()) {
            throw InvalidToolArgumentException(
                "缺少 coordinate_space：看截图定位用 normalized（0–999），坐标来自 ui_nodes 用 screen",
            )
        }
        if (requestedSpace == "normalized") {
            if (x !in 0..NORMALIZED_MAX || y !in 0..NORMALIZED_MAX) {
                throw InvalidToolArgumentException("normalized 坐标必须在 0–$NORMALIZED_MAX 之间：($x,$y)")
            }
            requireVisualCoordinates(published)
            val (width, height) = space?.let { it.screenWidth to it.screenHeight }
                ?: deviceController.screenDimensions()
            return ScreenPoint(
                x = (x.toLong() * (width - 1) / NORMALIZED_MAX).toInt(),
                y = (y.toLong() * (height - 1) / NORMALIZED_MAX).toInt(),
            )
        }
        if (requestedSpace == "screen" || requestedSpace == "display") {
            val (width, height) = space?.let { it.screenWidth to it.screenHeight }
                ?: deviceController.screenDimensions()
            if (x !in 0 until width || y !in 0 until height) {
                throw InvalidToolArgumentException(
                    "屏幕坐标超出范围：($x,$y) not in ${width}x$height",
                )
            }
            return ScreenPoint(x, y)
        }
        if (requestedSpace != "screenshot") {
            throw InvalidToolArgumentException("coordinate_space 只能是 normalized、screen、display 或 screenshot")
        }
        if (space == null) {
            throw InvalidToolArgumentException(
                "最近一次观察没有附图，没有 screenshot 坐标系；请先带截图重新观察，节点坐标请用 screen",
            )
        }
        requireVisualCoordinates(published)
        val point = runCatching { space.fromScreenshot(x, y) }
            .getOrElse { throwable ->
                throw InvalidToolArgumentException(
                    throwable.message ?: "截图坐标超出范围",
                )
            }
        return ScreenPoint(point.x, point.y)
    }

    private fun requireVisualCoordinates(observation: PublishedObservation) {
        if (observation.visualCoordinatesValid) return
        val message = "当前没有可用的新截图：动作执行后旧截图坐标已失效。请 observe_screen(include_screenshot=true) 后重新定位；节点坐标仍可使用最新 ui_nodes 的 screen 坐标。"
        if (observation.coordinateSpace != null) throw StaleCoordinateObservationException(message)
        throw InvalidToolArgumentException(message)
    }

    private fun guardedCoordinateInput(action: () -> String): String {
        deviceController.coordinateLayoutError(publishedObservation.get().inputLayout)?.let { failure ->
            publishedObservation.updateAndGet { it.copy(visualCoordinatesValid = false) }
            return failure
        }
        return action()
    }

    private fun searchApps(args: JSONObject): String {
        val query = args.optString("query").trim()
        if (query.isBlank()) {
            return errorResult("INVALID_ARGUMENT", "query 不能为空")
        }
        val includeSystem = args.optBoolean("include_system", false)
        val limit = args.optInt("limit", 10).coerceIn(1, 20)
        val apps = findAppsByName(query, includeSystem).take(limit)
        return JSONObject()
            .put("ok", true)
            .put("tool", "search_apps")
            .put("query", query)
            .put("apps", apps.toJsonArray())
            .toString()
    }

    private fun launchApp(args: JSONObject): String {
        val packageName = args.optString("package_name").trim().ifBlank { null }
        val appName = args.optString("app_name").trim().ifBlank { null }

        val app = if (packageName != null) {
            findAppByPackage(packageName) ?: AppInfo(packageName = packageName, appName = appName ?: packageName)
        } else {
            if (appName == null) {
                return errorResult("INVALID_ARGUMENT", "package_name 和 app_name 至少提供一个")
            }
            val matches = findAppsByName(appName, includeSystem = false)
            val exactMatches = matches.filter { it.appName.equals(appName, ignoreCase = true) }
            when {
                exactMatches.size == 1 -> exactMatches.single()
                matches.size == 1 -> matches.single()
                matches.isEmpty() -> return errorResult(
                    code = "APP_NOT_FOUND",
                    message = "未找到应用：$appName"
                )
                else -> return JSONObject()
                    .put("ok", false)
                    .put("code", "AMBIGUOUS_APP")
                    .put("message", "匹配到多个应用，请指定 package_name")
                    .put("candidates", matches.take(10).toJsonArray())
                    .toString()
            }
        }

        val context = requireContext()
        val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)
        if (launchIntent == null) {
            return errorResult(
                code = "APP_NOT_LAUNCHABLE",
                message = "应用不可启动或未安装：${app.packageName}"
            )
        }
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        context.startActivity(launchIntent)
        logger.info("Agent local tool action=launch_app outcome=started")
        return JSONObject()
            .put("ok", true)
            .put("tool", "launch_app")
            .put("app_name", app.appName)
            .put("package_name", app.packageName)
            .toString()
    }

    private fun openUri(args: JSONObject): String {
        val uriText = args.optString("uri").trim()
        if (uriText.isBlank()) {
            return errorResult("INVALID_ARGUMENT", "uri 不能为空")
        }
        val uri = Uri.parse(uriText)
        if (uri.scheme.isNullOrBlank()) {
            return errorResult("INVALID_ARGUMENT", "uri 缺少 scheme")
        }
        val context = requireContext()
        val intent = Intent(Intent.ACTION_VIEW, uri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!HookSupport.resolvesActivity(context, intent)) {
            return errorResult("NO_ACTIVITY", "没有应用可以处理该 URI")
        }
        context.startActivity(intent)
        logger.info("Agent local tool action=open_uri outcome=started")
        return JSONObject()
            .put("ok", true)
            .put("tool", "open_uri")
            .put("scheme", uri.scheme?.lowercase(Locale.ROOT))
            .also { result ->
                if (uri.scheme.equals("https", true)) {
                    result.put("display_uri", uriText)
                }
            }
            .toString()
    }

    private fun checkRoot(): String {
        val probe = RootAccess.request(requireContext())
        kotlinx.coroutines.runBlocking {
            while (probe.isActive && !closed.get()) kotlinx.coroutines.delay(100)
        }
        if (closed.get()) return errorResult("CANCELLED", "已取消等待 Root 检测")
        val state = RootAccess.state.value
        return JSONObject().put("ok", true).put("tool", "terminal").put("action", "check_root")
            .put("root_available", state.isGranted).put("status", state.status.name.lowercase(Locale.ROOT))
            .put("checking", state.isChecking).put("su_present", state.suPresent)
            .put("uid", if (state.isGranted) 0 else JSONObject.NULL)
            .put("message", if (state.isGranted) "已确认 Root 授权；后续新命令默认使用 Root" else
                "尚未确认 Root 授权；请根据 status 检查授权或检测结果，默认 user 不表示终端不支持 Root")
            .toString()
    }

    private fun findAppByPackage(packageName: String): AppInfo? =
        installedLauncherApps().firstOrNull { it.packageName == packageName }

    private fun findAppsByName(query: String, includeSystem: Boolean): List<AppInfo> {
        val normalizedQuery = query.normalized()
        return installedLauncherApps()
            .asSequence()
            .filter { includeSystem || !it.isSystemApp }
            .mapNotNull { app ->
                val score = app.matchScore(query, normalizedQuery)
                if (score == Int.MAX_VALUE) null else score to app
            }
            .sortedWith(compareBy<Pair<Int, AppInfo>> { it.first }.thenBy { it.second.appName })
            .map { it.second }
            .toList()
    }

    private fun AppInfo.matchScore(rawQuery: String, normalizedQuery: String): Int {
        val normalizedName = appName.normalized()
        val normalizedPackage = packageName.normalized()
        return when {
            packageName.equals(rawQuery, ignoreCase = true) -> 0
            appName.equals(rawQuery, ignoreCase = true) -> 1
            normalizedName == normalizedQuery -> 2
            normalizedPackage.contains(normalizedQuery) -> 3
            normalizedName.contains(normalizedQuery) -> 4
            else -> Int.MAX_VALUE
        }
    }

    private fun installedLauncherApps(): List<AppInfo> {
        val context = requireContext()
        val packageManager = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = packageManager.activitiesCompat(
            intent,
            0
        )
        val apps = linkedMapOf<String, AppInfo>()
        resolveInfos.forEach { resolveInfo ->
            val activityInfo = resolveInfo.activityInfo ?: return@forEach
            val applicationInfo = activityInfo.applicationInfo ?: return@forEach
            val packageName = applicationInfo.packageName ?: return@forEach
            val appName = resolveInfo.loadLabel(packageManager).toString().trim()
                .takeIf { it.isNotBlank() }
                ?: packageName
            apps.putIfAbsent(
                packageName,
                AppInfo(
                    packageName = packageName,
                    appName = appName,
                    isSystemApp = applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
                )
            )
        }
        return apps.values.toList()
    }

    private fun requireContext(): Context =
        AgentAppContext.resolve()
            ?: error("无法获取 Android 进程 Context")

    private fun List<AppInfo>.toJsonArray(): JSONArray =
        JSONArray().also { array ->
            forEach { app ->
                array.put(
                    JSONObject()
                        .put("app_name", app.appName)
                        .put("package_name", app.packageName)
                        .put("is_system_app", app.isSystemApp)
                )
            }
        }

    private fun String.normalized(): String =
        trim().lowercase(Locale.ROOT)


    private fun JSONObject.optNullableInt(name: String): Int? =
        if (has(name) && !isNull(name)) optInt(name) else null

    private fun requireElementObservation(
        args: JSONObject,
    ): RootShellDeviceController.ElementObservation? {
        val current = publishedObservation.get().elements ?: return null
        val requestedId = args.optString("observation_id").trim()
        return current.takeIf {
            ObservationReferencePolicy.validate(current.id, requestedId) ==
                ObservationReferencePolicy.Status.MATCH
        }
    }

    private fun observationError(args: JSONObject): String {
        val current = publishedObservation.get().elements
        val requestedId = args.optString("observation_id").trim()
        return when (ObservationReferencePolicy.validate(current?.id, requestedId)) {
            ObservationReferencePolicy.Status.NO_OBSERVATION ->
                errorResult("NO_OBSERVATION", "请先调用 observe_screen 获取 UI 节点")
            ObservationReferencePolicy.Status.ID_REQUIRED -> errorResult(
                "OBSERVATION_ID_REQUIRED",
                "节点动作必须携带同一次 observe_screen 返回的 observation_id",
            )
            ObservationReferencePolicy.Status.STALE -> errorResult(
                "STALE_OBSERVATION",
                "observation_id=$requestedId 已过期；当前为 ${current?.id}，请重新观察屏幕",
            )
            ObservationReferencePolicy.Status.MATCH -> errorResult(
                "OBSERVATION_ERROR",
                "观察快照状态异常，请重新观察屏幕",
            )
        }
    }

    private fun errorResult(code: String, message: String): String =
        JSONObject()
            .put("ok", false)
            .put("code", code)
            .put("message", message)
            .toString()

    private fun textResult(content: String): AgentModelClient.ToolResult =
        AgentModelClient.ToolResult(content)

    private data class ScreenPoint(val x: Int, val y: Int)

    private class InvalidToolArgumentException(message: String) : IllegalArgumentException(message)
    private class StaleCoordinateObservationException(message: String) : IllegalStateException(message)

    private data class PublishedObservation(
        val elements: RootShellDeviceController.ElementObservation? = null,
        val coordinateSpace: RootShellDeviceController.CoordinateSpace? = null,
        val generation: Long? = null,
        val visualCoordinatesValid: Boolean = false,
        val inputLayout: AgentAccessibilityService.InputLayout? = null,
    )

    /** 手势经过状态胶囊时让它暂时穿透并淡出；滑动按起止点包围盒判断。 */
    private fun <T> clearOverlay(vararg points: ScreenPoint, gesture: () -> T): T {
        val area = Rect(
            points.minOf { it.x },
            points.minOf { it.y },
            points.maxOf { it.x } + 1,
            points.maxOf { it.y } + 1,
        )
        return AgentOverlayClearance.around(area, gesture)
    }

    private fun showTap(x: Int, y: Int) {
        GestureIndicator.showTap(context, x, y)
    }

    private fun showLongPress(x: Int, y: Int, durationMs: Int) {
        GestureIndicator.showLongPress(context, x, y, durationMs)
    }

    private fun showSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int) {
        GestureIndicator.showSwipe(context, x1, y1, x2, y2, durationMs)
    }

    private data class AppInfo(
        val packageName: String,
        val appName: String,
        val isSystemApp: Boolean = false
    )

    private companion object {
        val FEEDBACK_IMAGE_ACTIONS = setOf("tap", "tap_area", "tap_element", "long_press", "long_press_element", "type_text", "press_key")
        val DEVICE_DIRECT_TOOL_NAMES = AgentPhoneToolCatalog.direct + setOf(
            "set_alarm",
            "set_timer",
            "device_status",
            "inspect_app",
            "network_info",
            "top_memory_apps",
            "top_storage_apps",
            "media_control",
            "set_volume",
        )
        val DEVICE_SENSITIVE_READ_TOOL_NAMES = PersonalSearchTools.names + AgentPhoneToolCatalog.reads + setOf(
            "search_notes", "search_system_memories",
            "get_setting",
            "wifi_credentials",
            "recent_notifications",
            "search_notification_history",
            "recent_app_activity",
            "app_usage_summary",
            "get_current_location",
            "get_device_environment",
            "list_alarms",
            "list_active_timers",
            "search_clipboard_history",
            "get_health_summary",
            "read_sms_code",
            "get_logcat",
            "search_media",
            "search_audio",
            "search_recordings",
            "search_files",
            "search_calendar_events",
            "search_contacts",
            "search_call_history",
            "search_messages",
            "search_downloads",
            "search_coloros_notes",
            "search_coloros_recordings",
            "search_recording_summaries",
            "search_coloros_memories",
            "search_saved_places",
            "search_personal_orders",
            "search_qq_chat_images",
            "search_wechat_chat_images",
        )
        val DEVICE_SENSITIVE_ACTION_TOOL_NAMES = AgentPhoneToolCatalog.writes + setOf(
            "set_setting",
            "set_device_state",
            "app_state_control",
        )
        val DEVICE_TOOL_NAMES =
            DEVICE_DIRECT_TOOL_NAMES + DEVICE_SENSITIVE_READ_TOOL_NAMES +
                DEVICE_SENSITIVE_ACTION_TOOL_NAMES
        val MEMORY_TOOL_NAMES = setOf("memory_get", "memory_write")
    }
}

private val AFTER_ACTION_OPTIONS = AgentScreenObservationContract.Options(
    includeScreenshot = false,
    includeUiTree = true,
    maxNodes = 30,
)

/** append 超过该长度改走粘贴路径；逐字键入的增量重建对长文本既慢又容易被输入法打断。 */
private const val TYPE_TEXT_INCREMENTAL_CHARS = 200

/** 归一化坐标上界：0–999，与主流 GUI 模型的输出习惯一致。 */
private const val NORMALIZED_MAX = 999
