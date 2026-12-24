package io.github.mangi.eta.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Dao
internal interface RuntimeRunDao : ChunkedTextDao {
    suspend fun restoreRuntimeResult(row: RuntimeResultEntity): RuntimeResultEntity = row.copy(
        content = restoreText("runtime_results", row.runId, "content", row.content),
        reasoningContent = restoreText("runtime_results", row.runId, "reasoningContent", row.reasoningContent),
        transcriptJson = restoreText("runtime_results", row.runId, "transcriptJson", row.transcriptJson),
        contextSnapshotJson = restoreText("runtime_results", row.runId, "contextSnapshotJson", row.contextSnapshotJson),
    )

    suspend fun restoreArchivedRun(row: RuntimeArchiveRunEntity): RuntimeArchiveRunEntity = row.copy(
        content = restoreText("runtime_archive_runs", row.archiveRunId, "content", row.content),
        reasoningContent = restoreText("runtime_archive_runs", row.archiveRunId, "reasoningContent", row.reasoningContent),
        transcriptJson = restoreText("runtime_archive_runs", row.archiveRunId, "transcriptJson", row.transcriptJson),
        contextSnapshotJson = restoreText("runtime_archive_runs", row.archiveRunId, "contextSnapshotJson", row.contextSnapshotJson),
        userImagePreviewsJson = restoreText("runtime_archive_runs", row.archiveRunId, "userImagePreviewsJson", row.userImagePreviewsJson),
    )

    suspend fun restoreInFlightRun(row: RuntimeInFlightRunEntity): RuntimeInFlightRunEntity = row.copy(
        transcriptJson = restoreText("runtime_inflight_runs", row.runId, "transcriptJson", row.transcriptJson),
        contextSnapshotJson = restoreText("runtime_inflight_runs", row.runId, "contextSnapshotJson", row.contextSnapshotJson),
    )

    @Query("SELECT run_id, handoff_id, handoff_source, handoff_payload, dismiss_entry_surface, ok, operation, rewrite_target_message_id, savings_model, savings_default, created_at FROM runtime_results ORDER BY created_at ASC LIMIT :limit")
    suspend fun pendingResultHeaders(limit: Int): List<RuntimeResultHeader>

    @Query("SELECT * FROM runtime_results WHERE run_id = :runId AND handoff_payload = :owner")
    suspend fun ownedResultRow(runId: String, owner: String): RuntimeResultEntity?

    @Transaction
    suspend fun ownedResult(runId: String, owner: String): RuntimeResultEntity? =
        ownedResultRow(runId, owner)?.let { restoreRuntimeResult(it) }

    @Query("""
        SELECT run_id AS row_id, 0 AS archived, run_id, handoff_id, handoff_source, handoff_payload, created_at
        FROM runtime_results
        UNION ALL
        SELECT archive_run_id AS row_id, 1 AS archived, run_id, handoff_id, handoff_source, handoff_payload, created_at
        FROM runtime_archive_runs
        ORDER BY archived, created_at
    """)
    suspend fun notificationReplyHeaders(): List<RuntimeReplyHeader>

