package io.github.mangi.eta.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 表单和弹窗里的输入框（34 号第 4 节）：灰底圆角，聚焦时一圈浅灰细边、光标用正文色，不再是一圈主题色粗框。
 * 行为全部来自 Miuix 的 [TextField]，这里只定长相；页面里不要直接用 Miuix 那个。
 */
@Composable
internal fun EtaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    insideMargin: DpSize = TextFieldDefaults.InsideMargin,
    cornerRadius: Dp = 14.dp,
    label: String = "",
    useLabelAsPlaceholder: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = MiuixTheme.textStyles.main,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    interactionSource: MutableInteractionSource? = null,
) {
    val colors = EtaTheme.colors
    // 有内容时标签缩到上方一行小字，放不下说明和例子（会折行压在正文上），只留冒号、括号前面的名字。
    val shownLabel = if (value.isEmpty() || useLabelAsPlaceholder) label else label.split('：', '（', ':', '(').first().trim().ifEmpty { label }
    TextField(
        value = value, onValueChange = onValueChange, modifier = modifier, insideMargin = insideMargin,
        colors = TextFieldDefaults.textFieldColors(backgroundColor = colors.controlFill, labelColor = colors.textTertiary, borderColor = colors.outlineStrong),
        cornerRadius = cornerRadius, label = shownLabel, useLabelAsPlaceholder = useLabelAsPlaceholder, enabled = enabled, readOnly = readOnly,
        textStyle = textStyle, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        leadingIcon = leadingIcon, trailingIcon = trailingIcon, singleLine = singleLine, maxLines = maxLines, minLines = minLines,
        visualTransformation = visualTransformation, interactionSource = interactionSource, cursorBrush = SolidColor(colors.textPrimary),
    )
}
