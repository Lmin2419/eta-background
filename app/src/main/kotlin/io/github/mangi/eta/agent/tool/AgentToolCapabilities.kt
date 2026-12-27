package io.github.mangi.eta.agent.tool

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.accessibility.AccessibilityProtectionClient
import io.github.mangi.eta.agent.device.AgentNotificationHistoryService
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.model.AgentUnifiedOperationCatalog
import io.github.mangi.eta.agent.model.AgentTerminalToolCatalog
import io.github.mangi.eta.agent.operate.ScreenOperator
import io.github.mangi.eta.agent.device.RootAccessState
import io.github.mangi.eta.agent.device.RootAccess
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** 每轮冻结的运行条件；不包含用户开关，也不触发授权请求。 */
internal data class AgentToolCapabilities(
    val rootAvailable: Boolean,
    val rootState: RootAccessState? = null,
    val lsposedAvailable: Boolean = false,
    val accessibilityAvailable: Boolean = true,
    val accessibilityRecoveryAvailable: Boolean = false,
    val notificationsAllowed: Boolean = true,
    val usageAllowed: Boolean = true,
    val locationAllowed: Boolean = true,
    val colorOs: Boolean = true,
    val calendarReadable: Boolean = true,
    val calendarWritable: Boolean = true,
    val flashlightAvailable: Boolean = true,
    val hotspotAvailable: Boolean = true,
    val nfcAvailable: Boolean = true,
    val nightLightAvailable: Boolean = true,
    /** 没有 Root 但配对过内置无线调试：能直接切 [ShellSwitches.targets] 这几个系统开关。 */
    val shellSwitches: Boolean = false,
    val harmonyContainer: Boolean = false,
) {
    val canUseRoot get() = rootAvailable && !harmonyContainer

    fun unavailableCode(name: String): String? {
        if (harmonyContainer && ContainerScreenPolicy.applies(name)) {
            return if (AgentToolRequirements.requiresAccessibility(name)) "ACCESSIBILITY_UNAVAILABLE" else "DEVICE_UNSUPPORTED"
        }
        AgentConsolidatedTools.find(name)?.let { spec ->
            val codes = spec.members.map { unavailableCode(it.legacyName) }
            if (codes.any { it == null }) return null
            return codes.firstOrNull { it in PERMISSION_UNAVAILABLE_CODES }
                ?: codes.firstOrNull { it == "ROOT_REQUIRED" }
                ?: codes.firstOrNull()
        }
        if (name in setOf("get_flashlight", "set_flashlight") && !flashlightAvailable) return "DEVICE_UNSUPPORTED"
        if (name in setOf("get_hotspot", "set_hotspot") && !hotspotAvailable) return "DEVICE_UNSUPPORTED"
        val requirement = AgentToolRequirements.find(name) ?: return "UNKNOWN_TOOL"
        if (requirement.rootRequirement == RootRequirement.REQUIRED && !canUseRoot &&
            !(shellSwitches && !harmonyContainer && name == ShellSwitches.TOOL)
        ) return "ROOT_REQUIRED"
        if (requirement.lsposedRequirement == LsposedRequirement.REQUIRED && !lsposedAvailable) return "LSPOSED_REQUIRED"
        if (requirement.colorOs && !colorOs) return "DEVICE_UNSUPPORTED"
        if (requirement.accessibility && !accessibilityAvailable && !accessibilityRecoveryAvailable) {
            return "ACCESSIBILITY_UNAVAILABLE"
        }
        return when (requirement.systemAccess) {
            ToolSystemAccess.CALENDAR_READ -> if (canUseRoot || calendarReadable) null else "CALENDAR_PERMISSION_REQUIRED"
            ToolSystemAccess.CALENDAR_WRITE -> if (canUseRoot || calendarWritable) null else "CALENDAR_PERMISSION_REQUIRED"
            ToolSystemAccess.NONE -> null
            ToolSystemAccess.NOTIFICATIONS -> if (notificationsAllowed ||
                (canUseRoot && (name == "recent_notifications" ||
                    (name == "search_personal_orders" && colorOs)))
            ) null else "NOTIFICATION_ACCESS_REQUIRED"
            ToolSystemAccess.USAGE -> if (usageAllowed) null else "APP_USAGE_ACCESS_REQUIRED"
            ToolSystemAccess.LOCATION -> if (locationAllowed) null else "LOCATION_PERMISSION_REQUIRED"
        }
    }

    /** 带参数的精确可用性复核：归并工具按具体判别器检查对应子动作，非法判别器留给执行器返回 INVALID_ARGUMENT。 */
    fun unavailableCode(name: String, arguments: JSONObject): String? {
        if (harmonyContainer && name == "terminal" && arguments.optString("action") == "check_root") return "DEVICE_UNSUPPORTED"
        if (AgentConsolidatedTools.find(name) != null) {
            return when (val resolved = AgentConsolidatedTools.resolve(name, arguments)) {
                is AgentConsolidatedTools.Resolution.Matched -> unavailableCode(resolved.legacyName)
                is AgentConsolidatedTools.Resolution.InvalidSelector -> null
            }
        }
        return unavailableCode(name)
    }

    fun project(tools: JSONArray): JSONArray {
        val rootProjected = AgentToolRequirements.project(tools, canUseRoot, shellSwitches && !harmonyContainer)
        return JSONArray().also { visible ->
            for (index in 0 until rootProjected.length()) {
                val tool = rootProjected.getJSONObject(index)
                val name = tool.getJSONObject("function").getString("name")
                val projectedTool = if (AgentConsolidatedTools.find(name) != null) {
                    AgentConsolidatedTools.filterTool(tool) { member ->
                        unavailableCode(member.legacyName) == null
                    } ?: continue
                } else {
                    if (unavailableCode(name) != null) continue
                    tool
                }
                if (harmonyContainer) ContainerScreenPolicy.narrow(projectedTool.getJSONObject("function"))
                narrowSwitchTargetsIfNeeded(projectedTool.getJSONObject("function"), name)
                narrowContentMatchIfNeeded(projectedTool.getJSONObject("function"), name)
                visible.put(projectedTool)
            }
        }
    }

    private fun narrowSwitchTargetsIfNeeded(function: JSONObject, name: String) {
        // 只能用 shell 切时，能切的就那几个。
        val shellOnly = !rootAvailable && shellSwitches && name in setOf("set_device_state", "device_control")
        if (nfcAvailable && nightLightAvailable && !shellOnly) return
        val propertyKey = when (name) {
            "get_device_state", "set_device_state", "device_control" -> "target"
            "device_info" -> "switch_target"
            else -> return
        }
        val target = function.optJSONObject("parameters")
            ?.optJSONObject("properties")
            ?.optJSONObject(propertyKey)
            ?: return
        target.put(
            "enum",
            JSONArray(
                SystemStateControls.targets.filterNot {
                    it == "nfc" && !nfcAvailable || it == "night_light" && !nightLightAvailable ||
                        shellOnly && it !in ShellSwitches.targets
                },
            ),
        )
    }

    private fun narrowContentMatchIfNeeded(function: JSONObject, name: String) {
        if (colorOs) return
        if (name !in setOf("search_media", "search_files", "personal_search")) return
        val matchProp = function.optJSONObject("parameters")
            ?.optJSONObject("properties")
            ?.optJSONObject("match")
            ?: return
        matchProp.put("enum", JSONArray().put("name"))
    }

    companion object {
        private val PERMISSION_UNAVAILABLE_CODES = setOf(
            "NOTIFICATION_ACCESS_REQUIRED",
            "APP_USAGE_ACCESS_REQUIRED",
            "LOCATION_PERMISSION_REQUIRED",
            "CALENDAR_PERMISSION_REQUIRED",
        )
        fun isColorOsDevice(): Boolean = Build.MANUFACTURER.lowercase(Locale.ROOT) in
            setOf("oppo", "oneplus", "realme")

        fun capture(context: Context): AgentToolCapabilities {
            val harmony = HarmonyContainer.active(context)
            val root = if (harmony) RootAccessState() else RootAccess.state.value
            return AgentToolCapabilities(
                rootAvailable = root.isGranted,
                harmonyContainer = harmony,
                rootState = root,
                lsposedAvailable = !harmony && EtaApp.serviceInstance != null,
                accessibilityAvailable = !harmony && AgentAccessibilityService.isAvailable(),
                accessibilityRecoveryAvailable = !harmony && EtaApp.serviceInstance != null &&
                    AccessibilityProtectionClient.isEnabled(context),
                notificationsAllowed = AgentNotificationHistoryService.isEnabled(context),
                usageAllowed = AgentPersonalContextTools.hasUsageAccess(context),
                locationAllowed = context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED &&
                    (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED),
                colorOs = isColorOsDevice(),
                calendarReadable = io.github.mangi.eta.agent.device.CalendarPermissions.granted(context, false),
                calendarWritable = io.github.mangi.eta.agent.device.CalendarPermissions.granted(context, true),
                flashlightAvailable = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH),
                hotspotAvailable = Build.VERSION.SDK_INT >= 36,
                nfcAvailable = context.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC),
                nightLightAvailable = context.resources.getIdentifier("config_nightDisplayAvailable", "bool", "android").let { it != 0 && context.resources.getBoolean(it) },
                shellSwitches = !harmony && !root.isGranted && ShellSwitches.available(),
            )
        }
    }
}

