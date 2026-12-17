package io.github.mangi.eta.agent.remote

import android.app.Application
import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33, 36], application = Application::class)
class DesktopLinkNotificationTest {
    @Test
    fun computerSyncHasItsOwnQuietChannels() {
        val context = RuntimeEnvironment.getApplication()
        DesktopLinkService.ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val low = manager.getNotificationChannel(DesktopLinkService.CHANNEL_ONGOING_LOW)
        assertEquals(NotificationManager.IMPORTANCE_LOW, low.importance)
        assertNull(low.sound)
        assertFalse(low.shouldVibrate())
        val ongoing = manager.getNotificationChannel(DesktopLinkService.CHANNEL_ONGOING)
        assertNull(ongoing.sound)
        val silent = manager.getNotificationChannel(DesktopLinkService.CHANNEL_REMINDERS_SILENT)
        assertNull(silent.sound)
        assertFalse(silent.shouldVibrate())
        val loud = manager.getNotificationChannel(DesktopLinkService.CHANNEL_REMINDERS)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, loud.importance)
        assertNotNull(loud.group)
    }

    @Test
    fun notificationOpenIntentCarriesTheSession() {
        val context = RuntimeEnvironment.getApplication()
        val pending = DesktopLinkNav.openIntent(context, "s1", 3)
        val intent = org.robolectric.Shadows.shadowOf(pending).savedIntent
        assertEquals(DesktopLinkNav.ACTION_OPEN_DESKTOP, intent.action)
        assertEquals("s1", intent.getStringExtra(DesktopLinkNav.EXTRA_SESSION_ID))
        DesktopLinkNav.accept(intent)
        assertEquals("s1", DesktopLinkNav.requests.value)
        DesktopLinkNav.consume()
        assertNull(DesktopLinkNav.requests.value)
    }

    /** 2026121708：锁屏版只写个数、不写会话标题，按钮带文字，在跑时带进度（小米外屏锁屏不再是空白按钮）。 */
    @Test
    fun lockScreenFaceShowsCountAndLabelledButton() {
        val context = RuntimeEnvironment.getApplication()
        DesktopLinkService.ensureChannels(context)
        val disable = android.app.Notification.Action.Builder(null, context.getString(io.github.mangi.eta.R.string.desktop_link_disable),
            DesktopLinkNav.openIntent(context, null, 1)).setAuthenticationRequired(true).build()
        val title = context.getString(io.github.mangi.eta.R.string.desktop_link_running, 2)
        val face = DesktopLinkService.publicFace(context, title, DesktopLinkService.CHANNEL_ONGOING, 2, disable).build()
        assertEquals(title, face.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString())
        assertEquals(listOf(context.getString(io.github.mangi.eta.R.string.desktop_link_disable)), face.actions.map { it.title.toString() })
        org.junit.Assert.assertTrue(face.actions.single().isAuthenticationRequired)
        if (android.os.Build.VERSION.SDK_INT >= 36) {
            assertEquals(android.app.Notification.ProgressStyle::class.java.name, face.extras.getString(android.app.Notification.EXTRA_TEMPLATE))
            assertEquals(context.getString(io.github.mangi.eta.R.string.desktop_link_short, 2), face.extras.getString("android.shortCriticalText"))
        }
        val idle = DesktopLinkService.publicFace(context, title, DesktopLinkService.CHANNEL_ONGOING, 0, null).build()
        assertEquals(0, idle.actions?.size ?: 0)
        assertFalse(idle.extras.containsKey("android.shortCriticalText"))
    }
}
