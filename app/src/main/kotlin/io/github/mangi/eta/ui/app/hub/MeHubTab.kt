package io.github.mangi.eta.ui.app.hub

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import io.github.mangi.eta.ui.components.etaPageScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.SettingsPageContent
import io.github.mangi.eta.ui.components.EtaPreferenceTheme
import io.github.mangi.eta.ui.model.PermissionHealthUiState
import io.github.mangi.eta.ui.navigation.AppRoute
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
import top.yukonga.miuix.kmp.icon.glass.Contacts
import top.yukonga.miuix.kmp.icon.glass.ImageOutline
import top.yukonga.miuix.kmp.icon.glass.Link
import top.yukonga.miuix.kmp.icon.glass.MemoryFunction
import top.yukonga.miuix.kmp.icon.glass.Processor
import top.yukonga.miuix.kmp.icon.glass.Search
import top.yukonga.miuix.kmp.icon.glass.SecurityStatus
import top.yukonga.miuix.kmp.icon.glass.Tasks
import top.yukonga.miuix.kmp.icon.glass.BottomSplitScreenOutline

/** 「我」标签上显示的数据：默认模型、今天的概览、权限状态。今日数字都来自已有的会话和任务记录，不估算。 */
internal data class MeHubState(
    val modelLabel: String?,
    val conversationsToday: Int,
    val tasksRunning: Int,
    val desktopToday: Int,
    val permissions: PermissionHealthUiState,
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
    val onNavigate: (AppRoute) -> Unit,
    val onSettingsSearch: () -> Unit = {},
    val onEditBar: () -> Unit = {},
    val onOnboarding: () -> Unit = {},
    val onUsage: () -> Unit = {},
    /** 2026120401：任务页（进行中、定时、已完成、常用）从底栏挪到「我」里。 */
    val onTasks: () -> Unit = {},
    /** 选了一个模型当默认模型。 */
    val onPickDefaultModel: (String) -> Unit = {},
)

/** 常用能力、个人概览和完整设置共享同一条滚动列表。 */
@Composable
internal fun MeHubTab(
    state: MeHubState,
    actions: MeHubActions,
    focusSection: String? = null,
    onFocused: () -> Unit = {},
) {
    val preset = LocalAppearanceSettings.current.themePreset
    val cardShape = if (preset == AppearanceThemePreset.CLASSIC) EtaTheme.shapes.radiusLg else RoundedCornerShape(EtaTheme.shapes.cardRadius(preset))
    var indexTarget by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
    // 模型和三项后台权限都好了就算「上手做完了」：引导收到设置最底下，不再占概览（21 号 B1）。
    val setupDone = androidx.compose.runtime.remember(state.permissions, state.modelLabel) { onboardingDone(state) }
    val header = buildMap<String, @Composable () -> Unit> {
        put("title") {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.hub_tab_me), Modifier.weight(1f).semantics { heading() }, style = EtaTheme.type.largeTitle, color = EtaTheme.colors.textPrimary)
                io.github.mangi.eta.ui.components.CircleIconButton(MiuixIcons.Glass.Search, stringResource(R.string.hub_settings_search),
                    onClick = actions.onSettingsSearch, glass = false, iconSize = GlassIconSize)
            }
        }
        put("model") { Box(Modifier.padding(horizontal = 16.dp)) { ModelCard(state, actions.onModels, actions.onPickDefaultModel, actions.onTasks) } }
        put("tiles") {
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
            Box(Modifier.padding(horizontal = 16.dp)) { TileGrid(tiles) }
        }
        put("more") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(cardShape).background(EtaTheme.colors.surfaceRaised)) {
                EtaArrowPreference(stringResource(R.string.eta_tasks),
                    summary = if (state.tasksRunning > 0) stringResource(R.string.hub_me_tasks_entry_running, state.tasksRunning)
                        else stringResource(R.string.hub_me_tasks_entry_summary),
                    startAction = { RowIcon(MiuixIcons.Glass.Tasks) }, onClick = actions.onTasks)
                state.barSummary?.let { summary ->
                    EtaArrowPreference(stringResource(R.string.hub_bar_title), summary = summary,
                        startAction = { RowIcon(MiuixIcons.Glass.BottomSplitScreenOutline) }, onClick = actions.onEditBar)
                }
                EtaArrowPreference(stringResource(R.string.usage_title), summary = stringResource(R.string.usage_summary),
                    startAction = { RowIcon(MiuixIcons.Glass.Processor) }, onClick = actions.onUsage)
                if (!setupDone) EtaArrowPreference(stringResource(R.string.onboarding_title), summary = stringResource(R.string.hub_me_onboarding_summary),
                    startAction = { RowIcon(MiuixIcons.Glass.SecurityStatus) }, onClick = actions.onOnboarding)
            }
        }
    }
    val footer = if (!setupDone) emptyMap() else mapOf<String, @Composable () -> Unit>("onboarding" to {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(cardShape).background(EtaTheme.colors.surfaceRaised)) {
            EtaArrowPreference(stringResource(R.string.onboarding_title), summary = stringResource(R.string.hub_me_onboarding_summary),
                startAction = { RowIcon(MiuixIcons.Glass.SecurityStatus) }, onClick = actions.onOnboarding)
        }
    })
    SettingsPageContent(
        context = LocalContext.current,
        onNavigate = actions.onNavigate,
        onBack = {},
        permissionHealthState = state.permissions,
        focusSection = focusSection ?: indexTarget,
        onFocused = { indexTarget = null; onFocused() },
        hiddenRows = ME_HUB_HIDDEN_ROWS,
        footer = footer,
        header = if (preset == AppearanceThemePreset.CLASSIC) header else buildMap {
            put("layout-header") { MeLayoutHeader(preset, state, actions) { indexTarget = it } }
            // 19 号方案：三套主题也直接显示默认模型和能力格，不再折叠在「工具与快捷入口」后面（经典一直是直接显示的）。
            put("model", header.getValue("model"))
            put("tiles", header.getValue("tiles"))
            put("more", header.getValue("more"))
        },
        hubList = { listState, rows ->
            val bottom = LocalHubTabPage.current?.bottomInset ?: 0.dp
            EtaPreferenceTheme {
                LazyColumn(
                    Modifier.fillMaxSize().background(EtaTheme.colors.groupedCanvas).statusBarsPadding().etaPageScroll(),
                    state = listState,
                    contentPadding = PaddingValues(top = 8.dp, bottom = bottom + 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = rows,
                )
            }
        },
    )
}

