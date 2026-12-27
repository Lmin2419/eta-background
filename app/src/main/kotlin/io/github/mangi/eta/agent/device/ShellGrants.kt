package io.github.mangi.eta.agent.device

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService

/**
 * 「一键全部开启」要开的权限（31 号方案 31.1、33 号方案第 5 节）。三条通道共用：Root、内置无线调试
 * （`adb/WirelessAdb`）和备选的 Shizuku（[ShizukuAccess]）；挑哪条见 [OneTapGrants]。
 *
 * 2026122204 起（用户要求「全部开启」）连麦克风、位置、日历、本地网络这几个系统弹窗里的权限也一起开，
 * 只开 App 清单里声明过的。按钮旁边写明会开哪些，不想给的随时能在系统设置里单独关。
 * 这里补齐的设置手机重启后都还在。这里只拼命令，不执行；测试用假的执行器。
 */
internal object ShellGrants {
    /** 一步：编号（界面按它取名字）和要跑的 shell 命令。[optional] 的步骤是锦上添花，没成功也不算失败。 */
    internal data class Step(val id: String, val commands: List<String>, val optional: Boolean = false, val minSdk: Int = 30)

    internal data class Result(val id: String, val ok: Boolean, val detail: String = "", val optional: Boolean = false)

    /** 执行一条 shell 命令，返回退出码和输出。 */
    internal fun interface Shell {
        fun run(command: String): ShellOutput
    }

    internal data class ShellOutput(val exitCode: Int, val stdout: String = "", val stderr: String = "")

    /**
     * 要跑的步骤。[accessibilityComponent] 是无障碍服务的完整组件名（`包名/类名`），
     * [notificationListener] 是通知读取服务的组件名；[enabledServices] 是现在
     * `enabled_accessibility_services` 的值（读不到传 null，只追加不覆盖）。
     * [localNetwork]：安卓 17 起「本地网络」是要授予的权限，更早的系统没有这一项。
     * [xiaomi]：小米系统自己加的几项（自启动、锁屏显示、后台弹出界面、应用列表）。
     */
    fun steps(
        packageName: String,
        accessibilityComponent: String,
        notificationListener: String,
        enabledServices: String?,
        localNetwork: Boolean = false,
        xiaomi: Boolean = false,
        sdk: Int = Int.MAX_VALUE,
    ): List<Step> {
        val pkg = quote(packageName)
        fun grant(vararg names: String) = names.map { "pm grant $pkg android.permission.$it" }
        return listOfNotNull(
            // 侧载应用在安卓 13 起被「受限设置」挡着，系统设置里点不开无障碍；先解开。
            Step("restricted_settings", listOf("appops set $pkg ACCESS_RESTRICTED_SETTINGS allow"), minSdk = 33),
            // 授予后 App 自己就能在无障碍被系统关掉时重新打开（重启后也有效）。
            Step("secure_settings", listOf("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS")),
            Step("accessibility", listOf(
                "settings put secure enabled_accessibility_services ${quote(appendService(enabledServices, accessibilityComponent))}",
                "settings put secure accessibility_enabled 1",
            )),
            Step("overlay", listOf("appops set $pkg SYSTEM_ALERT_WINDOW allow")),
            Step("notifications", listOf("pm grant $pkg android.permission.POST_NOTIFICATIONS"), minSdk = 33),
            Step("background", listOf(
                "cmd deviceidle whitelist +$pkg",
                "appops set $pkg RUN_ANY_IN_BACKGROUND allow",
                "appops set $pkg RUN_IN_BACKGROUND allow",
            )),
            Step("usage_access", listOf("appops set $pkg GET_USAGE_STATS allow")),
            Step("all_files", listOf("appops set $pkg MANAGE_EXTERNAL_STORAGE allow")),
            Step("notification_history", listOf("cmd notification allow_listener ${quote(notificationListener)}")),
            Step("notification_policy", listOf("cmd notification allow_dnd $pkg")),
            Step("exact_alarm", listOf("appops set $pkg SCHEDULE_EXACT_ALARM allow"), minSdk = 31),
            Step("microphone", grant("RECORD_AUDIO")),
            // 后台位置要在前台位置之后给。
            Step("location", grant("ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION", "ACCESS_BACKGROUND_LOCATION")),
            Step("calendar", grant("READ_CALENDAR", "WRITE_CALENDAR")),
            Step("local_network", grant("ACCESS_LOCAL_NETWORK")).takeIf { localNetwork },
            // 长时间不打开也不自动收回权限。
            Step("keep_permissions", listOf("appops set $pkg AUTO_REVOKE_PERMISSIONS_IF_UNUSED ignore")),
            Step("xiaomi", XIAOMI_OPS.map { "appops set $pkg $it allow" }, optional = true).takeIf { xiaomi },
        ).filter { sdk >= it.minSdk }
    }

    /** 这台手机、这个 App 的步骤。 */
    fun stepsFor(context: Context): List<Step> = steps(
        packageName = context.packageName,
        accessibilityComponent = ComponentName(context, AgentAccessibilityService::class.java).flattenToString(),
        notificationListener = ComponentName(context, AgentNotificationHistoryService::class.java).flattenToString(),
        enabledServices = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull(),
        localNetwork = LocalNetworkPermission.accessState(context) != LocalNetworkPermission.AccessState.NOT_REQUIRED,
        xiaomi = isXiaomi(Build.MANUFACTURER),
        sdk = Build.VERSION.SDK_INT,
    )

    fun isXiaomi(manufacturer: String?): Boolean = manufacturer.orEmpty().lowercase() in setOf("xiaomi", "redmi", "poco")

    fun isOplus(manufacturer: String?): Boolean = manufacturer.orEmpty().lowercase() in setOf("oppo", "oneplus", "realme")

    /** 系统不让 shell 授权：小米要另开「USB 调试（安全设置）」，OPPO 系要开「禁止权限监控」。 */
    fun refusedBySystem(results: List<Result>): Boolean =
        results.any { !it.ok && !it.optional && ("SecurityException" in it.detail || "GRANT_RUNTIME_PERMISSIONS" in it.detail) }

    /** 小米系统的私有开关编号：自启动、锁屏显示、后台弹出界面、获取应用列表。 */
    private val XIAOMI_OPS = listOf(10008, 10020, 10021, 10022)

    /** 一步一步跑，一步失败不影响下一步；一步里的命令有一条失败，这一步就算失败。 */
    fun run(steps: List<Step>, shell: Shell): List<Result> = steps.map { step ->
        var failure: String? = null
        for (command in step.commands) {
            val output = runCatching { shell.run(command) }
                .getOrElse { ShellOutput(-1, stderr = it.javaClass.simpleName) }
            if (output.exitCode != 0 || output.stderr.contains("Exception") || output.stdout.startsWith("Error")) {
                failure = output.stderr.ifBlank { output.stdout }.lineSequence().firstOrNull { it.isNotBlank() }
                    ?.take(160) ?: "exit=${output.exitCode}"
                // 锦上添花的步骤里各条互不相干，一条不认也接着试下一条。
                if (!step.optional) break
            }
        }
        Result(step.id, failure == null, failure.orEmpty(), step.optional)
    }

    /** 把服务追加到冒号分隔的列表里；已经在了就原样返回。 */
    fun appendService(current: String?, component: String): String {
        val existing = current.orEmpty().split(':').map(String::trim).filter { it.isNotEmpty() && it != "null" }
        if (existing.any { it.equals(component, ignoreCase = true) }) return existing.joinToString(":")
        return (existing + component).joinToString(":")
    }

    /** 单引号包起来给 sh 用；值里的单引号转成 '\''。 */
    fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
