package io.github.mangi.eta.agent.overlay

import io.github.mangi.eta.agent.fastlane.FastRouteTool
import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.agent.runtime.GuiControlStatus
import io.github.mangi.eta.agent.tool.AgentConsolidatedTools
import io.github.mangi.eta.agent.tool.AgentToolRequirements

/** 浮窗只跟随实际手机操作权；模型正在生成工具参数不表示已经可以操作前台。 */
internal object AgentOverlayVisibilityPolicy {
    fun shouldRevealFor(event: AgentEvent): Boolean = when (event) {
        is AgentEvent.GuiControlChanged -> event.status == GuiControlStatus.Acquired
        is AgentEvent.ToolFinished -> isForegroundOperationTool(event.name)
        is AgentEvent.ToolImagesAttached -> isForegroundOperationTool(event.toolName)
        else -> false
    }

    fun shouldDismissEntrySurfaceFor(event: AgentEvent): Boolean =
        event is AgentEvent.GuiControlChanged && event.status == GuiControlStatus.Acquired

    internal fun isForegroundOperationTool(name: String?): Boolean =
        AgentToolRequirements.requiresGuiControl(name) || name == FastRouteTool.NAME

    internal fun requiresEntrySurfaceDismissal(name: String?): Boolean =
        AgentToolRequirements.requiresGuiControl(name) || AgentToolRequirements.hasForegroundIntentFallback(name)

    internal fun shouldRecordForegroundExecution(
        event: AgentEvent,
        entrySurfaceReady: Boolean,
        usedGuiOverlay: Boolean = false,
    ): Boolean = entrySurfaceReady && event is AgentEvent.ToolFinished &&
        event.success != false &&
        (requiresEntrySurfaceDismissal(event.name) || (usedGuiOverlay && event.name in OVERLAY_ONLY_TOOLS))

    /**
     * 真的亮过操作浮窗才算前台做过事的：闹钟、按路线操作。路线的每一步各自拿操作权，工具名本身不在能力表里；
     * 不算进来的话，任务全靠路线做完时不弹结果卡片。在后台屏走的路线不亮浮窗，照旧不算。
     */
    private val OVERLAY_ONLY_TOOLS = setOf(AgentConsolidatedTools.ALARM.name, FastRouteTool.NAME)

    /**
     * App 自身聊天页发起的任务，当用户仍停留在 Eta 前台时不再叠加系统浮窗或结果卡片，
     * 避免遮挡已经在展示实时过程的对话流，或出现指向当前页面的“回到 Eta”按钮。
     */
    internal fun shouldSuppressOverlayInEtaUi(
        handoffSource: String?,
        etaUiInForeground: Boolean,
    ): Boolean = etaUiInForeground && handoffSource == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE

    internal fun shouldShowResultCard(
        hasExecutedForegroundTool: Boolean,
        handoffSource: String?,
        etaUiInForeground: Boolean,
    ): Boolean = hasExecutedForegroundTool && !shouldSuppressOverlayInEtaUi(handoffSource, etaUiInForeground)
}
