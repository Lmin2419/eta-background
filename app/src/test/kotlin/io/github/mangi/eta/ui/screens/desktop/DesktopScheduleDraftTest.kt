package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.agent.remote.DesktopSchedule
import io.github.mangi.eta.agent.remote.DesktopScheduleRule
import io.github.mangi.eta.agent.remote.DesktopScheduleTarget
import io.github.mangi.eta.agent.remote.DesktopScheduleTiming
import io.github.mangi.eta.ui.screens.desktop.DesktopScheduleDraft.Checked
import io.github.mangi.eta.ui.screens.desktop.DesktopScheduleDraft.Problem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** 21 号 D12：手机上新建、修改电脑定时任务的表单校验。 */
class DesktopScheduleDraftTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    /** 上海时间 2026-12-07 10:00。 */
    private val now = Instant.parse("2026-12-07T02:00:00Z")
    private val filled = DesktopScheduleDraft(title = "早报", prompt = "总结昨天的提交")

    private fun ok(draft: DesktopScheduleDraft): DesktopScheduleTiming? {
        val checked = draft.check(zone, now)
        assertTrue(checked.toString(), checked is Checked.Ok)
        return (checked as Checked.Ok).timing
    }

    private fun bad(draft: DesktopScheduleDraft): Problem {
        val checked = draft.check(zone, now)
        assertTrue(checked.toString(), checked is Checked.Bad)
        return (checked as Checked.Bad).problem
    }

    @Test
    fun clockAcceptsCommonForms() {
        assertEquals("09:05", DesktopScheduleDraft.clock("9:05"))
        assertEquals("09:05", DesktopScheduleDraft.clock("0905"))
        assertEquals("21:30", DesktopScheduleDraft.clock(" 21：30 "))
        assertNull(DesktopScheduleDraft.clock("24:00"))
        assertNull(DesktopScheduleDraft.clock("9:60"))
        assertNull(DesktopScheduleDraft.clock("nine"))
    }

    @Test
    fun requiredFieldsComeFirst() {
        assertEquals(Problem.Title, bad(DesktopScheduleDraft(prompt = "x")))
        assertEquals(Problem.Prompt, bad(DesktopScheduleDraft(title = "x", prompt = "  ")))
        assertEquals(Problem.Session, bad(filled.copy(targetKind = "session")))
    }

    @Test
    fun eachKindBuildsItsTiming() {
        assertEquals(DesktopScheduleTiming.Daily("09:00", "Asia/Shanghai"), ok(filled))
        assertEquals(Problem.Time, bad(filled.copy(time = "25:00")))

        assertEquals(DesktopScheduleTiming.Weekly("08:30", "Asia/Shanghai", listOf(1, 3, 7)),
            ok(filled.copy(kind = DesktopScheduleDraft.Kind.Weekly, time = "8:30", weekdays = setOf(7, 3, 1))))
        assertEquals(Problem.Weekdays, bad(filled.copy(kind = DesktopScheduleDraft.Kind.Weekly, weekdays = emptySet())))

        assertEquals(DesktopScheduleTiming.Every(5_400),
            ok(filled.copy(kind = DesktopScheduleDraft.Kind.Every, every = "90", everyUnit = DesktopScheduleDraft.EveryUnit.Minutes)))
        assertEquals(Problem.Interval, bad(filled.copy(kind = DesktopScheduleDraft.Kind.Every, every = "0")))
        assertEquals(Problem.Interval, bad(filled.copy(kind = DesktopScheduleDraft.Kind.Every, every = "1.5")))

        assertEquals(DesktopScheduleTiming.Cron("0 9 * * 1-5", "Asia/Shanghai"),
            ok(filled.copy(kind = DesktopScheduleDraft.Kind.Cron, cron = "  0  9 * *   1-5 ")))
        assertEquals(Problem.Cron, bad(filled.copy(kind = DesktopScheduleDraft.Kind.Cron, cron = "0 9 * *")))
    }

    @Test
    fun onceUsesThePhoneZoneAndRejectsThePast() {
        val once = filled.copy(kind = DesktopScheduleDraft.Kind.Once, date = "2026-12-08", time = "09:00")
        assertEquals(DesktopScheduleTiming.At("2026-12-08T01:00:00Z"), ok(once))
        assertEquals(Problem.Past, bad(once.copy(date = "2026-12-07", time = "09:59")))
        assertEquals(Problem.Date, bad(once.copy(date = "12/08")))
        assertEquals("2026-12-08", DesktopScheduleDraft.blank(zone, now).date)
    }

    @Test
    fun keepTimingSendsNoTiming() {
        assertNull(ok(filled.copy(keepTiming = true, time = "not a time")))
    }

    @Test
    fun targetShapes() {
        assertEquals(DesktopScheduleTarget("session", sessionId = "s1"), filled.copy(targetKind = "session", sessionId = "s1", cwd = "/x").target())
        assertEquals(DesktopScheduleTarget("new", cwd = "/repo"), filled.copy(targetKind = "new", cwd = "/repo").target())
        assertEquals(DesktopScheduleTarget("new_once"), filled.target())
    }

    private fun schedule(kind: String, rule: DesktopScheduleRule = DesktopScheduleRule(), scheduledAt: String? = null) = DesktopSchedule(
        id = "a", title = "t", prompt = "p", kind = kind, status = "active", scheduledAt = scheduledAt, rule = rule,
        target = DesktopScheduleTarget("new", cwd = "/repo"),
    )

    @Test
    fun editingFillsTheFormBack() {
        val weekly = DesktopScheduleDraft.of(schedule("weekly", DesktopScheduleRule(time = "07:45:00.000", weekdays = listOf(6, 7))), zone, now)
        assertEquals(DesktopScheduleDraft.Kind.Weekly, weekly.kind)
        assertEquals("07:45", weekly.time)
        assertEquals(setOf(6, 7), weekly.weekdays)
        assertEquals("new", weekly.targetKind)
        assertEquals("/repo", weekly.cwd)

        val hours = DesktopScheduleDraft.of(schedule("every", DesktopScheduleRule(everySeconds = 7_200)), zone, now)
        assertEquals("2" to DesktopScheduleDraft.EveryUnit.Hours, hours.every to hours.everyUnit)
        val days = DesktopScheduleDraft.of(schedule("every", DesktopScheduleRule(everySeconds = 172_800)), zone, now)
        assertEquals("2" to DesktopScheduleDraft.EveryUnit.Days, days.every to days.everyUnit)
        // 不到一分钟或不整的间隔不会让表单崩掉。
        val odd = DesktopScheduleDraft.of(schedule("every", DesktopScheduleRule(everySeconds = 30)), zone, now)
        assertEquals("1" to DesktopScheduleDraft.EveryUnit.Minutes, odd.every to odd.everyUnit)

        val once = DesktopScheduleDraft.of(schedule("at", scheduledAt = "2026-12-09T12:30:00.000Z"), zone, now)
        assertEquals("2026-12-09" to "20:30", once.date to once.time)
        assertTrue(DesktopScheduleDraft.of(schedule("at"), zone, now).keepTiming)

        // 电脑上用 rrule、after 写的规则手机不改，原样保留。
        assertTrue(DesktopScheduleDraft.of(schedule("rrule"), zone, now).keepTiming)
        assertTrue(DesktopScheduleDraft.of(schedule("after"), zone, now).keepTiming)
    }
}
