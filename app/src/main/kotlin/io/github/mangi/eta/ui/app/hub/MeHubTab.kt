package io.github.mangi.eta.ui.app.hub

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.GlassIconSize
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import top.yukonga.miuix.kmp.icon.glass.ChevronForward
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import top.yukonga.miuix.kmp.icon.glass.BookOutline
import top.yukonga.miuix.kmp.icon.glass.ClockOutline
import top.yukonga.miuix.kmp.icon.glass.Contacts
import top.yukonga.miuix.kmp.icon.glass.ImageOutline
import top.yukonga.miuix.kmp.icon.glass.Link
import top.yukonga.miuix.kmp.icon.glass.MemoryFunction
import top.yukonga.miuix.kmp.icon.glass.Processor
import top.yukonga.miuix.kmp.icon.glass.Search
import top.yukonga.miuix.kmp.icon.glass.SecurityStatus
import top.yukonga.miuix.kmp.icon.glass.SettingsOutline
import top.yukonga.miuix.kmp.icon.glass.Tasks

/** 「我」标签上显示的数据：默认模型、今天的概览、权限状态。今日数字都来自已有的会话和任务记录，不估算。 */
internal data class MeHubState(
    val modelLabel: String?,
    val conversationsToday: Int,
    val tasksRunning: Int,
    val desktopToday: Int,
    val permissionsPending: Int,
    /** 「底部导航」一行的说明（中间两格是什么）；为空时不显示这一行。 */
    val barSummary: String? = null,
    /** 可选的模型（点默认模型卡片弹出来选）；为空或没有模型时点卡片去模型页。 */
    val models: io.github.mangi.eta.ui.model.AgentModelPickerUiState? = null,
)

internal class MeHubActions(
    val onModels: () -> Unit,
    val onCharacters: () -> Unit,
    val onSkills: () -> Unit,
    val onMcp: () -> Unit,
    val onMemory: () -> Unit,
    val onImages: () -> Unit,
    val onTerminal: () -> Unit,
    val onBrowser: () -> Unit,
    val onScheduled: () -> Unit,
    val onPermissions: () -> Unit,
    val onSettings: () -> Unit,
    val onSettingsSearch: () -> Unit = {},
    val onEditBar: () -> Unit = {},
    val onOnboarding: () -> Unit = {},
    val onSafety: () -> Unit = {},
    val onUsage: () -> Unit = {},
    /** 选了一个模型当默认模型。 */
    val onPickDefaultModel: (String) -> Unit = {},
)

/** 16.4「我」：常用能力一格一个，不用再进设置找；设置只剩真正的设置。 */
@Composable
internal fun MeHubTab(state: MeHubState, actions: MeHubActions) {
    val bottom = LocalHubTabPage.current?.bottomInset ?: 0.dp
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottom + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "title") {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.hub_tab_me), Modifier.weight(1f), style = EtaTheme.type.title1, color = EtaTheme.colors.textPrimary)
                io.github.mangi.eta.ui.components.CircleIconButton(MiuixIcons.Glass.SettingsOutline, stringResource(R.string.route_settings),
                    onClick = actions.onSettings, glass = false, iconSize = GlassIconSize)
            }
        }
        item(key = "model") { ModelCard(state, actions.onModels, actions.onPickDefaultModel) }
        item(key = "tiles") {
            val tiles = listOf(
                MeTile(MiuixIcons.Glass.Processor, stringResource(R.string.hub_me_models), actions.onModels),
                MeTile(MiuixIcons.Glass.Contacts, stringResource(R.string.eta_characters), actions.onCharacters),
                MeTile(MiuixIcons.Glass.BookOutline, stringResource(R.string.route_skills), actions.onSkills),
                MeTile(MiuixIcons.Glass.Link, stringResource(R.string.hub_me_mcp), actions.onMcp),
                MeTile(MiuixIcons.Glass.MemoryFunction, stringResource(R.string.ui_memory_b55ff5), actions.onMemory),
                MeTile(MiuixIcons.Glass.ImageOutline, stringResource(R.string.hub_me_images), actions.onImages),
                MeTile(Icons.Outlined.Terminal, stringResource(R.string.route_terminal), actions.onTerminal, glass = false),
                MeTile(Icons.Outlined.Language, stringResource(R.string.eta_browser), actions.onBrowser, glass = false),
            )
            TileGrid(tiles)
        }
        item(key = "permissions") {
            val ok = state.permissionsPending == 0
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(EtaTheme.colors.surfaceRaised)
                    .clickable(role = Role.Button, onClick = actions.onPermissions).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(EtaTheme.colors.surfaceSunken), contentAlignment = Alignment.Center) {
                    Icon(MiuixIcons.Glass.SecurityStatus, null, Modifier.size(GlassIconSize),
                        tint = if (ok) EtaTheme.colors.success else EtaTheme.colors.attention)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (ok) stringResource(R.string.hub_me_permissions_ok) else stringResource(R.string.hub_me_permissions_pending, state.permissionsPending),
                        style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary)
                    Text(stringResource(R.string.hub_me_permissions_summary), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
                }
            }
        }
        item(key = "more") {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(EtaTheme.colors.surfaceRaised)) {
                EtaArrowPreference(stringResource(R.string.route_scheduled_tasks), summary = stringResource(R.string.hub_me_scheduled_summary),
                    startAction = { RowIcon(MiuixIcons.Glass.ClockOutline) }, onClick = actions.onScheduled)
                state.barSummary?.let { summary ->
                    EtaArrowPreference(stringResource(R.string.hub_bar_title), summary = summary,
                        startAction = { RowIcon(MiuixIcons.Glass.Tasks) }, onClick = actions.onEditBar)
                }
                EtaArrowPreference(stringResource(R.string.usage_title), summary = stringResource(R.string.usage_summary),
                    startAction = { RowIcon(MiuixIcons.Glass.Processor) }, onClick = actions.onUsage)
                EtaArrowPreference(stringResource(R.string.safety_title), summary = stringResource(R.string.safety_summary),
                    startAction = { RowIcon(MiuixIcons.Glass.SecurityStatus) }, onClick = actions.onSafety)
                EtaArrowPreference(stringResource(R.string.onboarding_title), summary = stringResource(R.string.hub_me_onboarding_summary),
                    startAction = { RowIcon(MiuixIcons.Glass.SecurityStatus) }, onClick = actions.onOnboarding)
                EtaArrowPreference(stringResource(R.string.route_settings), summary = stringResource(R.string.hub_me_settings_summary),
                    startAction = { RowIcon(MiuixIcons.Glass.SettingsOutline) }, onClick = actions.onSettings)
                EtaArrowPreference(stringResource(R.string.hub_settings_search), summary = stringResource(R.string.hub_settings_search_summary),
                    startAction = { RowIcon(MiuixIcons.Glass.Search) }, onClick = actions.onSettingsSearch)
            }
        }
    }
}

