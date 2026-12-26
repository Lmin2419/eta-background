package io.github.mangi.eta.agent.device

import android.content.Context
import android.os.Build
import io.github.mangi.eta.assistant.PowerKeyAdapterSettings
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

    @Volatile private var detected: Boolean? = null

    /** 用户自己选的手机系统；没选过是 null，按认出来的。 */
    internal val chosen: Boolean? get() = when (Prefs.phoneSystem()) { HARMONY -> true; ANDROID -> false; else -> null }

    /** 手上没有 Context 时用：选过，或者以前查过、确实在容器里。 */
    val known: Boolean get() = (forTest ?: chosen ?: detected) == true

    fun choose(harmony: Boolean) { Prefs.setPhoneSystem(if (harmony) HARMONY else ANDROID) }

    /** 诊断只带两个包的在场与否、命中属性的名称，不记录属性值。 */
    data class Evidence(val store: Boolean, val browser: Boolean, val vendorKeys: List<String>)

    fun evidence(context: Context): Evidence {
        fun installed(name: String) = runCatching { context.packageManager.getPackageInfo(name, 0) }.isSuccess
        return Evidence(installed(HOSTS.first()), installed(HOSTS.last()),
            ANDROID_ROMS.filter { PowerKeyAdapterSettings.property(it).isNotBlank() })
    }

    fun active(context: Context): Boolean = forTest ?: chosen ?: detected ?: evidence(context).let { signals ->
        detect(Build.MANUFACTURER, Build.VERSION.SDK_INT,
            { if (it in signals.vendorKeys) "present" else "" },
            { if (it == HOSTS.first()) signals.store else signals.browser })
    }.also { detected = it }

    /** 华为自己的安卓系统停在安卓 12，报到 16 的只有容器；厂商名被改掉时看卓易通在不在。 */
    internal fun detect(
        manufacturer: String?,
        sdk: Int,
        property: (String) -> String = { "" },
        installed: (String) -> Boolean,
    ): Boolean {
        if (ANDROID_ROMS.any { property(it).isNotBlank() }) return false
        return manufacturer.equals("HUAWEI", ignoreCase = true) && sdk >= Build.VERSION_CODES.BAKLAVA || HOSTS.any(installed)
    }

    @androidx.annotation.VisibleForTesting
    @Volatile internal var forTest: Boolean? = null
}
