package io.github.mangi.eta.ui.app.hub

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaCouiSupport
import io.github.mangi.eta.ui.components.coui.etaBackdrop
import io.github.mangi.eta.ui.components.coui.rememberEtaBackdrop
import io.github.mangi.eta.ui.components.etaGlass
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.Computer
import top.yukonga.miuix.kmp.icon.glass.ContactsCircle
import top.yukonga.miuix.kmp.icon.glass.Messages
import top.yukonga.miuix.kmp.icon.glass.Tasks

/** 导航上各标签的角标数（0 不显示）。 */
internal data class HubBadges(val tasks: Int = 0, val desktop: Int = 0)

/** 手机上浮动玻璃导航占的高度（导航本身 54 + 上下留白），各标签页底部要让出这么多（另加系统导航栏）。 */
internal val HubBarReserve = 54.dp + 28.dp

/**
 * 主页：四个空间 + 浮在内容上的玻璃导航（手机在底部，宽屏在左侧）。每个标签的滚动位置等状态各自保留。
 */
@Composable
internal fun MainHub(
    tab: HubTab,
    onTab: (HubTab) -> Unit,
    badges: HubBadges,
    content: @Composable (HubTab) -> Unit,
) {
    val labels = listOf(
        stringResource(R.string.hub_tab_chat), stringResource(R.string.hub_tab_tasks),
        stringResource(R.string.hub_tab_desktop), stringResource(R.string.hub_tab_me),
    )
    val icons = listOf(MiuixIcons.Glass.Messages, MiuixIcons.Glass.Tasks, MiuixIcons.Glass.Computer, MiuixIcons.Glass.ContactsCircle)
    val counts = listOf(0, badges.tasks, badges.desktop, 0)
    val backdrop = rememberEtaBackdrop("主页导航")
    val holder = rememberSaveableStateHolder()
    BoxWithConstraints(Modifier.fillMaxSize().background(EtaTheme.colors.surfaceSunken)) {
        val wide = maxWidth >= 840.dp
        val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val page = HubTabPage(bottomInset = if (wide) 0.dp else HubBarReserve)
        Box(Modifier.fillMaxSize().etaBackdrop(backdrop).background(EtaTheme.colors.surfaceSunken)
            .padding(start = if (wide) 96.dp else 0.dp)) {
            CompositionLocalProvider(LocalHubTabPage provides page) {
                Crossfade(tab, animationSpec = tween(EtaTheme.motion.short), label = "hubTab") { current ->
                    holder.SaveableStateProvider(current.name) { content(current) }
                }
            }
        }
        val items = remember(labels, icons, counts) {
            labels.indices.map { i ->
                GlassNavigationItem(icons[i], labels[i], labels[i],
                    badge = counts[i].takeIf { it > 0 }?.let { n -> { HubBadge(n) } })
            }
        }
        val layer = backdrop.layer
        if (wide) {
            if (EtaCouiSupport.liquidControls) {
                GlassNavigationRail(items, HubTab.entries.indexOf(tab), { onTab(HubTab.entries[it]) }, layer,
                    modifier = Modifier.fillMaxHeight(), showToggle = false)
            } else {
                PlainHubBar(labels, icons, counts, tab, onTab, vertical = true,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp))
            }
        } else if (EtaCouiSupport.liquidControls) {
            GlassNavigationBar(items, HubTab.entries.indexOf(tab), { onTab(HubTab.entries[it]) }, layer,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp).padding(bottom = 14.dp).widthIn(max = 420.dp))
        } else {
            PlainHubBar(labels, icons, counts, tab, onTab, vertical = false,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp)
                    .padding(bottom = 14.dp + navInset).widthIn(max = 420.dp))
        }
    }
}

@Composable
private fun HubBadge(count: Int) {
    Box(Modifier.size(16.dp).clip(RoundedCornerShape(50)).background(EtaTheme.colors.accent), contentAlignment = Alignment.Center) {
        Text(if (count > 9) "9+" else count.toString(), fontSize = 9.sp, color = androidx.compose.ui.graphics.Color.White)
    }
}

/** 没有着色器时（本机测试、个别设备）的导航：同样的胶囊，实色玻璃底。 */
@Composable
private fun PlainHubBar(
    labels: List<String>, icons: List<ImageVector>, counts: List<Int>, tab: HubTab, onTab: (HubTab) -> Unit,
    vertical: Boolean, modifier: Modifier,
) {
    val shape = RoundedCornerShape(percent = 50)
    val items: @Composable () -> Unit = {
        HubTab.entries.forEachIndexed { i, t ->
            val selected = t == tab
            val color = if (selected) EtaTheme.colors.accent else EtaTheme.colors.textPrimary
            Box(
                Modifier.clip(RoundedCornerShape(24.dp))
                    .then(if (selected) Modifier.background(EtaTheme.colors.textPrimary.copy(alpha = 0.08f)) else Modifier)
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { onTab(t) }
                    .semantics { this.selected = selected }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(icons[i], null, Modifier.size(25.dp), tint = color)
                    Text(labels[i], fontSize = 11.sp, color = color)
                }
                if (counts[i] > 0) Box(Modifier.align(Alignment.TopEnd)) { HubBadge(counts[i]) }
            }
        }
    }
    if (vertical) {
        Column(modifier.etaGlass(shape).padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { items() }
    } else {
        Row(modifier.fillMaxWidth().height(62.dp).etaGlass(shape).padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) { items() }
    }
}
