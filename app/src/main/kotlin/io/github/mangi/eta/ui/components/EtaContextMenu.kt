package io.github.mangi.eta.ui.components

import android.os.Build
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Measured
import androidx.compose.ui.layout.VerticalAlignmentLine
import androidx.compose.ui.text.style.TextOverflow
import io.github.mangi.eta.ui.components.coui.EtaCouiMenu
import io.github.mangi.eta.ui.components.coui.EtaCouiMenuEntry
import io.github.mangi.eta.ui.theme.EtaShapes
import io.github.mangi.eta.ui.components.coui.EtaMenuAnchor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.etaElevation
import top.yukonga.miuix.kmp.basic.Text

/** 菜单项收集器：在 [EtaContextMenu] 里，[EtaMenuItem] 不直接绘制，而是交给 COUI 菜单。 */
internal class EtaMenuCollector {
    class Entry(
        val text: String,
        val icon: ImageVector?,
        val enabled: Boolean,
        val destructive: Boolean,
        val selected: Boolean,
        val dividerBefore: Boolean,
        val onClick: () -> Unit,
        val summary: String? = null,
    )
    val entries = mutableListOf<Entry>()
    var dividerPending = false
}

internal val LocalEtaMenuCollector = androidx.compose.runtime.staticCompositionLocalOf<EtaMenuCollector?> { null }

/** 收集菜单项用的作用域：菜单项在收集模式下不发出界面，这里也不发出布局节点。 */
private object EtaMenuCollectScope : ColumnScope {
    override fun Modifier.weight(weight: Float, fill: Boolean): Modifier = this
    override fun Modifier.align(alignment: Alignment.Horizontal): Modifier = this
    override fun Modifier.alignBy(alignmentLine: VerticalAlignmentLine): Modifier = this
    override fun Modifier.alignBy(alignmentLineBlock: (Measured) -> Int): Modifier = this
}

/**
 * COUI 的圆角遮罩（squircle）、材质光效和液态玻璃依赖平台着色器（AGSL）。本机测试环境（Robolectric）
 * 编译不了这些着色器，这时关掉它们，组件退回普通圆角和实色。
 */
internal object EtaCouiSupport {
    @Volatile
    var shaders: Boolean = Build.VERSION.SDK_INT >= 33 && Build.FINGERPRINT != "robolectric"

    /**
     * Miuix 0.9.5 的圆角遮罩（squircle）和玻璃按钮遮罩用的着色器：本机测试（Robolectric）即使按真机模式
     * 打开 [shaders] 也编译不了（AGSL 的 `layout(color)`），所以只在真机上用；本机测试里退回普通圆角、普通按钮。
     */
    val liquidControls: Boolean
        get() = shaders && Build.FINGERPRINT != "robolectric" && !GlassRetired

    /**
     * 30 号第 5 节：玻璃退役（2026121802 起）。液态玻璃控件和真实模糊都关掉，真机和本机测试画同一套实色组件；
     * 代码先留着，确认不回头后再删。
     */
    const val GlassRetired = true
}

/**
 * 弹出菜单（小窗）：COUI 2.1.0 菜单——从按住的位置展开，背后的页面被模糊，
 * 手指不松开滑到某一项松手即可选中。[couiAnchor] 挂在被点或被长按的元素上（`etaMenuAnchor`），
 * 打开时用 `couiAnchor.open { ... }` 记下元素位置。[anchor]、[alignEnd] 是旧小窗的参数，已不再使用。
 */
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun EtaContextMenu(
    show: Boolean,
    anchor: Rect = Rect.Zero,
    onDismiss: () -> Unit,
    alignEnd: Boolean = false,
    couiAnchor: EtaMenuAnchor? = null,
    header: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 14.4b 起菜单画在同一棵组合树里，单测（没有着色器）也走 COUI 菜单，只是关掉圆角遮罩和材质光效。
    val collector = EtaMenuCollector()
    // 只收集菜单项，不往父布局里放任何节点：以前这里放了一个 0 尺寸的 Column，
    // 侧栏（按子节点顺序摆放「侧栏、对话页」的自定义布局）把它当成了对话页，真正的对话页没有被测量和摆放，
    // 真机上首页整页空白（2026111407–11）。
    CompositionLocalProvider(LocalEtaMenuCollector provides collector) {
        EtaMenuCollectScope.content()
    }
    val entries = collector.entries.toList()
    EtaCouiMenu(
        show = show,
        entries = entries.map { entry ->
            EtaCouiMenuEntry(
                text = entry.text,
                icon = entry.icon,
                enabled = entry.enabled,
                destructive = entry.destructive,
                selected = entry.selected,
                dividerBefore = entry.dividerBefore,
                onClick = entry.onClick,
                summary = entry.summary,
            )
        },
        onDismiss = onDismiss,
        anchor = couiAnchor,
        header = header,
        dark = EtaTheme.colors.isDark,
    )
}

/**
 * 菜单里的一项：46dp 高、左对齐文字、右侧线条图标（可选），危险操作用红色。
 * 按下时出现一块内缩的圆角高光，像在玻璃上点亮一格。
 */
@Composable
internal fun EtaMenuItem(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false,
    icon: ImageVector? = null,
    selected: Boolean = false,
    summary: String? = null,
) {
    LocalEtaMenuCollector.current?.let { collector ->
        collector.entries += EtaMenuCollector.Entry(text, icon, enabled, destructive, selected, collector.dividerPending, onClick, summary)
        collector.dividerPending = false
        return
    }
    val color = when {
        !enabled -> EtaTheme.colors.textTertiary
        destructive -> EtaTheme.colors.dangerText
        else -> EtaTheme.colors.textPrimary
    }
    // 小窗圆角 24、内边距 8 → 条目圆角 16（同心圆角）。
    val shape = EtaShapes.radiusMd
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(shape)
            .then(if (selected) Modifier.background(EtaTheme.colors.textPrimary.copy(alpha = 0.06f)) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text, style = EtaTheme.type.menuItem, color = color, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            if (summary != null) Text(summary, style = EtaTheme.type.menuSummary, color = EtaTheme.colors.textTertiary, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        when {
            selected -> top.yukonga.miuix.kmp.basic.Icon(EtaSymbols.Check, null,
                Modifier.padding(start = 12.dp).size(18.dp), tint = EtaTheme.colors.textPrimary)
            icon != null -> top.yukonga.miuix.kmp.basic.Icon(icon, null, Modifier.padding(start = 12.dp).size(18.dp), tint = color)
        }
    }
}

/** 小窗里的分隔：0.5dp，左右各内缩 12dp，与条目文字对齐。 */
@Composable
internal fun EtaMenuDivider() {
    LocalEtaMenuCollector.current?.let { it.dividerPending = true; return }
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            .height(0.5.dp).background(EtaTheme.colors.outline),
    )
}
