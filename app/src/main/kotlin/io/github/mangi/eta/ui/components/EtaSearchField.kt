package io.github.mangi.eta.ui.components

import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun EtaSearchField(
    value: String, onValueChange: (String) -> Unit, placeholder: String,
    modifier: Modifier = Modifier, enabled: Boolean = true, onSearch: (String) -> Unit = {},
    /** 放在液态玻璃胶囊里时不画自己的底色和描边。 */
    bare: Boolean = false,
) {
    val colors = EtaTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = EtaTheme.shapes.radiusFull
    // 半透明灰（iOS 搜索框同值）：白底上是浅灰，设置页的浅灰分组底上深一档，框始终看得见。
    // 以前用 surfaceSunken，和分组底同为 #F2F2F7，设置页的搜索框看不出边。
    val searchFill = colors.controlFill
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    BasicTextField(value = value, onValueChange = onValueChange, enabled = enabled,
        singleLine = true, interactionSource = source,
        textStyle = EtaTheme.type.subhead.copy(color = colors.textPrimary), cursorBrush = SolidColor(colors.textPrimary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, keyboardType = KeyboardType.Text),
        keyboardActions = KeyboardActions(onSearch = { onSearch(value) }),
        modifier = Modifier.weight(1f).semantics { contentDescription = placeholder }
            // 苹果的搜索框聚焦时不描边：只出现光标和右边的「取消」。
            .then(if (bare) Modifier else Modifier.background(searchFill, shape)),
        decorationBox = { inner ->
            Row(Modifier.heightIn(min = 44.dp).padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(EtaSymbols.Search, null, Modifier.size(20.dp), tint = colors.textTertiary)
                Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                    // 读屏只从输入框读一次标签，未合并的树仍保留真实文字和排版信息。
                    if (value.isEmpty()) Box(Modifier.clearAndSetSemantics {}) {
                        Text(placeholder, style = EtaTheme.type.subhead.copy(lineBreak = LineBreak.Heading), color = colors.textTertiary)
                    }
                    inner()
                }
                if (value.isNotEmpty()) EtaIconButton(onClick = { onValueChange("") }, modifier = Modifier.height(44.dp), enabled = enabled) {
                    Icon(EtaSymbols.Close, stringResource(R.string.eta_clear_search), Modifier.size(20.dp), tint = colors.textTertiary)
                }
            }
        },
    )
    if (focused) EtaButton(stringResource(R.string.action_cancel), onClick = {
        onValueChange(""); focus.clearFocus(); keyboard?.hide()
    }, kind = EtaButtonKind.Ghost, insideMargin = PaddingValues(horizontal = 8.dp))
    }
}
