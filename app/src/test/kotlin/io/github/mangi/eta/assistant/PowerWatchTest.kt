package io.github.mangi.eta.assistant

import android.content.Context
import android.util.AtomicFile
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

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
}
