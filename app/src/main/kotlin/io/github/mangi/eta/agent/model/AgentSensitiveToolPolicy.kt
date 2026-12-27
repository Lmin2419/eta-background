package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.context.PersonalSearchTools
import io.github.mangi.eta.agent.tool.AgentConsolidatedTools

/** 标记原始参数或结果不得进入持久会话的工具。 */
internal object AgentSensitiveToolPolicy {
    /** 不知道参数时，归并工具按最严处理：任一子动作敏感就算敏感。 */
    fun isSensitive(toolName: String): Boolean {
        AgentConsolidatedTools.find(toolName)?.let { spec -> return spec.legacyNames.any(::isLegacySensitive) }
        return isLegacySensitive(toolName)
    }

    /** 有参数时按实际落到的子动作判断；参数解析不出子动作仍按最严处理。 */
    fun isSensitive(toolName: String, argumentsJson: String): Boolean {
        if (AgentConsolidatedTools.find(toolName) == null) return isLegacySensitive(toolName)
        val legacy = AgentConsolidatedTools.resolveName(toolName, argumentsJson) ?: return isSensitive(toolName)
        return isLegacySensitive(legacy)
    }

    private fun isLegacySensitive(toolName: String): Boolean =
        toolName.startsWith("mcp_") || toolName in sensitiveTools || toolName in PersonalSearchTools.names || toolName in AgentPhoneToolCatalog.names

    private val sensitiveTools = setOf(
        "get_setting",
        "wifi_credentials",
        "recent_notifications",
        "search_notification_history",
        "recent_app_activity",
        "app_usage_summary",
        "get_current_location",
        "get_device_environment",
        "list_alarms",
        "list_active_timers",
        "search_clipboard_history",
        "get_health_summary",
        "read_sms_code",
        "get_logcat",
        "search_media",
        "search_audio",
        "search_recordings",
        "search_files",
        "search_calendar_events",
        "search_contacts",
        "search_call_history",
        "search_messages",
        "search_downloads",
        "search_coloros_notes",
        "search_notes",
        "search_coloros_recordings",
        "search_recording_summaries",
        "search_coloros_memories",
        "search_system_memories",
        "search_saved_places",
        "search_personal_orders",
        "search_qq_chat_images",
        "search_wechat_chat_images",
        "read_image",
        "set_setting",
        "memory_get",
        "memory_write",
        "common_task",
        "character_memory_get",
        "character_memory_write",
    )
}
