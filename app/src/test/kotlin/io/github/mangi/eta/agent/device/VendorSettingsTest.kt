package io.github.mangi.eta.agent.device

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import io.github.mangi.eta.agent.device.VendorSettings.Destination
import io.github.mangi.eta.agent.device.VendorSettings.VivoSwitch
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN")
class VendorSettingsTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val pkg = "example.pang"

    @Test fun identityUsesOnlyManufacturerBrandAndSystemProperty() {
        assertFalse(VendorSettings.isVivo("Other", "Phone") { "" })
        assertTrue(VendorSettings.isVivo("ViVo", "Phone") { "" })
        assertTrue(VendorSettings.isVivo("Other", "iQOO") { "" })
        assertTrue(VendorSettings.isVivo("Other", "Phone") { if (it == "ro.vivo.os.version") "F1" else "" })
    }

    @Test fun launchTriesActualActivitiesAndKeepsTheRightHint() {
        for (item in VivoSwitch.entries) {
            val detail = "com.vivo.permissionmanager/.activity.SoftPermissionDetailActivity"
            val permissions = "com.vivo.permissionmanager/.activity.PurviewTabActivity"
            val expected = when (item) {
                VivoSwitch.AUTO_START -> listOf(detail, "com.vivo.permissionmanager/.activity.BgStartUpManagerActivity", permissions)
                VivoSwitch.BATTERY -> listOf(
                    "com.vivo.abe/com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity",
                    "com.iqoo.secure/.ui.phoneoptimize.AddWhiteListActivity",
                )
                else -> listOf(detail, permissions)
            }
            for (success in 0..expected.size + 1) {
                val attempted = mutableListOf<String>()
                val result = VendorSettings.launch(pkg, item) { intent ->
                    assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
                    val component = intent.component
                    if (component == null) {
                        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
                        assertEquals("package:$pkg", intent.dataString)
                    } else assertEquals(pkg, intent.getStringExtra("packagename"))
                    attempted += component?.flattenToShortString() ?: "details"
                    if (attempted.size <= success) {
                        if (attempted.size % 2 == 0) throw SecurityException()
                        throw ActivityNotFoundException()
                    }
                }
                assertEquals((expected + "details").take(success + 1), attempted)
                assertEquals(when {
                    success < expected.size -> Destination.VENDOR
                    success == expected.size -> Destination.DETAILS
                    else -> Destination.UNAVAILABLE
                }, result)
                val hint = VendorSettings.hint(context, item, result)
                assertTrue(hint.contains(context.getString(if (result == Destination.VENDOR) item.title else item.path)))
                assertEquals(result != Destination.VENDOR, hint.contains("不同版本名字略有不同"))
            }
        }
    }

    @Test fun onlyTheUserCanConfirmAndDiagnosticsDoNotClaimUntestedRoutes() {
        val item = VivoSwitch.AUTO_START
        try {
            VendorSettings.setVivoVersionForTest("F1")
            assertTrue(VendorSettings.isVivo())
            val info = VendorSettings.diagnostics(context)
            assertEquals("F1", info.getString("ro.vivo.os.version"))
            assertTrue(info.getJSONObject("entries").length() == 4)
            assertEquals("UNTRIED", info.getJSONObject("entries").getString(item.name))
            assertTrue(VendorSettings.confirmed(context).isEmpty())
            VendorSettings.confirm(context, item, true)
            assertEquals(setOf(item), VendorSettings.confirmed(context))
            VendorSettings.confirm(context, item, false)
            assertTrue(VendorSettings.confirmed(context).isEmpty())
        } finally { VendorSettings.setVivoVersionForTest(null) }
    }
}
