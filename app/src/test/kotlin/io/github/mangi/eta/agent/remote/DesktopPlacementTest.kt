package io.github.mangi.eta.agent.remote

import io.github.mangi.eta.testing.awaitFor
import io.github.mangi.eta.agent.overlay.DesktopCapsuleTask
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.io.File
import android.app.KeyguardManager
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
import org.robolectric.util.ReflectionHelpers.setField
import org.robolectric.util.ReflectionHelpers.getField
import org.robolectric.util.ReflectionHelpers.getStaticField

/** 42.11.3 不更新电脑任务，单靠系统选择切换已挂上的窗口和实况。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h860dp-xhdpi")
class DesktopPlacementTest {
    @Test fun switchingSystemClosesOpenCardsAndRecomputesTheSurfaceDuringOneTask() = checkSurfaces(false)

    @Test fun containerRecoversTheSameSessionAndIslandAcrossForegroundChangesAndReconnect() {
        HarmonyContainer.forTest = true
        try {
            checkSurfaces(true)
        } finally {
            HarmonyContainer.forTest = null
        }
    }

    @Test fun coldStartWaitsForBothParentAndChildTaskStatusBeforeShowingTheIsland() {
        val app = RuntimeEnvironment.getApplication()
        val cache = File(app.cacheDir, getStaticField<String>(DesktopBridge::class.java, "SESSIONS_CACHE"))
        // Robolectric 复用同一进程，其他用例已经 prepare 过，不能拿热缓存冒充冷启动。
        val previousCache = getField<File?>(DesktopBridge, "cacheFile")
        val sessions = getField<MutableStateFlow<DesktopSessionsState>>(DesktopBridge, "_sessions")
        val previousSessions = sessions.value
        val previousContents = cache.takeIf { it.isFile }?.readBytes()
        HarmonyContainer.forTest = true
        try {
            setField(DesktopBridge, "cacheFile", null)
            sessions.value = DesktopSessionsState()
            cache.writeText("""{"sessions":[{"id":"s","title":"整理周报","running":true,"subagentsRunning":2}]}""")
            DesktopBridge.prepare(app)
            val restored = DesktopBridge.sessions.value
            assertTrue(restored.cached)
            assertEquals("s", restored.rows.single().id)
            assertFalse(restored.rows.single().busy)
        } finally {
            sessions.value = previousSessions
            setField(DesktopBridge, "cacheFile", previousCache)
            if (previousContents == null) cache.delete() else cache.writeBytes(previousContents)
            HarmonyContainer.forTest = null
        }
    }

    private fun checkSurfaces(container: Boolean) {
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
        HarmonyContainer.choose(container)
        DesktopLinkSettings.update { it.withProgressSurface(DesktopProgressSurface.CAPSULE) }
        var controller = Robolectric.buildService(DesktopLinkService::class.java).create()
        try {
            val running = DesktopSessionsState(rows = listOf(DesktopSessionRow("s", "整理周报", 1, running = true,
                blank = false, live = true, cwd = null, parentId = null, subagent = false, workspaceId = null, pinned = false)))
            val connected = DesktopBridgeClient.State.Connected("pc", "1", 1)
            foreground.value = false
            link.value = connected
            sessions.value = running
            fun await(
                reason: CapsulePlacement.Reason?,
                live: Boolean = false,
                expectedLink: DesktopBridgeClient.State = connected,
            ): DesktopCapsuleWindow? {
                awaitFor(2_000, {
                    shadowOf(Looper.getMainLooper()).idle()
                    val window = getField<DesktopCapsuleWindow?>(controller.get(), "capsule")
                    val placed = window?.let { getField<CapsulePlacement>(it, "place") }
                    if (placed?.reason == reason && manager.activeNotifications.any { it.id == liveId } == live) {
                        assertTrue(manager.activeNotifications.any { it.id == ongoingId })
                        assertEquals(reason != null, window?.showing == true)
                        assertEquals(reason == CapsulePlacement.Reason.HARMONY, placed?.island?.covered == true)
                        assertSame(running, sessions.value)
                        assertSame(expectedLink, link.value)
                        return window
                    }
                    false
                })
                error("电脑胶囊未切换至 $reason，实况预期 $live")
            }
            fun expanded(window: DesktopCapsuleWindow) = getField<State<Boolean>>(window, "expanded").value
            fun open(window: DesktopCapsuleWindow) {
                assertFalse(expanded(window))
                callInstanceMethod<Void?>(window, "toggle")
                assertTrue(expanded(window))
            }
            if (container) {
                val reason = CapsulePlacement.Reason.HARMONY
                fun sameSession(): DesktopCapsuleWindow {
                    val island = checkNotNull(await(reason))
                    val tasks = getField<State<List<DesktopCapsuleTask>>>(island, "tasks")
                    assertEquals(listOf(DesktopCapsuleTask("s", "整理周报")), tasks.value)
                    return island
                }
                fun snapshot(resumed: Boolean, cursor: Int, entries: String) = Json.parseToJsonElement(
                    """{"t":"snapshot","cursor":$cursor,"running":true,"resumed":$resumed,"items":[$entries]}"""
                ).jsonObject
                val first = """{"k":"turn_start","turn":1,"seq":1,"time":1}"""
                val next = """{"k":"turn_start","turn":2,"seq":2,"time":2}"""
                val chat = DesktopSessionState("s").reduce(snapshot(false, 1, first))
                val original = sameSession()
                open(original)
                foreground.value = true
                await(null)
                assertFalse(original.showing)
                foreground.value = false
                val resumed = sameSession()
                val offline = DesktopBridgeClient.State.Connecting(1, null)
                link.value = offline
                await(null, expectedLink = offline)
                assertFalse(resumed.showing)
                link.value = connected
                val restored = sameSession()
                val updated = chat.reduce(snapshot(true, 2, "$first,$next"))
                assertEquals(listOf(1L, 2L), updated.items.map { it.seq })
                assertEquals(2L, updated.cursor)

                controller.destroy()
                assertFalse(restored.showing)
                controller = Robolectric.buildService(DesktopLinkService::class.java).create()
                sameSession()
                val fresh = DesktopSessionState("s").reduce(snapshot(false, 2, "$first,$next"))
                assertEquals(updated.items, fresh.items)
                assertEquals(updated.cursor, fresh.cursor)
                return
            }
            val pill = checkNotNull(await(CapsulePlacement.Reason.ANDROID_CHOSEN))
            open(pill)
            val service = controller.get()
            val receiver = getField<android.content.BroadcastReceiver>(service, "screenReceiver")
            receiver.onReceive(service, android.content.Intent(android.content.Intent.ACTION_SCREEN_OFF))
            await(null)
            assertFalse(pill.showing || expanded(pill))
            receiver.onReceive(service, android.content.Intent(android.content.Intent.ACTION_SCREEN_ON))
            val onAgain = checkNotNull(await(CapsulePlacement.Reason.ANDROID_CHOSEN))
            assertFalse(expanded(onAgain))
            open(onAgain)
            val guard = service.getSystemService(KeyguardManager::class.java)
            val lockedBefore = guard.isKeyguardLocked
            try {
                receiver.onReceive(service, android.content.Intent(android.content.Intent.ACTION_SCREEN_OFF))
                await(null)
                shadowOf(guard).setKeyguardLocked(true)
                receiver.onReceive(service, android.content.Intent(android.content.Intent.ACTION_SCREEN_ON))
                await(null)
                assertFalse(onAgain.showing || expanded(onAgain))
            } finally {
                shadowOf(guard).setKeyguardLocked(lockedBefore)
            }
            receiver.onReceive(service, android.content.Intent(android.content.Intent.ACTION_USER_PRESENT))
            val unlocked = checkNotNull(await(CapsulePlacement.Reason.ANDROID_CHOSEN))
            open(unlocked)
            HarmonyContainer.choose(true)
            val island = checkNotNull(await(CapsulePlacement.Reason.HARMONY))
            assertFalse(pill.showing)
            assertFalse(expanded(pill))
            assertFalse(onAgain.showing || expanded(onAgain))
            assertFalse(unlocked.showing || expanded(unlocked))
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
