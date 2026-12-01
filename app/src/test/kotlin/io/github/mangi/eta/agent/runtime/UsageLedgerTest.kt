package io.github.mangi.eta.agent.runtime

import android.app.Application
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** 17.3 用量记账：分段累加、按天按模型汇总、同一次运行只记一次、提醒线一天一次。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class UsageLedgerTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val zone: ZoneId = ZoneOffset.UTC
    private lateinit var dir: java.io.File

    @Before fun setUp() {
        dir = kotlin.io.path.createTempDirectory("usage").toFile()
        UsageLedger.directoryOverride = dir
    }

    @After fun tearDown() { UsageLedger.directoryOverride = null; dir.deleteRecursively() }

    private fun usage(steps: Int, input: Int, output: Int, cached: Int = 0, kind: String? = null) =
        AgentEvent.UsageReceived(round = steps, usage = AgentTokenUsage(inputTokens = input, outputTokens = output,
            cachedTokens = cached, stepCount = steps, requestKind = kind))

    @Test fun reportedTokensDistinguishAbsentExplicitZeroAndCumulativeUsage() {
        val accumulator = RunUsageAccumulator()
        assertEquals(null, accumulator.reportedTokenCount())
        accumulator.accept(AgentEvent.UsageReceived(1, AgentTokenUsage(stepCount = 1)))
        assertEquals(null, accumulator.reportedTokenCount())
        accumulator.accept(usage(1, 0, 0))
        assertEquals(0L, accumulator.reportedTokenCount())
        accumulator.accept(usage(2, 25, 5, cached = 12))
        accumulator.accept(usage(3, 35, 9, cached = 16))
        assertEquals(44L, accumulator.reportedTokenCount())
    }

    @Test fun accumulatorSumsSegments() {
        val acc = RunUsageAccumulator()
        // 一段里每一步的数是累计的：取最后一步。
        acc.accept(usage(1, 1000, 100, 200))
        acc.accept(usage(2, 2500, 300, 1200))
        // 步数变小：新的一段（比如压缩后接着跑）。
        acc.accept(usage(1, 800, 50))
        // 压缩请求单独一类。
        acc.accept(usage(1, 4000, 500, kind = "compaction"))
        val total = acc.total()
        assertEquals(2500L + 800 + 4000, total.input)
        assertEquals(300L + 50 + 500, total.output)
        assertEquals(1200L, total.cached)
    }

    @Test fun summarizesByDayAndModelAndSkipsDuplicateRuns() {
        val day = LocalDate.of(2026, 12, 1)
        val now = day.atTime(20, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val yesterday = day.minusDays(1).atTime(9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        UsageLedger.record(context, UsageRecord(now - 3600_000, "run-a", "模型A", UsageTotals(1000, 200, 500)), zone)
        UsageLedger.record(context, UsageRecord(now - 3600_000, "run-a", "模型A", UsageTotals(9999, 9999)), zone)
        UsageLedger.record(context, UsageRecord(now - 60_000, "run-b", "模型B", UsageTotals(3000, 400)), zone)
        UsageLedger.record(context, UsageRecord(yesterday, "run-c", "模型A", UsageTotals(500, 100)), zone)
        UsageLedger.record(context, UsageRecord(yesterday, "run-empty", "模型A", UsageTotals()), zone)
        val summary = UsageLedger.summarize(UsageLedger.records(context, now, zone = zone), now, zone)
        assertEquals(UsageTotals(4000, 600, 500, 0, 2), summary.today)
        assertEquals(7, summary.days.size)
        assertEquals(600L, summary.days[5].second.total)
        assertEquals(listOf("模型B", "模型A"), summary.byModelToday.map { it.first })
        assertEquals(1800L, summary.byModelWeek.first { it.first == "模型A" }.second.total)
        assertEquals(0.125, summary.today.cacheHitRate!!, 1e-9)
    }

    @Test fun reminderFiresOncePerDay() {
        UsageLedger.setDailyLimit(context, 0)
        assertFalse(UsageLedger.shouldAlert(context, 10_000_000L))
        UsageLedger.setDailyLimit(context, 100_000)
        val day1 = LocalDate.of(2026, 12, 1).atTime(10, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertFalse(UsageLedger.shouldAlert(context, 99_999L, day1, zone))
        assertTrue(UsageLedger.shouldAlert(context, 100_000L, day1, zone))
        assertFalse(UsageLedger.shouldAlert(context, 200_000L, day1 + 3600_000, zone))
        assertTrue(UsageLedger.shouldAlert(context, 200_000L, day1 + 86_400_000, zone))
    }

    @Test fun formatsTokensShortly() {
        assertEquals("950", formatTokens(950, chinese = true))
        assertEquals("1.2 万", formatTokens(12_000, chinese = true))
        assertEquals("50 万", formatTokens(500_000, chinese = true))
        assertEquals("12.3K", formatTokens(12_345, chinese = false))
        assertEquals("2M", formatTokens(2_000_000, chinese = false))
    }
}
