package io.github.mangi.eta.ui.app.hub

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaSearchField
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import top.yukonga.miuix.kmp.basic.Text

/** 设置首页的一项：标题和它所在分组（设置页列表里那一组的 key）。 */
internal data class SettingsEntry(@param:StringRes val title: Int, val section: String, @param:StringRes val sectionTitle: Int)

/**
 * 16.4 设置搜索的索引：设置首页每一组里的每一项（标题文字与设置页一致，三种语言都能搜）。
 * 新加设置项时在这里补一行；SettingsSearchTest 会检查设置页里的每个标题都在索引里。
 */
internal object SettingsSearchIndex {
    private fun group(section: String, @StringRes sectionTitle: Int, vararg titles: Int) =
        titles.map { SettingsEntry(it, section, sectionTitle) }

    val entries: List<SettingsEntry> = group("section_models", R.string.eta_settings_models,
        R.string.ui_model_provider_e8c7f5, R.string.ui_deep_thinking_enabled_by_default_c032d6, R.string.model_presets_title) +
        group("section_conversation_memory", R.string.settings_conversation_memory,
            R.string.compaction_settings_title, R.string.conversation_title_settings_title, R.string.ui_memory_b55ff5) +
        group("section_extensions", R.string.settings_extensions,
            R.string.route_skills, R.string.route_mcp_servers, R.string.ui_misc_route_subagents, R.string.eta_characters,
            R.string.route_scheduled_tasks, R.string.desktop_title) +
        group("section_capabilities", R.string.eta_settings_capabilities,
            R.string.settings_tools_list, R.string.ui_enable_web_browsing_tools_8b6b03, R.string.web_tools_settings_title,
            R.string.image_gen_settings_title, R.string.ui_enable_device_direct_tools_e2d595,
            R.string.ui_allow_reading_of_sensitive_device_information_feaec0, R.string.ui_allow_sensitive_device_operation_3d42ea,
            R.string.ui_enable_terminal_file_tools_18bb43, R.string.ui_linux_tool_environment_314d22, R.string.route_terminal) +
        group("section_background", R.string.eta_settings_background,
            R.string.background_notifications_title, R.string.appearance_task_completion_alerts, R.string.settings_keep_screen_on,
            R.string.bg_screen_main_wake_title, R.string.completion_review_setting, R.string.light_gui_round_effort_setting,
            R.string.background_diagnostics_title) +
        group("section_personalization", R.string.eta_settings_personalization,
            R.string.appearance_title, R.string.speech_settings_title, R.string.settings_language, R.string.settings_haptics_title,
            R.string.data_backup_title) +
        group("section_assistant", R.string.eta_settings_assistant,
            R.string.ui_eta_system_assistant_003e9b, R.string.native_assistant_title, R.string.assistant_overlay_settings_title,
            R.string.ui_long_press_the_power_button_1958d0, R.string.ui_automatically_set_default_assistant_f86963,
            R.string.eta_more_assistant_settings) +
        group("section_permissions", R.string.eta_settings_permissions,
            R.string.ui_permission_health_3048bb, R.string.safety_title, R.string.ui_floating_window_permissions_076b77,
            R.string.ui_accessibility_enhancement_tools_8fd257, R.string.ui_enforce_accessibility_55e838, R.string.capability_enhancements) +
        group("section_about", R.string.ui_about_bed172,
            R.string.ui_about_version_title, R.string.ui_about_update_title, R.string.ui_about_feedback_title)

    /** 标题或分组名包含关键字（不分大小写、忽略空格）的项，标题命中的排前面。 */
    fun search(query: String, text: (Int) -> String): List<SettingsEntry> {
        val q = query.filterNot(Char::isWhitespace).lowercase()
        if (q.isEmpty()) return emptyList()
        fun norm(id: Int) = text(id).filterNot(Char::isWhitespace).lowercase()
        val byTitle = entries.filter { q in norm(it.title) }
        val bySection = entries.filter { it !in byTitle && q in norm(it.sectionTitle) }
        return (byTitle + bySection).distinctBy { it.title }
    }
}

/** 从搜索结果跳到设置页时要滚到的分组；设置页读到后清空。 */
internal object SettingsFocus {
    val request = MutableStateFlow<String?>(null)
}

/** 设置页：把 [key] 那一项滚到看得见（列表是懒加载的，看不见时一屏一屏往下找）。 */
internal object SettingsScrollSupport {
    suspend fun LazyListState.scrollTo(key: Any) = scrollToKey(key)
}

internal suspend fun LazyListState.scrollToKey(key: Any) {
    repeat(40) {
        val info = layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
        if (info != null) { animateScrollToItem(info.index); return }
        if (!canScrollForward) return
        scrollToItem(firstVisibleItemIndex + maxOf(1, layoutInfo.visibleItemsInfo.size - 1))
    }
}

/** 设置搜索页：输入关键字，列出匹配的设置项和所在分组；点一下打开设置并滚到那一组。 */
@Composable
internal fun SettingsSearchScreen(onOpen: (String) -> Unit, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val resources = LocalResources.current
    val results = remember(query) { SettingsSearchIndex.search(query) { resources.getString(it) } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { focus.requestFocus() } }
    MiuixScaffoldPage(title = stringResource(R.string.hub_settings_search), onBack = onBack) {
        item(key = "field") {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(16.dp))
                .background(EtaTheme.colors.surfaceRaised)) {
                EtaSearchField(query, { query = it }, stringResource(R.string.hub_settings_search_hint),
                    Modifier.fillMaxWidth().focusRequester(focus), bare = true)
            }
        }
        if (query.isNotBlank() && results.isEmpty()) item(key = "empty") {
            ListEmptyState(stringResource(R.string.hub_settings_search_empty))
        }
        results.forEach { entry ->
            item(key = "r-${entry.title}") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp).clip(RoundedCornerShape(16.dp))
                        .background(EtaTheme.colors.surfaceRaised).clickable(role = Role.Button) { onOpen(entry.section) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(stringResource(entry.title), style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.hub_settings_search_in, stringResource(entry.sectionTitle)),
                        style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
                }
            }
        }
    }
}

