package io.github.mangi.eta.ui.components

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButtonColors

internal enum class EtaButtonKind { Primary, Tonal, Ghost, Destructive }
internal enum class EtaButtonSize { Regular, Small }

/** Existing explicit colors, dimensions, indication and interaction sources remain supported. */
@Composable
internal fun EtaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = EtaControlDefaults.ButtonCornerRadius,
    minWidth: Dp = ButtonDefaults.MinWidth,
    minHeight: Dp = EtaControlDefaults.ButtonMinHeight,
    colors: TextButtonColors? = null,
    insideMargin: PaddingValues = EtaControlDefaults.ButtonPadding,
    textStyle: TextStyle? = null,
    interactionSource: MutableInteractionSource? = null,
    indication: Indication? = null,
    kind: EtaButtonKind = EtaButtonKind.Tonal,
    size: EtaButtonSize = EtaButtonSize.Regular,
    loading: Boolean = false,
    /** Opt in to the actual full label layout, rather than the lightweight String node's
     * re-created accessibility layout. Default buttons retain the unchanged fast path. */
    onLabelLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val palette = EtaTheme.colors
    val (background, foreground) = when (kind) {
        // 34 号第 4 节：按钮只有黑（主要）、灰（次要）、无底（最轻）三档，不再用主题色铺底或写字。
        EtaButtonKind.Primary -> palette.primaryButton to palette.onPrimaryButton
        EtaButtonKind.Tonal -> palette.controlFill to palette.textPrimary
        EtaButtonKind.Ghost -> Color.Transparent to palette.textPrimary
        EtaButtonKind.Destructive -> Color.Transparent to palette.dangerText
    }
    val container = colors?.let { if (enabled) it.color else it.disabledColor }
        ?: if (enabled || kind == EtaButtonKind.Ghost || kind == EtaButtonKind.Destructive) background
        else palette.controlFill
    val contentColor = colors?.let { if (enabled) it.textColor else it.disabledTextColor }
        ?: if (enabled) foreground else palette.textTertiary
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val showRing = rememberLoadingIndicator(loading)
    val shape = RoundedCornerShape(cornerRadius)
    val small = size == EtaButtonSize.Small
    val height = if (small && minHeight == EtaControlDefaults.ButtonMinHeight) 34.dp else minHeight
    val padding = if (small && insideMargin == EtaControlDefaults.ButtonPadding) PaddingValues(horizontal = 12.dp, vertical = 6.dp) else insideMargin
    val pressedColor = if (kind == EtaButtonKind.Primary) palette.onPrimaryButton.copy(alpha = .14f) else palette.pressed
    Box(
        modifier.heightIn(min = height).widthIn(min = minWidth)
            .clip(shape).background(container)
            .clickable(enabled = enabled && !loading, role = Role.Button,
                interactionSource = source, indication = indication, onClick = onClick)
            .drawWithContent {
                if (pressed && enabled && !loading) drawRect(pressedColor)
                drawContent()
            }
            .padding(padding),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = false,
    ) {
        // Retain the label's measurement and semantics while loading.
        if (onLabelLayout == null) {
            Text(text, color = contentColor, style = textStyle ?: if (small) EtaTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold) else EtaTheme.type.callout,
                modifier = Modifier.graphicsLayer { alpha = if (showRing) 0f else 1f })
        } else {
            Text(AnnotatedString(text), color = contentColor,
                style = textStyle ?: if (small) EtaTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold) else EtaTheme.type.callout,
                onTextLayout = onLabelLayout, modifier = Modifier.graphicsLayer { alpha = if (showRing) 0f else 1f })
        }
        if (showRing) StatusRing(TaskVisualStatus.Running, size = 16.dp, monochrome = contentColor)
    }
}
