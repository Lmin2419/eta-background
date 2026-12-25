package io.github.mangi.eta.agent.operate

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.util.Base64
import io.github.mangi.eta.agent.media.AgentImageCodec
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentRunCancelledException
import java.io.ByteArrayOutputStream
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 33 号方案第 4 节：没有节点树的应用只能看截图。节点能告诉我们「点了有没有反应、是不是换了一屏」，
 * 截图要自己比：缩成 [WIDTH] 宽的灰度图，分成一格一格，看哪些格里的笔画变了。
 */
internal object ScreenPicture {
    private const val WIDTH = 270
    private const val CELL = 15
    /** 最上面这一截是状态栏（约 4%）：时间、信号自己会变，不算。 */
    private const val STATUS = 0.04f
    /** 一个点亮度差这么多才算变了；一格里至少这么多点变了才算这格变了（压缩噪点、光标闪不算）。 */
    private const val INK = 48
    private const val POINTS = 5
    private const val SEND_EDGE = 1_280
    private const val SEND_QUALITY = 75
    /** 报的位置刚好压在边上，算在屏幕里。 */
    private const val EDGE = 8

    class Picture(val width: Int, val height: Int, private val gray: IntArray) {
        fun at(x: Int, y: Int): Int = gray[y * width + x]
        /** 粗略认是不是同一屏：分成 6×12 块，每块亮度分四档。 */
        val place: Int by lazy {
            val sums = LongArray(72)
            val counts = IntArray(72)
            for (y in 0 until height) for (x in 0 until width) {
                val block = y * 12 / height * 6 + x * 6 / width
                sums[block] += at(x, y).toLong()
                counts[block]++
            }
            sums.indices.map { if (counts[it] == 0) 0 else (sums[it] / counts[it] / 64).toInt() }.hashCode()
        }
    }

    /** [cells]：变了几格；[share]：有内容的格子里变了多少（0–1）。 */
    class Change(val cells: Int, val share: Float) {
        val none: Boolean get() = cells == 0
        /** 换了一屏、滑动过、弹了对话框（底下变暗）：原来看的位置不能再用。 */
        val moved: Boolean get() = share > 0.4f
    }

    /** 图读不出为 null。 */
    fun of(image: AgentModelClient.ModelImage): Picture? = runCatching {
        val source = decode(image, target = WIDTH * 2) ?: return null
        val height = (source.height.toLong() * WIDTH / source.width).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(source, WIDTH, height, true)
        val pixels = IntArray(WIDTH * height).also { small.getPixels(it, 0, WIDTH, 0, 0, WIDTH, height) }
        if (small !== source) small.recycle()
        source.recycle()
        Picture(WIDTH, height, IntArray(pixels.size) { i ->
            val color = pixels[i]
            ((color shr 16 and 0xff) * 3 + (color shr 8 and 0xff) * 6 + (color and 0xff)) / 10
        })
    }.getOrNull()

    /** 两屏差多少；有一张读不出为 null，大小不一样（转屏）算全变了。 */
    fun compare(before: Picture?, after: Picture?): Change? {
        if (before == null || after == null) return null
        if (before.width != after.width || before.height != after.height) return Change(Int.MAX_VALUE, 1f)
        var changed = 0
        var filled = 0
        var top = (before.height * STATUS).toInt()
        while (top < before.height) {
            for (left in 0 until before.width step CELL) {
                var points = 0
                var low1 = 255; var high1 = 0; var low2 = 255; var high2 = 0
                for (y in top until minOf(top + CELL, before.height)) for (x in left until minOf(left + CELL, before.width)) {
                    val a = before.at(x, y)
                    val b = after.at(x, y)
                    if (abs(a - b) > INK) points++
                    if (a < low1) low1 = a; if (a > high1) high1 = a
                    if (b < low2) low2 = b; if (b > high2) high2 = b
                }
                if (points >= POINTS) changed++
                if (points >= POINTS || high1 - low1 > INK || high2 - low2 > INK) filled++
            }
            top += CELL
        }
        return Change(changed, if (filled == 0) 0f else changed / filled.toFloat())
    }

    /** 发给模型的图，和它上面的位置怎么换回屏幕：都是 0–999，屏幕的横竖 = 图上的 × [across]、[down]。 */
    class Sent(val image: AgentModelClient.ModelImage, val across: Float = 1f, val down: Float = 1f) {
        /** 屏幕上的位置；落在补出来的黑边里为 null。 */
        fun toScreen(x: Int, y: Int): Pair<Int, Int>? {
            val left = (x * across).roundToInt()
            val top = (y * down).roundToInt()
            return if (left > 999 + EDGE || top > 999 + EDGE) null else left.coerceAtMost(999) to top.coerceAtMost(999)
        }
    }

    /**
     * 长边缩到 [SEND_EDGE]，右边或下边补黑成正方形，转成 JPEG，几十到一百多 KB。
     * 补成正方形是量出来的：细长的截图直接给，模型报的竖向位置会按比例偏掉。
     */
    fun light(image: AgentModelClient.ModelImage): Sent = runCatching {
        val source = decode(image, target = SEND_EDGE) ?: return Sent(image)
        val scale = SEND_EDGE.toFloat() / maxOf(source.width, source.height)
        val small = if (scale < 1f) Bitmap.createScaledBitmap(source, (source.width * scale).roundToInt().coerceAtLeast(1),
            (source.height * scale).roundToInt().coerceAtLeast(1), true) else source
        val side = maxOf(small.width, small.height)
        val square = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        Canvas(square).apply { drawColor(Color.BLACK); drawBitmap(small, 0f, 0f, null) }
        val across = side / small.width.toFloat()
        val down = side / small.height.toFloat()
        val bytes = ByteArrayOutputStream().also { square.compress(Bitmap.CompressFormat.JPEG, SEND_QUALITY, it) }.toByteArray()
        square.recycle()
        if (small !== source) small.recycle()
        source.recycle()
        Sent(AgentImageCodec.fromScreenBytes(bytes, image.source, "image/jpeg"), across, down)
    }.getOrDefault(Sent(image))

    /**
     * 给看不到图的主模型：让看图的模型把截图读成文字和位置（位置换成屏幕上的）。读不出就直说，免得它猜着点。
     */
    fun inWords(image: AgentModelClient.ModelImage, ask: (system: String, user: String, images: List<AgentModelClient.ModelImage>) -> String): JSONObject {
        val sent = light(image)
        val reading = try {
            ScreenAsk.reading(ask(ScreenAsk.READ, "就是后面这张截图。", listOf(sent.image)))
        } catch (cancelled: AgentRunCancelledException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return JSONObject().put("ok", false).put("note", "这一屏只有截图，你看不到，也没读出文字。不要猜位置点：用 observe_screen 再看一次，或者用 operate_screen 接着做")
        return JSONObject().put("page", reading.page)
            .put("items", JSONArray().also { list ->
                reading.items.forEach { item ->
                    sent.toScreen(item.x, item.y)?.let { (x, y) -> list.put(JSONObject().put("name", item.name).put("x", x).put("y", y)) }
                }
            })
            .put("note", "这一屏读不出节点，这是看图模型替你从截图读的。要点就用 tap，coordinate_space=normalized，x、y、name 照抄；想知道点完的样子就 observe_screen")
    }

    /** 解码到短边不小于 [target] 的一半左右，够用就行。 */
    internal fun decode(image: AgentModelClient.ModelImage, target: Int): Bitmap? {
        val encoded = image.reference.substringAfter(";base64,", "").ifEmpty { return null }
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target / 2 && maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
