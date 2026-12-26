package io.github.mangi.eta

import android.app.Instrumentation
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.overlay.*
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.ui.MainActivity
import io.github.mangi.eta.ui.app.AgentAppTheme

/**
 * Same source is compiled against both 2026122607 and the candidate. No
 * test override of Harmony detection. Use the choice already stored on disk.
 */
internal fun Instrumentation.islandUpgrade42(host: MainActivity) {
    check(BuildConfig.DEBUG && Prefs.phoneSystem() == "harmony" && HarmonyContainer.active(host))
    check(Prefs.capsuleAroundCamera() && android.provider.Settings.canDrawOverlays(host))
    val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    val wm = host.windowManager
    val place = CapsulePlacement.resolve(host, wm, type)
    val plan = checkNotNull(place.island)
    check(plan.covered)
    fun compose(content: @Composable () -> Unit) = ComposeView(host).apply {
        setViewTreeLifecycleOwner(host)
        setViewTreeViewModelStoreOwner(host)
        setViewTreeSavedStateRegistryOwner(host)
        setContent { AgentAppTheme(AppearanceSettings(), false) { content() } }
    }
    fun measure(task: String, view: View) {
        waitForIdleSync()
        SystemClock.sleep(1600)
        runOnMainSync {
            val xy = IntArray(2).also(view::getLocationOnScreen)
            check(view.isAttachedToWindow && view.isShown && view.height > 1 && view.width > 1)
            val geometry = "$task x=${xy[0]} y=${xy[1]} w=${view.width} h=${view.height}"
            sendStatus(1, Bundle().apply { putString("island42", geometry) })
        }
        val bitmap = checkNotNull(uiAutomation.takeScreenshot())
        try {
            targetContext.filesDir.resolve("upgrade-$task.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }
    lateinit var phone: View
    runOnMainSync {
        host.setContent { }
        // Same covered-window branch as AgentRuntimeService.capsuleSize,
        // with the actual phone composable, no synthetic autonomous run.
        val size = plan.windowSize(host, CapsuleLevel.Small, 0)
        val params = WindowManager.LayoutParams(size.width, size.height, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT)
        place.applyTo(params)
        phone = compose {
            CompositionLocalProvider(LocalCapsulePart provides CapsulePart.Rest) {
                AgentOverlayCapsule(AgentOverlayState.Initial, expanded = false, yielded = false,
                    onToggleExpanded = {}, onCollapsedSettled = {}, onPause = {}, onResume = {}, onStop = {},
                    onSupplementModeChange = {}, onSupplement = {}, island = plan)
            }
        }
        wm.addView(phone, params)
    }
    try {
        measure("phone", phone)
    } finally {
        runOnMainSync { wm.removeViewImmediate(phone) }
    }
    lateinit var desktop: View
    lateinit var capsule: DesktopCapsuleWindow
    runOnMainSync {
        capsule = DesktopCapsuleWindow(host, wm, type, createView = { _, body ->
            compose(body).also { desktop = it }
        }, onOpen = {})
        capsule.update(listOf(DesktopCapsuleTask("fixture", "Offline")))
    }
    try {
        measure("desktop", desktop)
    } finally {
        runOnMainSync { capsule.update(emptyList()) }
    }
}
