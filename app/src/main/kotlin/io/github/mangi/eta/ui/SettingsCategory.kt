package io.github.mangi.eta.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.theme.EtaHue

/** 二级页里的一小组：[title] 为空时不显示组标题。 */
internal class SettingsSection(@param:StringRes val title: Int?, vararg val rows: Int)

/**
 * 设置的分类（32 号方案第 2 节）。首页只列分类，点进去是二级页；搜索结果也按分类分组，每一项都搜得到。
 * 新增设置行时把它的标题登记到这里的一个 [sections] 里；没登记的行会落到「外观与通用」末尾（[byCategory]），
 * `SettingsCategoryTest` 会报出来。
 */
internal enum class SettingsCategory(
    @param:StringRes val title: Int,
    @param:StringRes val summary: Int,
    val hue: EtaHue,
    private val glyph: () -> ImageVector,
    val sections: List<SettingsSection>,
    /** 整类只有一个页面时直接去那一页，不再多一层。 */
    val direct: AppRoute? = null,
) {
    Models(R.string.settings_cat_models, R.string.settings_cat_models_summary, EtaHue.Coral, { EtaSymbols.NeurologyFilled }, listOf(
        SettingsSection(null, R.string.ui_model_provider_e8c7f5, R.string.model_presets_title),
        SettingsSection(R.string.settings_sec_thinking, R.string.settings_default_reasoning_effort, R.string.completion_review_setting),
    )),
    Conversation(R.string.settings_conversation_memory, R.string.settings_cat_conversation_summary, EtaHue.Blue, { EtaSymbols.ChatFilled }, listOf(
        SettingsSection(null, R.string.settings_startup_conversation, R.string.conversation_title_settings_title),
        SettingsSection(R.string.settings_sec_replies, R.string.appearance_turn_stats, R.string.appearance_fold_process),
        SettingsSection(R.string.ui_memory_b55ff5, R.string.ui_memory_b55ff5, R.string.compaction_settings_title),
    )),
    Tools(R.string.settings_cat_tools, R.string.settings_cat_tools_summary, EtaHue.Amber, { EtaSymbols.ExtensionFilled }, listOf(
        SettingsSection(null, R.string.settings_tools_list),
        SettingsSection(R.string.settings_sec_web, R.string.ui_enable_web_browsing_tools_8b6b03, R.string.web_tools_settings_title, R.string.image_gen_settings_title),
        SettingsSection(R.string.settings_extensions, R.string.route_skills, R.string.route_mcp_servers, R.string.ui_misc_route_subagents, R.string.eta_characters),
        SettingsSection(R.string.settings_sec_files, R.string.ui_enable_terminal_file_tools_18bb43, R.string.ui_linux_tool_environment_314d22, R.string.route_terminal),
    )),
    PhoneTasks(R.string.settings_cat_phone, R.string.settings_cat_phone_summary, EtaHue.Teal, { EtaSymbols.SmartphoneFilled }, listOf(
        SettingsSection(null, R.string.phone_system_title, R.string.ui_enable_device_direct_tools_e2d595, R.string.route_scheduled_tasks),
        SettingsSection(R.string.settings_sec_speed, R.string.light_gui_round_effort_setting),
        SettingsSection(R.string.settings_sec_running, R.string.run_indicators_title, R.string.settings_keep_screen_on, R.string.bg_screen_main_wake_title),
        SettingsSection(R.string.settings_sec_notify, R.string.background_notifications_title, R.string.appearance_task_completion_alerts),
    )),
    Computer(R.string.desktop_title, R.string.desktop_settings_entry_summary, EtaHue.Slate, { EtaSymbols.ComputerFilled },
        listOf(SettingsSection(null, R.string.desktop_title)), direct = AppRoute.DesktopSessions),
    Assistant(R.string.settings_cat_assistant, R.string.settings_cat_assistant_summary, EtaHue.Violet, { EtaSymbols.MicFilled }, listOf(
        SettingsSection(null, R.string.ui_eta_system_assistant_003e9b, R.string.native_assistant_title, R.string.assistant_test_open,
            R.string.ui_long_press_the_power_button_1958d0, R.string.ui_automatically_set_default_assistant_f86963),
        SettingsSection(R.string.settings_sec_overlay, R.string.assistant_overlay_settings_title, R.string.speech_settings_title, R.string.eta_more_assistant_settings),
    )),
    Permissions(R.string.settings_cat_permissions, R.string.settings_cat_permissions_summary, EtaHue.Green, { EtaSymbols.VerifiedUserFilled }, listOf(
        SettingsSection(null, R.string.ui_permission_health_3048bb, R.string.safety_title),
        SettingsSection(R.string.settings_sec_sensitive, R.string.ui_allow_reading_of_sensitive_device_information_feaec0, R.string.ui_allow_sensitive_device_operation_3d42ea),
        SettingsSection(R.string.settings_sec_system, R.string.ui_floating_window_permissions_076b77, R.string.ui_accessibility_enhancement_tools_8fd257,
            R.string.ui_enforce_accessibility_55e838, R.string.capability_enhancements),
    )),
    General(R.string.settings_cat_general, R.string.settings_cat_general_summary, EtaHue.Rose, { EtaSymbols.PaletteFilled }, listOf(
        SettingsSection(null, R.string.appearance_title, R.string.settings_language, R.string.settings_haptics_title),
    )),
    About(R.string.settings_cat_about, R.string.settings_cat_about_summary, EtaHue.Slate, { EtaSymbols.InfoFilled }, listOf(
        SettingsSection(R.string.settings_sec_data, R.string.data_backup_title, R.string.task_evidence_storage),
        SettingsSection(R.string.settings_sec_diagnostics, R.string.local_crashes_title, R.string.background_diagnostics_title, R.string.appearance_render_diagnostics),
        SettingsSection(R.string.ui_about_bed172, R.string.ui_about_version_title, R.string.ui_about_update_title, R.string.ui_about_github_star_title),
    )),
    ;

    val icon: ImageVector get() = glyph()

    companion object {
        /** 首页上的三张卡片：AI、手机和电脑、其他。 */
        val homeCards = listOf(listOf(Models, Conversation, Tools), listOf(PhoneTasks, Computer, Assistant, Permissions), listOf(General, About))

        fun of(key: String): SettingsCategory? = entries.firstOrNull { it.name == key }

        fun ofRow(@StringRes row: Int): SettingsCategory? = entries.firstOrNull { c -> c.sections.any { row in it.rows } }
    }
}