/** 能力格和默认模型卡已经能到的设置页，「我」页的设置分组里不再重复（搜索仍能找到）。 */
private val ME_HUB_HIDDEN_ROWS = setOf(
    R.string.ui_model_provider_e8c7f5,
    R.string.ui_memory_b55ff5,
    R.string.route_skills,
    R.string.route_mcp_servers,
    R.string.eta_characters,
    R.string.route_terminal,
    // 后台能力卡片点进去就是权限页。
    R.string.ui_permission_health_3048bb,
)

/** 上手引导前四步（模型、无障碍、悬浮窗、后台引擎）都好了；第五步「试一个任务」不记状态。 */
internal fun onboardingDone(state: MeHubState): Boolean {
    fun ok(id: String) = state.permissions.items.firstOrNull { it.id == id }?.status == io.github.mangi.eta.ui.model.PermissionStatusUi.Available
    return state.modelLabel != null && ok("accessibility") && ok("overlay") && ok("root")
}

@Composable
private fun RowIcon(icon: ImageVector) {
    Icon(icon, null, Modifier.padding(end = 12.dp).size(GlassIconSize), tint = EtaTheme.colors.textPrimary)
}

@Composable
private fun ModelCard(state: MeHubState, onModels: () -> Unit, onPick: (String) -> Unit, onTasks: () -> Unit = {}) {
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
        val stats = listOf(
            state.conversationsToday to stringResource(R.string.hub_me_today_conversations),
            // 任务的入口是下面的「任务」一行；这里只显示数字（21 号 B1）。
            state.tasksRunning to stringResource(R.string.hub_me_tasks_running),
            state.desktopToday to stringResource(R.string.hub_me_today_desktop),
        )
        // 大字号时三格并排放不下，说明会被从词中间拆开（21 号 C1）：改成一格一行，数字在前、说明在后。
        if (androidx.compose.ui.platform.LocalDensity.current.fontScale > LARGE_FONT_SCALE) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                stats.forEach { (value, label) -> StatLine(value, label) }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                stats.forEach { (value, label) -> Stat(value, label, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Stat(value: Int, label: String, modifier: Modifier, onClick: (() -> Unit)? = null) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(EtaTheme.colors.surfaceSunken)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(value.toString(), style = EtaTheme.type.tabular(EtaTheme.type.headline), color = EtaTheme.colors.textPrimary)
        Text(label, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StatLine(value: Int, label: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(EtaTheme.colors.surfaceSunken)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(value.toString(), style = EtaTheme.type.tabular(EtaTheme.type.headline), color = EtaTheme.colors.textPrimary,
            modifier = Modifier.padding(end = 12.dp))
        Text(label, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
    }
}

/** 系统字号调到这个倍数以上按「大字号」排版。 */
private const val LARGE_FONT_SCALE = 1.3f

private class MeTile(val icon: ImageVector, val label: String, val onClick: () -> Unit, val glass: Boolean = true)

@Composable
private fun TileGrid(tiles: List<MeTile>) {
    val preset = LocalAppearanceSettings.current.themePreset
    if (preset != AppearanceThemePreset.CLASSIC) {
        val entry: @Composable (MeTile, Modifier) -> Unit = { tile, modifier ->
            Row(modifier.clip(RoundedCornerShape(10.dp)).background(EtaTheme.colors.surfaceRaised)
                .clickable(role = Role.Button, onClick = tile.onClick).heightIn(min = 48.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(tile.icon, null, Modifier.size(20.dp), tint = EtaTheme.colors.accent)
                Text(tile.label, style = EtaTheme.type.subhead, color = EtaTheme.colors.textPrimary)
            }
        }
        if (preset == AppearanceThemePreset.CELADON) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tiles.forEach { entry(it, Modifier) }
            }
        } else {
            val columns = if (preset == AppearanceThemePreset.MULBERRY ||
                androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.5f) 1 else 2
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                tiles.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { entry(it, Modifier.weight(1f)) }
                    }
                }
            }
        }
        return
    }
    // 大字号时四列放不下名字（「角色…」），改三列、名字可以两行；特大字号（200%）三列也会把英文词拆开，改两列（21 号 C1）。
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val perRow = when {
        fontScale > 1.7f -> 2
        fontScale > LARGE_FONT_SCALE -> 3
        else -> 4
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tile ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = tile.onClick).padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(52.dp).clip(RoundedCornerShape(18.dp)).background(EtaTheme.colors.surfaceRaised), contentAlignment = Alignment.Center) {
                            Icon(tile.icon, null, Modifier.size(if (tile.glass) GlassIconSize else 22.dp), tint = EtaTheme.colors.textPrimary)
                        }
                        Text(tile.label, style = EtaTheme.type.caption, color = EtaTheme.colors.textPrimary, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(0.dp))
    }
}
