package io.github.mangi.eta.ui.app.hub

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.GlassIconSize
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import io.github.mangi.eta.ui.model.PermissionHealthUiState
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/**
 * 设置首页最上面的「默认模型、今天的概览、用量、权限、底部导航、上手引导」（30 号第 1 节第 4 条：「我」页取消后搬到这里）。
 * 今日数字都来自已有的会话和任务记录，不估算。
 */
internal data class SettingsHomeState(
    val modelLabel: String?,
    val conversationsToday: Int,
    val tasksRunning: Int,
    val desktopToday: Int,
    val permissions: PermissionHealthUiState,
    /** 「底部导航」一行的说明（后三格是什么）。 */
    val barSummary: String? = null,
    /** 可选的模型（点默认模型卡片弹出来选）；为空或没有模型时点卡片去模型页。 */
    val models: io.github.mangi.eta.ui.model.AgentModelPickerUiState? = null,
)

internal class SettingsHomeActions(
    val onModels: () -> Unit,
    val onPickDefaultModel: (String) -> Unit,
    val onTasks: () -> Unit,
    val onUsage: () -> Unit,
    val onPermissions: () -> Unit,
    val onEditBar: () -> Unit,
    val onOnboarding: () -> Unit,
)

/** 交给设置页 `header` 的几行（键是列表项的 key）。 */
internal fun settingsHomeHeader(state: SettingsHomeState, actions: SettingsHomeActions): Map<String, @Composable () -> Unit> = mapOf(
    "home-model" to { Box(Modifier.padding(horizontal = 16.dp)) { ModelCard(state, actions.onModels, actions.onPickDefaultModel, actions.onTasks) } },
    "home-rows" to { SettingsHomeRows(state, actions) },
)

@Composable
private fun SettingsHomeRows(state: SettingsHomeState, actions: SettingsHomeActions) {
    val pending = state.permissions.items.count { it.status != io.github.mangi.eta.ui.model.PermissionStatusUi.Available }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp)).background(EtaTheme.colors.surface)) {
        EtaArrowPreference(stringResource(R.string.usage_title), summary = stringResource(R.string.usage_summary),
            startAction = { RowIcon(EtaSymbols.QueryStats) }, onClick = actions.onUsage)
        EtaArrowPreference(stringResource(R.string.eta_settings_permissions),
            summary = if (pending > 0) stringResource(R.string.hub_me_permissions_pending, pending) else null,
            startAction = { RowIcon(EtaSymbols.VerifiedUser) }, onClick = actions.onPermissions)
        EtaArrowPreference(stringResource(R.string.hub_bar_title), summary = state.barSummary,
            startAction = { RowIcon(EtaSymbols.Splitscreen) }, onClick = actions.onEditBar)
        EtaArrowPreference(stringResource(R.string.onboarding_title), summary = stringResource(R.string.hub_me_onboarding_summary),
            startAction = { RowIcon(EtaSymbols.TouchApp) }, onClick = actions.onOnboarding)
    }
}

/** 上手引导前四步（模型、无障碍、悬浮窗、后台引擎）都好了；第五步「试一个任务」不记状态。 */
internal fun onboardingDone(state: SettingsHomeState): Boolean {
    fun ok(id: String) = state.permissions.items.firstOrNull { it.id == id }?.status == io.github.mangi.eta.ui.model.PermissionStatusUi.Available
    return state.modelLabel != null && ok("accessibility") && ok("overlay") && ok("root")
}

@Composable
private fun RowIcon(icon: ImageVector) {
    Icon(icon, null, Modifier.padding(end = 12.dp).size(GlassIconSize), tint = EtaTheme.colors.textPrimary)
}

@Composable
private fun ModelCard(state: SettingsHomeState, onModels: () -> Unit, onPick: (String) -> Unit, onTasks: () -> Unit = {}) {
    // 点卡片弹出模型列表直接换默认模型（模型少时贴着卡片的小菜单，多时是带搜索的小框）；没有可选模型时去模型页。
    val models = state.models?.takeIf { picker -> picker.providerGroups.any { it.models.isNotEmpty() } }
    val anchor = io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor()
    var choosing by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (models != null) io.github.mangi.eta.ui.components.RegenerateModelChooser(choosing, anchor, models,
        onPick = { id -> choosing = false; onPick(id) }, onDismiss = { choosing = false },
        titleOverride = stringResource(R.string.hub_me_pick_default_model))
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(EtaTheme.colors.surface)
            .then(if (models != null) Modifier.etaMenuAnchor(anchor) else Modifier)
            .clickable(role = Role.Button) { if (models != null) anchor.open { choosing = true } else onModels() }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(EtaTheme.colors.surfaceSunken), contentAlignment = Alignment.Center) {
                Icon(EtaSymbols.Memory, null, Modifier.size(GlassIconSize), tint = EtaTheme.colors.textPrimary)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.hub_me_default_model), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
                Text(state.modelLabel ?: stringResource(R.string.hub_me_no_model), style = EtaTheme.type.headline,
                    color = EtaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (models != null) Icon(EtaSymbols.ChevronRight, stringResource(R.string.hub_me_pick_default_model),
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
