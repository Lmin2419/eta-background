package io.github.mangi.eta.agent.scheduler

import io.github.mangi.eta.data.model.ScheduledTask
import io.github.mangi.eta.data.model.ScheduledTaskRun
import io.github.mangi.eta.data.model.ScheduledTaskRunStatus
import io.github.mangi.eta.data.model.ScheduledTaskSchedule
import io.github.mangi.eta.data.model.ScheduledTaskTriggerKind
import io.github.mangi.eta.data.model.ScheduledTaskTriggerSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** C6：任务链（接着做、成环、最多 5 步）、通知「新到」判断、事件触发的排期。 */
class ScheduledTaskEventsAndChainsTest {
    private fun task(id: String, then: String? = null, enabled: Boolean = true) =
        ScheduledTask(id = id, name = "任务$id", prompt = "做$id", enabled = enabled, thenTaskId = then)

    private fun run(id: String, status: ScheduledTaskRunStatus = ScheduledTaskRunStatus.DELIVERED) =
        ScheduledTaskRun(id = id, taskId = "a", triggerSource = ScheduledTaskTriggerSource.MANUAL, scheduledForAt = null,
            startedAt = 1, finishedAt = 2, status = status, summary = "结果")

    @Test fun chainRunIdsCountSteps() {
        assertEquals(1, ScheduledTaskChains.stepOf("run-1"))
        val second = ScheduledTaskChains.nextRunId("run-1")
        assertEquals("chain-run-1", second)
        assertEquals(2, ScheduledTaskChains.stepOf(second))
        assertEquals(3, ScheduledTaskChains.stepOf(ScheduledTaskChains.nextRunId(second)))
    }

    @Test fun linkRejectsSelfMissingCycleAndTooLong() {
        val tasks = listOf(task("a", "b"), task("b", "c"), task("c"), task("d"), task("e"), task("f"))
        assertNull(ScheduledTaskChains.checkLink("c", null, tasks))
        assertEquals(ScheduledTaskChains.LinkProblem.Self, ScheduledTaskChains.checkLink("a", "a", tasks))
        assertEquals(ScheduledTaskChains.LinkProblem.Missing, ScheduledTaskChains.checkLink("a", "zz", tasks))
        // c → a 会让 a → b → c → a 成环。
        assertEquals(ScheduledTaskChains.LinkProblem.Cycle, ScheduledTaskChains.checkLink("c", "a", tasks))
        // a → b → c → d → e 是 5 步，可以；再接 f 就是 6 步。
        val four = listOf(task("a", "b"), task("b", "c"), task("c", "d"), task("d"), task("e"), task("f"))
        assertNull(ScheduledTaskChains.checkLink("d", "e", four))
        val five = listOf(task("a", "b"), task("b", "c"), task("c", "d"), task("d", "e"), task("e"), task("f"))
        assertEquals(ScheduledTaskChains.LinkProblem.TooLong, ScheduledTaskChains.checkLink("e", "f", five))
        // 在链头前面插一步也算总长。
        assertEquals(ScheduledTaskChains.LinkProblem.TooLong, ScheduledTaskChains.checkLink("f", "a", five))
        // 一个新任务（还不在列表里）接到已有的链上。
        assertNull(ScheduledTaskChains.checkLink("new", "c", tasks))
    }

