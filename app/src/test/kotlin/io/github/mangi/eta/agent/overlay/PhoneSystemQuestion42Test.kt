package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.components.Stage3TestPanel
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h500dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSystemQuestion42Test {
    @Test fun manualHarmony() = ask(true)
    @Test fun manualAndroid() = ask(false)
    @Test fun dismissedWithoutChoosingStaysAndroid() = ask(null)

    @Test fun touchingOutsideDismissesWithoutChoosingOrConsumingTheTap() = ask(null, outside = true)

    @Test fun aWrongAndroidChoiceInsideTheContainerIsFixedFromTheQuestion() = ask(true, wrong = true)
    @Test fun keepingAndroidInsideTheContainerIsNotAskedAgain() = ask(false, wrong = true)

    private fun ask(answer: Boolean?, outside: Boolean = false, wrong: Boolean = false) {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = host.get()
        Prefs.initLocal(activity)
        val prefs = checkNotNull(Prefs.localAgentPreferences())
        val previous = HarmonyContainer.detected
        val saved = Prefs.phoneSystem()
        val asked = prefs.getBoolean("phone_system_asked", false)
        val optionsShown = prefs.getBoolean("phone_system_options_shown", false)
        var stage: Stage3TestPanel? = null
        var attached = 0
        lateinit var window: View
        var reject = true
        lateinit var body: @Composable () -> Unit
        val manager = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(WindowManager::class.java)) { _, method, args ->
            when (method.name) {
                "addView" -> {
                    if (reject) throw WindowManager.BadTokenException()
                    window = args[0] as View
                    val flags = (args[1] as WindowManager.LayoutParams).flags
                    assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
                    assertTrue(flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH != 0)
                    attached++
                    null
                }
                "removeView" -> { attached--; null }
                else -> error(method.name)
            }
        } as WindowManager
        val question = PhoneSystemQuestion()
        fun show(owner: PhoneSystemQuestion) =
            owner.showOnce(activity, manager, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) {
                body = it
                View(activity)
            }
        try {
            prefs.edit().remove("phone_system_asked").remove("phone_system").apply()
            for (known in listOf(HarmonyContainer.Detection.NO, HarmonyContainer.Detection.YES)) {
                HarmonyContainer.detected = known
                assertFalse(HarmonyContainer.shouldAsk(activity))
            }
            // 确定是卓易通，旧版却存了「安卓」：也问一次。普通安卓手机上选安卓不问。
            Prefs.setPhoneSystem("android")
            HarmonyContainer.detected = HarmonyContainer.Detection.YES
            assertTrue(HarmonyContainer.shouldAsk(activity))
            for (known in listOf(HarmonyContainer.Detection.NO, HarmonyContainer.Detection.UNSURE)) {
                HarmonyContainer.detected = known
                assertFalse(HarmonyContainer.shouldAsk(activity))
            }
            prefs.edit().remove("phone_system").apply()
            HarmonyContainer.detected = if (wrong) HarmonyContainer.Detection.YES else HarmonyContainer.Detection.UNSURE
            if (wrong) Prefs.setPhoneSystem("android")
            assertFalse(HarmonyContainer.active(activity))
            show(question)
            assertTrue(HarmonyContainer.shouldAsk(activity))
            reject = false
            show(question)
            assertEquals(1, attached)
            assertFalse(HarmonyContainer.shouldAsk(activity))
            assertFalse(HarmonyContainer.shouldAsk(activity, atLaunch = true))
            stage = Stage3TestPanel(activity) { body() }
            stage.advance(10)
            if (answer != null) {
                val choice = activity.getString(if (answer) R.string.phone_system_harmony else R.string.phone_system_android)
                stage.click(stage.nodes().first { n ->
                    n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == choice }
                })
            } else if (outside) {
                fun dispatch(action: Int): Boolean {
                    val event = MotionEvent.obtain(0, 0, action, 0f, 0f, 0)
                    return try { window.dispatchTouchEvent(event) } finally { event.recycle() }
                }
                dispatch(MotionEvent.ACTION_DOWN)
                dispatch(MotionEvent.ACTION_UP)
                assertEquals(1, attached)
                assertFalse(dispatch(MotionEvent.ACTION_OUTSIDE))
                assertEquals(0, attached)
            } else question.dismiss()
            assertEquals(answer, HarmonyContainer.chosen)
            assertEquals(answer == true, HarmonyContainer.active(activity))
            show(PhoneSystemQuestion())
            assertEquals(0, attached)
        } finally {
            question.dismiss()
            stage?.close()
            HarmonyContainer.detected = previous
            Prefs.setPhoneSystem(saved)
            prefs.edit().putBoolean("phone_system_asked", asked).putBoolean("phone_system_options_shown", optionsShown).apply()
            host.pause().stop().destroy()
        }
    }
}
