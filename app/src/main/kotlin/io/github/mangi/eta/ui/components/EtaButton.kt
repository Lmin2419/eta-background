package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
        ?: background.copy(alpha = background.alpha * if (enabled) 1f else 0.38f)
    val contentColor = colors?.let { if (enabled) it.textColor else it.disabledTextColor }
        ?: foreground.copy(alpha = if (enabled) 1f else 0.38f)
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val shape = RoundedCornerShape(cornerRadius)
    val small = size == EtaButtonSize.Small
    val height = if (small && minHeight == EtaControlDefaults.ButtonMinHeight) 34.dp else minHeight
    val padding = if (small && insideMargin == EtaControlDefaults.ButtonPadding) PaddingValues(horizontal = 12.dp, vertical = 6.dp) else insideMargin
    val pressedColor = palette.pressed
    Box(
        modifier.graphicsLayer { alpha = if (pressed && enabled) 0.70f else 1f }
            .heightIn(min = height).widthIn(min = minWidth)
            .clip(shape).background(container)
            .clickable(enabled = enabled && !loading, role = Role.Button,
                interactionSource = source, indication = indication, onClick = onClick)
            .drawWithContent { drawContent(); if (pressed && enabled) drawRect(pressedColor) }
            .padding(padding),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = false,
    ) {
        // Retain the label's measurement and semantics while loading.
        Text(text, color = contentColor, style = textStyle ?: if (small) EtaTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold) else EtaTheme.type.callout,
            modifier = Modifier.graphicsLayer { alpha = if (loading) 0f else 1f })
        if (loading) StatusRing(TaskVisualStatus.Running, size = 16.dp, monochrome = contentColor)
    }
}
