package io.github.mangi.eta.agent.device

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.provider.Settings
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class)
class AccessibilityRecoveryNoticeTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val manager get() = app.getSystemService(NotificationManager::class.java)

    @Test fun onlyOneReminderUntilTheServiceReallyReconnects() {
        shadowOf(app).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS)
        assertFalse(ShizukuAccess.healAccessibility(app))
        assertTrue(manager.activeNotifications.isEmpty())
        AccessibilityRecoveryNotice.connected(app)
        assertFalse(ShizukuAccess.healAccessibility(app))
        val row = manager.activeNotifications.single()
        assertEquals(app.getString(R.string.device_accessibility_lost_title), row.notification.extras.getCharSequence("android.title"))
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(row.notification.contentIntent).savedIntent.action)
        manager.cancel(row.id)
        repeat(3) { assertFalse(ShizukuAccess.healAccessibility(app)) }
        assertTrue(manager.activeNotifications.isEmpty())
        AccessibilityRecoveryNotice.connected(app)
        assertFalse(ShizukuAccess.healAccessibility(app))
        assertEquals(1, manager.activeNotifications.size)
        AccessibilityRecoveryNotice.connected(app)
        assertTrue(manager.activeNotifications.isEmpty())
    }

    @Test fun successfulRestoreKeepsOtherServicesAndDoesNotNotify() {
        val other = "example.reader/example.reader.Service"
        val resolver = app.contentResolver
        Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, other)
        AccessibilityRecoveryNotice.connected(app)
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS)
        assertTrue(ShizukuAccess.healAccessibility(app))
        val own = ComponentName(app, AgentAccessibilityService::class.java).flattenToString()
        assertEquals("$other:$own", Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES))
        assertEquals(1, Settings.Secure.getInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED))
        assertFalse(ShizukuAccess.healAccessibility(app))
        assertTrue(manager.activeNotifications.isEmpty())
    }
}