    @Test fun nextStepOnlyAfterSuccessAndWithinLimit() {
        val tasks = listOf(task("a", "b"), task("b"), task("c", "d"), task("d", enabled = false)).associateBy { it.id }
        assertEquals("b", ScheduledTaskChains.nextStep(tasks.getValue("a"), run("r1"), tasks)?.id)
        assertEquals("b", ScheduledTaskChains.nextStep(tasks.getValue("a"), run("r1", ScheduledTaskRunStatus.NO_CHANGE), tasks)?.id)
        assertNull(ScheduledTaskChains.nextStep(tasks.getValue("a"), run("r1", ScheduledTaskRunStatus.FAILED), tasks))
        assertNull(ScheduledTaskChains.nextStep(tasks.getValue("a"), run("r1", ScheduledTaskRunStatus.TIMEOUT), tasks))
        assertNull(ScheduledTaskChains.nextStep(tasks.getValue("b"), run("r1"), tasks))
        // 下一步被暂停了就停。
        assertNull(ScheduledTaskChains.nextStep(tasks.getValue("c"), run("r1"), tasks))
        // 已经是第 5 步了，不再往下走。
        var id = "r1"
        repeat(ScheduledTask.MAX_CHAIN_STEPS - 1) { id = ScheduledTaskChains.nextRunId(id) }
        assertNull(ScheduledTaskChains.nextStep(tasks.getValue("a"), run(id), tasks))
    }

    @Test fun notificationArrivalsIgnoreReplaysAndUpdates() {
        val arrivals = NotificationArrivals()
        arrivals.seed(listOf("k1" to 100L))
        // 服务连上时已经在通知栏里的：不算新到。
        assertFalse(arrivals.isArrival("k1", 100L))
        // 同一条通知刷新内容、发布时间没变：不算。
        assertTrue(arrivals.isArrival("k2", 200L))
        assertFalse(arrivals.isArrival("k2", 200L))
        // 同一个 key 来了更新的一条（例如同一个聊天又来新消息）：算。
        assertTrue(arrivals.isArrival("k1", 300L))
        assertFalse(arrivals.isArrival("k1", 250L))
        arrivals.clear()
        assertTrue(arrivals.isArrival("k1", 300L))
    }

    @Test fun eventSchedulesNeverGetAnAlarmAndNeedTheirTarget() {
        val wifi = ScheduledTaskSchedule(kind = ScheduledTaskTriggerKind.WIFI, wifiSsid = "Home")
        val notification = ScheduledTaskSchedule(kind = ScheduledTaskTriggerKind.NOTIFICATION, notificationPackage = "com.example.chat",
            notificationAppLabel = "聊天")
        assertTrue(ScheduledTaskTriggerKind.WIFI.isEvent && ScheduledTaskTriggerKind.NOTIFICATION.isEvent)
        assertFalse(ScheduledTaskTriggerKind.DAILY.isEvent)
        assertNull(ScheduledTaskScheduleCalculator.computeNextRunAt(wifi, 0L))
        assertNull(ScheduledTaskScheduleCalculator.computeNextRunAt(notification, 0L))
        assertNull(ScheduledTaskScheduleCalculator.validateSchedule(wifi, 0L))
        assertNull(ScheduledTaskScheduleCalculator.validateSchedule(notification, 0L))
        assertNotNull(ScheduledTaskScheduleCalculator.validateSchedule(wifi.copy(wifiSsid = " "), 0L))
        assertNotNull(ScheduledTaskScheduleCalculator.validateSchedule(notification.copy(notificationPackage = ""), 0L))
        assertNotNull(ScheduledTaskScheduleCalculator.validateSchedule(wifi.copy(eventCooldownMinutes = 25 * 60), 0L))
        assertTrue(ScheduledTaskScheduleCalculator.describeSchedule(wifi).contains("Home"))
        assertTrue(ScheduledTaskScheduleCalculator.describeSchedule(notification).contains("聊天"))
    }

    @Test fun ssidNormalizationDropsQuotesAndUnknown() {
        assertEquals("Home", ScheduledTaskEvents.normalizeSsid("\"Home\""))
        assertEquals("Home", ScheduledTaskEvents.normalizeSsid(" Home "))
        assertNull(ScheduledTaskEvents.normalizeSsid("<unknown ssid>"))
        assertNull(ScheduledTaskEvents.normalizeSsid(""))
        assertNull(ScheduledTaskEvents.normalizeSsid(null))
    }
}
