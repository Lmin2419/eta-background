package io.github.mangi.eta.ui.app.hub

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.components.CappedFontScale
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** 宽屏（和经典主题同一条线）才换成左侧竖栏；手机上四套主题的导航都在底部，不随字号变位置。 */
internal val ThemedRailMinWidth = 840.dp

/**
 * 留白、看板、手记三套主题的外框（19 号方案）：导航**位置**统一——手机在底部、宽屏在左侧；
 * 主题只换导航的**样式**：留白是图标加小字的平底栏，看板是带数量的分段条，手记是只有文字的下划线标签。
 * 键盘弹出时三套都把导航收起，读屏仍可用自定义操作切换。
 */
@Composable
internal fun ThemedHub(
    preset: AppearanceThemePreset, tabs: List<HubTab>, current: HubTab, counts: List<Int>,
    onTab: (HubTab) -> Unit, onEdit: (() -> Unit)?, keyboardVisible: Boolean, content: @Composable () -> Unit,
) {
    val navigationActions = if (keyboardVisible) tabs.filter { it != current }.map { tab ->
        CustomAccessibilityAction(hubTabLabel(tab)) { onTab(tab); true }
    } else emptyList()
    val accessibility = if (keyboardVisible) Modifier.semantics { customActions = navigationActions } else Modifier
    BoxWithConstraints(Modifier.fillMaxSize().then(accessibility).background(if (current == HubTab.Chat) EtaTheme.colors.canvas else EtaTheme.colors.groupedCanvas)
        .systemBarsPadding().displayCutoutPadding()) {
        if (maxWidth >= ThemedRailMinWidth) {
            Row(Modifier.fillMaxSize()) {
                ThemeRail(preset, tabs, current, counts, onTab, onEdit)
                Box(Modifier.weight(1f).fillMaxHeight()) { content() }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) { content() }
                if (!keyboardVisible) ThemeBottomBar(preset, tabs, current, counts, onTab, onEdit)
            }
        }
    }
}

@Composable
private fun ThemeBottomBar(
    preset: AppearanceThemePreset, tabs: List<HubTab>, current: HubTab, counts: List<Int>,
    onTab: (HubTab) -> Unit, onEdit: (() -> Unit)?,
) {
    val colors = EtaTheme.colors
    // 导航是系统级的「框」：字号大时不再跟着放大到挤成两行，和系统导航栏一样封顶。
    CappedFontScale(max = 1.3f) {
        Column(Modifier.fillMaxWidth().background(colors.canvas)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).selectableGroup(),
                verticalAlignment = Alignment.CenterVertically) {
                tabs.forEachIndexed { index, tab ->
                    ThemeTab(preset, tab, current == tab, counts.getOrElse(index) { 0 }, onTab, onEdit, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ThemeRail(
    preset: AppearanceThemePreset, tabs: List<HubTab>, current: HubTab, counts: List<Int>,
    onTab: (HubTab) -> Unit, onEdit: (() -> Unit)?,
) {
    val colors = EtaTheme.colors
    CappedFontScale(max = 1.3f) {
        Row(Modifier.fillMaxHeight()) {
            Column(Modifier.fillMaxHeight().width(88.dp).background(colors.canvas)
                .verticalScroll(rememberScrollState()).selectableGroup().padding(top = 16.dp, start = 8.dp, end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tabs.forEachIndexed { index, tab ->
                    ThemeTab(preset, tab, current == tab, counts.getOrElse(index) { 0 }, onTab, onEdit, Modifier.fillMaxWidth())
                }
            }
            Box(Modifier.fillMaxHeight().width(1.dp).background(colors.outline))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThemeTab(
    preset: AppearanceThemePreset, tab: HubTab, active: Boolean, count: Int,
    onTab: (HubTab) -> Unit, onEdit: (() -> Unit)?, modifier: Modifier,
) {
    val colors = EtaTheme.colors
    val label = hubTabLabel(tab)
    val ink = if (active) colors.accent else colors.textSecondary
    val text = if (count > 0) "$label · $count" else label
    val textOnly = preset == AppearanceThemePreset.MULBERRY
    // 看板：选中项铺一块浅色底（分段条）；留白：只换颜色；手记：文字下面一道细线。
    val shape = EtaTheme.shapes.radiusSm
    Column(modifier.heightIn(min = 52.dp).clip(shape)
        .then(if (active && preset == AppearanceThemePreset.TIDE) Modifier.background(colors.accentSoft) else Modifier)
        .combinedClickable(role = Role.Tab, onLongClick = onEdit, onClick = { onTab(tab) })
        .semantics { selected = active }.testTag("theme-tab-" + tab.name)
        .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (!textOnly) Icon(hubTabIcon(tab), null, Modifier.size(22.dp),
            tint = if (active && preset == AppearanceThemePreset.TIDE) colors.onAccentSoft else ink)
        Text(text, color = if (active && preset == AppearanceThemePreset.TIDE) colors.onAccentSoft else ink,
            style = if (textOnly) EtaTheme.type.subhead else EtaTheme.type.caption,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (textOnly) 0.dp else 2.dp))
        if (textOnly) Box(Modifier.padding(top = 4.dp).size(20.dp, 2.dp)
            .background(if (active) ink else androidx.compose.ui.graphics.Color.Transparent))
    }
}
