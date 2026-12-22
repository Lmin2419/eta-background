package io.github.mangi.eta.agent.runtime

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** 打字条上的动作；写到哪个应用、怎么送过去由预览窗口负责。 */
internal class PreviewTypingActions(
    val onSend: () -> Unit = {},
    val onBackspace: () -> Unit = {},
    val onEnter: () -> Unit = {},
    val onClose: () -> Unit = {},
)

/**
 * 接管后台页面时的打字条：用自己的键盘在这里写好，点一下写进后台应用正在输入的地方。
 * 没写字时右边是退格和回车（直接作用于后台应用），写了字就换成「写进去」。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PreviewTypingBar(ui: PreviewPresentation, actions: PreviewTypingActions) {
    val colors = EtaTheme.colors
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    // 窗口刚改成能接收输入，要等它真的拿到焦点，键盘才调得出来。
    LaunchedEffect(windowFocused) {
        if (windowFocused) { focus.requestFocus(); keyboard?.show() }
    }
    // 用户把键盘收起来 = 不打字了。
    val imeVisible = WindowInsets.isImeVisible
    var imeShown by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (imeVisible) imeShown = true else if (imeShown) actions.onClose()
    }
    val submit = { if (ui.draft.isEmpty()) actions.onEnter() else actions.onSend() }

    Column(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("preview_typing")) {
        if (ui.inputFailed) Text(ui.hint.text, Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 8.dp).testTag("preview_typing_hint"),
            color = colors.danger, style = EtaTheme.type.footnote, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.Bottom) {
            EtaIconButton(onClick = actions.onClose, modifier = Modifier.testTag("preview_typing_close")) {
                Icon(EtaSymbols.KeyboardHide, stringResource(R.string.preview_type_hide), Modifier.size(22.dp), tint = colors.textSecondary)
            }
            Row(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(colors.controlFill).padding(start = 16.dp),
                verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f).heightIn(min = 48.dp, max = 96.dp).padding(vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                    if (ui.draft.isEmpty()) Text(stringResource(R.string.preview_type_prompt), color = colors.textSecondary,
                        style = EtaTheme.type.subhead, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicTextField(ui.draft, { ui.draft = it }, Modifier.fillMaxWidth().focusRequester(focus).testTag("preview_typing_field"),
                        textStyle = EtaTheme.type.subhead.copy(color = colors.textPrimary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submit() }),
                        cursorBrush = SolidColor(colors.accent), maxLines = 3)
                }
                if (ui.draft.isEmpty()) {
                    BackspaceKey(actions.onBackspace)
                    EtaIconButton(onClick = actions.onEnter, modifier = Modifier.testTag("preview_typing_enter")) {
                        Icon(EtaSymbols.KeyboardReturn, stringResource(R.string.preview_type_enter), Modifier.size(20.dp), tint = colors.textPrimary)
                    }
                } else EtaIconButton(onClick = actions.onSend, backgroundColor = colors.primaryButton, modifier = Modifier.testTag("preview_typing_send")) {
                    Icon(EtaSymbols.ArrowUpward, stringResource(R.string.preview_type_send), Modifier.size(20.dp), tint = colors.onPrimaryButton)
                }
            }
        }
    }
}

private const val HOLD_BEFORE_REPEAT_MS = 420L
private const val REPEAT_EVERY_MS = 60L

/** 退格：点一下删一个字，按住连续删，和键盘上那颗一样。 */
@Composable
private fun BackspaceKey(onBackspace: () -> Unit) {
    val colors = EtaTheme.colors
    val scope = rememberCoroutineScope()
    val press by rememberUpdatedState(onBackspace)
    var pressed by remember { mutableStateOf(false) }
    val label = stringResource(R.string.preview_type_delete)
    Box(Modifier.size(48.dp).testTag("preview_typing_backspace")
        .semantics { role = Role.Button; contentDescription = label; onClick { press(); true } }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown()
                pressed = true
                val repeating = scope.launch {
                    press()
                    delay(HOLD_BEFORE_REPEAT_MS)
                    while (true) { press(); delay(REPEAT_EVERY_MS) }
                }
                try { waitForUpOrCancellation() } finally { repeating.cancel(); pressed = false }
            }
        }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(if (pressed) colors.pressed else Color.Transparent), contentAlignment = Alignment.Center) {
            Icon(EtaSymbols.Backspace, null, Modifier.size(20.dp), tint = colors.textPrimary)
        }
    }
}
