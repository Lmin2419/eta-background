package io.github.mangi.eta.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.DeviceModeScreens
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w250dp-h714dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MessageThumbnail38Test {
    @Test fun toneIgnoresTransparentPixelsAndSmallAccents() {
        val picture = Bitmap.createBitmap(7, 7, Bitmap.Config.ARGB_8888)
        assertNull(thumbnailTone(picture))
        for (x in 0..3) for (y in 0..3) picture.setPixel(x, y, android.graphics.Color.GREEN)
        picture.setPixel(3, 3, android.graphics.Color.RED)
        assertEquals(androidx.compose.ui.graphics.Color.Green, thumbnailTone(picture))
        val tiny = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        tiny.eraseColor(android.graphics.Color.BLUE)
        assertEquals(androidx.compose.ui.graphics.Color.Blue, thumbnailTone(tiny))
        tiny.recycle()
        assertNull(thumbnailTone(tiny))
    }

    @Test fun retryDoesNotMoveTheThumbnail() = exercise(dark = false, reduced = false)

    @Test fun darkReducedMotionStillRetries() = exercise(dark = true, reduced = true)

    private fun exercise(dark: Boolean, reduced: Boolean) {
        DeviceModeScreens.initEnvironment()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val failed = CompletableDeferred<String?>()
        val next = CompletableDeferred<String?>()
        val sources = mutableListOf<String>()
        val sizes = mutableListOf<IntSize>()
        val address = "dsh-image:sample"
        val loader: suspend (String) -> String? = { path ->
            sources += path
            if (sources.size == 1) failed.await() else next.await()
        }
        val panel = Stage3TestPanel(activity, dark = dark, blur = false, reduceMotion = reduced) {
            CompositionLocalProvider(LocalRemoteImageLoader provides loader) {
                MessageImageRow(listOf(address), "turn", Modifier.onSizeChanged { sizes += it }, 96.dp)
            }
        }
        fun waitFor(condition: () -> Boolean) {
            val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
            while (!condition() && System.nanoTime() < end) {
                panel.advance()
                Thread.sleep(8)
            }
            assertTrue(condition())
        }
        val retry = activity.getString(R.string.action_retry)
        fun retryNode() = panel.nodes().firstOrNull {
            it.config.getOrNull(SemanticsActions.OnClick)?.label == retry
        }
        try {
            panel.advance(8)
            val initial = sizes.first()
            assertTrue(initial.width > 0)
            assertEquals(initial.width, initial.height)
            assertNull(retryNode())
            failed.complete(null)
            waitFor { retryNode() != null }
            panel.advance(8)
            assertEquals(listOf(address), sources)
            panel.click(retryNode()!!)
            waitFor { sources.size == 2 }
            assertNull(retryNode())
            val png = ByteArrayOutputStream()
            val bitmap = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(android.graphics.Color.BLUE)
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, png))
            } finally { bitmap.recycle() }
            next.complete("data:image/png;base64," + Base64.encodeToString(png.toByteArray(), Base64.NO_WRAP))
            val description = activity.getString(R.string.chat_image_attachment)
            waitFor { panel.nodes().any { description in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() } }
            panel.advance(24)
            assertNull(retryNode())
            assertEquals(listOf(address, address), sources)
            assertTrue(sizes.all { it == initial })
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }
}