/** 卓易通看到的是容器，不能代表鸿蒙系统。目录、执行前复核、工具设置页共用这条边界。 */
internal object ContainerScreenPolicy {
    const val MESSAGE = "这里是鸿蒙上的卓易通，PANG 不能操作手机屏幕。聊天、看图、做文件、操作电脑都可以。"
    const val GUIDE = "PANG 在鸿蒙的卓易通里，不能操作手机屏幕、启动手机应用或控制系统。" +
        "用户要求点按或操作手机时直接说明做不到，不要先尝试，也不要改用终端、定时任务或子智能体代做。"

    private val unsupported = AgentUnifiedOperationCatalog.names + ScreenOperator.NAME +
        AgentConsolidatedTools.DEVICE_CONTROL.legacyNames + AgentConsolidatedTools.DEVICE_CONTROL.name +
        AgentConsolidatedTools.ALARM.legacyNames + AgentConsolidatedTools.ALARM.name

    fun applies(name: String): Boolean = name in unsupported || AgentToolRequirements.requiresGuiControl(name) ||
        AgentToolRequirements.requiresAccessibility(name)

    /** 只处理已复制的本轮定义，不能改到另一个会话的工具。 */
    fun narrow(function: JSONObject) {
        val name = function.getString("name")
        val properties = function.optJSONObject("parameters")?.optJSONObject("properties")
        if (name == "search_apps") function.put("description", "只搜索卓易通内的安卓应用，不含鸿蒙应用，不能启动应用。")
        if (name == "terminal") properties?.optJSONObject("action")
            ?.put("enum", JSONArray(listOf("exec", "open", "close")))
            ?.put("description", "exec 执行命令，open 创建会话，close 关闭会话。")
        if (name in AgentTerminalToolCatalog.names) properties?.optJSONObject("environment")
            ?.put("description", "android 仅指卓易通内的应用环境；代码开发使用已安装的 linux。")
    }

    fun denied(): AgentModelClient.ToolResult = AgentModelClient.ToolResult(
        JSONObject().put("ok", false).put("code", "DEVICE_UNSUPPORTED")
            .put("message", MESSAGE)
            .toString(),
    )
}
