package io.github.mangi.eta.agent.scheduler

import android.app.Application
import android.content.Intent
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SchedulerPlatformTest {
    @Test fun minimumSupportedApiTargetsThisAppWithoutGrantingAnything() {
        val app = RuntimeEnvironment.getApplication()
        with(ScheduledTaskHealthChecker) {
            val targets = listOf(
                exactAlarmSettingsIntent(app) to Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                batteryOptimizationIntent(app) to Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                appDetailsIntent(app) to Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            )
            for ((intent, action) in targets) {
                assertEquals(action, intent.action)
                assertEquals("package:" + app.packageName, intent.dataString)
                assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
            }
        }
    }
}
