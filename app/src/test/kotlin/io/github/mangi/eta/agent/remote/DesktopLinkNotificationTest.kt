package io.github.mangi.eta.agent.remote

import io.github.mangi.eta.testing.awaitFor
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

    /** 2026122206（真机照片）：开着 PANG 时，App 里的任务条和悬浮胶囊叠成两个，还挡住标题。PANG 在前台时悬浮的收起，离开再出来。 */
    @Test
    fun theFloatingCapsuleStepsAsideWhilePangIsOnScreen() {
        val app = RuntimeEnvironment.getApplication()
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        io.github.mangi.eta.config.Prefs.initLocal(app)
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        val sessions = flow<DesktopSessionsState>(DesktopBridge, "_sessions")
        val link = flow<DesktopBridgeClient.State>(DesktopBridge.client, "_state")
        val foreground = org.robolectric.util.ReflectionHelpers.getStaticField<kotlinx.coroutines.flow.MutableStateFlow<Boolean>>(
            io.github.mangi.eta.ui.MainActivity::class.java, "foregroundState")
        DesktopLinkSettings.init(app)
        DesktopLinkSettings.update { it.withProgressSurface(DesktopProgressSurface.CAPSULE) }
        val before = Triple(sessions.value, link.value, foreground.value)
        val controller = org.robolectric.Robolectric.buildService(DesktopLinkService::class.java).create()
        try {
            val service = controller.get()
            fun shown() = org.robolectric.util.ReflectionHelpers.getField<Any?>(service, "capsule") != null
            fun settle(expected: Boolean) {
                awaitFor(2_000, { shown() == expected }) {
                    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                }
                assertEquals(expected, shown())
            }
            foreground.value = false
            link.value = DesktopBridgeClient.State.Connected("pc", "1", 1)
            sessions.value = DesktopSessionsState(rows = listOf(DesktopSessionRow("s", "本机部署 ORCA", 1, running = true, blank = false,
                live = true, cwd = null, parentId = null, subagent = false, workspaceId = null, pinned = false)))
            settle(true)
            foreground.value = true; settle(false)
            foreground.value = false; settle(true)
            sessions.value = DesktopSessionsState(); settle(false)
        } finally {
            controller.destroy()
            sessions.value = before.first; link.value = before.second; foreground.value = before.third
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        }
    }

    private fun <T> flow(owner: Any, name: String): kotlinx.coroutines.flow.MutableStateFlow<T> =
        org.robolectric.util.ReflectionHelpers.getField(owner, name)
}
