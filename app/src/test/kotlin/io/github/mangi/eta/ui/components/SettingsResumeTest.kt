package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import io.github.mangi.eta.ui.screens.settings.rememberOnResume
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SettingsResumeTest {
    @Test fun mountingASettingsRowReadsTheDeviceOnceAndReturningRefreshesIt() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val key = mutableStateOf(0)
        var reads = 0
        val panel = Stage3TestPanel(host.get()) {
            rememberOnResume(key.value) { ++reads }
        }
        try {
            panel.advance(10)
            assertEquals(1, reads)
            key.value++
            panel.advance(10)
            assertEquals(2, reads)
            host.pause().resume()
            panel.advance(10)
            assertEquals(3, reads)
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
