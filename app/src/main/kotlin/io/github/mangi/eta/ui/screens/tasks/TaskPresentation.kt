package io.github.mangi.eta.ui.screens.tasks

import io.github.mangi.eta.data.db.EtaDatabase
import android.content.Context
import io.github.mangi.eta.agent.overlay.AgentOverlayStatus
import io.github.mangi.eta.agent.runtime.*
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.model.toTaskVisualStatus

/** Read-only projection; never invent a runtime start time or a successful result. */
internal data class CompletedTaskUi(
    val runId: String, val conversationId: String?, val title: String,
    val status: TaskVisualStatus, val completedAt: Long? = null,
    val durationMs: Long? = null, val targetPackage: String? = null,
    val archiveSource: String? = null, val archiveConversationKey: String? = null,
)

internal fun completedTaskRows(cards: List<TaskNotificationState>, archived: List<CompletedTaskUi>): List<CompletedTaskUi> {
    val archiveById = archived.associateBy { it.runId }
    val live = cards.filter { it.completed }.asReversed().map { card ->
        val history = archiveById[card.runId]
        CompletedTaskUi(card.runId, card.conversationId ?: history?.conversationId, card.title,
            card.toTaskVisualStatus(), history?.completedAt ?: card.completedAtMillis,
            history?.durationMs ?: card.firstPublishedAtElapsedMs?.let { start -> card.completedAtElapsedMs?.minus(start)?.coerceAtLeast(0) },
            card.targetPackage, history?.archiveSource, history?.archiveConversationKey)
    }
    return (live + archived).distinctBy { it.runId }.sortedByDescending { it.completedAt }.take(20)
}

internal fun orderedActiveTasks(cards: List<TaskNotificationState>): List<TaskNotificationState> =
    cards.filterNot { it.completed }.sortedBy { if (it.toTaskVisualStatus() == TaskVisualStatus.Attention) 0 else 1 }

internal suspend fun loadCompletedTasks(context: Context): List<CompletedTaskUi> {
    // 列表只写标题、成没成和用时：头部加最后一条用时记录就够，不读正文和整段事件。
    val dao = EtaDatabase.get(context.applicationContext).runtimeRunDao()
    return dao.recentArchivedRunHeaders(20).map { run ->
        val payload = AgentExternalArchivePayload.from(run.handoffPayload)
        val timing = dao.lastArchivedEvent(run.archiveRunId, "\"run_performance\"")?.let(AgentEventJsonCodec::decode)
        CompletedTaskUi(run.runId, null, payload?.title?.takeIf { it.isNotBlank() } ?: payload?.userText?.take(80) ?: context.getString(io.github.mangi.eta.R.string.eta_tasks),
            if (run.ok) TaskVisualStatus.Success else TaskVisualStatus.Failed, run.createdAt,
            (timing as? AgentEvent.RunPerformance)?.summary?.elapsedMs,
            archiveSource = run.handoffSource, archiveConversationKey = payload?.conversationKey)
    }
}

internal fun taskAction(task: TaskNotificationState, action: String) {
    // Same admission and ownership checks as the existing notification buttons.
    if (AgentExecutionService.task(task.runId)?.completed == false)
        AgentRuntimeService.dispatchNotificationAction(action, task.runId)
}

internal fun openTaskPreview(context: Context, task: TaskNotificationState) {
    TaskPreviewActivity.pendingIntent(context, task, task.runId.hashCode()).send()
}

internal fun taskPreviewPollingAllowed(pageVisible: Boolean, started: Boolean, inViewport: Boolean,
    background: Boolean, completed: Boolean): Boolean = pageVisible && started && inViewport && background && !completed
