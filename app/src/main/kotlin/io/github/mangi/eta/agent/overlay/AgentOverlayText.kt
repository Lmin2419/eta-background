package io.github.mangi.eta.agent.overlay

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import io.github.mangi.eta.R

/** 浮窗只保存语义状态，文案在渲染时根据当前系统语言解析。 */
internal sealed interface AgentOverlayStatus {
    data object Preparing : AgentOverlayStatus
    data object WaitingForGui : AgentOverlayStatus
    data object PreviewPaused : AgentOverlayStatus
    data object Queued : AgentOverlayStatus
    data object AppTakeoverPaused : AgentOverlayStatus
    data object Reasoning : AgentOverlayStatus
    data class BackgroundScreen(val phase: io.github.mangi.eta.agent.runtime.BackgroundScreenPhase) : AgentOverlayStatus
    data object WaitingForModel : AgentOverlayStatus
    data object SupplementReceived : AgentOverlayStatus
    data class RunningTool(val name: String) : AgentOverlayStatus
    data class HostedToolRunning(val name: String) : AgentOverlayStatus
    data object ResultReady : AgentOverlayStatus
    data object RunFailed : AgentOverlayStatus
    data object GeneratingAnswer : AgentOverlayStatus
    data object Stopping : AgentOverlayStatus
    data object Paused : AgentOverlayStatus
    data object Continuing : AgentOverlayStatus
    data object Finishing : AgentOverlayStatus
    data object ContinuationUnavailable : AgentOverlayStatus
    data object Stopped : AgentOverlayStatus
}

@Composable
internal fun AgentOverlayStatus.localizedText(): String = localizedText(LocalResources.current)

/** 通知等非 Compose 表面与浮层共用同一套状态文案。 */
internal fun AgentOverlayStatus.localizedText(resources: Resources): String = when (this) {
    AgentOverlayStatus.Preparing -> resources.getString(R.string.background_task_preparing)
    AgentOverlayStatus.WaitingForGui -> resources.getString(R.string.background_task_waiting_gui)
    AgentOverlayStatus.PreviewPaused -> resources.getString(R.string.background_preview_paused)
    AgentOverlayStatus.Queued -> resources.getString(R.string.background_task_queued)
    AgentOverlayStatus.AppTakeoverPaused -> resources.getString(R.string.background_app_takeover_paused)
    AgentOverlayStatus.Reasoning -> resources.getString(R.string.overlay_reasoning)
    AgentOverlayStatus.WaitingForModel -> resources.getString(R.string.background_waiting_model)
    is AgentOverlayStatus.BackgroundScreen -> resources.getString(when (phase) {
        io.github.mangi.eta.agent.runtime.BackgroundScreenPhase.WaitingForApp -> R.string.background_waiting_app
        io.github.mangi.eta.agent.runtime.BackgroundScreenPhase.ReleasingScreen -> R.string.background_releasing_screen
        io.github.mangi.eta.agent.runtime.BackgroundScreenPhase.OpeningApp -> R.string.background_opening_app
        io.github.mangi.eta.agent.runtime.BackgroundScreenPhase.RestoringDisplay -> R.string.background_restoring_display
    })
    AgentOverlayStatus.SupplementReceived -> resources.getString(R.string.overlay_supplement_received)
    // 工具名本身就是动作（点击元素、读取文件），不再加"执行："前缀。
    is AgentOverlayStatus.RunningTool -> toolDisplayName(resources, name)
    is AgentOverlayStatus.HostedToolRunning -> resources.getString(R.string.overlay_hosted_tool_running, name)
    AgentOverlayStatus.ResultReady -> resources.getString(R.string.overlay_result_ready)
    AgentOverlayStatus.RunFailed -> resources.getString(R.string.overlay_run_failed)
    AgentOverlayStatus.GeneratingAnswer -> resources.getString(R.string.overlay_generating_answer)
    AgentOverlayStatus.Stopping -> resources.getString(R.string.overlay_stopping)
    AgentOverlayStatus.Paused -> resources.getString(R.string.overlay_paused)
    AgentOverlayStatus.Continuing -> resources.getString(R.string.overlay_continuing)
    AgentOverlayStatus.Finishing -> resources.getString(R.string.overlay_finishing)
    AgentOverlayStatus.ContinuationUnavailable -> resources.getString(R.string.overlay_continuation_unavailable)
    AgentOverlayStatus.Stopped -> resources.getString(R.string.overlay_stopped)
}

@Composable
internal fun toolDisplayName(name: String): String = toolDisplayName(LocalResources.current, name)

internal fun toolDisplayName(resources: Resources, name: String): String {
    val resource = toolDisplayNameResource(name) ?: return io.github.mangi.eta.agent.model.AgentPhoneToolCatalog.entries.firstOrNull { it.name == name }?.title
        ?: io.github.mangi.eta.agent.context.PersonalSearchTools.searches.firstOrNull { it.name == name }?.title ?: name
    return resources.getString(resource)
}

