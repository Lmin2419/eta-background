package io.github.mangi.eta.agent.runtime

import java.util.concurrent.CompletableFuture
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.overlay.AgentOverlayState
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.CountDownLatch

/** 请求摄取前占位；同一会话直到终态提交完成都只有一个写入者。 */
internal class RuntimeRunRegistry(private val capacity: Int = MAX_ACTIVE_RUNS) {
    init {
        require(capacity > 0)
    }
    sealed interface Admission {
        data class Accepted(val run: Run, val replacedRuns: List<Run> = emptyList()) : Admission
        data class Duplicate(val run: Run) : Admission
        data class Rejected(val code: String, val message: String) : Admission
    }

    class Run(
        initialRequest: AgentRuntimeWire.RunRequest,
        val session: AgentRuntimeSession,
        incoming: AgentRuntimeWire.IncomingRunRequest? = null,
        private val onRequestIngested: () -> Unit = {},
    ) {
        val runId: String get() = session.runId
        val conversationId: String = AgentConversationIdentity.fromHandoff(initialRequest.handoff, initialRequest.runId)
        val notice = com.eta.shadow.ShadowNotice(initialRequest.runId, conversationId)
        @Volatile var request: AgentRuntimeWire.RunRequest = initialRequest
            private set
        @Volatile var preparing: Boolean = true
            private set
        @Volatile var queued: Boolean = true
            internal set
        @Volatile var guiStatus: GuiControlStatus? = null
        var overlayState: AgentOverlayState = AgentOverlayState.Initial
        var backgroundScreenPhase: BackgroundScreenPhase? = null
        var lastBackgroundApp: String? = null
        var entryPersistence: CompletableFuture<Void> = CompletableFuture.completedFuture(null)
        var hasExecutedForegroundTool: Boolean = false
        /** 这次运行拿过前台操作权（接管过手机屏幕）。闹钟归并成 alarm 后，靠它判断是不是走了前台兜底。 */
        @Volatile var hasUsedGuiOverlay: Boolean = false
        var completedContext: CompletedContext? = null
        /** 这一轮已经收不下的补充（正在收尾）：做完接着用它跑下一轮，不丢字。只在主线程读写。 */
        private var followUp: String? = null
        internal var predecessors: List<Run> = emptyList()
        private val terminal = CountDownLatch(1)

        private val ingested = AtomicBoolean(false)
        private var pendingIncoming = incoming
        private val supplementsLock = Any()
        private val supplements = initialRequest.handoff
            ?.takeIf { it.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
            ?.let { AgentUiHandoffPayload.from(it.payload).supplements }
            .orEmpty().toMutableList()
        private var nextSupplementIndex = initialRequest.handoff
            ?.takeIf { it.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
            ?.let { AgentUiHandoffPayload.from(it.payload).lastSupplementIndex + 1 }
            ?: 1

        fun prepared(request: AgentRuntimeWire.RunRequest) {
            check(request.runId == runId)
            check(AgentConversationIdentity.fromHandoff(request.handoff, request.runId) == conversationId)
            this.request = request
            preparing = false
            releaseIncoming()
        }

        /** 外部助手替换自己的请求时，先等已取消前任排空，不能与其工具清理并行写会话。 */
        fun awaitPredecessors() {
            if (predecessors.isEmpty()) return
            val worker = Thread.currentThread()
            val cancellation = session.controller.register(worker::interrupt)
            try {
                predecessors.forEach { previous -> previous.terminal.await() }
            } catch (_: InterruptedException) {
                worker.interrupt()
                throw AgentRunCancelledException()
            } finally {
                cancellation.close()
                predecessors = emptyList()
            }
            session.controller.throwIfCancelled()
        }

        internal fun finished() = terminal.countDown()

        fun releaseIncoming() {
            if (!ingested.compareAndSet(false, true)) return
            pendingIncoming?.close()
            pendingIncoming = null
            onRequestIngested()
        }

        fun supplement(text: String): AgentEvent.UserSupplementReceived? {
            // The UI queues the supplement as a separate full-capability turn when steering is declined.
            if (request.savingsTurn != null) return null
            return session.steer(text) {
                synchronized(supplementsLock) {
                    val supplement = AgentUiHandoffPayload.Supplement(
                        index = nextSupplementIndex++,
                        text = text,
                        createdAt = System.currentTimeMillis(),
                    )
                    supplements += supplement
                    AgentEvent.UserSupplementReceived(supplement.index, supplement.text)
                }
            }
        }

        fun keepForNextTurn(text: String) { followUp = listOfNotNull(followUp, text).joinToString("\n") }

        fun takeNextTurn(): String? = followUp.also { followUp = null }

        fun snapshotRequest(request: AgentRuntimeWire.RunRequest = this.request): AgentRuntimeWire.RunRequest {
            val handoff = request.handoff ?: return request
            if (handoff.source != AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE) return request
            val snapshot = synchronized(supplementsLock) { supplements.toList() }
            if (snapshot.isEmpty()) return request
            return request.copy(handoff = handoff.copy(
                payload = AgentUiHandoffPayload.from(handoff.payload).copy(supplements = snapshot).toJson(),
            ))
        }

        fun snapshot(): AgentRuntimeWire.ActiveRunSnapshot = AgentRuntimeWire.ActiveRunSnapshot(
            runId = runId,
            conversationId = conversationId,
            operation = request.operation,
            handoffSource = request.handoff?.source.orEmpty(),
            phase = when {
                session.isCommitting -> AgentRuntimeWire.RunPhase.Committing
                session.controller.isCancelled -> AgentRuntimeWire.RunPhase.Stopping
                session.controller.isPaused -> AgentRuntimeWire.RunPhase.Paused
                queued -> AgentRuntimeWire.RunPhase.Queued
                preparing -> AgentRuntimeWire.RunPhase.Preparing
                guiStatus == GuiControlStatus.Waiting -> AgentRuntimeWire.RunPhase.WaitingForGui
                else -> AgentRuntimeWire.RunPhase.Running
            },
        )
    }

    data class CompletedContext(
        val request: AgentRuntimeWire.RunRequest,
        val response: AgentModelClient.ModelResponse.Text,
    )

    private val lock = Any()
    private val runs = linkedMapOf<String, Run>()

    fun admit(request: AgentRuntimeWire.RunRequest, create: () -> Run): Admission = synchronized(lock) {
        val conversationId = AgentConversationIdentity.fromHandoff(request.handoff, request.runId)
        runs[request.runId]?.let { existing ->
            return if (existing.conversationId == conversationId) Admission.Duplicate(existing)
            else Admission.Rejected("RUN_ID_CONFLICT", "运行标识与已有会话不一致，请重新发起任务")
        }
        val previous = runs.values.filter { it.conversationId == conversationId }
        val source = request.handoff?.source
        val replacesExternalRun = source != null && source != AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE &&
            AgentExternalArchivePayload.from(request.handoff.payload) != null &&
            previous.all { it.request.handoff?.source == source }
        if (previous.isNotEmpty() && !replacesExternalRun) {
            return Admission.Rejected("CONVERSATION_BUSY", "当前会话仍有任务在运行，请等待完成或停止后再试")
        }
        if (runs.size >= capacity) {
            return Admission.Rejected("RUN_CAPACITY_REACHED", "运行和等待中的任务已达上限，请等待完成或取消排队任务后再试")
        }
        val run = create()
        check(run.runId == request.runId && run.conversationId == conversationId)
        run.predecessors = previous
        runs[run.runId] = run
        Admission.Accepted(run, previous)
    }

    fun get(runId: String): Run? = synchronized(lock) { runs[runId] }

    fun all(): List<Run> = synchronized(lock) { runs.values.toList() }

    fun contains(run: Run): Boolean = synchronized(lock) { runs[run.runId] === run }

    /** No model, worker thread or GUI resources are created until a slot is claimed. */
    fun claimNext(readyIds: Set<String>): Run? = synchronized(lock) {
        if (runs.values.count { !it.queued } >= EXECUTION_LIMIT) return null
        runs.values.firstOrNull {
            it.queued && it.runId in readyIds && !it.session.controller.isCancelled && !it.session.controller.isPaused
        }?.also { it.queued = false }
    }

    fun finish(runId: String, session: AgentRuntimeSession): Run? = synchronized(lock) {
        runs[runId]?.takeIf { it.session === session }?.also {
            runs.remove(runId)
            it.finished()
        }
    }

    // 不持登记锁读取 Session 状态，终态发布回调会反向移除登记。
    fun snapshots(): List<AgentRuntimeWire.ActiveRunSnapshot> = all()
        .filterNot { it.session.isTerminal }
        .map(Run::snapshot)

    companion object {
        const val EXECUTION_LIMIT = 2
        const val MAX_ACTIVE_RUNS = 8
    }
}
