package io.github.mangi.eta.agent.poker

import android.app.Application
import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.os.SystemClock
import android.util.Base64
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.ScreenLeaseRegistry
import io.github.mangi.eta.ui.MainActivity
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EnginePokerScreenTest {
    private val context = RuntimeEnvironment.getApplication()
    private val leases = ScreenLeaseRegistry()
    private val closed = CountDownLatch(1)
    private val asked = mutableListOf<Pair<String, JSONObject>>()
    private var answer: (String, JSONObject) -> JSONObject = { _, _ -> ok() }

    private fun ok() = JSONObject().put("ok", true)
    private fun no(code: String) = JSONObject().put("ok", false).put("code", code)

    private fun open(id: String = "poker:test") = EnginePokerScreen.open(context, id,
        { command, arguments -> asked += command to arguments; answer(command, arguments) }, leases) { closed.countDown(); true }

    private fun trouble(block: () -> Unit): PokerTrouble? {
        try { block() } catch (stopped: PokerStopped) { return stopped.trouble }
        fail("应当停下")
        return null
    }

    @Test fun cutsTheNetworkBeforeOpeningTheGame() {
        open().close()
        val (command, request) = asked.single()
        assertEquals("launch", command)
        assertTrue(request.getBoolean("offline"))
        assertEquals(listOf(PokerSession.GAME, "portrait", 824, 1832, 320),
            listOf("component", "orientation", "width", "height", "density").map { request.get(it) })
        assertTrue(closed.await(5, TimeUnit.SECONDS))
    }

    /** 系统没有按应用断网的开关：手机还有网就不打，整机没网才接着开。 */
    @Test fun neverOpensTheGameWhileItCouldBeOnline() {
        answer = { command, arguments -> if (command == "launch" && arguments.optBoolean("offline")) no("OFFLINE_UNAVAILABLE") else ok() }
        assertEquals(PokerTrouble.NETWORK, trouble { open() })
        assertEquals(1, asked.size)
        assertTrue(closed.await(5, TimeUnit.SECONDS))

        asked.clear()
        val network = context.getSystemService(ConnectivityManager::class.java)
        shadowOf(network).setDefaultNetworkActive(false)
        shadowOf(network).setActiveNetworkInfo(null)
        val screen = open("poker:airplane")
        assertEquals(listOf(true, false), asked.map { it.second.optBoolean("offline") })
        assertTrue(screen.offline())
        screen.close()
    }

    @Test fun readsPixelsAndSkipsUnchangedFrames() {
        val picture = Bitmap.createBitmap(824, 1832, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF20A040.toInt()) }
        val jpeg = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
        answer = { command, arguments ->
            if (command == "shot" && arguments.getString("since") == "f1") ok().put("unchanged", true)
            else ok().put("image", Base64.encodeToString(jpeg, Base64.NO_WRAP)).put("frameId", "f1")
        }
        val screen = open()
        val shown = mutableListOf<Bitmap>()
        screen.onPicture = { shown += it }
        val frame = screen.look()!!
        assertEquals(listOf(824, 1832), listOf(frame.width, frame.height))
        assertEquals(2f, frame.scale)
        assertTrue(frame.green(400, 900) in 150..170 && frame.red(400, 900) in 25..40)
        // 页面拿到的是缩小一半的图；画面停住时，最后一张也要送到。
        SystemClock.setCurrentTimeMillis(SystemClock.elapsedRealtime() + 1_000)
        assertNull(screen.look())
        assertEquals(listOf(412 to 916), shown.map { it.width to it.height })
        screen.close()
    }

    /** 给了弃牌按钮就告诉引擎看哪个点；引擎说没亮就当没有新画面，之后还能要到同一帧。 */
    @Test fun asksOnlyWhetherTheFoldButtonIsLit() {
        val screen = open()
        answer = { _, _ -> ok().put("dark", true) }
        assertNull(screen.look(PokerPicture().fold))
        val request = asked.last().second
        assertEquals(listOf(33, 1732, 150), listOf("lampX", "lampY", "lampRed").map { request.getInt(it) })
        assertNull(screen.look())
        assertFalse(asked.last().second.has("lampRed"))
        assertEquals("", asked.last().second.getString("since"))
        screen.close()
    }

    @Test fun stopsWhenTheUserTakesTheGameBack() {
        val screen = open()
        answer = { _, _ -> no("APP_TAKEN_OVER") }
        assertEquals(PokerTrouble.TAKEN_OVER, trouble { screen.tap(1, 1) })
        screen.close()
    }

    @Test fun oneMissedFrameIsNotTheEnd() {
        val screen = open()
        answer = { _, _ -> no("NO_FRAME") }
        assertNull(screen.look())
        answer = { _, _ -> ok().put("offline", false) }
        assertFalse(screen.offline())
        screen.close()
    }

    @Test fun waitsInsteadOfClosingAGameThatIsSlow() {
        val screen = open()
        answer = { _, _ -> no("NOT_FOUND") }
        repeat(80) { screen.unblock() } // 没有弹窗是常事，不算读不到画面。
        assertEquals("click2" to "android:id/aerr_wait", asked.last().let { it.first to it.second.getString("viewId") })
        assertNull(screen.look())
        screen.close()
    }

    @Test fun reportsWhyTheGameDidNotOpen() {
        answer = { _, _ -> no("APP_BUSY") }
        assertEquals(PokerTrouble.BUSY, trouble { open() })
        answer = { _, _ -> no("LAUNCH_FAILED") }
        assertEquals(PokerTrouble.NO_BACKGROUND, trouble { open("poker:again") })
    }

    @Test fun theNotificationOpensThePageAndCanStop() {
        val shown = PokerService.notification(context, PokerScore(hands = 12, stack = 5400))
        assertEquals(context.getString(R.string.poker_notice_text, 12, 5400), shown.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(MainActivity.ACTION_OPEN_POKER, shadowOf(shown.contentIntent).savedIntent.action)
        assertEquals(PokerService.ACTION_STOP, shadowOf(shown.actions.single().actionIntent).savedIntent.action)
    }

    @Test fun startingWithoutTheGameSaysSoAndTheStyleIsRemembered() {
        PokerSession.start(context)
        assertEquals(PokerTrouble.NOT_INSTALLED, PokerSession.state.value.trouble)
        assertEquals(PokerPhase.IDLE, PokerSession.state.value.phase)
        assertNull(shadowOf(context).nextStartedService)
        PokerSession.choose(context, PokerStyle.AGGRESSIVE)
        assertEquals("AGGRESSIVE", context.getSharedPreferences("eta_poker", Context.MODE_PRIVATE).getString("style", null))
        PokerSession.choose(context, PokerStyle.BALANCED)
    }
}
