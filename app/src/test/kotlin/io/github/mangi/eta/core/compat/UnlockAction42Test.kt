package io.github.mangi.eta.core.compat

import android.app.Application
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Intent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class)
class UnlockAction42Test {
    private val app = RuntimeEnvironment.getApplication()
    private fun gate(): Intent {
        val action = PendingIntent.getActivity(app, 88, Intent("local.test.OPEN").setPackage(app.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return shadowOf(UnlockActionActivity.protect(app, "open", action)).savedIntent
    }
    @Test fun lockedScreenNeverRunsActionOnLaunchOrCancel() {
        val keyguard = shadowOf(app.getSystemService(KeyguardManager::class.java))
        keyguard.setKeyguardLocked(true)
        val activity = Robolectric.buildActivity(UnlockActionActivity::class.java, gate()).create()
        assertNull(shadowOf(app).nextStartedActivity)
        activity.destroy()
        keyguard.setKeyguardLocked(false)
        assertNull(shadowOf(app).nextStartedActivity)
    }
    @Test fun unlockedActionOpensOnlyOnce() {
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        Robolectric.buildActivity(UnlockActionActivity::class.java, gate()).create().destroy()
        assertEquals("local.test.OPEN", shadowOf(app).nextStartedActivity?.action)
        assertNull(shadowOf(app).nextStartedActivity)
    }
}
