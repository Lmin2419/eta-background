package io.github.mangi.eta.agent.device

import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.media.AgentImageCodec
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.terminal.ShellProcessSupervisor
import io.github.mangi.eta.core.AgentLogger

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import java.io.IOException
import java.io.StringReader
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

internal class RootShellDeviceController(
    private val logger: AgentLogger,
    private val screenshotExcludedPackages: () -> Set<String> = { emptySet() },
    private val rootAvailable: () -> Boolean = { RootAccess.isGranted },
    private val context: Context? = null,
) : AutoCloseable {
    private val processSupervisor = ShellProcessSupervisor(rootAvailable = rootAvailable)

    override fun close() {
        processSupervisor.beginClosing()
        val processes = processSupervisor.takeRemainingProcesses()
        if (processes.isEmpty()) return
        thread(name = "agent-gui-cleanup", isDaemon = true) {
            processes.forEach(::finishProcess)
        }
    }

    data class Observation(
        val content: String,
        val image: AgentModelClient.ModelImage?,
        val elementObservation: ElementObservation?,
        val coordinateSpace: CoordinateSpace?,
        val inputLayout: AgentAccessibilityService.InputLayout? = null,
    )

    data class ElementObservation(
        val id: String,
        val source: ElementSource,
        val packageName: String,
        val windowId: Int?,
        val nodes: List<UiNode>,
        val maxNodes: Int,
        val truncated: Boolean,
        val treeSignature: String = "",
        internal val accessibilitySnapshot: AgentAccessibilityService.NodeSnapshot? = null,
    )

    enum class ElementSource(val wireName: String) {
        ACCESSIBILITY("accessibility"),
        UIAUTOMATOR("uiautomator"),
    }

    data class CoordinateSpace(
        val screenWidth: Int,
        val screenHeight: Int,
        val screenshotWidth: Int,
        val screenshotHeight: Int
    ) {
        fun fromScreenshot(x: Int, y: Int): ScreenPoint {
            require(x in 0 until screenshotWidth && y in 0 until screenshotHeight) {
                "截图坐标超出范围：($x,$y) not in ${screenshotWidth}x$screenshotHeight"
            }
            return ScreenPoint(
                x = (x.toFloat() * screenWidth / screenshotWidth).toInt(),
                y = (y.toFloat() * screenHeight / screenshotHeight).toInt()
            )
        }

        fun summary(): String =
            "screen=${screenWidth}x$screenHeight,screenshot=${screenshotWidth}x$screenshotHeight"
    }

    data class ScreenPoint(val x: Int, val y: Int)

    fun screenDimensions(): Pair<Int, Int> = screenSize()

    data class UiNode(
        val index: Int,
        val text: String,
        val desc: String,
        val className: String,
        val packageName: String,
        val viewId: String,
        val bounds: Rect,
        val clickable: Boolean,
        val longClickable: Boolean,
        val scrollable: Boolean,
        val focused: Boolean,
        val editable: Boolean,
        val password: Boolean,
        val enabled: Boolean,
        val checked: Boolean? = null,
        val selected: Boolean = false,
        val hint: String = "",
    ) {
        val centerX: Int get() = bounds.centerX()
        val centerY: Int get() = bounds.centerY()
    }

    fun observe(includeScreenshot: Boolean, includeUiTree: Boolean, maxNodes: Int): Observation {
        val accessibility = AgentAccessibilityService.current()
        if (accessibility == null && !rootAvailable()) {
            return Observation(accessibilityUnavailable(), null, null, null)
        }
        val nodeLimit = maxNodes.coerceIn(1, 120)
        val inputLayout = accessibility?.inputLayout()
        val display = inputLayout?.let { it.width to it.height } ?: screenSize()
        val focus = accessibility
            ?.currentPackageName()
            ?.takeIf { it.isNotBlank() }
            ?.let { packageName ->
                JSONObject()
                    .put("package", packageName)
                    .put("component", packageName)
                    .put("source", "accessibility")
            }
            ?: focusedWindow()
        val elementObservation = if (includeUiTree) {
            val accessibilitySnapshot = accessibility?.captureNodeSnapshot(nodeLimit)
            if (accessibilitySnapshot != null) {
                ElementObservation(
                    id = accessibilitySnapshot.id,
                    source = ElementSource.ACCESSIBILITY,
                    packageName = accessibilitySnapshot.packageName,
                    windowId = accessibilitySnapshot.windowId,
                    nodes = accessibilitySnapshot.nodes.map { it.toUiNode() },
                    maxNodes = nodeLimit,
                    truncated = accessibilitySnapshot.truncated,
                    accessibilitySnapshot = accessibilitySnapshot,
                )
            } else if (rootAvailable()) {
                val rootNodes = dumpUiNodes(nodeLimit)
                ElementObservation(
                    id = "u${ROOT_OBSERVATION_IDS.incrementAndGet()}",
                    source = ElementSource.UIAUTOMATOR,
                    packageName = rootNodes.firstOrNull()?.packageName.orEmpty(),
                    windowId = null,
                    nodes = rootNodes,
                    maxNodes = nodeLimit,
                    truncated = rootNodes.size >= nodeLimit,
                    treeSignature = uiTreeSignature(rootNodes),
                )
            } else {
                null
            }
        } else {
            null
        }
        val nodes = elementObservation?.nodes.orEmpty()
        val capture = if (includeScreenshot) captureScreenshot() else ScreenCapture.notRequested()
        if (inputLayout != null && accessibility.inputLayout() != inputLayout) {
            return Observation(JSONObject().put("ok", false).put("code", "STALE_OBSERVATION")
                .put("reason", "LAYOUT_CHANGED_DURING_OBSERVATION").put("operationMayHaveRun", false)
                .put("message", "观察期间窗口、键盘或显示布局已改变，请重新观察；本次未发布坐标观察").toString(),
                null, null, null)
        }
        val image = capture.image
        val coordinateSpace = if (image?.width != null && image.height != null) {
            CoordinateSpace(
                screenWidth = display.first,
                screenHeight = display.second,
                screenshotWidth = image.width,
                screenshotHeight = image.height
            )
        } else {
            null
        }
        val json = JSONObject()
            .put("ok", true)
            .put("tool", "observe_screen")
            .put("keyboard", accessibility?.keyboardState() ?: JSONObject().put("known", false))
            .put("screen", JSONObject().put("width", display.first).put("height", display.second))
            .put(
                "accessibility",
                JSONObject()
                    .put("available", accessibility != null)
                    .put("package", accessibility?.currentPackageName().orEmpty())
                    .put(
                        "note",
                        if (accessibility != null) {
                            "节点来自无障碍服务，支持 tap_element、type_text、scroll_element 等稳定节点动作"
                        } else {
                            "无障碍服务未启用，节点来自 uiautomator；坐标工具会回退到 Root Shell"
                        }
                    )
            )
            .put(
                "coordinate_contract",
                if (coordinateSpace == null) {
                    JSONObject()
                        .put("note", "坐标工具必须显式填写 coordinate_space：ui_nodes 的 center/bounds 用 screen；本次未附图")
                } else {
                    JSONObject()
                        .put("recommended_coordinate_space", "normalized")
                        .put(
                            "screenshot",
                            JSONObject()
                                .put("width", coordinateSpace.screenshotWidth)
                                .put("height", coordinateSpace.screenshotHeight)
                        )
                        .put(
                            "screen",
                            JSONObject()
                                .put("width", coordinateSpace.screenWidth)
                                .put("height", coordinateSpace.screenHeight)
                        )
                        .put(
                            "scale_to_screen",
                            JSONObject()
                                .put("x", coordinateSpace.screenWidth.toDouble() / coordinateSpace.screenshotWidth)
                                .put("y", coordinateSpace.screenHeight.toDouble() / coordinateSpace.screenshotHeight)
                        )
                        .put(
                            "note",
                            "看截图定位用 normalized（0–999，相对整屏），不受模型侧图片缩放影响；ui_nodes 的 center/bounds 用 screen。动作提交后截图坐标失效；继续按图定位须重新观察截图，after 中的新节点仍可直接使用。",
                        )
                }
            )
            .put("focus", focus)
            .put("observation_id", elementObservation?.id ?: JSONObject.NULL)
            .put("observation_source", elementObservation?.source?.wireName ?: JSONObject.NULL)
            .put("window_id", elementObservation?.windowId ?: JSONObject.NULL)
            .put("node_limit", elementObservation?.maxNodes ?: 0)
            .put("ui_tree_truncated", elementObservation?.truncated ?: false)
            .put("ui_nodes", nodes.toJsonArray())
            .put(
                "screenshot",
                if (image == null) {
                    capture.toJson().put("attached", false)
                } else {
                    capture.toJson()
                        .put("attached", true)
                        .put("mime_type", image.mimeType)
                        .put("bytes", image.bytes)
                        .put("width", image.width)
                        .put("height", image.height)
                }
            )
        return Observation(json.toString(), image, elementObservation, coordinateSpace, inputLayout)
    }

    fun coordinateLayoutError(expected: AgentAccessibilityService.InputLayout?): String? {
        if (expected == null) return null // Older/root-only observations may not expose window identity.
        val actual = AgentAccessibilityService.current()?.inputLayout()
        if (actual == expected) return null
        return JSONObject().put("ok", false).put("code", "STALE_OBSERVATION")
            .put("operationMayHaveRun", false).put("reason", when {
                actual == null -> "WINDOW_UNAVAILABLE"
                actual.width != expected.width || actual.height != expected.height || actual.rotation != expected.rotation -> "GEOMETRY_MISMATCH"
                actual.packageName != expected.packageName || actual.windowId != expected.windowId -> "WINDOW_CHANGED"
                actual.keyboardBounds != expected.keyboardBounds -> "KEYBOARD_CHANGED"
                else -> "WINDOW_BOUNDS_CHANGED"
            }).put("message", "点击前窗口、键盘或显示布局已变化，请重新观察后定位；本次没有发送触摸").toString()
    }

    fun tap(x: Int, y: Int): String {
        if (AgentAccessibilityService.current() == null && !rootAvailable()) return accessibilityUnavailable()
        validatePoint(x, y)
        return gesture("tap", "input tap $x $y") { it.gestureTap(x.toFloat(), y.toFloat()) }
    }

    fun longPress(x: Int, y: Int, durationMs: Int): String {
        if (AgentAccessibilityService.current() == null && !rootAvailable()) return accessibilityUnavailable()
        validatePoint(x, y)
        val duration = durationMs.coerceIn(300, 3_000)
        return gesture("long_press", "input swipe $x $y $x $y $duration") {
            val result = it.gestureTap(x.toFloat(), y.toFloat(), duration.toLong())
            if (result.ok) result.copy(method = "GESTURE_LONG_PRESS") else result
        }
    }

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): String {
        if (AgentAccessibilityService.current() == null && !rootAvailable()) return accessibilityUnavailable()
        validatePoint(x1, y1)
        validatePoint(x2, y2)
        val duration = durationMs.coerceIn(100, 2_000)
        return gesture("swipe", "input swipe $x1 $y1 $x2 $y2 $duration") {
            it.gestureSwipe(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), duration.toLong())
        }
    }

    private fun gesture(
        tool: String,
        command: String,
        send: (AgentAccessibilityService) -> AgentAccessibilityService.NodeActionResult,
    ): String {
        val service = AgentAccessibilityService.current() ?: return inputCommand(command, tool)
        fun perform(): AgentAccessibilityService.NodeActionResult {
            val anchor = service.currentUiActivitySequence()
            return send(service).also { if (it.ok) waitForUiSettle(tool, service, anchor) }
        }
        val first = perform()
        if (first.ok || !GestureFallbackPolicy.mayFallbackToRoot(first.code)) return nodeActionJson(tool, first)
        val rejected = nodeActionJson(tool, first)
        if (Build.VERSION.SDK_INT >= 33) return if (rootAvailable()) inputCommand(command, tool) else rejected
        val layout = service.inputLayout()
        fun retry(hint: String): String {
            if (layout == null || AgentAccessibilityService.current() !== service || processSupervisor.isClosing ||
                Thread.currentThread().isInterrupted) return errorJson(InputPermission.CODE, hint)
            coordinateLayoutError(layout)?.let { return it }
            return JSONObject(nodeActionJson(tool, perform())).put("hint", hint).toString()
        }
        if (rootAvailable()) return inputCommand(command, tool, ::retry)
        // 仅在无障碍明确没提交手势、无线调试已配对且开着时走一次 shell。不自动开调试。
        if (layout == null || android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return rejected
        var sent = false
        val anchor = service.currentUiActivitySequence()
        val shell = try {
            io.github.mangi.eta.agent.device.adb.WirelessAdb.whenConnected(service) { connection ->
                if (processSupervisor.isClosing || Thread.currentThread().isInterrupted ||
                    AgentAccessibilityService.current() !== service || service.inputLayout() != layout) return@whenConnected null
                sent = true
                connection.shell(command, timeoutMs = 8_000)
            }
        } catch (_: Exception) { null }
        if (!sent) return rejected
        if (shell == null || shell.exitCode < 0) return nodeActionJson(tool, AgentAccessibilityService.NodeActionResult.outcomeUnknown())
        if (InputPermission.denied(shell.exitCode, shell.stdout + "\n" + shell.stderr)) {
            return retry(InputPermission.explain(service))
        }
        if (shell.exitCode != 0) return errorJson("COMMAND_FAILED", "exit=${shell.exitCode}")
        waitForUiSettle(tool, service, anchor)
        return okJson(tool, "adb")
    }

    fun scroll(
        direction: String,
        amount: String = "",
        onScrollDispatch: ((AgentAccessibilityService.ScrollVisualHint) -> Unit)? = null,
    ): String {
        val parsed = ScrollDirection.parse(direction)
            ?: return scrollErrorJson(
                "scroll",
                null,
                "INVALID_ARGUMENT",
                "direction 仅支持 up/down/left/right",
            )
        val parsedAmount = ScrollAmount.parse(amount)
            ?: return scrollErrorJson("scroll", parsed, "INVALID_ARGUMENT", "amount 仅支持 small/page")
        AgentAccessibilityService.current()?.let { service ->
            return scrollActionJson("scroll", service.scrollCurrent(parsed, parsedAmount, onScrollDispatch = onScrollDispatch))
        }
        if (!rootAvailable()) return accessibilityUnavailable()
        val beforeNodes = dumpUiNodes(120)
        val targetBounds = beforeNodes
            .asSequence()
            .filter(UiNode::scrollable)
            .maxByOrNull { node -> node.bounds.width().toLong() * node.bounds.height().toLong() }
            ?.bounds
            ?: screenContentBounds()
        return rootScroll(
            tool = "scroll",
            direction = parsed,
            bounds = targetBounds,
            beforeNodes = beforeNodes,
            maxNodes = 120,
            targetIndex = null,
            amount = parsedAmount,
            onScrollDispatch = onScrollDispatch,
        )
    }

    private fun finishWrite(
        service: AgentAccessibilityService,
        result: AgentAccessibilityService.NodeActionResult,
    ): AgentAccessibilityService.NodeActionResult {
        if (Build.VERSION.SDK_INT >= 33 || result.code != "ACTION_FAILED") return result
        return service.finishLegacyWrite(result) { ready ->
            val command = "input keyevent KEYCODE_PASTE"
            if (rootAvailable()) {
                ready() && runSuText(command, timeoutSeconds = 3).exitCode == 0
            } else {
                io.github.mangi.eta.agent.device.adb.WirelessAdb.whenConnected(service) { connection ->
                    ready() && connection.shell(command, timeoutMs = 3_000).exitCode == 0
                }
            }
        }
    }

    fun inputText(text: String): String {
        if (text.isEmpty()) return errorJson("INVALID_ARGUMENT", "text 不能为空")
        if (text.length > MAX_INPUT_TEXT_CHARS) {
            return errorJson("TEXT_TOO_LONG", "input_text 最多支持 $MAX_INPUT_TEXT_CHARS 个字符")
        }
        AgentAccessibilityService.current()?.let { service ->
            val settleAnchor = service.currentUiActivitySequence()
            val result = finishWrite(service, service.inputTextFocused(text))
            if (result.ok) {
                waitForUiSettle("input_text", service, settleAnchor)
                return nodeActionJson("input_text", service.verifySettledText(result))
            }
            return nodeActionJson("input_text", result)
        }
        return errorJson(
            "ACCESSIBILITY_UNAVAILABLE",
            "input_text 需要无障碍服务确认真实输入焦点；本次未发送任何按键",
        )
    }

    fun replaceText(
        text: String,
        index: Int?,
        observation: ElementObservation?,
    ): String {
        if (text.length > MAX_REPLACE_TEXT_CHARS) {
            return errorJson("TEXT_TOO_LONG", "replace_text 最多支持 $MAX_REPLACE_TEXT_CHARS 个字符")
        }
        AgentAccessibilityService.current()?.let { service ->
            val snapshot = observation?.accessibilitySnapshot
            val verificationSnapshot = snapshot ?: service.captureNodeSnapshot(120)
            val verificationIndex = index ?: verificationSnapshot?.nodes?.firstOrNull { it.focused && it.editable }?.index
            val settleAnchor = service.currentUiActivitySequence()
            val result = finishWrite(service, service.setTextNode(snapshot, index, text))
            if (result.ok) {
                waitForUiSettle("replace_text", service, settleAnchor)
                return nodeActionJson("replace_text", service.verifySettledText(verificationSnapshot, verificationIndex, text, result))
            }
            return nodeActionJson("replace_text", result)
        }
        return errorJson("ACCESSIBILITY_UNAVAILABLE", "replace_text 需要先启用 PANG Agent 无障碍服务")
    }

    fun clearText(index: Int?, observation: ElementObservation?): String =
        replaceText("", index, observation).let { result ->
            val json = JSONObject(result)
            json.put("tool", "clear_text").toString()
        }

    /** [onDispatch] 在点按真正派发时回调，给动效和震动用（上游 43df5196）。 */
    fun tapElement(
        observation: ElementObservation,
        index: Int,
        onDispatch: ((Rect) -> Unit)? = null,
    ): String {
        val snapshot = observation.accessibilitySnapshot
        if (snapshot != null) {
            val service = AgentAccessibilityService.current()
                ?: return errorJson("ACCESSIBILITY_UNAVAILABLE", "无障碍服务已断开，请重新观察屏幕")
            val settleAnchor = service.currentUiActivitySequence()
            val result = service.clickNode(snapshot, index, onDispatch = onDispatch)
            if (result.ok) {
                waitForUiSettle("tap", service, settleAnchor)
                return nodeActionJson("tap_element", result)
            }
            return nodeActionJson("tap_element", result)
        }
        if (!rootAvailable()) return rootRequired()
        val resolved = resolveUiAutomatorNode(observation, index)
            ?: return errorJson("STALE_NODE", "无法在当前界面唯一确认目标节点，请重新观察屏幕")
        val node = resolved.node
        onDispatch?.invoke(node.bounds)
        return tap(node.centerX, node.centerY).rewriteTool("tap_element")
    }

    fun longPressElement(
        observation: ElementObservation,
        index: Int,
        durationMs: Int,
        onDispatch: ((bounds: Rect, visualHoldMs: Int) -> Unit)? = null,
    ): String {
        val snapshot = observation.accessibilitySnapshot
        if (snapshot != null) {
            val service = AgentAccessibilityService.current()
                ?: return errorJson("ACCESSIBILITY_UNAVAILABLE", "无障碍服务已断开，请重新观察屏幕")
            val settleAnchor = service.currentUiActivitySequence()
            val result = service.longClickNode(snapshot, index, durationMs.toLong(), onDispatch = onDispatch)
            if (result.ok) {
                waitForUiSettle("long_press", service, settleAnchor)
                return nodeActionJson("long_press_element", result)
            }
            return nodeActionJson("long_press_element", result)
        }
        if (!rootAvailable()) return rootRequired()
        val resolved = resolveUiAutomatorNode(observation, index)
            ?: return errorJson("STALE_NODE", "无法在当前界面唯一确认目标节点，请重新观察屏幕")
        val node = resolved.node
        val clampedDuration = durationMs.coerceIn(300, 3_000)
        onDispatch?.invoke(node.bounds, clampedDuration)
        return longPress(node.centerX, node.centerY, clampedDuration).rewriteTool("long_press_element")
    }

    fun scrollElement(
        observation: ElementObservation,
        index: Int,
        direction: String,
        amount: String = "",
        onScrollDispatch: ((AgentAccessibilityService.ScrollVisualHint) -> Unit)? = null,
    ): String {
        val parsed = ScrollDirection.parse(direction)
            ?: return scrollErrorJson(
                "scroll_element",
                null,
                "INVALID_ARGUMENT",
                "direction 仅支持 up/down/left/right",
            )
        val parsedAmount = ScrollAmount.parse(amount)
            ?: return scrollErrorJson("scroll_element", parsed, "INVALID_ARGUMENT", "amount 仅支持 small/page")
        val snapshot = observation.accessibilitySnapshot
        if (snapshot != null) {
            val service = AgentAccessibilityService.current()
                ?: return scrollErrorJson(
                    "scroll_element",
                    parsed,
                    "ACCESSIBILITY_UNAVAILABLE",
                    "无障碍服务已断开，请重新观察屏幕",
                )
            return scrollActionJson(
                tool = "scroll_element",
                result = service.scrollNode(snapshot, index, parsed, parsedAmount, onScrollDispatch = onScrollDispatch),
            )
        }
        if (!rootAvailable()) return rootRequired()
        val resolved = resolveUiAutomatorNode(observation, index)
            ?: return scrollErrorJson(
                "scroll_element",
                parsed,
                "STALE_NODE",
                "无法在当前界面唯一确认滚动目标，请重新观察屏幕",
            )
        val node = resolved.node
        if (!node.scrollable) {
            return scrollErrorJson(
                "scroll_element",
                parsed,
                "NOT_SCROLLABLE",
                "指定节点不可滚动",
            )
        }
        return rootScroll(
            tool = "scroll_element",
            direction = parsed,
            bounds = node.bounds,
            beforeNodes = resolved.currentNodes,
            maxNodes = observation.maxNodes,
            targetIndex = index,
            amount = parsedAmount,
            onScrollDispatch = onScrollDispatch,
        )
    }

    fun pressKey(button: String): String {
        val normalized = button.uppercase()
        // 上游 4f3f188b：先校验按键名，否则错的值会落到最后的 Root 检查，被误报成「无障碍未连接」。
        if (normalized !in PRESS_KEY_BUTTONS) return invalidPressKeyButton()
        if (normalized == "PASTE" && !rootAvailable()) return rootRequired()
        AgentAccessibilityService.current()?.let { service ->
            when (normalized) {
                "BACK", "HOME", "RECENTS", "NOTIFICATIONS", "QUICK_SETTINGS" -> {
                    val settleAnchor = service.currentUiActivitySequence()
                    val actionResult = service.globalActionResult(normalized)
                    if (actionResult.ok) {
                        waitForUiSettle("press_key", service, settleAnchor)
                        return okJson("press_key", "accessibility").let {
                            JSONObject(it).put("button", normalized).toString()
                        }
                    }
                    if (actionResult.code == "ACTION_OUTCOME_UNKNOWN") {
                        return nodeActionJson("press_key", actionResult).let {
                            JSONObject(it).put("button", normalized).toString()
                        }
                    }
                    if (!rootAvailable()) return nodeActionJson("press_key", actionResult)
                }
                "ENTER" -> {
                    val settleAnchor = service.currentUiActivitySequence()
                    val result = service.imeEnter()
                    if (result.ok) {
                        waitForUiSettle("press_key", service, settleAnchor)
                        return nodeActionJson("press_key", result).let {
                            JSONObject(it).put("button", normalized).toString()
                        }
                    }
                    return nodeActionJson("press_key", result).let {
                        JSONObject(it).put("button", normalized).toString()
                    }
                }
            }
        }
        if (!rootAvailable()) return accessibilityUnavailable()
        val keyCode = when (normalized) {
            "BACK" -> 4
            "HOME" -> 3
            "ENTER" -> 66
            "RECENTS" -> 187
            "PASTE" -> 279
            "NOTIFICATIONS" -> return inputCommand(
                "cmd statusbar expand-notifications",
                "press_key",
            ).let { JSONObject(it).put("button", normalized).toString() }
            "QUICK_SETTINGS" -> return inputCommand(
                "cmd statusbar expand-settings",
                "press_key",
            ).let { JSONObject(it).put("button", normalized).toString() }
            else -> return invalidPressKeyButton()
        }
        return inputCommand("input keyevent $keyCode", "press_key")
    }

    fun waitMs(durationMs: Int): String {
        val duration = durationMs.coerceIn(100, 30_000)
        Thread.sleep(duration.toLong())
        return JSONObject()
            .put("ok", true)
            .put("tool", "wait")
            .put("duration_ms", duration)
            .toString()
    }

    fun waitForText(text: String, timeoutMs: Int, includeDesc: Boolean, matchMode: String): String {
        val needle = text.trim()
        if (needle.isBlank()) return errorJson("INVALID_ARGUMENT", "text 不能为空")
        val timeout = timeoutMs.coerceIn(500, 60_000)
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeout.toLong())
        var attempts = 0
        while (System.nanoTime() < deadline) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            attempts++
            val service = AgentAccessibilityService.current()
            if (service == null && !rootAvailable()) return accessibilityUnavailable()
            // 上游：无障碍在线时只用它的结果，读到空也不退回慢的 uiautomator dump（等待文字、虚拟滚动会因此卡住）。
            val nodes = if (service != null) {
                service.queryNodes(120).map { it.toUiNode() }
            } else if (rootAvailable()) {
                dumpUiNodes(120)
            } else {
                emptyList()
            }
            val match = nodes.firstOrNull { node ->
                val haystacks = if (includeDesc) listOf(node.text, node.desc) else listOf(node.text)
                haystacks.any { value -> matches(value, needle, matchMode) }
            }
            if (match != null) {
                val matchedNode = match.toJson()
                matchedNode.remove("index")
                matchedNode.put("actionable", false)
                return JSONObject()
                    .put("ok", true)
                    .put("tool", "wait_for_text")
                    .put("attempts", attempts)
                    .put("matched_node", matchedNode)
                    .put("note", "等待查询不会发布元素快照；如需节点动作，请重新调用 observe_screen")
                    .toString()
            }
            val remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
            if (remaining <= 0L) break
            Thread.sleep(minOf(350L, remaining))
        }
        return JSONObject()
            .put("ok", false)
            .put("tool", "wait_for_text")
            .put("code", "TIMEOUT")
            .put("message", "等待文本超时：$needle")
            .put("attempts", attempts)
            .toString()
    }

    fun waitForPackage(packageName: String, timeoutMs: Int): String {
        val target = packageName.trim()
        if (target.isBlank()) return errorJson("INVALID_ARGUMENT", "package_name 不能为空")
        val timeout = timeoutMs.coerceIn(500, 60_000)
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeout.toLong())
        var attempts = 0
        var lastPackage = ""
        while (System.nanoTime() < deadline) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            attempts++
            val service = AgentAccessibilityService.current()
            if (service == null && !rootAvailable()) return accessibilityUnavailable()
            lastPackage = service?.currentPackageName().orEmpty()
            if (lastPackage == target) {
                return JSONObject()
                    .put("ok", true)
                    .put("tool", "wait_for_package")
                    .put("package_name", target)
                    .put("attempts", attempts)
                    .toString()
            }
            val focus = focusedWindow()
            if (focus.optString("package") == target) {
                return JSONObject()
                    .put("ok", true)
                    .put("tool", "wait_for_package")
                    .put("package_name", target)
                    .put("attempts", attempts)
                    .put("focus", focus)
                    .toString()
            }
            val remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
            if (remaining <= 0L) break
            Thread.sleep(minOf(350L, remaining))
        }
        return JSONObject()
            .put("ok", false)
            .put("tool", "wait_for_package")
            .put("code", "TIMEOUT")
            .put("message", "等待应用前台超时：$target")
            .put("last_package", lastPackage)
            .put("attempts", attempts)
            .toString()
    }

    fun clipboardSet(context: Context, text: String): String {
        if (text.length > MAX_CLIPBOARD_TEXT_CHARS) {
            return errorJson("TEXT_TOO_LONG", "剪贴板文本最多支持 $MAX_CLIPBOARD_TEXT_CHARS 个字符")
        }
        val serviceResult = AgentAccessibilityService.current()?.copyToClipboard(text)
        val ok = serviceResult?.ok ?: runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("eta_agent", text))
            true
        }.getOrDefault(false)
        val json = JSONObject()
            .put("ok", ok)
            .put("tool", "set_clipboard")
            .put("chars", text.length)
        if (!ok) {
            json
                .put("code", serviceResult?.code?.ifBlank { null } ?: "CLIPBOARD_WRITE_FAILED")
                .put(
                    "message",
                    serviceResult?.message?.ifBlank { null } ?: "写入系统剪贴板失败",
                )
        }
        return json.toString()
    }

    fun clipboardGet(context: Context): String {
        val serviceResult = AgentAccessibilityService.current()?.readClipboard()
        val result = serviceResult ?: run {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = runCatching { clipboard.primaryClip }.getOrNull()
            if (clip == null || clip.itemCount <= 0) {
                AgentAccessibilityService.ClipboardReadResult.failure()
            } else {
                AgentAccessibilityService.ClipboardReadResult(
                    ok = true,
                    text = clip.getItemAt(0).coerceToText(context)?.toString().orEmpty(),
                )
            }
        }
        val json = JSONObject()
            .put("ok", result.ok)
            .put("tool", "get_clipboard")
            .put("text", result.text.take(8_000))
            .put("truncated", result.text.length > 8_000)
        if (!result.ok) {
            json
                .put("code", result.code)
                .put("message", "剪贴板为空，或当前应用无权读取剪贴板")
        }
        return json.toString()
    }

    fun pasteText(text: String): String {
        if (text.length > MAX_CLIPBOARD_TEXT_CHARS) {
            return errorJson("TEXT_TOO_LONG", "paste_text 最多支持 $MAX_CLIPBOARD_TEXT_CHARS 个字符")
        }
        AgentAccessibilityService.current()?.let { service ->
            val settleAnchor = service.currentUiActivitySequence()
            val result = finishWrite(service, service.pasteText(text))
            if (result.ok) {
                waitForUiSettle("input_text", service, settleAnchor)
                return nodeActionJson("paste_text", service.verifySettledText(result))
            }
            return nodeActionJson("paste_text", result)
        }
        return errorJson(
            "ACCESSIBILITY_UNAVAILABLE",
            "paste_text 需要无障碍服务确认真实输入焦点；本次未修改剪贴板",
        )
    }

    fun openSystemPanel(panel: String): String {
        val normalized = panel.lowercase()
        val accessibilityAction = when (normalized) {
            "notifications", "notification" -> "NOTIFICATIONS"
            "quick_settings", "quicksettings", "settings" -> "QUICK_SETTINGS"
            else -> return errorJson("INVALID_ARGUMENT", "panel 仅支持 notifications/quick_settings")
        }
        AgentAccessibilityService.current()?.let { service ->
            val settleAnchor = service.currentUiActivitySequence()
            val actionResult = service.globalActionResult(accessibilityAction)
            if (actionResult.ok) {
                waitForUiSettle("press_key", service, settleAnchor)
                return okJson("open_system_panel", "accessibility").let {
                    JSONObject(it).put("panel", normalized).toString()
                }
            }
            if (actionResult.code == "ACTION_OUTCOME_UNKNOWN") {
                return nodeActionJson("open_system_panel", actionResult).let {
                    JSONObject(it).put("panel", normalized).toString()
                }
            }
            if (!rootAvailable()) return nodeActionJson("open_system_panel", actionResult)
        }
        if (!rootAvailable()) return accessibilityUnavailable()
        val command = when (accessibilityAction) {
            "NOTIFICATIONS" -> "cmd statusbar expand-notifications"
            else -> "cmd statusbar expand-settings"
        }
        return inputCommand(command, "open_system_panel")
    }

    /** Evidence image only: never publishes/replaces model coordinates or observation IDs. */
    fun captureFeedbackFrame(pkg: String, window: Int): JSONObject? {
        val service = AgentAccessibilityService.current() ?: return null
        if (!service.matchesForegroundWindow(pkg, window)) return null
        // Use the existing overlay/secure-window policy; never root-fallback for this sampler.
        val capture = service.captureScreenshotExcludingOverlays(screenshotExcludedPackages())
        val bitmap = capture.bitmap ?: return null
        try {
            if (!capture.complete || !service.matchesForegroundWindow(pkg, window)) return null
            val scale = minOf(1.0, 960.0 / maxOf(bitmap.width, bitmap.height))
            val scaled = android.graphics.Bitmap.createScaledBitmap(bitmap, maxOf(1, (bitmap.width * scale).toInt()),
                maxOf(1, (bitmap.height * scale).toInt()), true)
            try {
                val bytes = java.io.ByteArrayOutputStream()
                scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 78, bytes)
                if (bytes.size() > 220_000) return null
                return JSONObject().put("image", android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP))
                    .put("width", scaled.width).put("height", scaled.height)
            } finally { if (scaled !== bitmap) scaled.recycle() }
        } finally { bitmap.recycle() }
    }

    private fun captureScreenshot(): ScreenCapture {
        val excludedPackages = screenshotExcludedPackages()
        // Android 14 起优先逐窗口截图，排除 Eta 浮层；旧系统先检查排除窗口，整屏截取后遮盖浮层。
        val service = AgentAccessibilityService.current()
        val windowScreenshotSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        if (!windowScreenshotSupported) {
            val captured = try {
                DisplayCapture.capture(context ?: service, service, excludedPackages,
                    root = if (rootAvailable()) ({
                        runSuBytes("screencap -p", timeoutSeconds = 8).takeIf { it.exitCode == 0 }?.output
                    }) else null)
            } catch (interrupted: InterruptedException) {
                throw interrupted
            } catch (_: Exception) {
                return ScreenCapture.failed("display", "SCREENSHOT_UNAVAILABLE")
            }
            val attached = captured.image != null
            return ScreenCapture(captured.image, captured.source, complete = attached, partial = false,
                expectedWindows = 1, capturedWindows = if (attached) 1 else 0,
                code = captured.code, note = captured.note)
        }
        if (service != null) {
            val captureStartedAt = SystemClock.elapsedRealtime()
            val result = runCatching {
                service.captureScreenshotExcludingOverlays(excludedPackages)
            }.getOrNull()
            val bitmap = result?.bitmap
            if (bitmap != null) {
                val capturedAt = SystemClock.elapsedRealtime()
                val image = try {
                    runCatching {
                        AgentImageCodec.fromScreenBitmap(bitmap, source = "screen")
                    }.onFailure { throwable ->
                        logger.warn(
                            "Agent device action=encode_screenshot outcome=failed " +
                                "source=accessibility type=${throwable.javaClass.simpleName}"
                        )
                    }.getOrNull()
                } finally {
                    bitmap.recycle()
                }
                if (image != null) {
                    logger.debug {
                        "Agent device action=capture_screenshot outcome=completed source=accessibility " +
                            "capture_ms=${capturedAt - captureStartedAt} " +
                            "encode_ms=${SystemClock.elapsedRealtime() - capturedAt} " +
                            "image=${image.width}x${image.height} bytes=${image.bytes}"
                    }
                }
                if (image != null && image.bytes > 0) {
                    return ScreenCapture(
                        image = image,
                        source = "accessibility",
                        complete = result.complete,
                        partial = result.partial,
                        expectedWindows = result.expectedWindows,
                        capturedWindows = result.capturedWindows,
                        missingWindowIds = result.missingWindowIds,
                        failureCodes = result.failureCodes,
                        timedOut = result.timedOut,
                        criticalWindowMissing = result.criticalWindowMissing,
                    )
                }
            }
            if (result?.criticalWindowMissing == true) {
                logger.warn(
                    "Agent device action=capture_screenshot outcome=failed " +
                        "reason=critical_window_missing failures=${result.failureCodes.size}"
                )
                return ScreenCapture(
                    image = null,
                    source = "accessibility",
                    complete = false,
                    partial = false,
                    expectedWindows = result.expectedWindows,
                    capturedWindows = result.capturedWindows,
                    missingWindowIds = result.missingWindowIds,
                    failureCodes = result.failureCodes,
                    timedOut = result.timedOut,
                    criticalWindowMissing = true,
                )
            }
        }
        if (
            !rootAvailable() ||
            !ScreenshotOutcomePolicy.mayFallbackToRoot(
                excludedPackagesPresent = excludedPackages.isNotEmpty(),
                criticalWindowMissing = false,
            )
        ) {
            val code = "SCREENSHOT_UNAVAILABLE"
            logger.debug {
                "Agent device action=capture_screenshot outcome=unavailable " +
                    "code=$code excludedPackages=${excludedPackages.size}"
            }
            return ScreenCapture.failed(source = "accessibility", code = code)
        }
        logger.debug {
            "Agent device action=capture_screenshot outcome=fallback source=root"
        }
        // 无需排除入口窗口时才回退 root screencap；否则宁可返回无图，也不把错误浮窗交给模型。
        val result = runSuBytes("screencap -p", timeoutSeconds = 8)
        if (result.exitCode != 0 || result.output.isEmpty()) {
            logger.warn(
                "Agent device action=capture_screenshot outcome=failed source=root " +
                    "exitCode=${result.exitCode} outputBytes=${result.output.size} " +
                    "errorChars=${result.stderr.length}"
            )
            return ScreenCapture.failed(source = "root")
        }
        val encodeStartedAt = SystemClock.elapsedRealtime()
        val image = runCatching {
            AgentImageCodec.fromScreenBytes(result.output, source = "screen")
        }.onFailure { throwable ->
            logger.warn(
                "Agent device action=encode_screenshot outcome=failed source=root " +
                    "type=${throwable.javaClass.simpleName}"
            )
        }.getOrNull() ?: return ScreenCapture.failed(source = "root")
        logger.debug {
            "Agent device action=capture_screenshot outcome=completed source=root " +
                "encode_ms=${SystemClock.elapsedRealtime() - encodeStartedAt} " +
                "image=${image.width}x${image.height} bytes=${image.bytes}"
        }
        return ScreenCapture(
            image = image,
            source = "root",
            complete = true,
            partial = false,
            expectedWindows = 1,
            capturedWindows = 1,
        )
    }

    private fun dumpUiNodes(maxNodes: Int): List<UiNode> {
        if (!rootAvailable()) return emptyList()
        val result = runSuText(
            "uiautomator dump --compressed /data/local/tmp/eta_window.xml >/dev/null && " +
                "cat /data/local/tmp/eta_window.xml && rm -f /data/local/tmp/eta_window.xml",
            timeoutSeconds = 10
        )
        if (result.exitCode != 0 || result.output.isBlank()) {
            logger.warn(
                "Agent device action=dump_ui outcome=failed source=root " +
                    "exitCode=${result.exitCode} outputChars=${result.output.length}"
            )
            return emptyList()
        }
        return parseUiNodes(result.output, maxNodes)
    }

    private fun parseUiNodes(xml: String, maxNodes: Int): List<UiNode> {
        val nodes = mutableListOf<UiNode>()
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(StringReader(xml))
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && nodes.size < maxNodes) {
            if (event == XmlPullParser.START_TAG && parser.name == "node") {
                val visible = parser.attr("visible-to-user") != "false"
                val bounds = parser.attr("bounds").toRectOrNull()
                if (visible && bounds != null && bounds.width() > 2 && bounds.height() > 2) {
                    val text = parser.attr("text").take(120)
                    val desc = parser.attr("content-desc").take(120)
                    val clickable = parser.attr("clickable").toBoolean()
                    val scrollable = parser.attr("scrollable").toBoolean()
                    val focused = parser.attr("focused").toBoolean()
                    val enabled = parser.attr("enabled") != "false"
                    if (text.isNotBlank() || desc.isNotBlank() || clickable || scrollable || focused) {
                        nodes += UiNode(
                            index = nodes.size,
                            text = text,
                            desc = desc,
                            className = parser.attr("class"),
                            packageName = parser.attr("package"),
                            viewId = parser.attr("resource-id"),
                            bounds = bounds,
                            clickable = clickable,
                            longClickable = parser.attr("long-clickable").toBoolean(),
                            scrollable = scrollable,
                            focused = focused,
                            editable = parser.attr("class").contains("EditText", ignoreCase = true),
                            password = parser.attr("password").toBoolean(),
                            enabled = enabled,
                            checked = parser.attr("checked").toBoolean()
                                .takeIf { parser.attr("checkable").toBoolean() },
                            selected = parser.attr("selected").toBoolean(),
                        )
                    }
                }
            }
            event = parser.next()
        }
        return nodes
    }

    private fun focusedWindow(): JSONObject {
        if (!rootAvailable()) return JSONObject().put("source", "unavailable")
        val result = runSuText("dumpsys window", timeoutSeconds = 8)
        val focused = FocusedWindowParser.parse(result.output)
        return JSONObject()
            .put("raw", focused?.rawLine?.take(240).orEmpty())
            .put("component", focused?.component.orEmpty())
            .put("package", focused?.packageName.orEmpty())
            .put("user_id", focused?.userId ?: JSONObject.NULL)
    }

    private fun screenSize(): Pair<Int, Int> {
        AgentAccessibilityService.current()?.displaySize()?.let { return it }
        if (!rootAvailable()) throw DeviceControlUnavailableException()
        val result = runSuText("wm size", timeoutSeconds = 5)
        return AndroidDisplaySizeParser.parse(result.output)
            ?: error("无法读取屏幕尺寸：${result.output.take(160)}")
    }

    private fun screenContentBounds(): Rect {
        val (width, height) = screenSize()
        return Rect(
            0,
            (height * 0.1f).toInt(),
            width,
            (height * 0.9f).toInt(),
        )
    }

    private fun rootScroll(
        tool: String,
        direction: ScrollDirection,
        bounds: Rect,
        beforeNodes: List<UiNode>,
        maxNodes: Int,
        targetIndex: Int?,
        amount: ScrollAmount = ScrollAmount.PAGE,
        onScrollDispatch: ((AgentAccessibilityService.ScrollVisualHint) -> Unit)? = null,
    ): String {
        val startedAt = SystemClock.elapsedRealtime()
        val gesture = direction.gestureWithin(bounds, amount)
            ?: return scrollErrorJson(
                tool,
                direction,
                "INVALID_NODE_BOUNDS",
                "滚动区域过小或不在屏幕内",
            )
        onScrollDispatch?.invoke(
            AgentAccessibilityService.ScrollVisualHint(
                startX = gesture.start.x,
                startY = gesture.start.y,
                endX = gesture.end.x,
                endY = gesture.end.y,
                durationMs = 300,
                isNodeAction = false,
            ),
        )
        val result = runSuText(
            "input swipe ${gesture.start.x} ${gesture.start.y} " +
                "${gesture.end.x} ${gesture.end.y} 300",
            timeoutSeconds = 8,
        )
        if (result.output == "ROOT_REQUIRED" && result.exitCode == -1) return rootRequired()
        if (InputPermission.denied(result.exitCode, result.output)) {
            val hint = InputPermission.explain(context)
            // 没有最初的无障碍快照，不能把滚动指定节点改成滚动整个窗口。
            return scrollErrorJson(tool, direction, InputPermission.CODE, hint)
        }
        val commandOutcome = ShellActionOutcomePolicy.classify(result.exitCode)
        if (commandOutcome == ShellActionOutcomePolicy.Outcome.FAILED) {
            return scrollErrorJson(
                tool,
                direction,
                "COMMAND_FAILED",
                result.output.ifBlank { "exit=${result.exitCode}" },
            )
        }
        if (commandOutcome == ShellActionOutcomePolicy.Outcome.SUCCEEDED) {
            Thread.sleep(450L)
        }
        val afterNodes = dumpUiNodes(maxNodes)
        val inferredDelta = inferRootScrollDelta(beforeNodes, afterNodes, bounds, direction)
        val evidence = ScrollEvidenceContract.classify(
            direction = direction,
            delta = inferredDelta,
            movementSource = inferredDelta?.let { ScrollMovementSource.ANCHOR_MOTION },
            atBoundary = false,
        )
        val moved = evidence == ScrollEvidence.MOVED_BY_ANCHOR_MOTION
        val json = JSONObject()
            .put("ok", moved)
            .put("tool", tool)
            .put("direction", direction.name.lowercase())
            .put("moved", moved)
            .put("at_boundary", JSONObject.NULL)
            .put("executor", "root")
            .put("method", "INPUT_SWIPE")
            .put("verified_by", if (moved) "ui_node_motion" else "none")
            .put("elapsed_ms", SystemClock.elapsedRealtime() - startedAt)
        inferredDelta?.let { delta ->
            if (direction.axis == ScrollAxis.VERTICAL) {
                json.put("delta_y", delta)
            } else {
                json.put("delta_x", delta)
            }
        }
        if (targetIndex != null) json.put("target_index", targetIndex)
        if (!moved) {
            if (commandOutcome == ShellActionOutcomePolicy.Outcome.TIMED_OUT) {
                json
                    .put("code", "ACTION_OUTCOME_UNKNOWN")
                    .put(
                        "message",
                        "滚动命令超时，动作可能已经执行但位移无法确认；请先重新观察",
                    )
            } else if (evidence == ScrollEvidence.DIRECTION_MISMATCH) {
                json
                    .put("code", "DIRECTION_MISMATCH")
                    .put("message", "界面向请求方向的反方向移动")
            } else {
                json
                    .put("code", "ACTION_OUTCOME_UNKNOWN")
                    .put(
                        "message",
                        "滚动手势已发出，但无法确认方向或位移；请先重新观察，禁止直接重试",
                    )
            }
        }
        return json.toString()
    }

    private fun resolveUiAutomatorNode(
        observation: ElementObservation,
        index: Int,
    ): ResolvedUiAutomatorNode? {
        if (observation.source != ElementSource.UIAUTOMATOR) return null
        val original = observation.nodes.firstOrNull { node -> node.index == index } ?: return null
        val currentNodes = dumpUiNodes(observation.maxNodes)
        if (uiTreeSignature(currentNodes) != observation.treeSignature) return null
        val current = currentNodes.firstOrNull { node -> node.index == index } ?: return null
        val matched = current.takeIf { candidate ->
            candidate.packageName == original.packageName &&
                candidate.className == original.className &&
                candidate.viewId == original.viewId &&
                candidate.text == original.text &&
                candidate.desc == original.desc &&
                candidate.bounds == original.bounds &&
                candidate.clickable == original.clickable &&
                candidate.longClickable == original.longClickable &&
                candidate.scrollable == original.scrollable &&
                candidate.editable == original.editable &&
                candidate.password == original.password &&
                candidate.enabled == original.enabled
        }
        return matched?.let { node -> ResolvedUiAutomatorNode(node, currentNodes) }
    }

    /**
     * Root 滚动只能用滚动前后都唯一存在的稳定节点证明方向；任意树变化不足以证明滚动。
     * 屏幕内容向上移动代表滚动位置向下，因此最后要反转节点位移符号。
     */
    private fun inferRootScrollDelta(
        beforeNodes: List<UiNode>,
        afterNodes: List<UiNode>,
        region: Rect,
        direction: ScrollDirection,
    ): Int? {
        if (beforeNodes.isEmpty() || afterNodes.isEmpty()) return null

        fun UiNode.motionKey(): String? {
            if (viewId.isBlank() && text.isBlank() && desc.isBlank()) return null
            return "$packageName|$className|$viewId|$text|$desc"
        }

        fun uniqueNodes(nodes: List<UiNode>): Map<String, UiNode> = nodes
            .asSequence()
            .filter { node -> Rect.intersects(node.bounds, region) }
            .mapNotNull { node -> node.motionKey()?.let { key -> key to node } }
            .groupBy({ pair -> pair.first }, { pair -> pair.second })
            .mapNotNull { (key, matches) ->
                matches.singleOrNull()?.let { node -> key to node }
            }
            .toMap()

        val before = uniqueNodes(beforeNodes)
        val after = uniqueNodes(afterNodes)
        val contentDeltas = before.mapNotNull { (key, oldNode) ->
            val newNode = after[key] ?: return@mapNotNull null
            val oldAxis = if (direction.axis == ScrollAxis.VERTICAL) oldNode.centerY else oldNode.centerX
            val newAxis = if (direction.axis == ScrollAxis.VERTICAL) newNode.centerY else newNode.centerX
            newAxis - oldAxis
        }
        return RootScrollMotionContract.inferScrollDelta(contentDeltas)
    }

    private fun uiTreeSignature(nodes: List<UiNode>, region: Rect? = null): String =
        nodes.asSequence()
            .filter { node -> region == null || Rect.intersects(node.bounds, region) }
            .joinToString(separator = "\u001f") { node ->
            "${node.packageName}|${node.className}|${node.viewId}|${node.text}|" +
                "${node.desc}|${node.bounds.toShortString()}"
        }

    private fun inputCommand(command: String, tool: String, onDenied: ((String) -> String)? = null): String {
        if (!rootAvailable()) return rootRequired()
        val service = AgentAccessibilityService.current()
        val settleAnchor = service?.currentUiActivitySequence()
        val result = runSuText(command, timeoutSeconds = 8)
        if (result.output == "ROOT_REQUIRED" && result.exitCode == -1) return rootRequired()
        if (command.startsWith("input ") && InputPermission.denied(result.exitCode, result.output)) {
            val hint = InputPermission.explain(context ?: service)
            return onDenied?.invoke(hint) ?: errorJson(InputPermission.CODE, hint)
        }
        return when (ShellActionOutcomePolicy.classify(result.exitCode)) {
            ShellActionOutcomePolicy.Outcome.SUCCEEDED -> {
                waitForUiSettle(tool, service, settleAnchor)
                JSONObject()
                    .put("ok", true)
                    .put("tool", tool)
                    .toString()
            }
            ShellActionOutcomePolicy.Outcome.TIMED_OUT -> errorJson(
                "ACTION_OUTCOME_UNKNOWN",
                "Root 动作命令超时，动作可能已经执行；请先重新观察，避免重复操作",
            )
            ShellActionOutcomePolicy.Outcome.FAILED ->
                errorJson("COMMAND_FAILED", result.output.ifBlank { "exit=${result.exitCode}" })
        }
    }

    /**
     * 动作后等界面稳定：连着无障碍服务时按「事件静默」收敛，简单切换更快返回、
     * 复杂转场等到变化停下（有上限）；没有无障碍时才退回固定等待（上游 43df5196）。
     */
    private fun waitForUiSettle(
        tool: String,
        accessibility: AgentAccessibilityService? = null,
        settleAnchor: Long? = null,
    ) {
        if (accessibility != null && settleAnchor != null) {
            accessibility.awaitUiSettle(settleAnchor, tool)
            return
        }
        val delayMs = when (tool) {
            "tap", "long_press", "press_key" -> 350L
            "swipe" -> 650L
            "input_text" -> 500L
            else -> 250L
        }
        Thread.sleep(delayMs)
    }

    private fun validatePoint(x: Int, y: Int) {
        val (width, height) = screenSize()
        require(x in 0 until width && y in 0 until height) {
            "坐标超出屏幕范围：($x,$y) not in ${width}x$height"
        }
    }

    private fun List<UiNode>.toJsonArray(): JSONArray =
        JSONArray().also { array ->
            forEach { node -> array.put(node.toJson()) }
        }

    private fun UiNode.toJson(): JSONObject =
        JSONObject()
            .put("index", index)
            .put("text", text)
            .put("desc", desc)
            .put("class", className)
            .put("package", packageName)
            .put("view_id", viewId)
            .put("bounds", bounds.toShortString())
            .put("center", JSONObject().put("x", centerX).put("y", centerY))
            .put("clickable", clickable)
            .put("long_clickable", longClickable)
            .put("scrollable", scrollable)
            .put("focused", focused)
            .put("editable", editable)
            .put("password", password)
            .put("enabled", enabled)
            .apply {
                checked?.let { put("checked", it) }
                if (selected) put("selected", true)
                if (hint.isNotBlank()) put("hint", hint)
            }

    private fun XmlPullParser.attr(name: String): String =
        getAttributeValue(null, name).orEmpty()

    private fun String.toRectOrNull(): Rect? {
        val match = Regex("""\[(\-?\d+),(\-?\d+)]\[(\-?\d+),(\-?\d+)]""").find(this) ?: return null
        return Rect(
            match.groupValues[1].toInt(),
            match.groupValues[2].toInt(),
            match.groupValues[3].toInt(),
            match.groupValues[4].toInt()
        )
    }

    private fun runSuText(command: String, timeoutSeconds: Long): ShellTextResult {
        if (!rootAvailable()) return ShellTextResult(-1, "ROOT_REQUIRED")
        val result = runRootProcess(command, timeoutSeconds)
        val output = listOf(result.output.decodeToString(), result.stderr.decodeToString())
            .filter(String::isNotBlank).joinToString("\n").trim()
        return ShellTextResult(result.exitCode, output)
    }

    private fun runSuBytes(command: String, timeoutSeconds: Long): ShellBytesResult {
        if (!rootAvailable()) return ShellBytesResult(-1, ByteArray(0), "ROOT_REQUIRED")
        val result = runRootProcess(command, timeoutSeconds)
        return ShellBytesResult(result.exitCode, result.output, result.stderr.decodeToString())
    }

    private fun runRootProcess(command: String, timeoutSeconds: Long): ProcessBytesResult {
        val envelope = RootCommandEnvelope(command)
        val result = runProcess(timeoutSeconds, envelope.script)
        val rootOutput = envelope.inspect(result.stderr.decodeToString())
        val completed = result.exitCode >= 0 && result.stderrComplete && !processSupervisor.isClosing
        if (rootOutput.denied(completed)) {
            RootAccess.markDenied()
            logger.warn("Agent root access outcome=denied code=ROOT_REQUIRED")
            return ProcessBytesResult(-1, ByteArray(0), "ROOT_REQUIRED".toByteArray())
        }
        return result.copy(stderr = rootOutput.stderr.toByteArray())
    }

    private fun runProcess(
        timeoutSeconds: Long,
        command: String,
    ): ProcessBytesResult {
        val process = processSupervisor.startShellProcess("root", command, mergeStderr = false)
            ?: return ProcessBytesResult(-1, ByteArray(0), "GUI_PROCESS_UNAVAILABLE".toByteArray())

        val output = ByteArrayOutputCollector()
        val stderr = ByteArrayOutputCollector()
        val outputThread = thread(name = "agent-root-stdout") {
            process.inputStream.use { input -> output.readFrom(input) }
        }
        val stderrThread = thread(name = "agent-root-stderr") {
            process.errorStream.use { input -> stderr.readFrom(input) }
        }

        try {
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                finishProcess(process)
                outputThread.join(500)
                stderrThread.join(500)
                return ProcessBytesResult(
                    ShellActionOutcomePolicy.PROCESS_TIMEOUT_EXIT_CODE,
                    output.bytes(),
                    "命令执行超时".toByteArray(),
                )
            }
            outputThread.join(500)
            stderrThread.join(500)
            return ProcessBytesResult(process.exitValue(), output.bytes(), stderr.bytes(), stderr.completed)
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            throw interrupted
        } finally {
            finishProcess(process)
        }
    }

    private fun finishProcess(process: Process) {
        // 取消线程与执行线程可能同时回收；清理期间暂存中断，避免特权终止命令立即中断。
        val interrupted = Thread.interrupted()
        try {
            synchronized(process) {
                if (process.isAlive) processSupervisor.terminateAndReap(process)
                else processSupervisor.reapProcess(process)
                processSupervisor.unregisterProcess(process)
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
    }

    private fun errorJson(code: String, message: String): String =
        JSONObject()
            .put("ok", false)
            .put("code", code)
            .put("message", message.take(240))
            .toString()

    private fun accessibilityUnavailable(): String = errorJson(
        "ACCESSIBILITY_UNAVAILABLE",
        "PANG 无障碍服务未连接；请开启服务后重新观察屏幕",
    )

    private fun rootRequired(): String = errorJson("ROOT_REQUIRED", "此操作需要设备 Root 权限")

    private fun invalidPressKeyButton(): String =
        errorJson("INVALID_ARGUMENT", "button 仅支持 ${PRESS_KEY_BUTTONS.joinToString("/")}")

    private fun scrollErrorJson(
        tool: String,
        direction: ScrollDirection?,
        code: String,
        message: String,
    ): String = JSONObject()
        .put("ok", false)
        .put("tool", tool)
        .put("direction", direction?.name?.lowercase() ?: JSONObject.NULL)
        .put("moved", false)
        .put("at_boundary", JSONObject.NULL)
        .put("code", code)
        .put("message", message.take(240))
        .toString()

    private fun nodeActionJson(
        tool: String,
        result: AgentAccessibilityService.NodeActionResult,
    ): String {
        val json = JSONObject()
            .put("ok", result.ok)
            .put("tool", tool)
            .put("executor", "accessibility")
        if (result.method.isNotBlank()) json.put("method", result.method)
        if (result.clipboardWritten) json.put("clipboard_written", true)
        result.verified?.let { verified -> json.put("verified", verified) }
        if (!result.ok) {
            json
                .put("code", result.code)
                .put("message", result.message.take(240))
            if (result.code == "ACTION_OUTCOME_UNKNOWN") json.put("operationMayHaveRun", true)
        }
        return json.toString()
    }

    private fun scrollActionJson(
        tool: String,
        result: AgentAccessibilityService.ScrollActionResult,
    ): String {
        val json = JSONObject()
            .put("ok", result.ok)
            .put("tool", tool)
            .put("direction", result.direction.name.lowercase())
            .put("moved", result.moved)
            .put("at_boundary", result.atBoundary ?: JSONObject.NULL)
            .put("executor", "accessibility")
            .put("method", result.method)
            .put("verified_by", result.verifiedBy)
            .put("elapsed_ms", result.elapsedMs)
        result.deltaX?.let { json.put("delta_x", it) }
        result.deltaY?.let { json.put("delta_y", it) }
        result.targetIndex?.let { json.put("target_index", it) }
        if (!result.ok) {
            json
                .put("code", result.code)
                .put("message", result.message.take(240))
        }
        return json.toString()
    }

    private fun String.rewriteTool(tool: String): String =
        runCatching { JSONObject(this).put("tool", tool).toString() }.getOrDefault(this)

    private fun okJson(tool: String, executor: String): String =
        JSONObject()
            .put("ok", true)
            .put("tool", tool)
            .put("executor", executor)
            .toString()

    private fun matches(value: String, needle: String, matchMode: String): Boolean =
        when (matchMode.lowercase()) {
            "exact" -> value == needle
            "prefix" -> value.startsWith(needle)
            "regex" -> runCatching { Regex(needle).containsMatchIn(value) }.getOrDefault(false)
            else -> value.contains(needle, ignoreCase = true)
        }

    private fun AgentAccessibilityService.UiNode.toUiNode(): UiNode =
        UiNode(
            index = index,
            text = text,
            desc = desc,
            className = className,
            packageName = packageName,
            viewId = viewId,
            bounds = bounds,
            clickable = clickable,
            longClickable = longClickable,
            scrollable = scrollable,
            focused = focused,
            editable = editable,
            password = password,
            enabled = enabled,
            checked = checked,
            selected = selected,
            hint = hint,
        )

    private data class ShellTextResult(val exitCode: Int, val output: String)
    private data class ShellBytesResult(val exitCode: Int, val output: ByteArray, val stderr: String)
    private data class ProcessBytesResult(
        val exitCode: Int,
        val output: ByteArray,
        val stderr: ByteArray,
        val stderrComplete: Boolean = false,
    )
    private data class ResolvedUiAutomatorNode(
        val node: UiNode,
        val currentNodes: List<UiNode>,
    )

    private data class ScreenCapture(
        val image: AgentModelClient.ModelImage?,
        val source: String,
        val complete: Boolean,
        val partial: Boolean,
        val expectedWindows: Int,
        val capturedWindows: Int,
        val missingWindowIds: List<Int> = emptyList(),
        val failureCodes: Map<Int, Int> = emptyMap(),
        val timedOut: Boolean = false,
        val criticalWindowMissing: Boolean = false,
        val requested: Boolean = true,
        val code: String? = null,
        val note: String = "",
    ) {
        fun toJson(): JSONObject {
            val failures = JSONArray()
            failureCodes.forEach { (windowId, errorCode) ->
                failures.put(
                    JSONObject()
                        .put("window_id", windowId)
                        .put("error_code", errorCode),
                )
            }
            return JSONObject()
                .put("requested", requested)
                .also { if (note.isNotEmpty()) it.put("note", note) }
                .also { if (source == "accessibility" && Build.VERSION.SDK_INT == 30) it.put("slow", true) }
                .put("source", source)
                .put(
                    "quality",
                    ScreenshotOutcomePolicy.classify(
                        requested = requested,
                        hasImage = image != null,
                        complete = complete,
                    ).wireName,
                )
                .put("complete", complete)
                .put("partial", partial)
                .put("expected_windows", expectedWindows)
                .put("captured_windows", capturedWindows)
                .put("missing_window_ids", JSONArray(missingWindowIds))
                .put("failures", failures)
                .put("timed_out", timedOut)
                .put("critical_window_missing", criticalWindowMissing)
                .also { result -> code?.let { result.put("code", it) } }
        }

        companion object {
            fun notRequested(): ScreenCapture = ScreenCapture(
                image = null,
                source = "none",
                complete = false,
                partial = false,
                expectedWindows = 0,
                capturedWindows = 0,
                requested = false,
            )

            fun failed(source: String, code: String? = null): ScreenCapture = ScreenCapture(
                image = null,
                source = source,
                complete = false,
                partial = false,
                expectedWindows = 0,
                capturedWindows = 0,
                code = code,
            )
        }
    }

    private class ByteArrayOutputCollector {
        private val output = java.io.ByteArrayOutputStream()
        @Volatile var completed: Boolean = false
            private set

        fun readFrom(input: java.io.InputStream) {
            runCatching {
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) {
                        completed = true
                        break
                    }
                    output.write(buffer, 0, read)
                }
            }.onFailure { throwable ->
                if (throwable !is IOException) throw throwable
            }
        }

        fun bytes(): ByteArray = output.toByteArray()
    }

    companion object {
        private const val MAX_INPUT_TEXT_CHARS = 1_000
        private const val MAX_REPLACE_TEXT_CHARS = 4_000
        private const val MAX_CLIPBOARD_TEXT_CHARS = 20_000
        private val ROOT_OBSERVATION_IDS = AtomicLong(0)
        private val PRESS_KEY_BUTTONS = setOf("BACK", "HOME", "ENTER", "RECENTS", "PASTE", "NOTIFICATIONS", "QUICK_SETTINGS")
    }
}
