package io.github.mangi.eta.ui.components

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType

/**
 * 密钥、令牌、密码输入框的键盘设置（上游 b052913a）。
 *
 * 不用 `KeyboardType.Password`：ColorOS 等系统会为它换上「安全键盘」，焦点在输入框之间切换时
 * 软键盘会先收起再弹出。改用 ASCII 键盘并关掉自动纠错，内容仍由输入框自己的遮罩隐藏。
 */
internal fun secretKeyboardOptions(imeAction: ImeAction = ImeAction.Done): KeyboardOptions =
    KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false, imeAction = imeAction)
