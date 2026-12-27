package io.github.mangi.eta.ui.layout

import android.content.Context
import androidx.core.content.edit
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.hub.*
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

internal enum class WorkspacePage { Chat, Tasks, Settings }

internal data class PaneSizes(val list: Int, val rail: Int) {
    val reserved get() = list + rail
    companion object {
        fun at(width: Int, preferred: Int): PaneSizes {
            if (width < 600) return PaneSizes(0, 0)
            val rail = if (width >= 840) 80 else 0
            return PaneSizes(preferred.coerceIn(280, minOf(360, width - rail - 320)), rail)
        }
    }
}

internal val LocalWorkspaceRail = compositionLocalOf { false }

@Composable
internal fun AdaptiveWorkspace(
    page: WorkspacePage?,
    tabs: List<HubTab>,
    selected: HubTab,
    onTab: (HubTab) -> Unit,
    badges: HubBadges,
    list: @Composable (WorkspacePage) -> Unit,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("eta_hub", Context.MODE_PRIVATE) }
    var preferred by remember { mutableIntStateOf(prefs.getInt("listWidthDp", 312).coerceIn(280,360)) }
    val colors = EtaTheme.colors
    val motion = EtaTheme.motion
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.canvas)) {
        val available = maxWidth.value.toInt()
        val sizes = PaneSizes.at(if (page != null) available else 0, preferred)
        // Sliding layers only. Keep the right pane at final width while it enters so text never reflows mid-frame.
        val entering = animateFloatAsState(if (sizes.list > 0) 1f else 0f, motion.calm(), label = "paneReveal")
        val sign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
        fun Modifier.reveal() = graphicsLayer {
            translationX = -sign * sizes.reserved.dp.toPx() * (1f - entering.value)
        }
        if (sizes.rail > 0) {
            PangTabRail(tabs, selected, onTab, badges, Modifier.reveal().width(sizes.rail.dp).fillMaxHeight()
                .displayCutoutPadding().statusBarsPadding().navigationBarsPadding().testTag("workspace-rail"))
        }
        if (page != null && sizes.list > 0) {
            Box(Modifier.reveal().padding(start = sizes.rail.dp).consumeWindowInsets(PaddingValues(start = sizes.rail.dp))
                .width(sizes.list.dp).fillMaxHeight()
                .clipToBounds().background(colors.groupedCanvas).testTag("workspace-list")) {
                list(page)
            }
        }
        // One permanent content slot: width and rail visibility never key or replace NavDisplay.
        Box(Modifier.fillMaxSize().padding(start = sizes.reserved.dp)
            .consumeWindowInsets(PaddingValues(start = sizes.reserved.dp)).clipToBounds()
            .graphicsLayer {
                translationX = -sign * minOf(sizes.reserved, 24).dp.toPx() * (1f - entering.value)
            }.testTag("workspace-detail")) {
            CompositionLocalProvider(LocalWorkspaceRail provides (sizes.rail > 0)) { content() }
        }
        if (sizes.list > 0) {
            val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
            val label = stringResource(R.string.conversation_pane_resize)
            fun resize(width: Int) { preferred = PaneSizes.at(available, width).list }
            fun save() { prefs.edit { putInt("listWidthDp", preferred) } }
            val maximum = PaneSizes.at(available, 360).list
            Box(Modifier.reveal().offset(x = sizes.reserved.dp - 12.dp).fillMaxHeight().width(24.dp)
                .semantics {
                    contentDescription = label
                    if (maximum > 280) {
                        progressBarRangeInfo = ProgressBarRangeInfo(sizes.list.toFloat(), 280f..maximum.toFloat())
                        setProgress { resize(it.toInt()); save(); true }
                    }
                }.pointerInput(available, direction) {
                    var width = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { width = PaneSizes.at(available, preferred).list.toFloat() },
                        onDragEnd = { save() },
                    ) { change, dx ->
                        change.consume()
                        width = (width + direction * dx / density).coerceIn(280f, maximum.toFloat())
                        resize(width.toInt())
                    }
                }, contentAlignment = Alignment.Center) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(colors.outline))
                if (maximum > 280) Box(Modifier.size(4.dp, 36.dp).background(colors.textQuiet, EtaTheme.shapes.radiusFull))
            }
        }
    }
}

@Composable
internal fun WorkspaceList(title: Int, state: LazyListState, rows: LazyListScope.() -> Unit) {
    val colors = EtaTheme.colors
    Column(Modifier.fillMaxSize().displayCutoutPadding().statusBarsPadding().navigationBarsPadding().padding(horizontal = 12.dp)) {
        Text(stringResource(title), Modifier.padding(horizontal = 10.dp, vertical = 18.dp).semantics { heading() },
            color = colors.textPrimary, style = EtaTheme.type.headline)
        LazyColumn(Modifier.weight(1f), state, verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(bottom = 32.dp), content = rows)
    }
}

@Composable
internal fun WorkspaceLink(title: String, icon: ImageVector, active: Boolean = false, open: () -> Unit) {
    val colors = EtaTheme.colors
    val ink = if (active) colors.accent else colors.textPrimary
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(EtaTheme.shapes.radiusMd)
        .then(if (active) Modifier.background(colors.accent.copy(alpha = .12f)) else Modifier)
        .semantics { selected = active }.clickable(onClick = open).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(20.dp), tint = ink)
        Text(title, style = EtaTheme.type.subhead, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
