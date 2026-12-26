package io.github.mangi.eta.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** 投影换成小图拉伸：看起来要和原来的一样，但不再按卡片大小各存一张。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EtaDropShadowTest {
    private fun render(width: Dp, height: Dp, shadow: Modifier): IntArray {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        val panel = Stage3TestPanel(activity) { Box(Modifier.padding(40.dp).size(width, height).then(shadow)) }
        panel.advance(3)
        val bitmap = panel.bitmap()
        panel.draw(bitmap)
        panel.close()
        return IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
    }

    @Test fun looksTheSameAsBefore() {
        val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        val cases = listOf<Triple<Dp, Dp, Shape>>(
            Triple(300.dp, 420.dp, EtaShapes.radiusLg), Triple(120.dp, 36.dp, EtaShapes.radiusFull),
            Triple(28.dp, 28.dp, EtaShapes.radiusFull), Triple(300.dp, 200.dp, sheet), Triple(200.dp, 60.dp, androidx.compose.ui.graphics.RectangleShape),
        )
        for ((width, height, shape) in cases) for (blur in listOf(2.dp, 16.dp)) {
            val ink = Color.Black.copy(alpha = .3f)
            val before = render(width, height, Modifier.dropShadow(shape, Shadow(blur, ink, offset = DpOffset(0.dp, 6.dp))))
            val after = render(width, height, Modifier.etaDropShadow(shape, blur, ink, 6.dp))
            val worst = before.indices.maxOf { abs((before[it] and 0xff) - (after[it] and 0xff)) }
            assertTrue("$width × $height 模糊 $blur 差了 $worst", worst <= 3)
            assertTrue("要真的画了东西", after.any { (it and 0xff) < 200 })
        }
    }

    @Test fun cardsOfEverySizeShareOneSmallImage() {
        val density = Density(3f)
        fun stamp(width: Float, height: Float) = ShadowStamp.of(
            EtaShapes.radiusLg.createOutline(Size(width, height), LayoutDirection.Ltr, density), width.toInt(), height.toInt(), 6f)
        val first = stamp(1200f, 1800f)
        for (height in 300..1800 step 100) assertSame(first, stamp(1100f, height.toFloat()))
        assertTrue("小图不该跟着卡片变大：${first.bitmap.byteCount}", first.bitmap.byteCount < 40_000)
        // 画出来不能有拼缝：正中一行从左边到右边颜色一致。
        val canvas = Bitmap.createBitmap(1200, 1800, Bitmap.Config.ARGB_8888)
        first.draw(Canvas(canvas), 1200, 1800, 0, Paint().apply { color = 0x40000000 })
        assertTrue((60 until 1140).all { canvas.getPixel(it, 900) == canvas.getPixel(600, 900) })
    }
}
