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
import org.robolectric.shadows.ShadowKeyguardManager
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class)
class UnlockAction42Test {
    private val app = RuntimeEnvironment.getApplication()
    private fun gate(creatorUid: Int = android.os.Process.myUid()): Intent {
        val action = PendingIntent.getActivity(app, 88, Intent("local.test.OPEN").setPackage(app.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        shadowOf(action).setCreatorUid(creatorUid)
        return shadowOf(UnlockActionActivity.protect(app, "open", action)).savedIntent
    }

    // Robolectric 在解锁后清空回调，保留原回调以重放迟到或重复的系统通知。
    private fun pendingCallback(): KeyguardManager.KeyguardDismissCallback =
        ReflectionHelpers.getStaticField(ShadowKeyguardManager::class.java, "callback")

    @Test fun lockedScreenNeverRunsActionOnLaunchOrAfterDestruction() {
        val keyguard = shadowOf(app.getSystemService(KeyguardManager::class.java))
        keyguard.setKeyguardLocked(true)
        val activity = Robolectric.buildActivity(UnlockActionActivity::class.java, gate()).create()
        assertNull(shadowOf(app).nextStartedActivity)
        activity.destroy()
        keyguard.setKeyguardLocked(false)
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun cancelledDismissalFinishesWithoutDispatch() {
        val keyguard = shadowOf(app.getSystemService(KeyguardManager::class.java))
        keyguard.setKeyguardLocked(true)
        val activity = Robolectric.buildActivity(UnlockActionActivity::class.java, gate()).create()
        assertFalse(activity.get().isFinishing)
        keyguard.setKeyguardLocked(true) // Robolectric 在仍锁定时回调 onDismissCancelled。
        assertTrue(activity.get().isFinishing)
        keyguard.setKeyguardLocked(false)
        assertNull(shadowOf(app).nextStartedActivity)
        activity.destroy()
    }

    @Test fun dismissalErrorIgnoresLateSuccess() {
        val keyguard = shadowOf(app.getSystemService(KeyguardManager::class.java))
        keyguard.setKeyguardLocked(true)
        val activity = Robolectric.buildActivity(UnlockActionActivity::class.java, gate()).create()
        pendingCallback().onDismissError()
        assertTrue(activity.get().isFinishing)
        keyguard.setKeyguardLocked(false)
        assertNull(shadowOf(app).nextStartedActivity)
        activity.destroy()
    }

    @Test fun repeatedDismissSuccessOnlyDispatchesOnce() {
        val keyguard = shadowOf(app.getSystemService(KeyguardManager::class.java))
        keyguard.setKeyguardLocked(true)
        val activity = Robolectric.buildActivity(UnlockActionActivity::class.java, gate()).create()
        val callback = pendingCallback()
        keyguard.setKeyguardLocked(false)
        assertEquals("local.test.OPEN", shadowOf(app).nextStartedActivity?.action)
        callback.onDismissSucceeded()
        assertNull(shadowOf(app).nextStartedActivity)
        activity.destroy()
    }

    @Test fun dismissSuccessStillRequiresDeviceUnlock() {
        val keyguard = shadowOf(app.getSystemService(KeyguardManager::class.java))
        keyguard.setIsDeviceLocked(true)
        keyguard.setKeyguardLocked(true)
        val activity = Robolectric.buildActivity(UnlockActionActivity::class.java, gate()).create()
        keyguard.setKeyguardLocked(false)
        assertTrue(activity.get().isFinishing)
        keyguard.setIsDeviceLocked(false)
        assertNull(shadowOf(app).nextStartedActivity)
        activity.destroy()
    }

    @Test fun unlockedForeignActionStillCannotDispatch() {
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        Robolectric.buildActivity(UnlockActionActivity::class.java, gate(android.os.Process.myUid() + 1)).create().destroy()
        assertNull(shadowOf(app).nextStartedActivity)
    }
    @Test fun unlockedActionOpensOnlyOnce() {
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        Robolectric.buildActivity(UnlockActionActivity::class.java, gate()).create().destroy()
        assertEquals("local.test.OPEN", shadowOf(app).nextStartedActivity?.action)
        assertNull(shadowOf(app).nextStartedActivity)
    }
}
