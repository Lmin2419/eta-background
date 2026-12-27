package io.github.mangi.eta.agent.device

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.content.edit
import io.github.mangi.eta.config.Prefs

/**
 * 纯血鸿蒙上的安卓兼容容器（卓易通、出境易）。
 *
 * 容器自报安卓 16，`canPostPromotedNotifications` 也可能说行，但鸿蒙不显示安卓的实况通知；安卓的无障碍、无线调试、
 * Root 都没有；应用自己的悬浮窗能盖到鸿蒙桌面和状态栏上（用户真机照片，2026-12-26）。
 * 所以在这里进度靠悬浮胶囊，状态栏下方留一句能点开的短话。
 */
internal object HarmonyContainer {
    /** 卓易通自己的两个包，在容器里看得到。 */
    private val HOSTS = listOf("com.zhuoyi.appstore.lite", "com.zhuoyi.browser")

    // 普通安卓手机也可以装上这两个包。只认有值的厂商系统属性，不按机型、品牌猜。
    private val ANDROID_ROMS = listOf(
        "ro.vivo.os.version", "ro.miui.ui.version.name", "ro.mi.os.version.name",
        "ro.build.version.oplusrom", "ro.build.version.oneui",
    )

    private const val ANDROID = "android"
    private const val HARMONY = "harmony"

    enum class Detection { YES, NO, UNSURE }

    @androidx.annotation.VisibleForTesting
    @Volatile internal var detected: Detection? = null

    /** 用户自己选的手机系统；没选过是 null，按认出来的。 */
    internal val chosen: Boolean? get() = when (Prefs.phoneSystem()) { HARMONY -> true; ANDROID -> false; else -> null }

    /** 手上没有 Context 时用：选过，或者以前查过、确实在容器里。 */
    val known: Boolean get() = forTest ?: chosen ?: (detected == Detection.YES)

    fun choose(harmony: Boolean) {
        markAsked()
        Prefs.setPhoneSystem(if (harmony) HARMONY else ANDROID)
    }

    /** 诊断只带两个包的在场与否、命中属性的名称，不记录属性值。 */
    data class Evidence(val store: Boolean, val browser: Boolean, val vendorKeys: List<String>)

    fun evidence(context: Context): Evidence {
        fun installed(name: String) = runCatching { context.packageManager.getPackageInfo(name, 0) }.isSuccess
        return Evidence(installed(HOSTS.first()), installed(HOSTS.last()),
            ANDROID_ROMS.filter { VendorSettings.property(it).isNotBlank() })
    }

    fun active(context: Context): Boolean = forTest ?: chosen ?: (detection(context) == Detection.YES)

    /** 只把确定的证据当成识别成功。厂商属性可能随着容器一起带进来。 */
    fun detection(context: Context): Detection {
        detected?.let { return it }
        val signals = evidence(context)
        val info = listOf(Build.DISPLAY, Build.FINGERPRINT, Build.VERSION.RELEASE).joinToString(" ")
        return classify(Build.MANUFACTURER, Build.VERSION.SDK_INT, signals, Build.BRAND, info) {
            runCatching {
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).resolveActivity(context.packageManager) != null
            }.getOrDefault(false)
        }.also { detected = it }
    }

    internal fun classify(
        manufacturer: String?,
        sdk: Int,
        signals: Evidence,
        brand: String = "",
        system: String = "",
        accessibilitySettings: () -> Boolean = { true },
    ): Detection {
        val maker = manufacturer.orEmpty().trim()
        val huawei = maker.equals("Huawei", ignoreCase = true) || maker == "华为" || maker == "華為"
        if (huawei && sdk >= Build.VERSION_CODES.TIRAMISU) return Detection.YES
        if ((signals.store || signals.browser) && signals.vendorKeys.isEmpty()) return Detection.YES
        if (signals.vendorKeys.isNotEmpty() && !huawei) return Detection.NO
        if (listOf("huawei", "honor", "华为", "華為", "荣耀", "榮耀").any {
                maker.contains(it, ignoreCase = true) || brand.contains(it, ignoreCase = true)
            } || listOf("harmony", "ohos", "zhuoyi").any { system.contains(it, ignoreCase = true) } ||
            !accessibilitySettings()) return Detection.UNSURE
        return Detection.NO
    }

    /**
     * 升级后打开应用时，旧版见过悬浮窗但没回答的用户也能选一次。两个任务服务仍只在拿不准
     * 或旧版误选安卓时补问。任一入口问过或明确选过后，其他入口都不再问。
     */
    internal fun shouldAsk(context: Context, atLaunch: Boolean = false): Boolean {
        if (forTest != null) return false
        val prefs = Prefs.localAgentPreferences() ?: return false
        if (atLaunch) return chosen == null && !prefs.getBoolean(ASKED_WITH_OPTIONS, false) &&
            detection(context) != Detection.NO
        return !prefs.getBoolean(ASKED, false) && when (chosen) {
            null -> detection(context) == Detection.UNSURE
            false -> detection(context) == Detection.YES
            true -> false
        }
    }

    internal fun markAsked() {
        Prefs.localAgentPreferences()?.edit {
            putBoolean(ASKED, true)
            putBoolean(ASKED_WITH_OPTIONS, true)
        }
    }

    private const val ASKED = "phone_system_asked"
    private const val ASKED_WITH_OPTIONS = "phone_system_options_shown"

    @androidx.annotation.VisibleForTesting
    internal fun detect(
        manufacturer: String?,
        sdk: Int,
        property: (String) -> String = { "" },
        installed: (String) -> Boolean,
    ): Boolean = classify(manufacturer, sdk, Evidence(installed(HOSTS.first()), installed(HOSTS.last()),
        ANDROID_ROMS.filter { property(it).isNotBlank() })) == Detection.YES

    @androidx.annotation.VisibleForTesting
    @Volatile internal var forTest: Boolean? = null
}
