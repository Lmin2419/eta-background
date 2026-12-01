package io.github.mangi.eta.agent.voice

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import io.github.mangi.eta.agent.overlay.AgentOverlayEndPulse
import io.github.mangi.eta.agent.overlay.AgentOverlayGlow
import io.github.mangi.eta.agent.overlay.AgentOverlayState
import io.github.mangi.eta.agent.overlay.GlowPresence
import io.github.mangi.eta.agent.overlay.ScreenCornerRadii
import io.github.mangi.eta.data.model.AppearanceGlowIntensity
import io.github.mangi.eta.data.model.AppearanceGlowPalette
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.app.AgentAppTheme
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaGlow
import io.github.mangi.eta.ui.theme.EtaGlowPalettes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveAssistantGlowTest {
    @Test fun powerAssistantRepaintsInPlace() = checkOpenWindow {
        EtaAssistantEdgeGlow(active = true, onEntranceFinished = {})
    }

    @Test fun microphoneWaveRepaintsInPlace() = checkOpenWindow {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EtaAssistantWave(active = true, level = { 0.8f }, modifier = Modifier.size(80.dp), ring = true)
        }
    }

    @Test fun screenEdgeRepaintsInPlace() = checkOverlay(GlowPresence.EDGE)
    @Test fun cameraRingRepaintsInPlace() = checkOverlay(GlowPresence.CAMERA)
    @Test fun topBarRepaintsInPlace() = checkOverlay(GlowPresence.TOP_BAR)

    @Test fun completionFlashRepaintsDuringTheSamePulse() = checkOpenWindow(initialFrames = 9, finalFrames = 1) {
        AgentOverlayEndPulse(ScreenCornerRadii(24f, 24f, 24f, 24f), AppearanceGlowIntensity.STANDARD) {}
    }

    private fun checkOverlay(presence: GlowPresence) = checkOpenWindow {
        AgentOverlayGlow(AgentOverlayState(), ScreenCornerRadii(24f, 24f, 24f, 24f), presence = presence)
    }

    private fun checkOpenWindow(initialFrames: Int = 90, finalFrames: Int = 5, content: @Composable () -> Unit) {
        DeviceModeScreens.initEnvironment()
        val original = runBlocking { AppearanceSettingsRepository.settings() }
        val originalStops = EtaGlow.stops
        val originalRenderMode = System.getProperty("robolectric.pixelCopyRenderMode")
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val window = controller.get().window
        var panel: Stage3TestPanel? = null
        try {
            System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
            runBlocking { AppearanceSettingsRepository.update(original.copy(glowPalette = AppearanceGlowPalette.CORAL)) }
            val mounted = Stage3TestPanel(controller.get(), blur = false) {
                val appearance by AppearanceSettingsRepository.settingsFlow().collectAsState(initial = AppearanceSettings())
                AgentAppTheme(appearance, applyInterfaceScale = false, couiOverlayHost = false) {
                    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                        content()
                    }
                }
            }
            panel = mounted
            mounted.advance(initialFrames)
            val coral = colorBalance(window)
            assertTrue("coral glow should contain more red than blue: $coral", coral > 100)
            runBlocking { AppearanceSettingsRepository.update { it.copy(glowPalette = AppearanceGlowPalette.OCEAN) } }
            val until = System.nanoTime() + 5_000_000_000L
            while (EtaGlow.stops != EtaGlowPalettes.OCEAN && System.nanoTime() < until) mounted.advance(2)
            assertEquals(EtaGlowPalettes.OCEAN, EtaGlow.stops)
            mounted.advance(finalFrames)
            val ocean = colorBalance(window)
            assertTrue("same window should now contain more blue than red: $ocean", ocean < -100)
        } finally {
            panel?.close()
            controller.pause().stop().destroy()
            runBlocking { AppearanceSettingsRepository.update(original) }
            EtaGlow.set(originalStops)
            if (originalRenderMode == null) System.clearProperty("robolectric.pixelCopyRenderMode")
            else System.setProperty("robolectric.pixelCopyRenderMode", originalRenderMode)
        }
    }

    private fun colorBalance(window: Window): Int {
        val decor = window.decorView
        val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        try {
            var result = -1
            PixelCopy.request(window, bitmap, { result = it }, Handler(Looper.getMainLooper()))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(PixelCopy.SUCCESS, result)
            var balance = 0
            for (y in 0 until bitmap.height step 2) {
                for (x in 0 until bitmap.width step 2) {
                    val pixel = bitmap.getPixel(x, y)
                    val delta = Color.red(pixel) - Color.blue(pixel)
                    if (delta > 12) balance++ else if (delta < -12) balance--
                }
            }
            return balance
        } finally {
            bitmap.recycle()
        }
    }
}
