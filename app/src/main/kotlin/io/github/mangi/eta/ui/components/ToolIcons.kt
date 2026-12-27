package io.github.mangi.eta.ui.components

import io.github.mangi.eta.agent.context.PersonalSearchTools
import io.github.mangi.eta.agent.model.AgentPhoneToolCatalog
import androidx.compose.ui.graphics.vector.ImageVector

internal fun iconForTool(toolId: String): ImageVector = when (toolId) {
    "screen_open" -> EtaSymbols.Layers
    "screen_state", "screen_diag" -> EtaSymbols.AdminPanelSettings
    "screen_dump", "screen_list" -> EtaSymbols.DocumentScanner
    "screen_shot" -> EtaSymbols.ScreenshotMonitor
    "screen_tap", "screen_click" -> EtaSymbols.AdsClick
    "screen_swipe", "screen_drag" -> EtaSymbols.OpenWith
    "screen_press" -> EtaSymbols.TouchApp
    "screen_scroll" -> EtaSymbols.SwapVert
    "screen_text" -> EtaSymbols.Keyboard
    "screen_wait" -> EtaSymbols.Schedule
    "screen_finish" -> EtaSymbols.Notifications
    "observe", "observe_screen" -> EtaSymbols.DocumentScanner
    "click", "tap", "tap_element" -> EtaSymbols.AdsClick
    "tap_area" -> EtaSymbols.MyLocation
    "long_press", "long_press_element" -> EtaSymbols.TouchApp
    "swipe" -> EtaSymbols.OpenWith
    "scroll", "scroll_element" -> EtaSymbols.SwapVert
    "clipboard", "paste_text" -> EtaSymbols.ContentPasteGo
    "get_clipboard", "set_clipboard" -> EtaSymbols.ContentPaste
    "type_text", "input_text" -> EtaSymbols.Keyboard
    "replace_text" -> EtaSymbols.FindReplace
    "clear_text" -> EtaSymbols.Backspace
    "wait", "wait_text", "wait_for_text", "wait_for_package" -> EtaSymbols.Schedule
    "search_apps" -> EtaSymbols.Search
    "get_current_context" -> EtaSymbols.Smartphone
    "open_app", "launch_app" -> EtaSymbols.Apps
    "open_uri" -> EtaSymbols.OpenInNew
    "browser_use", "网页浏览" -> EtaSymbols.Language
    "web_search", "web_search_call", "网页搜索" -> EtaSymbols.TravelExplore
    "browser_read" -> EtaSymbols.MenuBook
    "fetch_url" -> EtaSymbols.Article
    "browser_interact" -> EtaSymbols.AdsClick
    "browser_screenshot" -> EtaSymbols.ScreenshotMonitor
    "file_search", "file_search_call", "文件搜索" -> EtaSymbols.ManageSearch
    "code_interpreter", "code_interpreter_call", "代码执行" -> EtaSymbols.Terminal
    "computer", "computer_call", "计算机操作" -> EtaSymbols.Computer
    "image_generation", "image_generation_call", "generate_image", "图像生成" -> EtaSymbols.Image
    "mcp_call", "MCP 工具" -> EtaSymbols.Extension
    "memory_get", "memory_write", "character_memory_get", "character_memory_write" ->
        EtaSymbols.Psychology
    "release_gui" -> EtaSymbols.Smartphone
    "common_task" -> EtaSymbols.Apps
    "update_plan" -> EtaSymbols.Checklist
    "screen_back", "press_key" -> EtaSymbols.KeyboardCommandKey
    "open_system_panel" -> EtaSymbols.WebAsset
    "read_image" -> EtaSymbols.Image
    "skills_list", "skills_read", "skills_read_resource",
    "skills_list_curated", "skills_inspect_github", "skills_install_from_github",
        -> EtaSymbols.Extension
    "alarm", "set_alarm", "set_timer", "list_alarms", "list_active_timers" ->
        EtaSymbols.Alarm
    "device_info", "device_status", "set_device_state", "get_device_environment" ->
        EtaSymbols.Smartphone
    "network_info", "wifi_credentials" -> EtaSymbols.Wifi
    "media_control" -> EtaSymbols.PlayArrow
    "set_volume" -> EtaSymbols.VolumeUp
    "top_memory_apps", "top_storage_apps" -> EtaSymbols.Layers
    "read_credentials", "read_sms_code" -> EtaSymbols.Key
    "recent_notifications", "search_notification_history" -> EtaSymbols.Notifications
    "device_control", "get_setting", "set_setting" -> EtaSymbols.Settings
    "inspect_app", "app_state_control" -> EtaSymbols.AdminPanelSettings
    "get_logcat" -> EtaSymbols.Description
    "get_current_location", "search_saved_places" -> EtaSymbols.LocationOn
    "get_health_summary" -> EtaSymbols.MonitorHeart
    "personal_activity" -> EtaSymbols.Insights
    "personal_search" -> EtaSymbols.Search
    "recent_app_activity", "app_usage_summary" -> EtaSymbols.Insights
    "calendar", "search_calendar_events" -> EtaSymbols.CalendarMonth
    "search_contacts" -> EtaSymbols.Contacts
    "search_call_history" -> EtaSymbols.Call
    "search_messages" -> EtaSymbols.ChatBubble
    "search_media", "search_qq_chat_images", "search_wechat_chat_images" ->
        EtaSymbols.Image
    "search_audio" -> EtaSymbols.MusicNote
    "search_recordings", "search_coloros_recordings", "search_recording_summaries" ->
        EtaSymbols.Mic
    "search_files" -> EtaSymbols.FolderOpen
    "search_downloads" -> EtaSymbols.Download
    "search_clipboard_history" -> EtaSymbols.ContentPaste
    "note", "search_notes", "search_coloros_notes" -> EtaSymbols.StickyNote2
    "search_system_memories", "search_coloros_memories" -> EtaSymbols.Psychology
    "search_personal_orders" -> EtaSymbols.ShoppingBag
    "terminal", "terminal_job", "terminal_daemon", "run_command" -> EtaSymbols.Terminal
    "subagent", "subagent_profile" -> EtaSymbols.Hub
    "workflow" -> EtaSymbols.AccountTree
    "read_file", "stat_file" -> EtaSymbols.Description
    "write_file", "edit_file" -> EtaSymbols.EditNote
    "list_directory", "glob_files", "grep_files" -> EtaSymbols.FolderOpen
    // 电脑（DSH）会话里的工具。
    "bash", "pwsh", "terminal_open", "terminal_send", "terminal_read", "terminal_list",
    "terminal_close", "terminal_signal" -> EtaSymbols.Terminal
    "read" -> EtaSymbols.Description
    "edit", "write", "str_replace_editor", "apply_patch" -> EtaSymbols.EditNote
    "grep", "glob" -> EtaSymbols.FolderOpen
    "web_fetch" -> EtaSymbols.Article
    "todo_write" -> EtaSymbols.Checklist
    "skill" -> EtaSymbols.Extension
    "agent" -> EtaSymbols.Hub
    "job_output", "job_list", "job_kill" -> EtaSymbols.Layers
    "schedule_create", "schedule_edit", "schedule_list", "schedule_view", "schedule_delete" ->
        EtaSymbols.Schedule
    "present" -> EtaSymbols.OpenInNew
    "ask_user_question" -> EtaSymbols.ChatBubble
    "send_message" -> EtaSymbols.ChatBubble
    else -> when {
        toolId in PersonalSearchTools.names -> EtaSymbols.Insights
        toolId in AgentPhoneToolCatalog.names -> when {
            "calendar" in toolId -> EtaSymbols.CalendarMonth
            "alarm" in toolId -> EtaSymbols.Alarm
            "note" in toolId -> EtaSymbols.StickyNote2
            else -> EtaSymbols.Smartphone
        }
        toolId.startsWith("mcp_") -> EtaSymbols.Extension
        else -> EtaSymbols.Build
    }
}
