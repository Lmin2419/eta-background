package io.github.mangi.eta.agent.voice

import android.app.Application
import android.app.KeyguardManager
import android.content.Intent
import android.view.View
import android.view.WindowManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class PowerWakeHelpTest {
    @Test fun lockedExplanationHasNoSettingsOrSecondWindow() = checkWindow(true)
    @Test fun overlaySettingsRecheckKeyguardAtClick() = checkWindow(false)

    private fun checkWindow(locked: Boolean) {
        val app = RuntimeEnvironment.getApplication()
        val keyguard = shadowOf(app.getSystemService(KeyguardManager::class.java))
        keyguard.setKeyguardLocked(locked)
        val cls = AssistantWakeHelpActivity::class.java
        val host = Robolectric.buildActivity(cls, Intent(app, cls).putExtra(AssistantWakeHelpActivity.PERMISSION, true))
        try {
            val activity = host.setup().visible().get()
            assertNull(ShadowAlertDialog.getLatestAlertDialog())
            val action = activity.findViewById<View>(android.R.id.button1)
            assertNotNull(activity.findViewById<View>(android.R.id.button2))
            if (locked) {
                assertNull(action)
                assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                activity.findViewById<View>(android.R.id.button2).performClick()
            } else {
                assertNotNull(action)
                keyguard.setKeyguardLocked(true)
                action.performClick()
            }
            assertTrue(activity.isFinishing)
            assertNull(shadowOf(app).nextStartedActivity)
        } finally {
            keyguard.setKeyguardLocked(false)
            host.pause().stop().destroy()
        }
    }
}
