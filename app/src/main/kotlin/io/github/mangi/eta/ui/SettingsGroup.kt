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

internal fun List<SettingsGroup>.matchingSettings(query: String, text: (Int) -> String): List<SettingsGroup> {
    fun normalize(value: String) = value.filterNot(Char::isWhitespace).lowercase()
    val term = normalize(query)
    if (term.isEmpty()) return emptyList()
    val titleHits = mutableListOf<SettingsGroup>()
    val sectionHits = mutableListOf<SettingsGroup>()
    for (group in this) {
        val matchingRows = group.rows.filterKeys { id ->
            term in normalize(text(id)) || (id == R.string.appearance_preset_title &&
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
