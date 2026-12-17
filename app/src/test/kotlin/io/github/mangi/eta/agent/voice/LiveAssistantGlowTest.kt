package io.github.mangi.eta.agent.voice

import android.app.Application
import android.content.ComponentName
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import io.github.mangi.eta.agent.overlay.AgentOverlayEndPulse
import io.github.mangi.eta.agent.overlay.AgentOverlayGlow
import io.github.mangi.eta.agent.overlay.AgentOverlayState
import io.github.mangi.eta.agent.overlay.ScreenCornerRadii
import io.github.mangi.eta.data.model.AppearanceGlowIntensity
import io.github.mangi.eta.data.model.AppearanceGlowShape
import io.github.mangi.eta.data.model.AppearanceGlowPalette
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.app.AgentAppTheme
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaGlow
import io.github.mangi.eta.ui.theme.EtaGlowPalettes
import io.github.mangi.eta.ui.theme.GlowStops
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
    @Test fun assistantEntranceHandsOffToTheMainProcessRenderer() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        fun processOf(service: Class<*>) = context.packageManager
            .getServiceInfo(ComponentName(context, service), 0).processName
        assertEquals(context.packageName + ":voice", processOf(EtaVoiceInteractionService::class.java))
        // 主进程名就是包名（Robolectric 在 <application> 带 meta-data 时 applicationInfo.processName 为 null）。
        assertEquals(context.packageName, processOf(EtaAssistantOverlayService::class.java))
    }

    @Test fun powerAssistantRepaintsInPlace() = checkOpenWindow(shot = "power") {
        EtaAssistantEdgeGlow(active = true, onEntranceFinished = {})
    }

    @Test fun microphoneWaveRepaintsInPlace() = checkOpenWindow(shot = "wave") {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EtaAssistantWave(active = true, level = { 0.8f }, modifier = Modifier.size(80.dp), ring = true)
        }
    }

    @Test fun screenEdgeRepaintsInPlace() = checkOverlay("edge", 24f, false)
    @Test fun squareScreenEdgeRepaintsInPlace() = checkOverlay("square-edge", 0f, false)
    @Test fun roundedScreenEdgeRepaintsAfterStartSweep() = checkOverlay("start-edge", 50f, true)

    @Test fun completionFlashRepaintsDuringTheSamePulse() = checkOpenWindow(shot = "completion", initialFrames = 9, finalFrames = 1) {
        AgentOverlayEndPulse(ScreenCornerRadii(24f, 24f, 24f, 24f), AppearanceGlowIntensity.STANDARD) {}
    }

    // 2026121702：顶部光条（亮光从正中往两侧流）也要原地重画，不重组、不重建窗口。
    @Test fun topBarRepaintsInPlace() = checkOverlay("top-bar", 50f, true, AppearanceGlowShape.TOP_BAR)
    @Test fun squareScreenTopBarRepaintsInPlace() = checkOverlay("square-top-bar", 0f, false, AppearanceGlowShape.TOP_BAR)

    @Test fun topBarCompletionFlashRepaintsDuringTheSamePulse() = checkOpenWindow(shot = "top-bar-completion", initialFrames = 9, finalFrames = 1) {
        AgentOverlayEndPulse(ScreenCornerRadii(24f, 24f, 24f, 24f), AppearanceGlowIntensity.STANDARD, AppearanceGlowShape.TOP_BAR) {}
    }

    private fun checkOverlay(shot: String, radius: Float, startSweep: Boolean, shape: AppearanceGlowShape = AppearanceGlowShape.EDGE) = checkOpenWindow(shot = shot) {
        AgentOverlayGlow(AgentOverlayState(), ScreenCornerRadii(radius, radius, radius, radius), startSweep = startSweep, shape = shape)
    }

    private fun checkOpenWindow(shot: String, initialFrames: Int = 90, finalFrames: Int = 5, content: @Composable () -> Unit) {
        DeviceModeScreens.initEnvironment()
        val original = runBlocking { AppearanceSettingsRepository.settings() }
        val originalStops = EtaGlow.stops
        val originalRenderMode = System.getProperty("robolectric.pixelCopyRenderMode")
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val window = controller.get().window
        val previewVisible = mutableStateOf(false)
        val observer = CoroutineScope(Dispatchers.Default).launch {
            EtaGlow.observe(AppearanceSettingsRepository.settingsFlow(), flowOf(null))
        }
        var panel: Stage3TestPanel? = null
        try {
            System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
            runBlocking { AppearanceSettingsRepository.update(original.copy(glowPalette = AppearanceGlowPalette.CORAL)) }
            val mounted = Stage3TestPanel(controller.get(), reduceMotion = false, blur = false) {
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
                    content()
                }
                if (previewVisible.value) {
                    // TaskPreviewActivity mounts this independent, fixed dark theme.
                    AgentAppTheme(AppearanceSettings(themeMode = AppearanceThemeMode.DARK),
                        applyInterfaceScale = false, couiOverlayHost = false) {}
                }
            }
            panel = mounted
            awaitPalette(EtaGlowPalettes.CORAL)
            mounted.advance(initialFrames)
            val coral = colorBalance(window, "$shot-coral")
            assertTrue("coral glow should contain more red than blue: $coral", coral > 100)
            runBlocking { AppearanceSettingsRepository.update { it.copy(glowPalette = AppearanceGlowPalette.OCEAN) } }
            awaitPalette(EtaGlowPalettes.OCEAN)
            previewVisible.value = true
            mounted.advance(finalFrames)
            assertEquals("a local preview theme must preserve the saved glow", EtaGlowPalettes.OCEAN, EtaGlow.stops)
            val ocean = colorBalance(window, "$shot-ocean")
            assertTrue("same window should now contain more blue than red: $ocean", ocean < -100)
        } finally {
            runBlocking { observer.cancelAndJoin() }
            panel?.close()
            controller.pause().stop().destroy()
            runBlocking { AppearanceSettingsRepository.update(original) }
            EtaGlow.set(originalStops)
            if (originalRenderMode == null) System.clearProperty("robolectric.pixelCopyRenderMode")
            else System.setProperty("robolectric.pixelCopyRenderMode", originalRenderMode)
        }
    }

    private fun awaitPalette(expected: GlowStops) = runBlocking {
        withTimeout(5000) { while (EtaGlow.stops != expected) delay(5) }
    }

    private fun colorBalance(window: Window, shot: String): Int {
        val decor = window.decorView
        val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        try {
            var result = -1
            PixelCopy.request(window, bitmap, { result = it }, Handler(Looper.getMainLooper()))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(PixelCopy.SUCCESS, result)
            val output = File("build/reports/device-mode/glow-$shot.png")
            output.parentFile.mkdirs()
            output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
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
