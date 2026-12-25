package io.github.mangi.eta.agent.accessibility

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Offline observation of the existing gate's timing branches with a scripted monotonic clock.
 * The synthetic event markers have no app, screen, gesture, task or model behind them.
 * A returned wait duration does NOT establish that a later event cannot occur.
 */
class UiSettleSynthetic39Test {
    private data class Sample(
        val name: String,
        val profileName: String,
        val profile: UiSettleProfile,
        val eventTimes: List<Long>,
        val ticks: List<Long>,
        val expectedMs: Long,
        val beforeStart: Long? = null,
        val interrupted: Boolean = false,
    )

    @Test
    fun syntheticClockExposesExistingDeadlinesAndLateChangeLimitsWithoutChangingControl() {
        val tap = UiSettleProfile.TAP
        val swipe = UiSettleProfile.SWIPE
        val input = UiSettleProfile.INPUT
        val default = UiSettleProfile.DEFAULT
        // First tick begins awaitSettled. Remaining ticks model the times at which it
        // reads the clock; no scheduled real event, action, UI or clock sleep is inferred.
        val samples = listOf(
            Sample("tap_no_event", "tap", tap, emptyList(), listOf(0, 0, 180), 180),
            Sample("default_no_event", "default", default, emptyList(), listOf(0, 0, 160), 160),
            Sample("tap_event_80", "tap", tap, listOf(80), listOf(0, 80, 190), 190),
            Sample("swipe_event_80", "swipe", swipe, listOf(80), listOf(0, 80, 220), 220),
            Sample("input_event_80", "input", input, listOf(80), listOf(0, 80, 180), 180),
            Sample("tap_event_170", "tap", tap, listOf(170), listOf(0, 170, 280), 280),
            Sample("tap_late_230", "tap", tap, listOf(230), listOf(0, 0, 180), 180),
            Sample("tap_late_400", "tap", tap, listOf(400), listOf(0, 0, 180), 180),
            Sample("swipe_late_550", "swipe", swipe, listOf(550), listOf(0, 0, 260), 260),
            Sample("tap_late_900", "tap", tap, listOf(900), listOf(0, 0, 180), 180),
            Sample("default_late_3000", "default", default, listOf(3000), listOf(0, 0, 160), 160),
            Sample("tap_jitter", "tap", tap, listOf(80, 140, 200, 250), listOf(0, 80, 140, 200, 250, 360), 360),
            Sample("tap_animation_900", "tap", tap, listOf(80, 160, 240, 320, 400, 480, 560, 640, 720, 800, 900),
                listOf(0, 80, 160, 240, 320, 400, 480), 480),
            Sample("input_animation_900", "input", input, listOf(80, 160, 240, 320, 400, 480, 900),
                listOf(0, 80, 160, 240, 320, 400, 420), 420),
            Sample("old_event_ignored", "tap", tap, listOf(-250), listOf(0, 0, 180), 180, beforeStart = -250),
            Sample("recent_event", "tap", tap, listOf(-40), listOf(0, 0, 70), 70, beforeStart = -40),
            Sample("tap_cancelled", "tap", tap, listOf(80, 900), listOf(0, 0), 0, interrupted = true),
        )
        val csv = File("build/reports/settle39/synthetic-clock.csv")
        check(csv.parentFile.isDirectory || csv.parentFile.mkdirs())
        csv.writeText("case,profile,min_ms,first_event_wait_ms,quiet_ms,max_ms,fixture_events_ms,clock_reads_ms," +
            "observed_gate_ms,expected_gate_ms,fixed_explicit_wait_reference_ms,fixture_future_event_after_gate," +
            "fixture_future_event_after_fixed_reference,interrupted\n")
        for (sample in samples) {
            // UiSettleGate itself is unchanged; its public clock callback records only
            // synthetic timestamps. Condition.await still uses its original real wait
            // internally, so the resulting fake-clock elapsed is NOT a wall-clock measure.
            val start = 10_000L
            var cursor = 0
            var previous = -1L
            val reads = mutableListOf<Long>()
            lateinit var gate: UiSettleGate
            gate = UiSettleGate {
                val tick = sample.ticks.getOrElse(cursor++) { sample.ticks.last() }
                reads += tick
                check(tick >= previous)
                if (tick > previous && tick in sample.eventTimes && tick >= 0) {
                    gate.recordActivity(start + tick)
                }
                previous = tick
                start + tick
            }
            val anchor = gate.currentSequence()
            sample.beforeStart?.let { gate.recordActivity(start + it) }
            val actual: Long
            if (sample.interrupted) Thread.currentThread().interrupt()
            try {
                actual = gate.awaitSettled(anchor, sample.profile)
                assertEquals(sample.name, sample.interrupted, Thread.currentThread().isInterrupted)
            } finally {
                if (sample.interrupted) Thread.interrupted()
            }
            // Keep every observed sample, even when an assertion fails. No fixture data
            // besides exact synthetic numeric event times and fixed labels is exported.
            val future = sample.eventTimes.any { it > actual }
            val fixedReference = if (sample.interrupted) "" else "1000"
            val futureFixed = if (sample.interrupted) "" else sample.eventTimes.any { it > 1000 }.toString()
            csv.appendText(listOf(sample.name, sample.profileName, sample.profile.minWaitMs,
                sample.profile.firstEventWaitMs, sample.profile.quietWindowMs, sample.profile.maxWaitMs,
                sample.eventTimes.joinToString(";"), reads.joinToString(";"), actual, sample.expectedMs,
                fixedReference, future, futureFixed, sample.interrupted).joinToString(",") + "\n")
            assertEquals(sample.name, sample.expectedMs, actual)
            assertTrue("Every planned clock tick is consumed: " + sample.name, cursor >= sample.ticks.size)
        }
        assertEquals(18, csv.readLines().size)
    }
}
