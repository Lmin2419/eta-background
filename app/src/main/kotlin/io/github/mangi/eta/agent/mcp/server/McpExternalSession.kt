package io.github.mangi.eta.agent.mcp.server

import android.content.Context
import android.os.SystemClock
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityKeeper
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.GuiControlCoordinator
import io.github.mangi.eta.agent.runtime.GuiControlStatus
import io.github.mangi.eta.agent.tool.AgentLocalTools
import io.github.mangi.eta.agent.tool.AgentToolRequirements
import io.github.mangi.eta.agent.tool.ToolExecutionDecision
import io.github.mangi.eta.core.AndroidAgentLogger
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import org.json.JSONObject

/**
 * 外部 MCP 客户端共享的一份工具执行上下文。MCP 2026-07-28 无会话，
 * observation_id、终端 session_id 等句柄都作为普通参数往返，因此一份长生命周期的 [AgentLocalTools] 即可承载。
 * 调用逐个串行，避免外部并发请求同时操作屏幕或终端会话。
 */
internal class McpExternalSession(
    context: Context,
    allowRoot: () -> Boolean,
    onGuiStatus: (GuiControlStatus) -> Unit,
) : AutoCloseable {
    private val runId: String = "mcp-external-${UUID.randomUUID()}"
    private val appContext = context.applicationContext
    private val controller = AgentRunController()
    private val guiRun = GuiControlCoordinator.shared.openRun(runId, controller, onGuiStatus)
    private val lock = ReentrantLock(true)
    @Volatile private var lastGuiAtMs = 0L
    private val rootAvailable = { allowRoot() && RootAccess.isGranted }
    private val tools = AgentLocalTools(
        context = appContext,
        logger = AndroidAgentLogger,
        browserRunId = runId,
        memoryToolsEnabled = { false },
        memoryWritable = false,
        guiControl = guiRun,
        rootAvailable = rootAvailable,
        beforeToolExecution = ::beforeToolExecution,
    )

    fun execute(name: String, arguments: JSONObject): AgentModelClient.ToolResult = lock.withLock {
        val call = AgentModelClient.ToolCall(id = "mcp-${UUID.randomUUID()}", name = name, argumentsJson = arguments.toString())
        try {
            tools.execute(call)
        } finally {
            if (AgentToolRequirements.requiresGuiControl(name)) lastGuiAtMs = SystemClock.elapsedRealtime()
        }
    }

    /**
     * 外部 Agent 常常忘记 release_gui；空闲超时后代为释放，避免锁住本机自己的对话。
     * 后台屏由运行服务按任务管理，外部会话不碰。
     */
    fun releaseGuiIfIdle(idleMs: Long) {
        if (SystemClock.elapsedRealtime() - lastGuiAtMs < idleMs) return
        val ownsGui = GuiControlCoordinator.shared.state.value.ownerRunId == runId
        if (!ownsGui) return
        if (!lock.tryLock(0, TimeUnit.MILLISECONDS)) return
        try {
            tools.execute(AgentModelClient.ToolCall(id = "mcp-idle-release", name = "release_gui", argumentsJson = "{}"))
        } catch (_: RuntimeException) {
        } finally {
            lock.unlock()
        }
    }

    override fun close() {
        controller.cancel()
        tools.close()
        guiRun.close()
    }

    private fun beforeToolExecution(toolName: String): ToolExecutionDecision {
        // 确认通知在 SystemUI 中无法保护；等待确认期间冻结屏幕工具，防止外部 Agent 自己下拉通知点"允许"
        if (AgentToolRequirements.requiresGuiControl(toolName) && McpServerConfirmation.hasPending()) {
            return ToolExecutionDecision.Reject("CONFIRMATION_PENDING", "手机主人正在确认一项敏感调用，确认结束前屏幕工具暂不可用；稍后重试")
        }
        if (!AgentToolRequirements.requiresAccessibility(toolName)) return ToolExecutionDecision.Allow
        val accessibility = AgentAccessibilityKeeper.ensureEnabledForGuiOperation(appContext)
        return if (accessibility.available) {
            ToolExecutionDecision.Allow
        } else {
            ToolExecutionDecision.Reject(accessibility.code, accessibility.message)
        }
    }
}