@Composable
private fun RowIcon(icon: ImageVector) {
    Icon(icon, null, Modifier.padding(end = 12.dp).size(GlassIconSize), tint = EtaTheme.colors.textPrimary)
}

@Composable
private fun ModelCard(state: MeHubState, onModels: () -> Unit, onPick: (String) -> Unit) {
    // 点卡片弹出模型列表直接换默认模型（模型少时贴着卡片的小菜单，多时是带搜索的小框）；没有可选模型时去模型页。
    val models = state.models?.takeIf { picker -> picker.providerGroups.any { it.models.isNotEmpty() } }
    val anchor = io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor()
    var choosing by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (models != null) io.github.mangi.eta.ui.components.RegenerateModelChooser(choosing, anchor, models,
        onPick = { id -> choosing = false; onPick(id) }, onDismiss = { choosing = false },
        titleOverride = stringResource(R.string.hub_me_pick_default_model))
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(EtaTheme.colors.surfaceRaised)
            .then(if (models != null) Modifier.etaMenuAnchor(anchor) else Modifier)
            .clickable(role = Role.Button) { if (models != null) anchor.open { choosing = true } else onModels() }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(EtaTheme.colors.surfaceSunken), contentAlignment = Alignment.Center) {
                Icon(MiuixIcons.Glass.Processor, null, Modifier.size(GlassIconSize), tint = EtaTheme.colors.textPrimary)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.hub_me_default_model), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
                Text(state.modelLabel ?: stringResource(R.string.hub_me_no_model), style = EtaTheme.type.headline,
                    color = EtaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (models != null) Icon(MiuixIcons.Glass.ChevronForward, stringResource(R.string.hub_me_pick_default_model),
                Modifier.size(18.dp).graphicsLayer { rotationZ = 90f }, tint = EtaTheme.colors.textSecondary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(state.conversationsToday, stringResource(R.string.hub_me_today_conversations), Modifier.weight(1f))
            Stat(state.tasksRunning, stringResource(R.string.hub_me_tasks_running), Modifier.weight(1f))
            Stat(state.desktopToday, stringResource(R.string.hub_me_today_desktop), Modifier.weight(1f))
        }
    }
}

@Composable
private fun Stat(value: Int, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(EtaTheme.colors.surfaceSunken).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(value.toString(), style = EtaTheme.type.tabular(EtaTheme.type.headline), color = EtaTheme.colors.textPrimary)
        Text(label, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private class MeTile(val icon: ImageVector, val label: String, val onClick: () -> Unit, val glass: Boolean = true)

@Composable
private fun TileGrid(tiles: List<MeTile>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tile ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = tile.onClick).padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(52.dp).clip(RoundedCornerShape(18.dp)).background(EtaTheme.colors.surfaceRaised), contentAlignment = Alignment.Center) {
                            Icon(tile.icon, null, Modifier.size(if (tile.glass) GlassIconSize else 22.dp), tint = EtaTheme.colors.textPrimary)
                        }
                        Text(tile.label, style = EtaTheme.type.caption, color = EtaTheme.colors.textPrimary, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(0.dp))
    }
}
