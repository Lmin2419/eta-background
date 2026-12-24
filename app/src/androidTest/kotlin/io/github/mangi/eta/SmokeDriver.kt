package io.github.mangi.eta

import android.app.*
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.view.WindowInsets
import android.view.View
import android.graphics.Color
import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.mangi.eta.ui.MainActivity
import io.github.mangi.eta.ui.app.*
import io.github.mangi.eta.agent.overlay.*
import io.github.mangi.eta.data.model.AppearanceSettings
import java.io.File

/** Installed only on a blank Actions emulator. Images contain synthetic tasks only. */
class SmokeDriver : Instrumentation() {
    private lateinit var args: Bundle
    override fun onCreate(arguments: Bundle) {
        super.onCreate(arguments)
        args = arguments
        start()
    }
    private lateinit var host: MainActivity
    override fun onStart() {
        try {
            check(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
            host = startActivitySync(Intent(targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
            when (args.getString("suite")) {
                "overlay" -> overlay()
                else -> error("unknown suite")
            }
            finish(Activity.RESULT_OK, Bundle().apply { putString("result","OK") })
        } catch (e: Throwable) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("failure", e.javaClass.simpleName) })
        }
    }
    private fun snap(label: String) {
        val bitmap = checkNotNull(uiAutomation.takeScreenshot())
        File(targetContext.filesDir, "$label.png").outputStream().use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))
        }
        bitmap.recycle()
        uiAutomation.executeShellCommand("dumpsys window windows").let {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().useLines { lines ->
                File(targetContext.filesDir, "$label.txt").writeText(lines.filter { l ->
                    l.contains("mFrame=") || l.contains(" mWindowFrames=") || l.contains("Frames: parent=")
                }.joinToString("\n"))
            }
        }
    }
    private fun command(cmd: String) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(uiAutomation.executeShellCommand(cmd)).use { it.readBytes() }
    }
    private fun overlay() {
        lateinit var view: ComposeView
        lateinit var capsule: DesktopCapsuleWindow
        var taps = 0
        val dm = host.resources.displayMetrics
        val island = args.getString("cutout") == "yes"
        val inset = host.windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
        runOnMainSync {
            host.setContentView(View(host).apply { setBackgroundColor(Color.WHITE); setOnClickListener { taps++ } })
            capsule = DesktopCapsuleWindow(host, host.windowManager, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                createView = { _, body ->
                    ComposeView(host).also {
                        view = it
                        it.setViewTreeLifecycleOwner(host)
                        it.setViewTreeViewModelStoreOwner(host)
                        it.setViewTreeSavedStateRegistryOwner(host)
                        it.setContent { AgentAppTheme(AppearanceSettings(),false) { body() } }
                    }
                }, placement = {
                    val r = (10 * dm.density).toInt()
                    val plan = if (island) IslandPlan.of(CameraHole(dm.widthPixels/2,2*r,2*r,2*r),dm.widthPixels,dm.density,inset) else null
                    CapsulePlacement(plan,0,inset + r)
                }, onOpen = {})
            capsule.update(listOf(DesktopCapsuleTask("demo","Offline task")))
        }
        fun at(label: String): Int {
            SystemClock.sleep(900)
            runOnMainSync {
                check(capsule.showing && view.isAttachedToWindow)
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                check(loc[0] >= 0 && loc[1] >= 0 && loc[0]+view.width <= dm.widthPixels && loc[1]+view.height <= dm.heightPixels)
            }
            snap(label)
            return view.height
        }
        val start = at("appear")
        val point = IntArray(2)
        runOnMainSync { view.getLocationOnScreen(point) }
        fun tap() = command("input tap " + (point[0]+view.width/2) + " " + (point[1]+start/2))
        tap()
        check(at("expanded") > start)
        command("input tap 15 " + dm.heightPixels * 3 / 4)
        check(at("collapsed") <= start && taps == 1)
        runOnMainSync { host.window.insetsController?.hide(WindowInsets.Type.statusBars()) }
        SystemClock.sleep(900)
        snap("fullscreen")
        runOnMainSync { host.window.insetsController?.show(WindowInsets.Type.statusBars()) }
        at("restored")
        for (rotation in listOf(1,0)) {
            command("wm user-rotation lock $rotation")
            SystemClock.sleep(900)
            runOnMainSync { capsule.refit() }
            at("rotate$rotation")
        }
        runOnMainSync { capsule.update(emptyList()) }
        SystemClock.sleep(500)
        check(!view.isAttachedToWindow)
        snap("finished")
    }
}
