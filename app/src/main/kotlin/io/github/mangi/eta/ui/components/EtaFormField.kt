package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** A labelled form row. Long values keep the full width at large system text sizes. */
@Composable
internal fun EtaFormField(value: String, onValueChange: (String) -> Unit, label: String,
    modifier: Modifier = Modifier, singleLine: Boolean = true, enabled: Boolean = true,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null, keyboardOptions: KeyboardOptions,
    /** 空值时在值的位置显示的灰字（苹果表单行的「必填」、示例地址），不代替标签。 */
    placeholder: String? = null) {
    val colors = EtaTheme.colors
    val input: @Composable (Modifier) -> Unit = { fieldModifier ->
        BasicTextField(value, onValueChange, modifier = fieldModifier.semantics { contentDescription = label },
            enabled = enabled, singleLine = singleLine, maxLines = maxLines,
            keyboardOptions = keyboardOptions, visualTransformation = visualTransformation,
            textStyle = EtaTheme.type.body.copy(color = if (enabled) colors.textPrimary else colors.textQuiet),
            cursorBrush = SolidColor(colors.textPrimary),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (placeholder != null && value.isEmpty()) {
                        Text(placeholder, style = EtaTheme.type.body, color = colors.textTertiary, maxLines = 1)
                    }
                    inner()
                }
            })
    }
    val actions: @Composable () -> Unit = {
        if (trailingIcon != null) trailingIcon() else if (enabled && value.isNotEmpty()) {
            EtaIconButton(onClick = { onValueChange("") }) { Icon(EtaSymbols.Close, stringResource(R.string.tool_clear_text)) }
        }
    }
    if (!singleLine || LocalDensity.current.fontScale > 1.3f) {
        Column(modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text(label, style = EtaTheme.type.footnote, color = colors.textSecondary)
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                input(Modifier.weight(1f)); actions()
            }
        }
    } else {
        Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, Modifier.weight(.42f), style = EtaTheme.type.rowTitle, color = colors.textPrimary)
            input(Modifier.weight(.58f)); actions()
        }
    }
}
