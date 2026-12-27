package io.github.mangi.eta.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.screens.settings.label
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupItem
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaPreferenceDivider

internal data class SettingsGroup(
    val key: String,
    /** 组标题；0 表示不显示。 */
    @param:StringRes val title: Int,
    val rows: Map<Int, @Composable (String) -> Unit>,
) {
    @Composable
    fun Content() {
        EtaListGroup(title = if (title == 0) null else stringResource(title)) {
            rows.entries.forEachIndexed { index, (id, content) ->
                key(id) {
                    if (index > 0) EtaPreferenceDivider()
                    content(stringResource(id))
                }
            }
        }
    }
}

/** Individual lazy items keep the exact result anchored when returning from a detail page. */
internal fun MutableMap<String, @Composable () -> Unit>.putSearchResults(group: SettingsGroup) {
    put(group.key) { EtaPreferenceGroupTitle(stringResource(group.title)) }
    group.rows.entries.forEachIndexed { index, (id, content) ->
        put("result-$id") {
            EtaPreferenceGroupItem(isFirst = index == 0, isLast = index == group.rows.size - 1) {
                content(stringResource(id))
            }
        }
    }
}

internal fun MutableList<SettingsGroup>.settingGroup(
    key: String, @StringRes title: Int, build: MutableMap<Int, @Composable (String) -> Unit>.() -> Unit,
) {
    add(SettingsGroup(key, title, buildMap(build)))
}

/**
 * 设置行 → 搜索词：这一行点进去的页面里有哪些设置、用户平常怎么叫它。首页只登记了行标题，
 * 不加这些词的话「灵动岛」「无线调试」「一键授权」都搜不到。
 */
internal val SettingsWords: Map<Int, Int> = mapOf(
    R.string.appearance_title to R.string.settings_words_appearance,
    R.string.phone_system_title to R.string.settings_words_phone_system,
    R.string.run_indicators_title to R.string.settings_words_run_indicators,
    R.string.ui_permission_health_3048bb to R.string.settings_words_permissions,
    R.string.native_assistant_title to R.string.settings_words_power_key,
    R.string.desktop_title to R.string.settings_words_computer,
    R.string.speech_settings_title to R.string.settings_words_speech,
    R.string.ui_model_provider_e8c7f5 to R.string.settings_words_models,
    R.string.route_scheduled_tasks to R.string.settings_words_scheduled,
    R.string.safety_title to R.string.settings_words_safety,
    R.string.data_backup_title to R.string.settings_words_backup,
    R.string.local_crashes_title to R.string.settings_words_diagnostics,
)

internal fun List<SettingsGroup>.matchingSettings(query: String, text: (Int) -> String): List<SettingsGroup> {
    fun normalize(value: String) = value.filterNot(Char::isWhitespace).lowercase()
    val term = normalize(query)
    if (term.isEmpty()) return emptyList()
    val titleHits = mutableListOf<SettingsGroup>()
    val sectionHits = mutableListOf<SettingsGroup>()
    for (group in this) {
        val matchingRows = group.rows.filterKeys { id ->
            term in normalize(text(id)) || SettingsWords[id]?.let { term in normalize(text(it)) } == true ||
                (id == R.string.appearance_preset_title &&
                    AppearanceThemePreset.entries.any { term in normalize(text(it.label)) })
        }
        val sectionMatches = term in normalize(text(group.title))
        if (matchingRows.isNotEmpty()) {
            val rows = if (sectionMatches) matchingRows + group.rows else matchingRows
            titleHits += group.copy(rows = rows)
        } else if (sectionMatches && group.rows.isNotEmpty()) {
            sectionHits += group
        }
    }
    return titleHits + sectionHits
}
