package io.github.mangi.eta.agent.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import androidx.annotation.RequiresApi
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService.NodeActionResult

/** 框架的回调只在带 flagInputMethodEditor 的 v33 配置上调用。 */
abstract class AccessibilityEditorHost : AccessibilityService() {
    protected abstract fun noteEditor(attribute: EditorInfo)

    @RequiresApi(33)
    override fun onCreateInputMethod(): InputMethod = EditorApi33(this).create(::noteEditor)
}

@RequiresApi(33)
internal class EditorApi33(private val owner: AccessibilityService) {
    fun create(noteEditor: (EditorInfo) -> Unit): InputMethod = object : InputMethod(owner) {
        override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
            super.onStartInput(attribute, restarting)
            noteEditor(attribute)
        }
    }

    private fun currentEditor(expectedPackage: String): Pair<InputMethod.AccessibilityInputConnection, EditorInfo>? {
        val method = owner.inputMethod?.takeIf { it.currentInputStarted } ?: return null
        val info = method.currentInputEditorInfo?.takeIf { it.inputType != InputType.TYPE_NULL } ?: return null
        if (expectedPackage.isNotBlank() && info.packageName != expectedPackage) return null
        return method.currentInputConnection?.let { it to info }
    }

    fun write(text: String, replace: Boolean, expectedPackage: String = ""): NodeActionResult {
        val (connection, info) = currentEditor(expectedPackage)
            ?: return NodeActionResult.failure("NO_FOCUSED_EDITABLE", "没有获得输入焦点的输入框，先点一下要写的输入框")
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        val password = when (info.inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation in PASSWORD_VARIATIONS
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
        if (password) {
            return NodeActionResult.failure("SENSITIVE_INPUT", "密码框不能由助手填写")
        }
        if (replace) {
            val old = connection.getSurroundingText(EDITOR_READ_CHARS, EDITOR_READ_CHARS, 0)
            if (old == null) connection.performContextMenuAction(android.R.id.selectAll)
            else connection.deleteSurroundingText(
                minOf(old.selectionStart, old.selectionEnd).coerceAtLeast(0),
                (old.text.length - maxOf(old.selectionStart, old.selectionEnd)).coerceAtLeast(0),
            )
        }
        // 提交空字就是把选中的删掉。
        connection.commitText(text, 1, null)
        val now = connection.getSurroundingText(EDITOR_READ_CHARS, EDITOR_READ_CHARS, 0)?.text?.toString()
        val verified = now?.let { if (replace) it == text else text in it }
        return NodeActionResult.success(method = INPUT_CONNECTION, verified = verified)
    }

    fun enter(): NodeActionResult {
        val (connection, info) = currentEditor("")
            ?: return NodeActionResult.failure("NO_FOCUSED_EDITABLE", "没有获得输入焦点的输入框")
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0 &&
            action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
        ) connection.performEditorAction(action)
        else for (kind in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) connection.sendKeyEvent(KeyEvent(kind, KeyEvent.KEYCODE_ENTER))
        return NodeActionResult.success(method = "INPUT_CONNECTION_ENTER")
    }

    private companion object {
        private const val EDITOR_READ_CHARS = 4_000
        private const val INPUT_CONNECTION = "INPUT_CONNECTION"
        private val PASSWORD_VARIATIONS = setOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
    }
}
