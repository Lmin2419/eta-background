package io.github.mangi.eta.agent.device

/**
 * 免 Root 一键补齐的权限（31 号方案 31.1）。两条通道共用：内置无线调试（`adb/WirelessAdb`，2026122102 起默认）
 * 和备选的 Shizuku（[ShizukuAccess]）。
 *
 * 两条都是 ADB shell 身份（uid 2000），不是 Root：能改系统设置、给自己授予 shell 能授予的权限，
 * 不能跑后台虚拟屏引擎（引擎要 uid 0）。这里补齐的设置手机重启后都还在。
 *
 * 只补「要跳好几层系统设置」的那几项；麦克风、位置、日历这类隐私权限不碰，照旧由你在系统弹窗里点。
 * 这里只拼命令，不执行；执行见 `WirelessAdb.grantAll` 和 [ShizukuAccess.grantAll]，测试用假的执行器。
 */
internal object ShellGrants {
    /** 一步：编号（界面按它取名字）和要跑的 shell 命令。 */
    internal data class Step(val id: String, val commands: List<String>)

    internal data class Result(val id: String, val ok: Boolean, val detail: String = "")

    /** 执行一条 shell 命令，返回退出码和输出。 */
    internal fun interface Shell {
        fun run(command: String): ShellOutput
    }

    internal data class ShellOutput(val exitCode: Int, val stdout: String = "", val stderr: String = "")

    /**
     * 要跑的步骤。[accessibilityComponent] 是无障碍服务的完整组件名（`包名/类名`），
     * [notificationListener] 是通知读取服务的组件名；[enabledServices] 是现在
     * `enabled_accessibility_services` 的值（读不到传 null，只追加不覆盖）。
     */
    fun steps(
        packageName: String,
        accessibilityComponent: String,
        notificationListener: String,
        enabledServices: String?,
    ): List<Step> {
        val pkg = quote(packageName)
        return listOf(
            // 侧载应用在安卓 13 起被「受限设置」挡着，系统设置里点不开无障碍；先解开。
            Step("restricted_settings", listOf("appops set $pkg ACCESS_RESTRICTED_SETTINGS allow")),
            // 授予后 App 自己就能在无障碍被系统关掉时重新打开（重启后也有效）。
            Step("secure_settings", listOf("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS")),
            Step("accessibility", listOf(
                "settings put secure enabled_accessibility_services ${quote(appendService(enabledServices, accessibilityComponent))}",
                "settings put secure accessibility_enabled 1",
            )),
            Step("overlay", listOf("appops set $pkg SYSTEM_ALERT_WINDOW allow")),
            Step("notifications", listOf("pm grant $pkg android.permission.POST_NOTIFICATIONS")),
            Step("background", listOf(
                "cmd deviceidle whitelist +$pkg",
                "appops set $pkg RUN_ANY_IN_BACKGROUND allow",
                "appops set $pkg RUN_IN_BACKGROUND allow",
            )),
            Step("usage_access", listOf("appops set $pkg GET_USAGE_STATS allow")),
            Step("all_files", listOf("appops set $pkg MANAGE_EXTERNAL_STORAGE allow")),
            Step("notification_history", listOf("cmd notification allow_listener ${quote(notificationListener)}")),
            Step("notification_policy", listOf("cmd notification allow_dnd $pkg")),
            Step("exact_alarm", listOf("appops set $pkg SCHEDULE_EXACT_ALARM allow")),
            // 长时间不打开也不自动收回权限。
            Step("keep_permissions", listOf("appops set $pkg AUTO_REVOKE_PERMISSIONS_IF_UNUSED ignore")),
        )
    }

    /** 一步一步跑，一步失败不影响下一步；一步里的命令有一条失败，这一步就算失败。 */
    fun run(steps: List<Step>, shell: Shell): List<Result> = steps.map { step ->
        var failure: String? = null
        for (command in step.commands) {
            val output = runCatching { shell.run(command) }
                .getOrElse { ShellOutput(-1, stderr = it.javaClass.simpleName) }
            if (output.exitCode != 0 || output.stderr.contains("Exception") || output.stdout.startsWith("Error")) {
                failure = output.stderr.ifBlank { output.stdout }.lineSequence().firstOrNull { it.isNotBlank() }
                    ?.take(160) ?: "exit=${output.exitCode}"
                break
            }
        }
        Result(step.id, failure == null, failure.orEmpty())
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
