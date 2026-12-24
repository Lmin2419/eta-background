package io.github.mangi.eta.agent.scheduler

import io.github.mangi.eta.data.model.ScheduledTaskSchedule
import io.github.mangi.eta.data.model.ScheduledTaskTriggerKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

class SchedulerMutationEdgesTest {
    private fun checkSchedule(value: ScheduledTaskSchedule, valid: Boolean) {
        assertEquals(value.toString(), valid, ScheduledTaskScheduleCalculator.validateSchedule(value, 1000L, ZoneId.of("UTC")) == null)
    }

    @Test fun firstAndLastLocalMinuteAndIsoWeekday() {
        for (kind in listOf(ScheduledTaskTriggerKind.WEEKLY, ScheduledTaskTriggerKind.DAILY, ScheduledTaskTriggerKind.WEEKDAYS)) {
            val base = ScheduledTaskSchedule(kind = kind)
            for (hour in listOf(-1, 0, 23, 24)) for (minute in listOf(-1, 0, 59, 60)) {
                checkSchedule(base.copy(hour = hour, minute = minute), hour in 0..23 && minute in 0..59)
            }
        }
        for (day in listOf(0, 1, 7, 8)) {
            checkSchedule(ScheduledTaskSchedule(kind = ScheduledTaskTriggerKind.WEEKLY, daysOfWeek = setOf(day)), day in 1..7)
        }
    }

    @Test fun intervalAndEventCooldownHaveDifferentBounds() {
        for (minutes in listOf(-1, 0, 4, 5, 1440, 1441, 10080, 10081)) {
            val base = ScheduledTaskSchedule(kind = ScheduledTaskTriggerKind.INTERVAL, intervalMinutes = minutes)
            checkSchedule(base, minutes in 5..10080)
            checkSchedule(base.copy(kind = ScheduledTaskTriggerKind.WIFI,
                wifiSsid = "Home", eventCooldownMinutes = minutes), minutes in 0..1440)
            checkSchedule(base.copy(kind = ScheduledTaskTriggerKind.NOTIFICATION,
                notificationPackage = "com.example.calendar", eventCooldownMinutes = minutes), minutes in 0..1440)
        }
    }

    @Test fun oneShotRequiresStrictlyFutureInstant() {
        for (at in listOf(null, 999L, 1000L, 1001L)) {
            checkSchedule(ScheduledTaskSchedule(kind = ScheduledTaskTriggerKind.ONCE, triggerAtEpochMs = at),
                at != null && at > 1000L)
        }
    }
}
