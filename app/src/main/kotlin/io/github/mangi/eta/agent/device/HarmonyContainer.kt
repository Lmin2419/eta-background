package io.github.mangi.eta.agent.device

import android.content.Context
import android.os.Build

/**
 * 纯血鸿蒙上的安卓兼容容器（卓易通、出境易）。
 *
 * 容器自报安卓 16，`canPostPromotedNotifications` 也可能说行，但鸿蒙不显示安卓的实况通知；安卓的无障碍、无线调试、
 * Root 都没有；应用自己的悬浮窗能盖到鸿蒙桌面和状态栏上（用户真机照片，2026-12-26）。
 * 所以在这里进度靠悬浮胶囊，操作屏幕靠 [io.github.mangi.eta.agent.device.harmony.HarmonyLink]。
 */
internal object HarmonyContainer {
    /** 卓易通自己的两个包，在容器里看得到。 */
    private val HOSTS = listOf("com.zhuoyi.appstore.lite", "com.zhuoyi.browser")

    @Volatile private var detected: Boolean? = null

    /** 手上没有 Context 时用：以前查过、确实在容器里。 */
    val known: Boolean get() = (forTest ?: detected) == true

    fun active(context: Context): Boolean = forTest ?: detected ?: detect(Build.MANUFACTURER, Build.VERSION.SDK_INT) { name ->
        runCatching { context.packageManager.getPackageInfo(name, 0) }.isSuccess
    }.also { detected = it }

    /** 华为自己的安卓系统停在安卓 12，报到 16 的只有容器；厂商名被改掉时看卓易通在不在。 */
    internal fun detect(manufacturer: String?, sdk: Int, installed: (String) -> Boolean): Boolean =
        manufacturer.equals("HUAWEI", ignoreCase = true) && sdk >= Build.VERSION_CODES.BAKLAVA || HOSTS.any(installed)

    @androidx.annotation.VisibleForTesting
    @Volatile internal var forTest: Boolean? = null
}
