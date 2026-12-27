package io.github.mangi.eta.data.repository

import android.content.Context
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.model.ScheduledTask
import io.github.mangi.eta.data.model.ScheduledTaskDeliveryMode
import io.github.mangi.eta.data.model.ScheduledTaskRun
import io.github.mangi.eta.data.model.ScheduledTaskRunStatus
import io.github.mangi.eta.data.model.ScheduledTaskSchedule
import io.github.mangi.eta.data.model.ScheduledTaskSessionMode
import io.github.mangi.eta.data.model.ScheduledTaskTriggerKind
import io.github.mangi.eta.data.model.ScheduledTaskTriggerSource
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36])
class ScheduledTaskRepositoryTest {
    private lateinit var context: Context
    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private val databaseName = "scheduled-tasks-${java.util.UUID.randomUUID()}.db"

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        // 用自己命名的测试库，不关、不重建共用的 eta.db 单例：前面测试留下的后台写入还占着它时，
        // 这里的事务会等满 2.5 秒后「数据库被锁」（2026120403、04 的 CI 各出现过）。
        EtaDatabase.openForTests(context, databaseName)
        ScheduledTaskRepository.init(context)
    }

    @After
    fun tearDown() {
        EtaDatabase.closeForTests(context)
        context.deleteDatabase(databaseName)
    }

    @Test
    fun claimingOneOccurrenceAdvancesOnceEvenAfterReopeningDuringExecution() = runBlocking {
        val at = ZonedDateTime.of(2026, 12, 21, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        val hour = 3_600_000L
        val schedules = mapOf(
            ScheduledTaskSchedule(ScheduledTaskTriggerKind.DAILY) to at + 24 * hour,
            ScheduledTaskSchedule(ScheduledTaskTriggerKind.WEEKLY, daysOfWeek = setOf(1)) to at + 168 * hour,
            ScheduledTaskSchedule(ScheduledTaskTriggerKind.INTERVAL, intervalMinutes = 60) to at + hour,
            ScheduledTaskSchedule(ScheduledTaskTriggerKind.ONCE, triggerAtEpochMs = at) to null,
        )
        for ((schedule, _) in schedules) {
            val id = schedule.kind.name
            val task = ScheduledTaskRepository.saveTask(
                ScheduledTask(id, "提醒", "检查", schedule = schedule.copy(timezoneId = zone.id)),
                nowMs = at - hour, defaultZone = zone, rescheduleAlarm = false, context = context,
            )
            assertEquals(at, task.nextRunAt)
            // 不同闹钟回调各有自己的 runId，但领取的是同一个时间点。
            val claims = (1..3).map { index ->
                async(Dispatchers.Default) {
                    ScheduledTaskRepository.recordRunStarted(
                        ScheduledTaskRun("run-$id-$index", id, ScheduledTaskTriggerSource.SCHEDULE, at, at,
                            status = ScheduledTaskRunStatus.RUNNING), context,
                    )
                }
            }.awaitAll()
            assertEquals(1, claims.count { it })
            assertTrue(ScheduledTaskRepository.dueTasks(at + 5_000, context).isEmpty())
        }
        EtaDatabase.closeForTests(context)
        EtaDatabase.openForTests(context, databaseName)
        ScheduledTaskRepository.reconcileAfterRestartOrClockChange(
            nowMs = at + 15_000, defaultZone = zone, rescheduleAlarm = false, context = context,
            isActiveRun = { _, _ -> false },
        )
        assertTrue(ScheduledTaskRepository.dueTasks(at + 15_000, context).isEmpty())
        for ((schedule, next) in schedules) {
            val id = schedule.kind.name
            val task = requireNotNull(ScheduledTaskRepository.getTask(id, context))
            assertEquals(next, task.nextRunAt)
            assertEquals(next != null, task.enabled)
            assertEquals(ScheduledTaskRunStatus.FAILED,
                ScheduledTaskRepository.listRuns(id, context = context).single().status)
            if (next != null) assertTrue(ScheduledTaskRepository.dueTasks(next, context).any { it.id == id })
        }
    }

    @Test
    fun anElapsedHourIsCountedFromClaimNotFromCompletionAndManualRunsKeepTheDate() = runBlocking {
        val at = 1_800_000_000_000L
        val hour = 3_600_000L
        val task = ScheduledTaskRepository.saveTask(
            ScheduledTask("hour", "检查", "查看",
                schedule = ScheduledTaskSchedule(ScheduledTaskTriggerKind.INTERVAL, intervalMinutes = 60)),
            nowMs = at - hour, rescheduleAlarm = false, context = context,
        )
        for (manual in listOf(true, false)) {
            val source = if (manual) ScheduledTaskTriggerSource.MANUAL else ScheduledTaskTriggerSource.MISFIRE_CATCHUP
            val run = ScheduledTaskRun("run-$source", task.id, source, if (manual) null else at, at,
                status = ScheduledTaskRunStatus.RUNNING)
            assertTrue(ScheduledTaskRepository.recordRunStarted(run, context))
            val expected = if (manual) at else at + hour
            assertEquals(expected, ScheduledTaskRepository.getTask(task.id, context)?.nextRunAt)
            val finish = ScheduledTaskRepository.recordRunFinished(
                run.copy(status = ScheduledTaskRunStatus.CANCELLED, finishedAt = at + 15_000),
                advanceSchedule = false, nowMs = at + 15_000, rescheduleAlarm = false, context = context,
            )
            assertEquals(expected, finish?.task?.nextRunAt)
        }
    }

    @Test
    fun oneRunCanBeClaimedAndFinishedOnlyOnceAcrossConcurrentCallbacks() = runBlocking {
        val task = ScheduledTaskRepository.saveTask(
            ScheduledTask(id = "task-duplicate", name = "Reminder", prompt = "Summarize my notes"),
            rescheduleAlarm = false, context = context,
        )
        val run = ScheduledTaskRun("same-event", task.id, ScheduledTaskTriggerSource.MANUAL,
            scheduledForAt = null, startedAt = 100, status = ScheduledTaskRunStatus.RUNNING)
        val claims = (1..6).map { async(Dispatchers.Default) { ScheduledTaskRepository.recordRunStarted(run, context) } }.awaitAll()
        assertEquals(1, claims.count { it })
        val completed = run.copy(status = ScheduledTaskRunStatus.FAILED, finishedAt = 101, summary = "failed")
        val commits = (1..6).map { async(Dispatchers.Default) {
            ScheduledTaskRepository.recordRunFinished(completed, false, rescheduleAlarm = false, context = context)
        } }.awaitAll()
        assertEquals(1, commits.count { it != null })
        assertFalse(ScheduledTaskRepository.recordRunStarted(run, context))
        val saved = requireNotNull(ScheduledTaskRepository.getTask(task.id, context))
        assertEquals(1, saved.consecutiveFailures)
        assertEquals(task.nextRunAt, saved.nextRunAt)
        assertEquals(listOf(completed), ScheduledTaskRepository.listRuns(task.id, context = context))
    }

    @Test
    fun terminalWriteFailureRollsBackBothRowsAndAnExplicitRetrySucceeds() = runBlocking {
        val task = ScheduledTaskRepository.saveTask(
            ScheduledTask(id = "task-rollback", name = "Timer", prompt = "Show an update"),
            rescheduleAlarm = false, context = context,
        )
        val run = ScheduledTaskRun("rollback", task.id, ScheduledTaskTriggerSource.MANUAL, null, 100,
            status = ScheduledTaskRunStatus.RUNNING)
        assertTrue(ScheduledTaskRepository.recordRunStarted(run, context))
        val db = EtaDatabase.get(context).openHelper.writableDatabase
        db.execSQL("CREATE TRIGGER fail_finish BEFORE UPDATE ON scheduled_tasks WHEN NEW.last_status = 'failed' " +
            "BEGIN SELECT RAISE(ABORT, 'test rollback'); END")
        val final = run.copy(status = ScheduledTaskRunStatus.FAILED, finishedAt = 101)
        try {
            assertTrue(runCatching {
                ScheduledTaskRepository.recordRunFinished(final, false, rescheduleAlarm = false, context = context)
            }.isFailure)
            assertEquals(run, ScheduledTaskRepository.getRun(run.id, context))
            assertEquals(ScheduledTaskRunStatus.RUNNING, ScheduledTaskRepository.getTask(task.id, context)?.lastStatus)
        } finally { db.execSQL("DROP TRIGGER fail_finish") }
        assertNotNull(ScheduledTaskRepository.recordRunFinished(final, false, rescheduleAlarm = false, context = context))
        assertEquals(final, ScheduledTaskRepository.getRun(run.id, context))
    }

    @Test
    fun saveUpdateMemoAndAutoDisableAfterConsecutiveFailures() = runBlocking {
        val nowMs = ZonedDateTime.of(2026, 11, 19, 8, 0, 0, 0, zone).toInstant().toEpochMilli()
        val created = ScheduledTaskRepository.saveTask(
            task = ScheduledTask(
                id = "task-watch",
                name = "网页雷达",
                prompt = "检查价格变化",
                schedule = ScheduledTaskSchedule(kind = ScheduledTaskTriggerKind.INTERVAL, intervalMinutes = 60),
                deliveryMode = ScheduledTaskDeliveryMode.ON_CHANGE,
                sessionMode = ScheduledTaskSessionMode.ISOLATED,
            ),
            nowMs = nowMs,
            defaultZone = zone,
            rescheduleAlarm = false,
            context = context,
        )
        assertTrue(created.enabled)
        assertFalse(created.showRunningNotification)
        assertNotNull(created.nextRunAt)

        val withProgress = ScheduledTaskRepository.saveTask(
            task = created.copy(showRunningNotification = true),
            nowMs = nowMs + 500,
            defaultZone = zone,
            rescheduleAlarm = false,
            context = context,
        )
        assertTrue(withProgress.showRunningNotification)
        assertTrue(ScheduledTaskRepository.getTask(created.id, context)?.showRunningNotification == true)

        assertTrue(ScheduledTaskRepository.updateMemo(created.id, "last_price=299", nowMs + 1000, context))
        assertEquals("last_price=299", ScheduledTaskRepository.getTask(created.id, context)?.memo)

        var lastCommit: ScheduledTaskRepository.FinishedRunCommit? = null
        repeat(ScheduledTask.MAX_CONSECUTIVE_FAILURES) { index ->
            val t = nowMs + (index + 1) * 60_000L
            lastCommit = ScheduledTaskRepository.recordRunFinished(
                run = ScheduledTaskRun(
                    id = "run-$index",
                    taskId = created.id,
                    triggerSource = ScheduledTaskTriggerSource.SCHEDULE,
                    scheduledForAt = t,
                    startedAt = t,
                    finishedAt = t + 2_000L,
                    status = ScheduledTaskRunStatus.FAILED,
                    summary = "HTTP 500",
                ),
                advanceSchedule = true,
                nowMs = t + 2_000L,
                defaultZone = zone,
                rescheduleAlarm = false,
                context = context,
            )
        }
        val commit = requireNotNull(lastCommit)
        assertTrue(commit.autoDisabledNow)
        assertFalse(commit.task.enabled)
        assertNull(commit.task.nextRunAt)
        assertNotNull(commit.task.autoDisabledReason)

        // 手动重新开启后应清零失败计数并恢复排期。
        val reenabled = ScheduledTaskRepository.setEnabled(
            taskId = created.id,
            enabled = true,
            nowMs = nowMs + 10 * 60_000L,
            defaultZone = zone,
            rescheduleAlarm = false,
            context = context,
        )
        assertNotNull(reenabled)
        assertTrue(reenabled!!.enabled)
        assertEquals(0, reenabled.consecutiveFailures)
        assertNull(reenabled.autoDisabledReason)
        assertNotNull(reenabled.nextRunAt)
    }

    @Test
    fun changingTimezoneWhileARunIsLivePreservesItsHistory() = runBlocking {
        val task = ScheduledTaskRepository.saveTask(ScheduledTask("live", "My task", "Remind me"),
            rescheduleAlarm = false, context = context)
        val run = ScheduledTaskRun("live-run", task.id, ScheduledTaskTriggerSource.MANUAL, null, 100,
            status = ScheduledTaskRunStatus.RUNNING)
        assertTrue(ScheduledTaskRepository.recordRunStarted(run, context))
        ScheduledTaskRepository.reconcileAfterRestartOrClockChange(defaultZone = zone, recomputeAllSchedules = true,
            rescheduleAlarm = false, context = context, isActiveRun = { taskId, id -> taskId == task.id && id == run.id })
        assertEquals(run, ScheduledTaskRepository.getRun(run.id, context))
        assertEquals(ScheduledTaskRunStatus.RUNNING, ScheduledTaskRepository.getTask(task.id, context)?.lastStatus)
    }

    @Test
    fun reconcileMarksDanglingRunningRunsAsFailed() = runBlocking {
        val nowMs = ZonedDateTime.of(2026, 11, 19, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
        val task = ScheduledTaskRepository.saveTask(
            task = ScheduledTask(
                id = "task-reconcile",
                name = "测试任务",
                prompt = "执行检查",
                schedule = ScheduledTaskSchedule(kind = ScheduledTaskTriggerKind.DAILY, hour = 21, minute = 0),
            ),
            nowMs = nowMs,
            defaultZone = zone,
            rescheduleAlarm = false,
            context = context,
        )
        ScheduledTaskRepository.recordRunStarted(
            run = ScheduledTaskRun(
                id = "run-dangling",
                taskId = task.id,
                triggerSource = ScheduledTaskTriggerSource.MANUAL,
                scheduledForAt = null,
                startedAt = nowMs + 1000L,
                status = ScheduledTaskRunStatus.RUNNING,
            ),
            context = context,
        )
        ScheduledTaskRepository.reconcileAfterRestartOrClockChange(
            nowMs = nowMs + 5000L,
            defaultZone = zone,
            recomputeAllSchedules = true,
            rescheduleAlarm = false,
            context = context,
        )
        val run = ScheduledTaskRepository.getRun("run-dangling", context)
        assertEquals(ScheduledTaskRunStatus.FAILED, run?.status)
        val reloaded = ScheduledTaskRepository.getTask(task.id, context)
        assertEquals(ScheduledTaskRunStatus.FAILED, reloaded?.lastStatus)
        assertNotNull(reloaded?.nextRunAt)
    }
}
