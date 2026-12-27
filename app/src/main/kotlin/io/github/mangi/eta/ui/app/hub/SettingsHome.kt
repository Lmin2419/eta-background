package io.github.mangi.eta.ui.app.hub

import androidx.compose.ui.platform.LocalDensity
import io.github.mangi.eta.ui.ask.ScreenQuestionPreference
import io.github.mangi.eta.ui.components.RegenerateModelChooser
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.app.HarmonySettings
import io.github.mangi.eta.ui.components.rememberPhoneSystem
import io.github.mangi.eta.ui.components.EtaRollingNumber
import io.github.mangi.eta.ui.theme.EtaShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import io.github.mangi.eta.ui.SettingsEntryDivider
import io.github.mangi.eta.ui.missingCount
import io.github.mangi.eta.ui.SettingsEntryRow
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.theme.EtaHue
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
    val models: AgentModelPickerUiState? = null,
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

internal const val SettingsModelHeaderKey = "home-model"

/** 交给设置页 `header`：搜索框下面的默认模型卡（键是列表项的 key）。 */
internal fun settingsHomeHeader(state: SettingsHomeState, actions: SettingsHomeActions): Map<String, @Composable () -> Unit> = mapOf(
    SettingsModelHeaderKey to {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
            val missing = HarmonySettings.permissions(state.permissions, rememberPhoneSystem().harmony).missingCount()
            if (missing > 0) {
                Row(Modifier.fillMaxWidth().heightIn(min = homeTouchHeight(44.dp)).clickable(role = Role.Button, onClick = actions.onPermissions)
                    .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.hub_me_permissions_pending, missing), Modifier.weight(1f),
                        color = EtaTheme.colors.attentionText, style = EtaTheme.type.subhead)
                    Icon(EtaSymbols.ChevronRight, null, Modifier.size(18.dp), tint = EtaTheme.colors.attentionText)
                }
            }
            ModelCard(state, actions.onModels, actions.onPickDefaultModel, actions.onTasks)
        }
    },
)

/** 交给设置页 `footer`：分类下面的用量、底部导航、上手引导。权限的入口和缺几项在「权限与安全」那一行。 */
internal fun settingsHomeFooter(state: SettingsHomeState, actions: SettingsHomeActions): Map<String, @Composable () -> Unit> = mapOf(
    "home-rows" to { SettingsHomeRows(state, actions) },
)

@Composable
private fun SettingsHomeRows(state: SettingsHomeState, actions: SettingsHomeActions) {
    EtaListGroup {
        SettingsEntryRow(stringResource(R.string.usage_title), stringResource(R.string.conversation_recovery_usage_summary), EtaSymbols.InsightsFilled, EtaHue.Teal, actions.onUsage)
        SettingsEntryDivider()
        SettingsEntryRow(stringResource(R.string.hub_bar_title), state.barSummary, EtaSymbols.SplitscreenFilled, EtaHue.Blue, actions.onEditBar)
        SettingsEntryDivider()
        ScreenQuestionPreference()
        SettingsEntryDivider()
        SettingsEntryRow(stringResource(R.string.onboarding_title), stringResource(R.string.hub_me_onboarding_summary), EtaSymbols.TouchAppFilled, EtaHue.Coral, actions.onOnboarding)
    }
}

@Composable
private fun ModelCard(state: SettingsHomeState, onModels: () -> Unit, onPick: (String) -> Unit, onTasks: () -> Unit = {}) {
    // 点卡片弹出模型列表直接换默认模型（模型少时贴着卡片的小菜单，多时是带搜索的小框）；没有可选模型时去模型页。
    val models = state.models?.takeIf { picker -> picker.providerGroups.any { it.models.isNotEmpty() } }
    val anchor = io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor()
    var choosing by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (models != null) RegenerateModelChooser(choosing, anchor, models,
        onPick = { id -> choosing = false; onPick(id) }, onDismiss = { choosing = false },
        titleOverride = stringResource(R.string.hub_me_pick_default_model))
    val touchHeight = homeTouchHeight()
    Column(
        Modifier.fillMaxWidth().heightIn(min = touchHeight).clip(EtaShapes.radiusLg)
            .then(if (models != null) Modifier.etaMenuAnchor(anchor) else Modifier)
            .clickable(role = Role.Button) { if (models != null) anchor.open { choosing = true } else onModels() }
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.hub_me_default_model), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
                Text(state.modelLabel ?: stringResource(R.string.hub_me_no_model), style = EtaTheme.type.rowTitle,
                    color = EtaTheme.colors.textPrimary, maxLines = if (touchHeight > 48.dp) 2 else 1,
                    overflow = TextOverflow.Ellipsis)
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
        // 没有活动就不列三个零。
        if (stats.any { it.first > 0 }) BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 284.dp || LocalDensity.current.fontScale > LARGE_FONT_SCALE) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    stats.forEach { (value, label) -> StatLine(value, label) }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    stats.forEachIndexed { index, (value, label) ->
                        if (index > 0) Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            EtaRollingNumber(value.toString(), style = EtaTheme.type.tabular(EtaTheme.type.headline), color = EtaTheme.colors.textPrimary)
                            Text(label, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatLine(value: Int, label: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary, modifier = Modifier.weight(1f))
        EtaRollingNumber(value.toString(), style = EtaTheme.type.tabular(EtaTheme.type.headline), color = EtaTheme.colors.textPrimary,
            modifier = Modifier.padding(start = 12.dp))
    }
}

private const val LARGE_FONT_SCALE = 1.3f
