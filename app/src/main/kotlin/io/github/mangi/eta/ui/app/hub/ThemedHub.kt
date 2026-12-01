package io.github.mangi.eta.ui.app.hub

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThemedHub(
    preset: AppearanceThemePreset, tabs: List<HubTab>, current: HubTab, counts: List<Int>,
    onTab: (HubTab) -> Unit, onEdit: (() -> Unit)?, keyboardVisible: Boolean, content: @Composable () -> Unit,
) {
    val hideBottomBar = keyboardVisible && preset == AppearanceThemePreset.CELADON
    val navigationActions = if (hideBottomBar) tabs.filter { it != current }.map { tab ->
        CustomAccessibilityAction(hubTabLabel(tab)) { onTab(tab); true }
    } else emptyList()
    val accessibility = if (hideBottomBar) Modifier.semantics { customActions = navigationActions } else Modifier
    BoxWithConstraints(Modifier.fillMaxSize().then(accessibility).background(EtaTheme.colors.canvas)
        .systemBarsPadding().displayCutoutPadding()) {
        val rail = preset == AppearanceThemePreset.TIDE && maxWidth >= 360.dp && LocalDensity.current.fontScale < 1.6f
        val tabWidth = (maxWidth / tabs.size.coerceAtLeast(1)).coerceAtLeast(66.dp)
        val nav: @Composable () -> Unit = {
            if (!hideBottomBar) ThemeTabs(preset, tabs, current, counts, onTab, onEdit, rail, tabWidth)
        }
        if (rail) {
            Row(Modifier.fillMaxSize()) {
                nav()
                Box(Modifier.weight(1f).fillMaxHeight()) { content() }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                if (preset != AppearanceThemePreset.CELADON) nav()
                Box(Modifier.weight(1f).fillMaxWidth()) { content() }
                if (preset == AppearanceThemePreset.CELADON) nav()
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThemeTabs(
    preset: AppearanceThemePreset, tabs: List<HubTab>, current: HubTab, counts: List<Int>,
    onTab: (HubTab) -> Unit, onEdit: (() -> Unit)?, rail: Boolean, tabWidth: Dp,
) {
    val colors = EtaTheme.colors
    val tabsContent: @Composable () -> Unit = {
        tabs.forEachIndexed { index, tab ->
            val active = current == tab
            val label = hubTabLabel(tab)
            val ink = if (active) colors.accent else colors.textSecondary
            Column(Modifier.width(if (rail) 68.dp else tabWidth).heightIn(min = 48.dp)
                .combinedClickable(role = Role.Tab, onLongClick = onEdit, onClick = { onTab(tab) })
                .semantics { selected = active }.testTag("theme-tab-" + tab.name)
                .padding(horizontal = 3.dp, vertical = if (rail) 10.dp else 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (rail || preset == AppearanceThemePreset.CELADON) Icon(hubTabIcon(tab), null, Modifier.size(21.dp), tint = ink)
                Text(if (counts[index] > 0) label + " · " + counts[index] else label,
                    color = ink, style = if (rail || preset == AppearanceThemePreset.CELADON) EtaTheme.type.caption else EtaTheme.type.subhead)
                if (active) Box(Modifier.padding(top = 3.dp).size(18.dp, 2.dp).background(ink))
            }
        }
    }
    if (rail) {
        Column(Modifier.fillMaxHeight().width(68.dp).background(colors.surfaceRaised)
            .verticalScroll(rememberScrollState()).selectableGroup().padding(top = 12.dp)) { tabsContent() }
    } else {
        Row(Modifier.fillMaxWidth().background(colors.surfaceRaised).horizontalScroll(rememberScrollState()).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically) { tabsContent() }
    }
}