@StringRes
internal fun toolDisplayNameResource(name: String): Int? = when (name) {
    "screen_open" -> R.string.tool_launch_app
    "screen_dump", "screen_list", "screen_diag", "screen_shot", "screen_state" -> R.string.tool_observe_screen
    "screen_click", "screen_tap" -> R.string.tool_tap
    "screen_press" -> R.string.tool_long_press
    "screen_swipe", "screen_drag" -> R.string.tool_swipe
    "screen_scroll" -> R.string.tool_scroll
    "screen_text" -> R.string.tool_input_text
    "screen_wait" -> R.string.tool_wait
    "screen_finish" -> R.string.overlay_result_ready
    "observe_screen" -> R.string.tool_observe_screen
    "release_gui" -> R.string.tool_release_gui
    "tap" -> R.string.tool_tap
    "tap_element" -> R.string.tool_tap_element
    io.github.mangi.eta.agent.operate.ScreenOperator.NAME -> R.string.tool_operate_screen
    "tap_area" -> R.string.tool_tap_area
    "long_press" -> R.string.tool_long_press
    "long_press_element" -> R.string.tool_long_press_element
    "swipe" -> R.string.tool_swipe
    "scroll" -> R.string.tool_scroll
    "scroll_element" -> R.string.tool_scroll_element
    "type_text", "input_text" -> R.string.tool_input_text
    "replace_text" -> R.string.tool_replace_text
    "clear_text" -> R.string.tool_clear_text
    "set_clipboard" -> R.string.tool_set_clipboard
    "get_clipboard" -> R.string.tool_get_clipboard
    "paste_text" -> R.string.tool_paste_text
    "screen_back", "press_key" -> R.string.tool_press_key
    "wait" -> R.string.tool_wait
    "wait_for_text" -> R.string.tool_wait_for_text
    "wait_for_package" -> R.string.tool_wait_for_package
    "get_current_context" -> R.string.tool_current_context
    "open_system_panel" -> R.string.tool_open_system_panel
    "search_apps" -> R.string.tool_search_apps
    "launch_app" -> R.string.tool_launch_app
    "open_uri" -> R.string.tool_open_uri
    "browser_use" -> R.string.tool_browser_use
    "web_search" -> R.string.tool_web_search
    "workflow" -> R.string.tool_workflow
    "fetch_url" -> R.string.tool_fetch_url
    "generate_image" -> R.string.tool_generate_image
    "terminal" -> R.string.tool_terminal
    "terminal_job" -> R.string.tool_terminal_job
    "terminal_daemon" -> R.string.tool_terminal_daemon
    "run_command" -> R.string.tool_run_command
    "inspect_app" -> R.string.tool_inspect_app
    "edit_file" -> R.string.tool_edit_file
    "stat_file" -> R.string.tool_stat_file
    "glob_files" -> R.string.tool_glob_files
    "grep_files" -> R.string.tool_grep_files
    "read_file" -> R.string.tool_read_file
    "write_file" -> R.string.tool_write_file
    "list_directory" -> R.string.tool_list_directory
    "memory_get" -> R.string.tool_memory_get
    "memory_write" -> R.string.tool_memory_write
    "common_task" -> R.string.common_tasks_title
    "update_plan" -> R.string.tool_update_plan
    "subagent" -> R.string.tool_subagent
    "subagent_profile" -> R.string.tool_subagent_profile
    "set_alarm" -> R.string.tool_set_alarm
    "set_timer" -> R.string.tool_set_timer
    "device_status" -> R.string.tool_device_status
    "network_info" -> R.string.tool_network_info
    "media_control" -> R.string.tool_media_control
    "set_volume" -> R.string.tool_set_volume
    "top_memory_apps" -> R.string.tool_top_memory_apps
    // 电脑（DSH）会话里的工具。
    "bash", "pwsh" -> R.string.tool_run_command
    "read" -> R.string.tool_read_file
    "edit", "str_replace_editor", "apply_patch" -> R.string.tool_edit_file
    "write" -> R.string.tool_write_file
    "grep" -> R.string.tool_grep_files
    "glob" -> R.string.tool_glob_files
    "web_fetch" -> R.string.tool_fetch_url
    "todo_write" -> R.string.tool_todo_write
    "skill" -> R.string.tool_skill
    "job_output", "job_list", "job_kill" -> R.string.tool_background_job
    "schedule_create", "schedule_edit", "schedule_list", "schedule_view", "schedule_delete" -> R.string.tool_schedule_task
    "terminal_open", "terminal_send", "terminal_read", "terminal_list", "terminal_close", "terminal_signal" -> R.string.tool_terminal
    "present" -> R.string.tool_present
    "agent" -> R.string.tool_subagent
    "ask_user_question" -> R.string.tool_ask_question
    "send_message" -> R.string.tool_send_message
    "top_storage_apps" -> R.string.tool_top_storage_apps
    "read_sms_code" -> R.string.tool_read_sms_code
    "recent_notifications" -> R.string.tool_recent_notifications
    "wifi_credentials" -> R.string.tool_wifi_credentials
    "get_setting" -> R.string.tool_get_setting
    "set_setting" -> R.string.tool_set_setting
    "set_device_state" -> R.string.tool_set_device_state
    "app_state_control" -> R.string.tool_app_state_control
    "get_logcat" -> R.string.tool_get_logcat
    "device_info" -> R.string.ui_misc_tool_device_info
    "device_control" -> R.string.ui_misc_tool_device_control
    "calendar" -> R.string.ui_misc_tool_calendar
    "alarm" -> R.string.ui_misc_tool_alarm
    "note" -> R.string.ui_misc_tool_note
    "personal_search" -> R.string.ui_misc_tool_personal_search
    "personal_activity" -> R.string.ui_misc_tool_personal_activity
    "read_credentials" -> R.string.ui_misc_tool_read_credentials
    else -> null
}