/** 搜索和分类页同步过滤，保留用户之前在安卓上设置的值。 */
internal val androidOnlySettings = setOf(
    R.string.light_gui_round_effort_setting, R.string.bg_screen_main_wake_title,
    R.string.ui_eta_system_assistant_003e9b, R.string.native_assistant_title, R.string.assistant_test_open,
    R.string.ui_long_press_the_power_button_1958d0, R.string.ui_automatically_set_default_assistant_f86963,
    R.string.eta_more_assistant_settings, R.string.ui_accessibility_enhancement_tools_8fd257,
    R.string.ui_enforce_accessibility_55e838, R.string.capability_enhancements,
)

/** 所有设置行按分类和小组重排：分类 → 按 [SettingsCategory.sections] 顺序的小组。没登记的行放在「外观与通用」最后。 */
internal fun List<SettingsGroup>.byCategory(harmony: Boolean = false): Map<SettingsCategory, List<SettingsGroup>> {
    val rows = linkedMapOf<Int, @Composable (String) -> Unit>().also { all -> forEach { all.putAll(it.rows) } }
    if (harmony) rows.keys.removeAll(androidOnlySettings)
    val stray = rows.keys.filter { SettingsCategory.ofRow(it) == null }
    return SettingsCategory.entries.associateWith { category ->
        val groups = category.sections.mapIndexed { index, section ->
            SettingsGroup("${category.name}-$index", section.title ?: 0, section.rows.toList().filter(rows::containsKey).associateWith(rows::getValue))
        }
        val extra = if (category == SettingsCategory.General && stray.isNotEmpty())
            listOf(SettingsGroup("${category.name}-stray", 0, stray.associateWith(rows::getValue))) else emptyList()
        (groups + extra).filter { it.rows.isNotEmpty() }
    }.filterValues { it.isNotEmpty() }
}

/** 搜索用：一个分类一组，组标题是分类名。 */
internal fun Map<SettingsCategory, List<SettingsGroup>>.searchGroups(): List<SettingsGroup> = map { (category, groups) ->
    SettingsGroup(category.name, category.title, buildMap { groups.forEach { putAll(it.rows) } })
}
