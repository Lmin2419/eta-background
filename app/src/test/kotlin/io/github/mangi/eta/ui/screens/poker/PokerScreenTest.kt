package io.github.mangi.eta.ui.screens.poker

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.poker.Card
import io.github.mangi.eta.agent.poker.PokerDecision
import io.github.mangi.eta.agent.poker.PokerMove
import io.github.mangi.eta.agent.poker.PokerPhase
import io.github.mangi.eta.agent.poker.PokerScore
import io.github.mangi.eta.agent.poker.PokerState
import io.github.mangi.eta.agent.poker.PokerStep
import io.github.mangi.eta.agent.poker.PokerTable
import io.github.mangi.eta.agent.poker.PokerTrouble
import io.github.mangi.eta.ui.app.DeviceModeScreens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PokerScreenTest {
    private val app = RuntimeEnvironment.getApplication()
    private val events = mutableListOf<String>()

    private fun show(name: String, state: PokerState, installed: Boolean, check: (Set<String>, (String) -> Unit) -> Unit) {
        DeviceModeScreens.initEnvironment()
        DeviceModeScreens.capture("poker-$name", deviceMode = false, act = { panel ->
            panel.advance(20)
            fun texts(node: SemanticsNode) = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            check(panel.nodes().flatMap(::texts).toSet()) { text ->
                panel.click(panel.nodes().last { node -> texts(node).any { it == text } && node.boundsInRoot.width > 0f })
                panel.advance(5)
            }
        }) {
            PokerScreen(state, installed, { events += "start" }, { events += "stop" }, { events += "model $it" },
                { events += "download" }, { events += "permissions" }, { events += "back" })
        }
    }

    private fun Set<String>.has(id: Int, vararg values: Any) {
        val text = app.getString(id, *values)
        assertTrue("看不到「$text」：$this", any { it.contains(text) })
    }

    @Test fun beforeTheFirstGame() {
        show("idle", PokerState(), installed = false) { seen, tap ->
            seen.has(R.string.poker_idle)
            seen.has(R.string.poker_offline_note)
            tap(app.getString(R.string.poker_start))
            seen.has(R.string.poker_model_none)
            tap(app.getString(R.string.poker_game))
            tap(app.getString(R.string.poker_background))
        }
        assertEquals(listOf("start", "download", "permissions"), events)
    }

    @Test fun whilePlaying() {
        val table = PokerTable(Card.parse("As Kd"), Card.parse("2h 7c Kc"), true, null, null, null, null, 40, 80, 160, 5400, 3)
        val step = PokerStep(table, PokerDecision(PokerMove.RAISE, 0.71, 0.2, 80), null, 12, 14, 6, 190)
        val score = PokerScore(games = 1, hands = 12, decisions = 17, byModel = 15, startStack = 5000, stack = 5400, last = step, totalMs = 2040, slowestMs = 279)
        val picture = Bitmap.createBitmap(412, 916, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF14603C.toInt()) }
        show("playing", PokerState(PokerPhase.PLAYING, true, "some-model", score, picture = picture), installed = true) { seen, tap ->
            seen.has(R.string.poker_playing)
            seen.has(R.string.poker_hands_value, 12, 17)
            seen.has(R.string.poker_decided_value, 15, 2)
            seen.has(R.string.poker_model_note, "some-model")
            seen.has(R.string.poker_chips_value, 5000, 5400)
            seen.has(R.string.poker_speed_value, 120, 279, 12, 14, 6, 190)
            tap(app.getString(R.string.poker_model))
            tap(app.getString(R.string.poker_stop))
        }
        assertEquals(listOf("model false", "stop"), events)
    }

    /** 打不下去时留着最后看到的画面，好知道卡在哪一步。 */
    @Test fun keepsTheLastPictureWhenItGetsStuck() {
        val picture = Bitmap.createBitmap(412, 916, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF14603C.toInt()) }
        show("stuck", PokerState(trouble = PokerTrouble.LOST, picture = picture), installed = true) { seen, _ ->
            seen.has(R.string.poker_trouble_lost)
            seen.has(R.string.poker_picture_last)
        }
    }

    @Test fun saysWhyItStopped() = PokerTrouble.entries.forEach { trouble ->
        show("stopped-${trouble.name.lowercase()}", PokerState(trouble = trouble), installed = true) { seen, _ ->
            assertTrue(trouble.name, seen.none { it.contains(app.getString(R.string.poker_idle)) })
            seen.has(R.string.poker_start)
        }
    }
}
