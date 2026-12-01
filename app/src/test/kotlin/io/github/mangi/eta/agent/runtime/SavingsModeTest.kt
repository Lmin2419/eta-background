package io.github.mangi.eta.agent.runtime

import android.app.Application
import io.github.mangi.eta.agent.model.AgentModelClient
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SavingsModeTest {
    @Test fun onlyStandaloneTextEligibleInAnIdleNewChat() {
        fun choose(s: String, fresh: Boolean = true, context: Boolean = false, files: Boolean = false, busy: Boolean = false) =
            SavingsMode.eligible(s, fresh, context, files, busy)
        listOf("你好！", "謝謝。", "Hello!", "1 + 2", "12 × 8", "什麼是 API？", "What is gravity?").forEach {
            assertTrue(it, choose(it))
        }
        listOf("你好，帮我给朋友发信息", "谢谢，看看天气", "昨天呢", "Hello\n帮我打开", "9×8和天气", "最新版 Android 是什么", "https://example.com").forEach {
            assertFalse(it, choose(it))
        }
        assertFalse(choose("hello", fresh = false))
        assertFalse(choose("hello", context = true))
        assertFalse(choose("hello", files = true))
        assertFalse(choose("hello", busy = true))
    }

    @Test fun pricesAndOptInSurviveRoundTripAndDoNotTransferBetweenModels() {
        val ctx = RuntimeEnvironment.getApplication()
        assertFalse(SavingsMode.enabled(ctx))
        assertEquals("", SavingsMode.modelId(ctx))
        SavingsMode.setEnabled(ctx, true)
        SavingsMode.setModelId(ctx, "economy")
        SavingsMode.setRates(ctx, "normal", SavingsRates(2.0, 4.0))
        SavingsMode.setRates(ctx, "economy", SavingsRates(0.0, 1.0))
        assertTrue(SavingsMode.enabled(ctx))
        assertEquals("economy", SavingsMode.modelId(ctx))
        val turn = SavingsTurn("normal", "Example", SavingsMode.rates(ctx, "normal"), SavingsMode.rates(ctx, "economy"))
        SavingsMode.setRates(ctx, "economy", null)
        assertNull(SavingsMode.rates(ctx, "economy"))
        assertNull(SavingsMode.rates(ctx, "other-provider"))
        assertEquals(3.5, turn.estimate(1_000_000, 500_000)!!, 1e-9)
        assertEquals(-3.5, turn.copy(normalRates = turn.economyRates, economyRates = turn.normalRates).estimate(1_000_000, 500_000)!!, 1e-9)
        assertNull(turn.estimate(100, null))
        assertNull(turn.estimate(-1, 0))
        assertNull(turn.copy(normalRates = null).estimate(100, 10))
        assertNull(SavingsRates.parse("NaN", "0"))
        assertNull(SavingsRates.parse("1000001", "1"))
        assertNull(SavingsRates.parse("1", "-1"))
        assertEquals(SavingsRates(0.0, .25), SavingsRates.parse("0", "0.25"))
    }

    @Test fun requestedModelAndLabelsSurviveBinderAndLegacyRequestsHaveNoMode() {
        val config = AgentModelClient.ModelConfig(baseUrl = "https://example.test", apiKey = "", model = "economy", systemPrompt = "")
        val turn = SavingsTurn("default", "Example · Economy", SavingsRates(1.0, 3.0), SavingsRates(.2, .4))
        val request = AgentRuntimeWire.RunRequest("run-example", "你好", config, emptyList(), savingsTurn = turn)
        val bundle = AgentRuntimeWire.toBundle(request, emptyList())
        assertEquals(turn, AgentRuntimeWire.runRequestFromBundle(bundle).savingsTurn)
        bundle.remove("savings_turn")
        assertNull(AgentRuntimeWire.runRequestFromBundle(bundle).savingsTurn)
        val result = AgentRuntimeWire.RunResult("run-example", true, "你好", savingsModelName = turn.modelName, savingsDefaultModelId = turn.defaultModelId)
        val wire = AgentRuntimeWire.toBundle(result)
        assertEquals(result, AgentRuntimeWire.runResultFromBundle(wire))
        wire.remove("complete_result_json")
        assertEquals(turn.modelName, AgentRuntimeWire.runResultFromBundle(wire).savingsModelName)
    }

    @Test fun sevenDayEstimateKeepsUnknownUsageDistinctFromZeroAndRoundTripsOldRecords() {
        val now = java.time.Instant.parse("2026-12-02T12:00:00Z").toEpochMilli()
        fun record(id: String, daysAgo: Long, amount: Double?) =
            UsageRecord(now - daysAgo * 86_400_000, id, "Economy", UsageTotals(100, 10), true, amount)
        val sample = listOf(record("one", 0, .3), record("two", 6, -.1), record("unknown", 2, null), record("older", 7, 50.0))
        val old = UsageRecord(now, "legacy", "Default", UsageTotals(50, 1))
        val rows = (sample + old).map { requireNotNull(UsageRecord.fromJson(it.toJson())) }
        val summary = UsageLedger.summarize(rows, now, java.time.ZoneOffset.UTC)
        assertEquals(3, summary.savingsRuns)
        assertEquals(2, summary.pricedRuns)
        assertEquals(.2, summary.estimatedSavingsCny, 1e-10)
        val usage = RunUsageAccumulator()
        assertFalse(usage.hasPriceableCounts())
        usage.accept(AgentEvent.UsageReceived(1, AgentTokenUsage(inputTokens = 10, stepCount = 1)))
        assertFalse(usage.hasPriceableCounts())
        usage.accept(AgentEvent.UsageReceived(2, AgentTokenUsage(inputTokens = 20, outputTokens = 0, stepCount = 2)))
        assertTrue(usage.hasPriceableCounts())
    }
}
