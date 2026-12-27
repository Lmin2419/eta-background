package io.github.mangi.eta.assistant

import io.github.mangi.eta.agent.device.HarmonyContainer
import android.content.Context
import android.util.AtomicFile
import io.github.mangi.eta.agent.voice.EtaVoiceInteractionService
import java.io.File
import java.io.FileDescriptor
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PowerWatchTest {
    @Test fun defaultAndUnrecognizedFilesDoNotEnableTheShortcut() {
        val app: Context = RuntimeEnvironment.getApplication()
        val file = File(app.noBackupFilesDir, "power_shortcut")
        assertFalse(PowerWatch.enabled(app))
        assertFalse(PowerWatch.permitted(app))
        file.writeText("broken")
        assertFalse(PowerWatch.enabled(app))
        assertFalse(PowerWatch.permitted(app))
        assertFalse(PowerWatch.pendingStop(app))
    }

    @Test fun storedAndroidConsentCannotRearmThePowerKeyOnContainerBoot() {
        val app: Context = RuntimeEnvironment.getApplication()
        val state = WatchConsent(AtomicFile(File(app.noBackupFilesDir, "power_shortcut")))
        assertTrue(state.write(WatchChoice.START))
        try {
            HarmonyContainer.forTest = true
            PowerBootReceiver().onReceive(app, android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED))
            kotlinx.coroutines.runBlocking { PowerWatch.recover(app) }
            assertFalse(PowerWatch.permitted(app))
            assertEquals(WatchChoice.START, state.read())
            HarmonyContainer.forTest = false
            assertTrue(PowerWatch.permitted(app))
        } finally {
            HarmonyContainer.forTest = null
            state.write(WatchChoice.OFF)
        }
    }

    @Test fun stopBeforeAdbKeepsCleanupIntentButNeverRelightsShortcut() {
        val app: Context = RuntimeEnvironment.getApplication()
        val file = File(app.noBackupFilesDir, "power_shortcut")
        val state = WatchConsent(AtomicFile(file))
        assertTrue(state.write(WatchChoice.START))
        assertTrue(PowerWatch.enabled(app))
        assertTrue(PowerWatch.permitted(app))
        assertFalse(PowerWatch.pendingStop(app))
        assertTrue(state.write(WatchChoice.STOP))
        assertEquals(WatchChoice.STOP, WatchConsent(AtomicFile(file)).read())
        assertTrue(PowerWatch.pendingStop(app))
        assertFalse(PowerWatch.permitted(app))
        assertTrue(state.write(WatchChoice.OFF))
        assertFalse(PowerWatch.enabled(app))
        assertFalse(PowerWatch.permitted(app))
        assertFalse(file.exists())
    }

    @Test
    @Config(sdk = [36, 37], application = android.app.Application::class)
    fun serviceInspectionDisclosesOnlyConsentAndOneSecondVisibility() {
        val app = RuntimeEnvironment.getApplication()
        val service = Robolectric.buildService(EtaVoiceInteractionService::class.java).create()
        val state = WatchConsent(AtomicFile(File(app.noBackupFilesDir, "power_shortcut")))
        val backup = File(app.filesDir, "native_assistant_backup.json")
        val visible = File(app.filesDir, "native_assistant_wake.json")
        val dump = EtaVoiceInteractionService::class.java.getDeclaredMethod(
            "dump", FileDescriptor::class.java, PrintWriter::class.java, Array<String>::class.java,
        ).apply { isAccessible = true }
        fun inspect(): String {
            val result = StringWriter()
            dump.invoke(service.get(), FileDescriptor(), PrintWriter(result), arrayOf("pang-recent"))
            return result.toString().trim().lines().joinToString(" ")
        }
        try {
            android.provider.Settings.Global.putInt(app.contentResolver, android.provider.Settings.Global.BOOT_COUNT, 4)
            assertEquals("PANG_SHORTCUT=OFF", inspect())
            assertTrue(state.write(WatchChoice.START))
            assertEquals("PANG_SHORTCUT=ON PANG_RECENT=0", inspect())
            backup.writeText("{}")
            NativeAssistantWakeEvidence.recordVisible(app)
            assertEquals("PANG_SHORTCUT=ON PANG_RECENT=1", inspect())
            ShadowSystemClock.advanceBy(Duration.ofMillis(1_001))
            assertEquals("PANG_SHORTCUT=ON PANG_RECENT=0", inspect())
            assertTrue(state.write(WatchChoice.STOP))
            assertEquals("PANG_SHORTCUT=OFF", inspect())
        } finally {
            state.write(WatchChoice.OFF)
            backup.delete()
            visible.delete()
            service.destroy()
        }
    }
}
