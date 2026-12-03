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
    @Test fun ratesParseOnlyFiniteBoundedDecimals() {
        assertEquals(SavingsRates(2.0, 0.5), SavingsRates.parse("2", ".5"))
        assertNull(SavingsRates.parse("-1", "1"))
        assertNull(SavingsRates.parse("1e3", "1"))
        assertNull(SavingsRates.parse("2000000", "1"))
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
