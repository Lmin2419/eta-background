package io.github.mangi.eta.ui.screens.desktop

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopBridgeClient
import io.github.mangi.eta.agent.remote.DesktopSessionsState
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.ui.components.Stage3TestPanel
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h760dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesktopTip37Test {
    @Test fun tipIsBelowToolbarAndCanCollapse() {
        SettingsDataStore.init(RuntimeEnvironment.getApplication())
        for (dark in listOf(false, true)) {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val shown = mutableStateOf(true)
            val panel = Stage3TestPanel(host.get(), dark, reduceMotion = false) {
                DesktopSessionsContent(true, DesktopBridgeClient.State.Connected("DSH", "0.9.0", 42),
                    DesktopSessionsState(), emptyList(), false, {}, {}, {}, {}, {},
                    firstVisit = shown.value, onDismissTip = { shown.value = false }, upgradeSchedule = true)
            }
            try {
                panel.advance(32)
                val text = host.get().getString(R.string.hig_desktop_tip)
                val action = host.get().getString(R.string.desktop_new_session)
                val row = panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }
                val button = panel.nodes().first { action in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
                assertTrue(button.boundsInRoot.bottom <= row.boundsInRoot.top)
                val frame = panel.bitmap()
                val sheet = Bitmap.createBitmap(frame.width * 4, frame.height * 3, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(sheet)
                repeat(12) { index ->
                    if (index == 1) shown.value = false
                    panel.advance(3)
                    frame.eraseColor(if (dark) 0xff171717.toInt() else 0xfffaf9f7.toInt())
                    panel.draw(frame)
                    canvas.drawBitmap(frame, (index % 4 * frame.width).toFloat(), (index / 4 * frame.height).toFloat(), null)
                }
                val file = File("build/reports/eta-stage3/motion/37-8-tip-$dark.png")
                file.parentFile.mkdirs()
                file.outputStream().use { assertTrue(sheet.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                sheet.recycle()
                frame.recycle()
            } finally { panel.close(); host.pause().stop().destroy() }
        }
    }
}