    @Query("""
        SELECT archive_run_id, run_id, handoff_id, handoff_source, handoff_payload, dismiss_entry_surface,
            ok, content, error, reasoning_content, transcript_json, context_snapshot_json, operation,
            rewrite_target_message_id, savings_model, savings_default, '[]' AS user_image_previews_json, created_at
        FROM runtime_archive_runs WHERE archive_run_id = :archiveRunId
    """)
    suspend fun archivedReplyRow(archiveRunId: String): RuntimeArchiveRunEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM runtime_inflight_runs WHERE run_id = :runId)")
    suspend fun hasInFlightRun(runId: String): Boolean

    @Query("UPDATE runtime_inflight_runs SET transcript_json = :transcript WHERE run_id = :runId")
    suspend fun updateTranscriptRow(runId: String, transcript: String)

    @Transaction
    suspend fun updateTranscript(runId: String, transcript: String) {
        if (!hasInFlightRun(runId)) return
        updateTranscriptRow(runId, storeText("runtime_inflight_runs", runId, "transcriptJson", transcript))
    }

    @Query("UPDATE runtime_inflight_runs SET context_snapshot_json = :snapshot WHERE run_id = :runId")
    suspend fun updateContextSnapshotRow(runId: String, snapshot: String)

    @Transaction
    suspend fun updateContextSnapshot(runId: String, snapshot: String) {
        if (!hasInFlightRun(runId)) return
        updateContextSnapshotRow(runId, storeText("runtime_inflight_runs", runId, "contextSnapshotJson", snapshot))
    }

    @Query("SELECT * FROM runtime_results WHERE run_id = :runId")
    suspend fun runtimeResultRow(runId: String): RuntimeResultEntity?

    /** 一次只读一条：正文、模型上下文合起来可以有几兆，几条一起读就可能把内存用完。 */
    @Transaction
    suspend fun runtimeResult(runId: String): RuntimeResultEntity? = runtimeResultRow(runId)?.let { restoreRuntimeResult(it) }

    @Upsert
    suspend fun upsertRuntimeResultRow(result: RuntimeResultEntity)

    @Transaction
    suspend fun upsertRuntimeResult(result: RuntimeResultEntity) {
        upsertRuntimeResultRow(result.copy(
            content = storeText("runtime_results", result.runId, "content", result.content),
            reasoningContent = storeText("runtime_results", result.runId, "reasoningContent", result.reasoningContent),
            transcriptJson = storeText("runtime_results", result.runId, "transcriptJson", result.transcriptJson),
            contextSnapshotJson = storeText("runtime_results", result.runId, "contextSnapshotJson", result.contextSnapshotJson),
        ))
    }

    @Query("DELETE FROM runtime_results WHERE run_id = :runId")
    suspend fun deleteRuntimeResult(runId: String)

    /**
     * 归档只先列头部（归谁、什么时候），要导入哪条再用 [archivedRun] 读哪条。
     * 定时任务的独立会话会一直留在这张表里，整批读回来就是 2026122301 查出来的「一打开就内存用完」。
     */
    @Query("SELECT archive_run_id, run_id, handoff_id, handoff_source, handoff_payload, ok, created_at FROM runtime_archive_runs ORDER BY created_at ASC")
    suspend fun archivedRunHeaders(): List<RuntimeArchiveHeader>

    @Query("SELECT archive_run_id, run_id, handoff_id, handoff_source, handoff_payload, ok, created_at FROM runtime_archive_runs ORDER BY created_at DESC LIMIT :limit")
    suspend fun recentArchivedRunHeaders(limit: Int): List<RuntimeArchiveHeader>

    /** 任务页只要最后一次用时，不把整条事件记录读回来。 */
    @Query("SELECT event_json FROM runtime_archive_events WHERE archive_run_id = :archiveRunId AND instr(event_json, :marker) > 0 ORDER BY sort_index DESC LIMIT 1")
    suspend fun lastArchivedEvent(archiveRunId: String, marker: String): String?

    @Query("SELECT * FROM runtime_archive_runs WHERE archive_run_id = :archiveRunId")
    suspend fun archivedRunRow(archiveRunId: String): RuntimeArchiveRunEntity?

    // The unique (archive_run_id, sort_index) index also handles sparse imported histories.
    @Query("SELECT * FROM runtime_archive_events WHERE archive_run_id = :archiveRunId AND sort_index > :after ORDER BY sort_index ASC LIMIT 32")
    suspend fun archivedEventRowsPage(archiveRunId: String, after: Long): List<RuntimeArchiveEventEntity>

    @Transaction
    suspend fun archivedEventRows(archiveRunId: String): List<RuntimeArchiveEventEntity> =
        readArchivedEvents(archiveRunId, restore = false)

    suspend fun readArchivedEvents(archiveRunId: String, restore: Boolean): List<RuntimeArchiveEventEntity> {
        val result = mutableListOf<RuntimeArchiveEventEntity>()
        var after = Long.MIN_VALUE
        while (true) {
            val page = archivedEventRowsPage(archiveRunId, after)
            for (event in page) {
                result += if (restore) event.copy(eventJson = restoreText(
                    "runtime_archive_runs", event.archiveRunId, "event:${event.sortIndex}", event.eventJson,
                )) else event
            }
            if (page.size < 32) return result
            after = page.last().sortIndex.toLong()
        }
    }

    @Transaction
    suspend fun archivedRun(archiveRunId: String): RuntimeArchiveRunWithEvents? = archivedRunRow(archiveRunId)?.let { row ->
        RuntimeArchiveRunWithEvents(restoreArchivedRun(row), readArchivedEvents(archiveRunId, restore = true))
    }

    @Upsert
    suspend fun upsertArchivedRunRow(run: RuntimeArchiveRunEntity)

    @Transaction
    suspend fun upsertArchivedRun(run: RuntimeArchiveRunEntity) {
        upsertArchivedRunRow(run.copy(
            content = storeText("runtime_archive_runs", run.archiveRunId, "content", run.content),
            reasoningContent = storeText("runtime_archive_runs", run.archiveRunId, "reasoningContent", run.reasoningContent),
            transcriptJson = storeText("runtime_archive_runs", run.archiveRunId, "transcriptJson", run.transcriptJson),
            contextSnapshotJson = storeText("runtime_archive_runs", run.archiveRunId, "contextSnapshotJson", run.contextSnapshotJson),
            userImagePreviewsJson = storeText("runtime_archive_runs", run.archiveRunId, "userImagePreviewsJson", run.userImagePreviewsJson),
        ))
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertArchivedEventRow(event: RuntimeArchiveEventEntity)

    @Transaction
    suspend fun insertArchivedEvents(events: List<RuntimeArchiveEventEntity>) {
        events.forEach { event ->
            insertArchivedEventRow(event.copy(eventJson = storeText(
                "runtime_archive_runs", event.archiveRunId, "event:${event.sortIndex}", event.eventJson,
            )))
        }
    }

    @Query("DELETE FROM runtime_archive_events WHERE archive_run_id = :archiveRunId")
    suspend fun deleteArchivedEvents(archiveRunId: String)

    @Query("DELETE FROM runtime_archive_runs WHERE archive_run_id = :archiveRunId")
    suspend fun deleteArchivedRunByArchiveId(archiveRunId: String)

    @Query("DELETE FROM runtime_archive_runs WHERE run_id = :runId OR handoff_id = :runId")
    suspend fun deleteArchivedRun(runId: String)

    @Transaction
    suspend fun replaceArchivedRun(
        run: RuntimeArchiveRunEntity,
        events: List<RuntimeArchiveEventEntity>,
    ) {
        deleteArchivedEvents(run.archiveRunId)
        upsertArchivedRun(run)
        if (events.isNotEmpty()) {
            insertArchivedEvents(events)
        }
    }

    @Transaction
    @Query("SELECT * FROM runtime_inflight_runs ORDER BY created_at ASC")
    suspend fun inFlightRunRows(): List<RuntimeInFlightRunWithEvents>

    @Transaction
    suspend fun inFlightRuns(): List<RuntimeInFlightRunWithEvents> = inFlightRunRows().map { it.copy(run = restoreInFlightRun(it.run)) }

    @Upsert
    suspend fun upsertInFlightRunRow(run: RuntimeInFlightRunEntity)

    @Transaction
    suspend fun upsertInFlightRun(run: RuntimeInFlightRunEntity) {
        upsertInFlightRunRow(run.copy(
            transcriptJson = storeText("runtime_inflight_runs", run.runId, "transcriptJson", run.transcriptJson),
            contextSnapshotJson = storeText("runtime_inflight_runs", run.runId, "contextSnapshotJson", run.contextSnapshotJson),
        ))
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInFlightEvent(event: RuntimeInFlightEventEntity)

    @Query("UPDATE runtime_inflight_runs SET updated_at = :updatedAt WHERE run_id = :runId")
    suspend fun touchInFlightRun(runId: String, updatedAt: Long)

    @Query("DELETE FROM runtime_inflight_events WHERE run_id = :runId")
    suspend fun deleteInFlightEvents(runId: String)

    @Query("DELETE FROM runtime_inflight_runs WHERE run_id = :runId")
    suspend fun deleteInFlightRun(runId: String)

    @Transaction
    suspend fun acknowledgeRuntimeResult(runId: String) {
        deleteRuntimeResult(runId)
        deleteInFlightRun(runId)
    }

    @Transaction
    suspend fun replaceInFlightRun(run: RuntimeInFlightRunEntity) {
        deleteInFlightEvents(run.runId)
        upsertInFlightRun(run)
    }

    @Transaction
    suspend fun appendInFlightEvent(event: RuntimeInFlightEventEntity, updatedAt: Long) {
        insertInFlightEvent(event)
        touchInFlightRun(event.runId, updatedAt)
    }
}
