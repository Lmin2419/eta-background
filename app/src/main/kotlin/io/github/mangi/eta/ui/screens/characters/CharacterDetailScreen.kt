package io.github.mangi.eta.ui.screens.characters

import io.github.mangi.eta.R
import io.github.mangi.eta.core.AppStrings
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.roleplay.CharacterCardFormat
import io.github.mangi.eta.agent.roleplay.CharacterMacros
import io.github.mangi.eta.agent.roleplay.RoleplayBinding
import io.github.mangi.eta.ui.app.CharacterLibraryStore
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.navigation.AppRoute
import top.yukonga.miuix.kmp.basic.BasicComponentColors
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme


internal fun greetingTitle(index: Int) = if (index == 0) {
    AppStrings.get(R.string.character_greeting_default, "默认开场白")
} else {
    AppStrings.get(R.string.character_greeting_numbered, "开场白 %1\$d", index + 1)
}

private const val DESCRIPTION_FIELD = -1

@Composable
internal fun CharacterDetailScreen(
    id: String,
    store: CharacterLibraryStore,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
    onStart: (RoleplayBinding, String) -> Unit,
) {
    var showCompatibility by rememberSaveable(id) { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable(id) { mutableStateOf(false) }
    var readingField by rememberSaveable(id) { mutableStateOf<Int?>(null) }
    val pngExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) {
        if (it != null) store.export(id, CharacterCardFormat.PNG, it)
    }
    val jsonExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        if (it != null) store.export(id, CharacterCardFormat.JSON, it)
    }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) store.changeAvatar(id, uri)
    }
    val profile = store.selected?.takeIf { it.id == id }
    val defaultUserName = stringResource(R.string.character_default_user_name)
    val userName = if (store.usePersona) store.persona.name.ifBlank { defaultUserName } else defaultUserName
    MiuixScaffoldPage(title = "", onBack = onBack, compactTitle = true) {
        if (profile == null) {
            item {
                CharacterPageMessage(
                    stringResource(if (store.busy) R.string.character_detail_loading else R.string.character_detail_load_failed),
                )
            }
            return@MiuixScaffoldPage
        }
        item(key = "hero") {
            CharacterHero(
                profile = profile,
                busy = store.busy,
                onChangeAvatar = { avatarPicker.launch("image/*") },
                onToggleFavorite = { store.toggleFavorite(id) },
                onStart = { store.startConversation(id, onStart) },
                onReadDescription = { readingField = DESCRIPTION_FIELD },
                userName = userName,
            )
        }
        item(key = "persona") {
            EtaPreferenceGroup {
                EtaSwitchPreference(
                    title = stringResource(R.string.character_detail_use_persona),
                    summary = store.persona.name.ifBlank { stringResource(R.string.character_persona_name_unset) },
                    checked = store.usePersona,
                    onCheckedChange = { store.usePersona = it },
                )
                EtaPreferenceDivider(hasLeading = false)
                EtaArrowPreference(title = stringResource(R.string.character_detail_edit_persona), onClick = { onNavigate(AppRoute.CharacterPersona) })
            }
        }
        // 没有开场白时不留空的分组和卡片。多条中即便第一条为空也保留原索引和选择能力。
        if (profile.card.firstMessage.isNotBlank() || profile.card.alternateGreetings.isNotEmpty()) {
            item(key = "greetings-title") { EtaPreferenceGroupTitle(stringResource(R.string.character_section_greetings)) }
            item(key = "greetings") {
                // 预览与开始对话后看到的文本一致：宏按当前是否使用人设展开。
                val greetings = remember(profile.card, userName) {
                    (listOf(profile.card.firstMessage) + profile.card.alternateGreetings)
                        .map { CharacterMacros.expand(it, profile.card, userName) }
                }
                GreetingPager(
                    greetings = greetings,
                    selected = store.greetingIndex,
                    onSelect = { store.greetingIndex = it },
                    onRead = { index -> readingField = index },
                )
            }
        }
        item(key = "management-title") { EtaPreferenceGroupTitle(stringResource(R.string.character_detail_section_manage)) }
        item(key = "management") {
            EtaPreferenceGroup {
                EtaArrowPreference(title = stringResource(R.string.character_action_edit), enabled = !store.busy, onClick = {
                    store.discardEditor()
                    onNavigate(AppRoute.CharacterEditor(id))
                })
                EtaPreferenceDivider(hasLeading = false)
                EtaArrowPreference(title = stringResource(R.string.character_memory_title), summary = stringResource(R.string.character_detail_memory_summary), onClick = {
                    onNavigate(AppRoute.CharacterMemory(id))
                })
                EtaPreferenceDivider(hasLeading = false)
                EtaArrowPreference(title = stringResource(R.string.character_action_duplicate), enabled = !store.busy, onClick = {
                    store.duplicate(id) { onNavigate(AppRoute.CharacterDetail(it)) }
                })
                EtaPreferenceDivider(hasLeading = false)
                EtaArrowPreference(
                    title = stringResource(R.string.character_action_export_png),
                    enabled = !store.busy,
                    onClick = { pngExporter.launch(characterExportName(profile.card.name, "png")) },
                )
                EtaPreferenceDivider(hasLeading = false)
                EtaArrowPreference(
                    title = stringResource(R.string.character_action_export_json),
                    enabled = !store.busy,
                    onClick = { jsonExporter.launch(characterExportName(profile.card.name, "json")) },
                )
                EtaPreferenceDivider(hasLeading = false)
                CharacterSharePreference(profile.card, enabled = !store.busy) {
                    jsonExporter.launch(characterExportName(profile.card.name, "json"))
                }
                EtaPreferenceDivider(hasLeading = false)
                CharacterQrPreference(profile.card, enabled = !store.busy) {
                    jsonExporter.launch(characterExportName(profile.card.name, "json"))
                }
            }
        }
        if (store.compatibilityWarnings.isNotEmpty()) {
            item(key = "compatibility") {
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = stringResource(R.string.character_detail_compatibility_title),
                        summary = pluralStringResource(
                            R.plurals.character_detail_compatibility_summary,
                            store.compatibilityWarnings.size,
                            store.compatibilityWarnings.size,
                        ),
                        onClick = { showCompatibility = !showCompatibility },
                    )
                    if (showCompatibility) {
                        store.compatibilityWarnings.forEach { warning ->
                            Text(
                                text = compatibilityText(warning),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
        }
        // 破坏性操作单独成组并放在页面末尾，与日常管理操作拉开距离。
        item(key = "danger") {
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = stringResource(R.string.character_action_delete),
                    titleColor = BasicComponentColors(
                        color = MiuixTheme.colorScheme.error,
                        disabledColor = MiuixTheme.colorScheme.disabledOnSurface,
                    ),
                    enabled = !store.busy,
                    onClick = { showDeleteConfirm = true },
                )
            }
        }
    }

    if (showDeleteConfirm && profile != null) {
        EtaWindowDialog(
            show = true,
            title = stringResource(R.string.character_action_delete),
            summary = stringResource(R.string.character_delete_confirm_message, profile.card.name),
            onDismissRequest = { showDeleteConfirm = false },
        ) {
            MiuixDialogActions(
                confirmText = stringResource(R.string.action_delete),
                destructive = true,
                confirmEnabled = !store.busy,
                onCancel = { showDeleteConfirm = false },
                onConfirm = {
                    showDeleteConfirm = false
                    store.delete(id) { onBack() }
                },
            )
        }
    }

    val field = readingField
    if (field != null && profile != null) {
        val card = profile.card
        val raw = when (field) {
            DESCRIPTION_FIELD -> card.description
            0 -> card.firstMessage
            else -> card.alternateGreetings.getOrNull(field - 1)
        }
        if (raw != null) CharacterReaderDialog(
            title = if (field == DESCRIPTION_FIELD) stringResource(R.string.character_section_description) else greetingTitle(field),
            text = remember(raw, card, userName) { CharacterMacros.expand(raw, card, userName) },
            onDismiss = { readingField = null },
        )
    }
}

private fun characterExportName(name: String, extension: String): String {
    val basename = name.map { if (it.isISOControl() || it in "\\/:*?\"<>|") '_' else it }
        .joinToString("").trim().trimEnd('.').take(64).ifBlank { AppStrings.get(R.string.character_export_default_basename, "角色") }
    return "$basename.$extension"
}
