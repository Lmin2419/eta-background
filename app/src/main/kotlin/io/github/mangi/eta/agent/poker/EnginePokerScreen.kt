package io.github.mangi.eta.agent.poker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Base64
import androidx.core.graphics.scale
import com.eta.shadow.ShadowTools
import io.github.mangi.eta.agent.runtime.BackgroundScreenTools
import io.github.mangi.eta.agent.runtime.ScreenLeaseRegistry
import java.util.UUID
import kotlin.concurrent.thread
import org.json.JSONObject

/** 德州模式用的那块后台屏：开着 PokerTH，尺寸固定，开之前先断掉它的网。 */
internal class EnginePokerScreen private constructor(
    private val context: Context,
    private val id: String,
    private val engine: (String, JSONObject) -> JSONObject,
    private val leases: ScreenLeaseRegistry,
    private val finish: () -> Boolean,
) : PokerScreen, AutoCloseable {
    /** 真：引擎断了这款游戏自己的网；假：靠整机没网。 */
    private var cutByEngine = true
    private var frameId = ""

    /** 给页面看的小图，一秒最多两张；只在内存里，不落盘。 */
    var onPicture: (Bitmap) -> Unit = {}
    private var waiting: Bitmap? = null
    /** 一帧六兆，反复用同一块；上一帧这时已经没人看了。 */
    private var pixels = IntArray(0)
    private val desk = TableFrame.Desk()
    private var sharedAt = 0L

    private fun share() {
        val picture = waiting ?: return
        val now = SystemClock.elapsedRealtime()
        if (now - sharedAt < SHARE_MS) return
        sharedAt = now
        waiting = null
        onPicture(picture.scale(picture.width / 2, picture.height / 2))
        picture.recycle()
    }

    override fun look(fold: TableBox?): TableFrame? {
        share()
        val request = JSONObject().put("inline", true).put("scale", 1.0).put("format", "jpeg").put("quality", 92).put("since", frameId)
        fold?.let(PokerTableReader::lamp)?.let { request.put("lampX", it.x).put("lampY", it.y).put("lampRed", it.red) }
        val shot = ask("shot", request)
        if (shot == null || shot.optBoolean("unchanged") || shot.optBoolean("dark")) return null
        val bytes = Base64.decode(shot.getString("image"), Base64.DEFAULT)
        val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
            ?: return null
        frameId = shot.optString("frameId")
        if (pixels.size != picture.width * picture.height) pixels = IntArray(picture.width * picture.height)
        picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
        val frame = TableFrame(picture.width, picture.height, DENSITY / 160f, pixels, desk)
        waiting?.recycle()
        waiting = picture
        return frame
    }

    override fun tap(x: Int, y: Int) { ask("quicktap", JSONObject().put("x", x).put("y", y)) }

    override fun offline(): Boolean =
        if (cutByEngine) ask("offline_state", JSONObject())?.optBoolean("offline") ?: true
        else PokerSession.phoneOffline(context)

    /** 手机太忙时系统会弹「没有响应」，把牌桌盖住。按控件编号找「等待」，不分语言；没有弹窗就什么都不点。 */
    override fun unblock() {
        runCatching { engine("click2", JSONObject().put("viewId", "android:id/aerr_wait").put("exact", true)) }
    }

    private var missing = 0

    /** 一问一答。暂时没画面返回 null；连着很多次都没有，或者屏被收走，就停下。 */
    private fun ask(command: String, arguments: JSONObject): JSONObject? {
        val reply = engine(command, arguments)
        if (reply.optBoolean("ok")) { missing = 0; return reply }
        when (val code = reply.optString("code")) {
            "APP_TAKEN_OVER", "NO_SESSION", "SESSION_CLOSED", "STALE_SCREEN", "NO_TASK_ON_DISPLAY" -> throw PokerStopped(PokerTrouble.TAKEN_OVER, code)
            else -> if (++missing > 60) throw PokerStopped(PokerTrouble.NO_PICTURE, reply.optString("message").ifEmpty { code })
        }
        Thread.sleep(100)
        return null
    }

    /** 引擎收掉屏之后会自己恢复这款游戏的网；没收成就一直重试，收成之前不让别的任务用它。 */
    override fun close() {
        thread(name = "eta-poker-close", isDaemon = true) {
            var wait = 200L
            while (!runCatching(finish).getOrDefault(false) && wait < 60_000) { Thread.sleep(wait); wait *= 2 }
            leases.release(id)
        }
    }

    private fun launch() {
        val request = JSONObject().put("component", PokerSession.GAME).put("orientation", "portrait")
            .put("width", WIDTH).put("height", HEIGHT).put("density", DENSITY)
        var reply = engine("launch", JSONObject(request.toString()).put("offline", true))
        if (reply.optString("code") == "OFFLINE_UNAVAILABLE") {
            // 这台手机没有按应用断网的开关：只有整机没网时才接着开。
            if (!PokerSession.phoneOffline(context)) throw PokerStopped(PokerTrouble.NETWORK)
            cutByEngine = false
            reply = engine("launch", request)
        }
        if (reply.optBoolean("ok")) return
        throw PokerStopped(if (reply.optString("code") == "APP_BUSY") PokerTrouble.BUSY else PokerTrouble.NO_BACKGROUND,
            reply.optString("error").ifEmpty { reply.optString("code") })
    }

    companion object {
        /** 412×916 的手机大小：牌桌排版和普通手机一样，图又小，一帧传得快。 */
        const val WIDTH = 824
        const val HEIGHT = 1832
        const val DENSITY = 320
        private const val SHARE_MS = 500L

        fun open(context: Context): EnginePokerScreen {
            val id = "poker:${UUID.randomUUID()}"
            val tools = ShadowTools(id)
            return open(context, id, tools::direct, BackgroundScreenTools.sharedLeases) { tools.closeSession(false) }
        }

        internal fun open(context: Context, id: String, engine: (String, JSONObject) -> JSONObject,
            leases: ScreenLeaseRegistry, finish: () -> Boolean): EnginePokerScreen {
            var tries = 0
            // 聊天任务正用着这款游戏时不抢。
            leases.acquire(id, PokerSession.GAME, { if (++tries > 40) throw PokerStopped(PokerTrouble.BUSY) })
            val screen = EnginePokerScreen(context, id, engine, leases, finish)
            try { screen.launch() } catch (failure: Exception) { screen.close(); throw failure }
            return screen
        }
    }
}
