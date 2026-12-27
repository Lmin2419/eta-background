package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.CardColors
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal object EtaPreferenceColors {
    val Blue: Color @Composable get() = EtaTheme.colors.tileBlue
    val Green: Color @Composable get() = EtaTheme.colors.tileGreen
    val Orange: Color @Composable get() = EtaTheme.colors.tileOrange
    val Yellow: Color @Composable get() = EtaTheme.colors.tileOrange
    val Indigo: Color @Composable get() = EtaTheme.colors.tileCaramel
    val Violet: Color @Composable get() = EtaTheme.colors.tileViolet
    val Pink: Color @Composable get() = EtaTheme.colors.tilePink
    val Teal: Color @Composable get() = EtaTheme.colors.tileTeal
    val Slate: Color @Composable get() = EtaTheme.colors.tileSlate
}

/** 与上游 COUI 设置页一致的尺寸（CouiPageDefaults）：组间 16、图标格 24 + 间距 16、行高 48、分隔线 0.33。 */
internal object EtaPreferenceDefaults {
    val SidePadding = 16.dp
    val GroupSpacing = 16.dp
    val IconSize = 24.dp
    val IconTextGap = 16.dp
    val ContentStart = SidePadding + IconSize + IconTextGap
    fun contentStart(hasLeading: Boolean) = if (hasLeading) ContentStart else SidePadding
    val RowMinHeight = 48.dp
    val RowVerticalPadding = 10.dp
}

/** 20dp 行尾箭头的矢量外沿留约 7dp 空白；只补画面位置，不改变行宽或点击热区。 */
internal fun Modifier.preferenceTrailingGlyph() = size(20.dp).offset(x = 7.dp)

@Composable
internal fun EtaPreferenceTheme(content: @Composable () -> Unit) {
    // Scope typography to preferences; retain AgentAppTheme's palette and density.
    val type = EtaTheme.type
    val selection = LocalTextSelectionColors.current
    MiuixTheme(colors = MiuixTheme.colorScheme, textStyles = MiuixTheme.textStyles.copy(
        body1 = type.rowTitle, body2 = type.subhead, button = type.rowTitle,
        footnote1 = type.footnote, footnote2 = type.caption, subtitle = type.caption,
        title1 = type.largeTitle, title2 = type.title2, title3 = type.topBarTitle, title4 = type.title2,
    )) {
        // 内层 MiuixTheme 会重设选区颜色，这里接回 App 统一的珊瑚橘。
        CompositionLocalProvider(LocalSquircleEnabled provides false,
            LocalTextSelectionColors provides selection, content = content)
    }
}

@Composable
internal fun EtaPreferenceGroup(
    modifier: Modifier = Modifier.padding(horizontal = EtaPreferenceDefaults.SidePadding).padding(bottom = EtaPreferenceDefaults.GroupSpacing),
    insideMargin: PaddingValues = PaddingValues(0.dp),
    colors: CardColors = CardDefaults.defaultColors(),
    animateSize: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    EtaListGroup(modifier = modifier, insideMargin = insideMargin, colors = colors, animateSize = animateSize, content = content)
}

@Composable
/** [inset]：标题前面的空。放在卡片上方时 32（和卡片里的行文字对齐）；面板里直接跟一排不带卡片的行时传 16。 */
internal fun EtaPreferenceGroupTitle(text: String, modifier: Modifier = Modifier, inset: Dp = 32.dp) {
    Text(
        text = text,
        style = EtaTheme.type.footnote,
        color = EtaTheme.colors.textSecondary,
        // 和卡片里的行文字、组下脚注左对齐（苹果分组列表的写法）：页边 16 + 行内边距 16。
        modifier = modifier.semantics { heading() }.padding(start = inset, end = inset, top = 4.dp, bottom = 6.dp),
    )
}

/** 分组下的脚注：和组标题同一套字号、颜色与左右缩进，用来说明这一组的整体状态。 */
@Composable
internal fun EtaPreferenceGroupFooter(text: String, modifier: Modifier = Modifier, inset: Dp = 32.dp) {
    Text(
        text = text,
        style = EtaTheme.type.footnote,
        color = EtaTheme.colors.textSecondary,
        modifier = modifier.padding(start = inset, end = inset, top = 6.dp, bottom = 12.dp),
    )
}

@Composable
@Suppress("UNUSED_PARAMETER")
internal fun EtaPreferenceIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = EtaTheme.colors.tileSlate,
    enabled: Boolean = true,
) {
    // 设置行只画线条图标，不再画底块：列表更安静。图标格 24dp（与上游 COUI 一致）。
    Box(
        modifier.size(EtaPreferenceDefaults.IconSize).alpha(if (enabled) 1f else 0.38f),
        contentAlignment = Alignment.Center,
    ) {
        top.yukonga.miuix.kmp.basic.Icon(icon, null, Modifier.size(22.dp), tint = EtaTheme.colors.textSecondary)
    }
}

@Composable
internal fun EtaPreferenceDivider(hasLeading: Boolean = true, modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(start = EtaPreferenceDefaults.contentStart(hasLeading), end = EtaPreferenceDefaults.SidePadding),
        thickness = 0.33.dp,
        color = EtaTheme.colors.outline,
    )
}
