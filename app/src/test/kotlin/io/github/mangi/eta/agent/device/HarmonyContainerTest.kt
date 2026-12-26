package io.github.mangi.eta.agent.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 认出纯血鸿蒙上的卓易通：只有那里要绕开系统实况。 */
class HarmonyContainerTest {
    private fun detect(maker: String?, sdk: Int, vararg installed: String) = HarmonyContainer.detect(maker, sdk, installed = installed::contains)

    @Test fun huaweiReportingAndroid16IsTheContainer() {
        assertTrue(detect("HUAWEI", 36))
        assertTrue(detect("huawei", 37))
    }

    @Test fun olderHuaweiPhonesAndOtherMakersAreNot() {
        assertFalse("鸿蒙 4 还是真安卓 12", detect("HUAWEI", 31))
        listOf("Xiaomi", "samsung", "HONOR", null).forEach { assertFalse(detect(it, 36)) }
    }

    @Test fun otherRomOverridesInstalledAppsButCannotHideHuaweiAboveAndroid12() {
        val installed = setOf("com.zhuoyi.appstore.lite", "com.zhuoyi.browser")
        for (name in listOf("ro.vivo.os.version", "ro.miui.ui.version.name", "ro.mi.os.version.name",
            "ro.build.version.oplusrom", "ro.build.version.oneui")) {
            val property = { key: String -> if (key == name) "V1" else "" }
            assertFalse(name, HarmonyContainer.detect("vivo", 30, property, installed::contains))
            assertFalse(name, HarmonyContainer.detect("Huawei", 32, property, installed::contains))
            assertTrue(name, HarmonyContainer.detect("Huawei", 33, property, installed::contains))
            assertTrue(name, HarmonyContainer.detect("Huawei", 36, property, installed::contains))
        }
        assertTrue(HarmonyContainer.detect("Huawei", 36, { "  " }) { false })
    }

    @Test fun theContainersOwnAppGivesItAwayWhateverTheMaker() {
        assertTrue(detect("unknown", 36, "com.zhuoyi.appstore.lite"))
        assertTrue(detect(null, 31, "com.zhuoyi.browser"))
    }

    @Test fun uncertainCluesOnlyAskAndNeverActivateTheContainer() {
        val empty = HarmonyContainer.Evidence(false, false, emptyList())
        val ask = HarmonyContainer.Detection.UNSURE
        val ordinary = HarmonyContainer.Detection.NO
        for (name in listOf("Honor", "華為", "HUAWEI Mobile", "荣耀")) {
            assertEquals(ask, HarmonyContainer.classify(name, 32, empty))
            assertEquals(ask, HarmonyContainer.classify("", 36, empty, brand = name))
        }
        for (value in listOf("HarmonyOS", "ohOS", "ZhuoYi")) {
            assertEquals(ask, HarmonyContainer.classify("", 37, empty, system = value))
        }
        assertEquals(ordinary, HarmonyContainer.classify("other", 37, empty))
        assertEquals(ask, HarmonyContainer.classify("other", 37, empty) { false })
        assertEquals(ordinary, HarmonyContainer.classify("other", 37,
            empty.copy(vendorKeys = listOf("ro.vivo.os.version")), "Honor", "Harmony") { false })
    }
}
