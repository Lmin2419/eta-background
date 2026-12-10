package io.github.mangi.eta.ui.components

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
    val focusBorder by animateColorAsState(if (focused) colors.accent else androidx.compose.ui.graphics.Color.Transparent,
        tween(EtaTheme.motion.short), label = "searchFocus")
    // 半透明灰（iOS 搜索框同值）：白底上是浅灰，设置页的浅灰分组底上深一档，框始终看得见。
    // 以前用 surfaceSunken，和分组底同为 #F2F2F7，设置页的搜索框看不出边。
    val searchFill = if (colors.isDark) androidx.compose.ui.graphics.Color(0x3D767680) else androidx.compose.ui.graphics.Color(0x1F767680)
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    BasicTextField(value = value, onValueChange = onValueChange, enabled = enabled,
        singleLine = true, interactionSource = source,
        textStyle = EtaTheme.type.subhead.copy(color = colors.textPrimary), cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, keyboardType = androidx.compose.ui.text.input.KeyboardType.Text),
        keyboardActions = KeyboardActions(onSearch = { onSearch(value) }),
        modifier = Modifier.weight(1f).semantics { contentDescription = placeholder }
            .then(if (bare) Modifier else Modifier.background(searchFill, shape).border(1.5.dp, focusBorder, shape)),
        decorationBox = { inner ->
            Row(Modifier.heightIn(min = 44.dp).padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(EtaSymbols.Search, null, Modifier.size(20.dp), tint = colors.textTertiary)
                Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                    if (value.isEmpty()) Text(placeholder, style = EtaTheme.type.subhead, color = colors.textTertiary)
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
