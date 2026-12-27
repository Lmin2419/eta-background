package io.github.mangi.eta.agent.remote

import android.app.Application
import android.app.NotificationManager
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.State
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.overlay.CapsuleCardWindow
import io.github.mangi.eta.agent.overlay.CapsulePlacement
import io.github.mangi.eta.agent.overlay.DesktopCapsuleWindow
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings
import org.robolectric.util.ReflectionHelpers.callInstanceMethod
import org.robolectric.util.ReflectionHelpers.getField
import org.robolectric.util.ReflectionHelpers.getStaticField

/** 42.11.3 不更新电脑任务，单靠系统选择切换已挂上的窗口和实况。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h860dp-xhdpi")
class DesktopPlacement42Test {
    @Test fun switchingSystemClosesOpenCardsAndRecomputesTheSurfaceDuringOneTask() {
        val app = RuntimeEnvironment.getApplication()
        val manager = app.getSystemService(NotificationManager::class.java)
        val ongoingId = getStaticField<Int>(DesktopLinkService::class.java, "ONGOING_ID")
        val liveId = getStaticField<Int>(DesktopLinkService::class.java, "LIVE_ID")
        val sessions = getField<MutableStateFlow<DesktopSessionsState>>(DesktopBridge, "_sessions")
        val link = getField<MutableStateFlow<DesktopBridgeClient.State>>(DesktopBridge.client, "_state")
        val foreground = getStaticField<MutableStateFlow<Boolean>>(MainActivity::class.java, "foregroundState")
        val before = Triple(sessions.value, link.value, foreground.value)
        Prefs.initLocal(app)
        SettingsDataStore.init(app)
        val system = Prefs.phoneSystem()
        val around = Prefs.capsuleAroundCamera()
        val overlays = Settings.canDrawOverlays(app)
        val settings = DesktopLinkSettings.init(app).value
        val duration = Settings.Global.getString(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE)
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        ShadowSettings.setCanDrawOverlays(true)
        Prefs.setCapsuleAroundCamera(true)
        HarmonyContainer.choose(false)
        DesktopLinkSettings.update { it.withProgressSurface(DesktopProgressSurface.CAPSULE) }
        val controller = Robolectric.buildService(DesktopLinkService::class.java).create()
        try {
            val service = controller.get()
            val running = DesktopSessionsState(rows = listOf(DesktopSessionRow("s", "整理周报", 1, running = true,
                blank = false, live = true, cwd = null, parentId = null, subagent = false, workspaceId = null, pinned = false)))
            val connected = DesktopBridgeClient.State.Connected("pc", "1", 1)
            foreground.value = false
            link.value = connected
            sessions.value = running
            fun await(reason: CapsulePlacement.Reason?, live: Boolean = false): DesktopCapsuleWindow? {
                repeat(200) {
                    shadowOf(Looper.getMainLooper()).idle()
                    val window = getField<DesktopCapsuleWindow?>(service, "capsule")
                    val placed = window?.let { getField<CapsulePlacement>(it, "place") }
                    if (placed?.reason == reason && manager.activeNotifications.any { it.id == liveId } == live) {
                        assertTrue(manager.activeNotifications.any { it.id == ongoingId })
                        assertEquals(reason != null, window?.showing == true)
                        assertEquals(reason == CapsulePlacement.Reason.HARMONY, placed?.island?.covered == true)
                        assertSame(running, sessions.value)
                        assertSame(connected, link.value)
                        return window
                    }
                    Thread.sleep(10)
                }
                error("电脑胶囊未切换至 $reason，实况预期 $live")
            }
            fun expanded(window: DesktopCapsuleWindow) = getField<State<Boolean>>(window, "expanded").value
            fun open(window: DesktopCapsuleWindow) {
                assertFalse(expanded(window))
                callInstanceMethod<Void?>(window, "toggle")
                assertTrue(expanded(window))
            }
            val pill = checkNotNull(await(CapsulePlacement.Reason.ANDROID_CHOSEN))
            open(pill)
            val receiver = getField<android.content.BroadcastReceiver>(service, "screenReceiver")
            receiver.onReceive(service, android.content.Intent(android.content.Intent.ACTION_SCREEN_OFF))
            await(null)
            assertFalse(pill.showing || expanded(pill))
            receiver.onReceive(service, android.content.Intent(android.content.Intent.ACTION_SCREEN_ON))
            val onAgain = checkNotNull(await(CapsulePlacement.Reason.ANDROID_CHOSEN))
            assertFalse(expanded(onAgain))
            open(onAgain)
            HarmonyContainer.choose(true)
            val island = checkNotNull(await(CapsulePlacement.Reason.HARMONY))
            assertFalse(pill.showing)
            assertFalse(expanded(pill))
            assertFalse(onAgain.showing || expanded(onAgain))
            open(island)
            val card = getField<CapsuleCardWindow>(island, "card")
            assertTrue(card.showing)
            HarmonyContainer.choose(false)
            val restored = checkNotNull(await(CapsulePlacement.Reason.ANDROID_CHOSEN))
            assertFalse(expanded(restored))
            assertFalse(island.showing)
            assertFalse(expanded(island))
            assertFalse(card.showing)

            DesktopLinkSettings.update { it.withProgressSurface(DesktopProgressSurface.SYSTEM) }
            await(null, live = true)
            HarmonyContainer.choose(true)
            await(CapsulePlacement.Reason.HARMONY)
            assertEquals(DesktopProgressSurface.SYSTEM, DesktopLinkSettings.state.value.progressSurface)
            HarmonyContainer.choose(false)
            await(null, live = true)
            DesktopLinkSettings.update { it.withProgressSurface(DesktopProgressSurface.NOTIFICATION) }
            await(null)
            HarmonyContainer.choose(true)
            await(null)
        } finally {
            controller.destroy()
            sessions.value = before.first
            link.value = before.second
            foreground.value = before.third
            DesktopLinkSettings.update { settings }
            Prefs.setPhoneSystem(system)
            Prefs.setCapsuleAroundCamera(around)
            ShadowSettings.setCanDrawOverlays(overlays)
            Settings.Global.putString(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, duration)
        }
    }
}
