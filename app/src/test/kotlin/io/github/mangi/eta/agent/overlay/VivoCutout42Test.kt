package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Insets
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.DisplayCutout
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.model.AppearanceGlowIntensity
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaAurora
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Android 11 只有上边框矩形，没有 cutoutPath。在真实胶囊和流光上叠一层物理遮挡。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class, qualifiers = "zh-rCN-w411dp-h900dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VivoCutout42Test {
    @Test fun cutoutsAndManualCorrection() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = host.get()
        Prefs.initLocal(activity)
        val screen = checkNotNull(CameraHoles.screen(activity))
        val display = activity.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val saved = CameraHoles.corrected(screen)
        val around = Prefs.capsuleAroundCamera()
        val center = screen.size.width / 2
        val receiverPermission = "${activity.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        val alreadyGranted = activity.checkSelfPermission(receiverPermission) == PackageManager.PERMISSION_GRANTED
        try {
            // Robolectric 4.17 在 API 30 没把 AndroidX 自签名权限同步到进程。先核对合并清单，
            // 再给动画时钟注册亮灭屏广播，否则重组会在药丸落下之前中断。
            assertEquals(receiverPermission, PackageManager.PERMISSION_GRANTED,
                activity.packageManager.checkPermission(receiverPermission, activity.packageName))
            if (!alreadyGranted) shadowOf(activity.application).grantPermissions(receiverPermission)
            assertEquals(PackageManager.PERMISSION_GRANTED, activity.checkSelfPermission(receiverPermission))
            HarmonyContainer.forTest = false
            Prefs.setCapsuleAroundCamera(true)
            CameraHoles.save(screen, null)
            fun place(type: Int) = CapsulePlacement.resolve(activity, activity.windowManager, type)
            for ((name, cutout) in listOf(
                "center" to Rect(center - 20, 0, center + 20, 64),
                "left" to Rect(148, 0, 188, 64),
                "notch" to Rect(center - 220, 0, center + 220, 52),
                "flat" to null,
            )) {
                shadowOf(display).setDisplayCutout(cutout?.let {
                    DisplayCutout(Insets.of(0, it.bottom, 0, 0), null, it, null, null)
                })
                val place = place(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
                val island = place.island
                val round = name == "center" || name == "left"
                assertEquals(name, round, island != null)
                if (island != null) assertEquals(cutout!!.centerX(), center + place.x + island.holeX)
                else assertTrue(place.y > 0)
                assertNull(place(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY).island)
                val panel = Stage3TestPanel(activity, reduceMotion = false) {
                    val surface = EtaTheme.colors.surfaceSunken
                    Box(Modifier.fillMaxSize().drawWithContent {
                        drawRect(surface)
                        val radius = 28.dp.toPx()
                        val edge = screenEdgePath(size.width, size.height, ScreenCornerRadii(radius, radius, radius, radius), density)
                        val colors = listOf(EtaAurora.honey, EtaAurora.peach, EtaAurora.rose, EtaAurora.lavender, EtaAurora.honey)
                            .map { it.toArgb() }.toIntArray()
                        drawContext.canvas.nativeCanvas.drawEndPulse(edge, size.width, size.height, 0.5f, colors,
                            AppearanceGlowIntensity.SOFT, density)
                        drawContent()
                        if (cutout != null && round) drawCircle(Color.Black, 20f, Offset(cutout.exactCenterX(), 44f))
                        else if (cutout != null) drawRoundRect(Color.Black, Offset(cutout.left.toFloat(), -26f),
                            Size(cutout.width().toFloat(), cutout.height() + 26f), CornerRadius(26f))
                    }, contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.offset { IntOffset(place.x, place.y) }.width(356.dp), contentAlignment = Alignment.TopCenter) {
                            AgentOverlayCapsule(AgentOverlayState.Initial, false, false, {}, {}, {}, {}, {}, {}, {},
                                island = island, fullscreen = false)
                        }
                    }
                }
                try {
                    panel.advance(44)
                    val pill = panel.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == TASK_CAPSULE_TAG }
                    if (island != null) assertEquals(cutout!!.exactCenterX(), pill.boundsInRoot.center.x, 2f)
                    else assertTrue("$name top=${pill.boundsInRoot.top}, safeTop=${place.y}", pill.boundsInRoot.top >= place.y)
                    panel.capture("vivo-shape-$name")
                } finally { panel.close() }
            }
            val correction = CameraHole(178, 44, 40, 40)
            assertTrue(CameraHoles.save(screen, correction))
            assertEquals(correction, CameraHoles.current(activity))
            assertNotNull(place(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY).island)
            assertNull(place(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY).island)
        } finally {
            if (!alreadyGranted) shadowOf(activity.application).denyPermissions(receiverPermission)
            shadowOf(display).setDisplayCutout(null)
            CameraHoles.save(screen, saved)
            Prefs.setCapsuleAroundCamera(around)
            HarmonyContainer.forTest = null
            host.pause().stop().destroy()
        }
    }
}
