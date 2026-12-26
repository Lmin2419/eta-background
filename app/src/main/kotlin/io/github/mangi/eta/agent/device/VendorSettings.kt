package io.github.mangi.eta.agent.device

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import org.json.JSONObject

/** 只尝试实际跳转。包可见性限制会把能打开的设置页也藏起来。 */
internal object VendorSettings {
    private const val VIVO_VERSION = "ro.vivo.os.version"
    private const val PREFS = "vendor_settings"
    @Volatile private var testVersion: String? = null

    /** 仅供调试包内的模拟器巡检调用，不接受外部 Intent。 */
    fun setVivoVersionForTest(version: String?) {
        if (BuildConfig.DEBUG) testVersion = version
    }

    fun property(name: String): String {
        if (BuildConfig.DEBUG && name == VIVO_VERSION) testVersion?.let { return it }
        return runCatching {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java, String::class.java)
                .invoke(null, name, "") as String
        }.getOrDefault("")
    }

    fun isVivo(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty(),
        read: (String) -> String = ::property,
    ): Boolean = listOf(manufacturer, brand).any { it.lowercase() in setOf("vivo", "iqoo") } ||
        read(VIVO_VERSION).isNotBlank()

    enum class VivoSwitch(@StringRes val title: Int, @StringRes val reason: Int, @StringRes val path: Int) {
        AUTO_START(R.string.vivo_start, R.string.vivo_start_reason, R.string.vivo_start_path),
        BACKGROUND(R.string.vivo_popup, R.string.vivo_popup_reason, R.string.vivo_popup_path),
        LOCK_SCREEN(R.string.vivo_lock, R.string.vivo_lock_reason, R.string.vivo_lock_path),
        BATTERY(R.string.vivo_battery, R.string.vivo_battery_reason, R.string.vivo_battery_path),
    }

    enum class Destination { VENDOR, DETAILS, UNAVAILABLE }

    private fun routes(pkg: String, item: VivoSwitch): List<Intent> = buildList {
        fun vendor(app: String, page: String) {
            add(Intent().setComponent(ComponentName(app, page))
                .putExtra("packagename", pkg).putExtra("packageName", pkg))
        }
        if (item == VivoSwitch.BATTERY) {
            // 系统包名和类名前缀不同。
            vendor("com.vivo.abe", "com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity")
            vendor("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity")
        } else {
            val manager = "com.vivo.permissionmanager"
            vendor(manager, "$manager.activity.SoftPermissionDetailActivity")
            if (item == VivoSwitch.AUTO_START) vendor(manager, "$manager.activity.BgStartUpManagerActivity")
            vendor(manager, "$manager.activity.PurviewTabActivity")
        }
        add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)))
    }

    internal fun launch(pkg: String, item: VivoSwitch, start: (Intent) -> Unit): Destination {
        for (intent in routes(pkg, item)) {
            try {
                start(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return if (intent.component != null) Destination.VENDOR else Destination.DETAILS
            } catch (_: ActivityNotFoundException) {
                // Another system version may use the next component.
            } catch (_: SecurityException) {
                // Some ROMs do not export the per-app activity.
            }
        }
        return Destination.UNAVAILABLE
    }

    fun hint(context: Context, item: VivoSwitch, destination: Destination): String =
        if (destination == Destination.VENDOR) context.getString(R.string.vivo_find, context.getString(item.title))
        else context.getString(R.string.vivo_manual, context.getString(item.path))

    fun open(context: Context, item: VivoSwitch): Destination {
        val destination = launch(context.packageName, item, context::startActivity)
        context.getSharedPreferences(PREFS, 0).edit().putString("entry_${item.name}", destination.name).apply()
        return destination
    }

    fun confirmed(context: Context): Set<VivoSwitch> {
        val prefs = context.getSharedPreferences(PREFS, 0)
        return VivoSwitch.entries.filterTo(mutableSetOf()) { prefs.getBoolean("confirmed_${it.name}", false) }
    }

    fun confirm(context: Context, item: VivoSwitch, value: Boolean) {
        context.getSharedPreferences(PREFS, 0).edit().putBoolean("confirmed_${item.name}", value).apply()
    }

    /** 只记真正尝试过的入口，没试过就写未知，不把入口能打开当作已授权。 */
    fun diagnostics(context: Context): JSONObject {
        val prefs = context.getSharedPreferences(PREFS, 0)
        return JSONObject().put("system", property("ro.vivo.os.name").ifBlank { "vivo" }.take(48))
            .put(VIVO_VERSION, property(VIVO_VERSION).take(48)).put("android", Build.VERSION.RELEASE)
            .put("entries", JSONObject().apply {
                VivoSwitch.entries.forEach { item ->
                    val last = prefs.getString("entry_${item.name}", null)
                    put(item.name, Destination.entries.firstOrNull { it.name == last }?.name ?: "UNTRIED")
                }
            })
    }
}
