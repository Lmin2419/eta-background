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
    @param:StringRes val title: Int,
    val rows: Map<Int, @Composable (String) -> Unit>,
) {
    @Composable
    fun Content() {
        EtaListGroup(title = stringResource(title)) {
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

/** Keep row callbacks and visibility predicates identical in the directory and its search index. */
internal fun List<SettingsGroup>.higDirectory(includeMoved: Boolean): List<SettingsGroup> {
    val buckets = linkedMapOf(
        "account" to R.string.ui_model_provider_e8c7f5, "frequent" to R.string.hig_frequent,
        "capabilities" to R.string.eta_settings_capabilities, "background" to R.string.eta_settings_background,
        "general" to R.string.hig_general, "about" to R.string.ui_about_bed172)
    val rows = buckets.mapValues { linkedMapOf<Int, @Composable (String) -> Unit>() }
    for (group in this) for ((id, content) in group.rows) {
        if (!includeMoved && id in setOf(R.string.conversation_title_settings_title, R.string.appearance_preset_title)) continue
        val bucket = when (id) {
            R.string.ui_model_provider_e8c7f5 -> "account"
            R.string.route_scheduled_tasks -> "background"
            R.string.appearance_task_completion_alerts, R.string.appearance_title, R.string.speech_settings_title -> "frequent"
            R.string.background_diagnostics_title -> "about"
            else -> when (group.key) {
                "section_models", "section_conversation_memory" -> "frequent"
                "section_extensions","section_capabilities","section_assistant" -> "capabilities"
                "section_background","section_permissions" -> "background"
                "section_about" -> "about"
                else -> "general"
            }
        }
        rows.getValue(bucket)[id] = content
    }
    return buckets.mapNotNull { (key, title) -> rows.getValue(key).takeIf { it.isNotEmpty() }?.let { SettingsGroup(key, title, it) } }
}
