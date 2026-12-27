package io.github.mangi.eta.ui.screens.settings

import io.github.mangi.eta.ui.components.EtaPreferenceGroupFooter
import io.github.mangi.eta.ui.components.EtaSwipeRow
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.ModelPreset
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.app.LocalModelSettings37
import io.github.mangi.eta.data.repository.ModelPresetRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaContextMenu
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.EtaMenuItem
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.coui.EtaCouiInputDialog
import io.github.mangi.eta.ui.components.reasoningEffortLevelText
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text

/**
 * 设置 › 模型与思考 › 模型预设（09 第三期 3.1）：列出存好的预设，点一行可以改名或删除。
 * 新预设在标题胶囊菜单里用「存为预设…」把当前模型和思考强度存下来。
 */
@Composable
internal fun ModelPresetsScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val presets by remember { ModelPresetRepository.presetsFlow() }.collectAsState(initial = emptyList())
    val providers by remember { ProviderRepository.providersFlow() }.collectAsState(initial = emptyList())
    val selected by remember { RuntimeConfigRepository.selectedModelIdFlow() }.collectAsState(initial = null)
    val current = remember(providers, selected) { providers.enabledModel(selected)?.model }
    val settings = LocalModelSettings37.current
    var creatingFor by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<ModelPreset?>(null) }
    var name by remember { mutableStateOf("") }
    MiuixScaffoldPage(
        title = stringResource(R.string.model_presets_title),
        onBack = onBack,
        overlay = {
            EtaCouiInputDialog(
                visible = renaming != null || creatingFor != null,
                title = stringResource(if (creatingFor != null) R.string.model_presets_save_title else R.string.model_presets_rename),
                value = name,
                onValueChange = { name = it },
                confirmText = stringResource(R.string.action_save),
                confirmEnabled = name.isNotBlank(),
                onConfirm = {
                    val label = name.trim()
                    renaming?.let { preset -> scope.launch { ModelPresetRepository.rename(preset.id, label) } }
                    creatingFor?.let { id -> scope.launch { ModelPresetRepository.add(label, id, ReasoningEffort.DEFAULT) } }
                    creatingFor = null
                    renaming = null
                },
                onDismissRequest = { renaming = null; creatingFor = null },
            )
        },
    ) {
        if (presets.isEmpty()) {
            item(key = "empty") {
                ListEmptyState(
                    title = stringResource(if (current == null) R.string.layout_choose_model else R.string.layout_default_preset),
                    icon = EtaSymbols.Bookmark,
                    action = {
                        if (current != null) EtaButton(stringResource(R.string.model_presets_save_title), {
                            name = current.displayName
                            creatingFor = current.id
                        }) else if (settings != null) EtaButton(stringResource(R.string.ui_model_provider_e8c7f5), settings)
                        else EtaButton(stringResource(R.string.action_back), onBack)
                    },
                )
            }
        } else {
            item(key = "presets") {
                EtaListGroup {
                    presets.forEachIndexed { index, preset ->
                        if (index > 0) EtaPreferenceDivider(hasLeading = false)
                        val model = remember(providers, preset.modelId) { providers.enabledModel(preset.modelId) }
                        PresetRow(
                            preset = preset,
                            summary = (model?.model?.displayName ?: stringResource(R.string.model_presets_unavailable)) +
                                " · " + reasoningEffortLevelText(preset.effort),
                            onRename = { name = preset.name; renaming = preset },
                            onDelete = { scope.launch { ModelPresetRepository.delete(preset.id) } },
                        )
                    }
                }
            }
        }
        if (presets.isNotEmpty()) item(key = "hint") {
            EtaPreferenceGroupFooter(stringResource(R.string.model_presets_hint))
        }
    }
}

@Composable
private fun PresetRow(preset: ModelPreset, summary: String, onRename: () -> Unit, onDelete: () -> Unit) {
    val anchor = rememberEtaMenuAnchor()
    var menu by remember { mutableStateOf(false) }
    EtaSwipeRow(stringResource(R.string.action_delete), onDelete) {
    EtaArrowPreference(
        title = preset.name,
        summary = summary,
        modifier = Modifier.etaMenuAnchor(anchor),
        onClick = { anchor.open { menu = true } },
    )
    }
    EtaContextMenu(menu, onDismiss = { menu = false }, couiAnchor = anchor) {
        EtaMenuItem(stringResource(R.string.action_rename), onClick = { menu = false; onRename() })
        EtaMenuItem(stringResource(R.string.ui_delete_3755f5), destructive = true, onClick = { menu = false; onDelete() })
    }
}
