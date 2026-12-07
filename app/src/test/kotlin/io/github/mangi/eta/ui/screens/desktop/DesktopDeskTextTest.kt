package io.github.mangi.eta.ui.screens.desktop

import android.app.Application
import io.github.mangi.eta.agent.remote.DesktopSchedule
import io.github.mangi.eta.agent.remote.DesktopScheduleRule
import io.github.mangi.eta.agent.remote.DesktopTeamBoard
import io.github.mangi.eta.agent.remote.DesktopTeamTask
import io.github.mangi.eta.agent.remote.DesktopTurnLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** 21 号 D12：定时任务规则、时间、团队进度、上下文和账本的文字。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DesktopDeskTextTest {
    private val res get() = RuntimeEnvironment.getApplication().resources
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = Instant.parse("2026-12-07T02:00:00Z")

    private fun schedule(kind: String, rule: DesktopScheduleRule = DesktopScheduleRule(), status: String = "active", at: String? = null, title: String = kind) =
        DesktopSchedule(id = title, title = title, prompt = "p", kind = kind, status = status, scheduledAt = at, rule = rule)

    @Test
    fun rules() {
        val sh = "Asia/Shanghai"
        assertEquals("Every day 09:00", DesktopScheduleText.rule(res, schedule("daily", DesktopScheduleRule("09:00:00.000", sh)), zone, Locale.US))
        assertEquals("Weekdays 09:00", DesktopScheduleText.rule(res, schedule("weekly", DesktopScheduleRule("09:00:00", sh, listOf(1, 2, 3, 4, 5))), zone, Locale.US))
        assertEquals("Every day 09:00", DesktopScheduleText.rule(res, schedule("weekly", DesktopScheduleRule("09:00:00", sh, (1..7).toList())), zone, Locale.US))
        assertEquals("Mon, Sat 18:00", DesktopScheduleText.rule(res, schedule("weekly", DesktopScheduleRule("18:00:00", sh, listOf(6, 1))), zone, Locale.US))
        assertEquals("Every 2 hours", DesktopScheduleText.rule(res, schedule("every", DesktopScheduleRule(everySeconds = 7_200)), zone, Locale.US))
        assertEquals("Every minute", DesktopScheduleText.rule(res, schedule("every", DesktopScheduleRule(everySeconds = 60)), zone, Locale.US))
        assertEquals("Every 3 days", DesktopScheduleText.rule(res, schedule("every", DesktopScheduleRule(everySeconds = 259_200)), zone, Locale.US))
        assertEquals("Once", DesktopScheduleText.rule(res, schedule("at"), zone, Locale.US))
        assertEquals("Cron 0 9 * * 1-5", DesktopScheduleText.rule(res, schedule("cron", DesktopScheduleRule(expression = "0 9 * * 1-5", timeZone = sh)), zone, Locale.US))
        assertEquals("Custom schedule", DesktopScheduleText.rule(res, schedule("rrule"), zone, Locale.US))
        // 电脑上的时区和手机不同时标出来，免得把「9 点」看错。
        assertEquals("Every day 09:00 (America/New_York)",
            DesktopScheduleText.rule(res, schedule("daily", DesktopScheduleRule("09:00:00", "America/New_York")), zone, Locale.US))
    }

    @Test
    fun moments() {
        assertEquals("Today 18:00", DesktopScheduleText.moment(res, "2026-12-07T10:00:00Z", zone, now, Locale.US))
        assertEquals("Tomorrow 09:00", DesktopScheduleText.moment(res, "2026-12-08T01:00:00.000Z", zone, now, Locale.US))
        assertEquals("Yesterday 23:59", DesktopScheduleText.moment(res, "2026-12-06T15:59:00Z", zone, now, Locale.US))
        assertEquals("Dec 25, 08:00", DesktopScheduleText.moment(res, "2026-12-25T00:00:00Z", zone, now, Locale.US))
        assertNull(DesktopScheduleText.moment(res, null, zone, now, Locale.US))
        assertNull(DesktopScheduleText.moment(res, "soon", zone, now, Locale.US))
    }

    @Test
    fun orderedPutsActiveFirstBySoonest() {
        val items = listOf(
            schedule("daily", status = "ended", title = "ended"),
            schedule("daily", status = "paused", title = "paused"),
            schedule("daily", at = "2026-12-09T00:00:00Z", title = "later"),
            schedule("daily", at = "2026-12-08T00:00:00Z", title = "sooner"),
        )
        assertEquals(listOf("sooner", "later", "paused", "ended"), DesktopScheduleText.ordered(items).map { it.title })
    }

    @Test
    fun teamAndContext() {
        fun task(status: String) = DesktopTeamTask(status, "s", "", status, null, emptyList(), true)
        assertEquals("Off", DesktopDeskText.teamSummary(res, DesktopTeamBoard(false, emptyList())))
        assertEquals("On · no tasks yet", DesktopDeskText.teamSummary(res, DesktopTeamBoard(true, emptyList())))
        assertEquals("1 of 3 done", DesktopDeskText.teamSummary(res, DesktopTeamBoard(true, listOf(task("completed"), task("pending"), task("in_progress")))))

        assertNull(DesktopDeskText.contextSummary(res, 0, 128_000))
        assertEquals("32k of 128k (25%)", DesktopDeskText.contextSummary(res, 32_000, 128_000))
        assertEquals("32k", DesktopDeskText.contextSummary(res, 32_000, null))
    }

    @Test
    fun turnFacts() {
        val turn = DesktopTurnLedger(
            turn = 3, seq = 41, startedAt = 0, endedAt = 75_000, prompt = "", scheduled = false, steps = 4,
            llmMs = 60_000, toolMs = 2_500, toolCalls = 1, ttftMs = 2_000, ttftSteps = 4, decodeMs = 2_000, decodeTokens = 100,
            inputTokens = 20_000, outputTokens = 800, cacheReadTokens = 15_000, cacheWriteTokens = 0, peakContext = 21_000,
        )
        assertEquals("took 1m 15s · model 1m 0s · tools 2.5s (1 call) · first token 500 ms · 50 tok/s · input 20k · 75% cached",
            DesktopDeskText.turnFacts(res, turn))
        assertEquals("", DesktopDeskText.turnFacts(res, turn.copy(endedAt = null, llmMs = 0, toolMs = 0, toolCalls = 0, ttftSteps = 0, decodeMs = 0, inputTokens = 0)))
    }

    @Test
    fun fileKinds() {
        assertEquals(DesktopFileKind.Kind.Image, DesktopFileKind.of("shots/A.PNG"))
        assertEquals(DesktopFileKind.Kind.Pdf, DesktopFileKind.of("docs/spec.pdf"))
        assertEquals(DesktopFileKind.Kind.Markdown, DesktopFileKind.of("README.md"))
        assertEquals(DesktopFileKind.Kind.Text, DesktopFileKind.of("Makefile"))
        assertEquals(DesktopFileKind.Kind.Text, DesktopFileKind.of(".github/x.yml"))
    }
}
