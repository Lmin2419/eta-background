package io.github.mangi.eta.agent.accessibility

import android.app.Application
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class)
class LegacyEditor42Test {
    @Test fun android11ConnectsObservesAndRejectsPasswordEdits() {
        val controller = Robolectric.buildService(AgentAccessibilityService::class.java).create()
        val service = controller.get()
        try {
            ReflectionHelpers.callInstanceMethod<Unit>(service, "onServiceConnected")
            assertSame(service, AgentAccessibilityService.current())
            assertFalse(service.writeToEditor("示例", true).ok)
            val node = AccessibilityNodeInfo.obtain().apply {
                className = "android.widget.EditText"
                packageName = "example.app"
                text = "笔记"
                isEditable = true
                isFocusable = true
                isFocused = true
                isEnabled = true
                isVisibleToUser = true
                setBoundsInScreen(Rect(10, 10, 220, 52))
            }
            shadowOf(service).setRootInActiveWindow(node)
            val snapshot = requireNotNull(service.captureNodeSnapshot(8))
            val item = snapshot.indexedNodes.single()
            assertTrue(item.uniqueId.isNotBlank())
            assertFalse(snapshot.hasUnambiguousIdentity(item))
            node.isPassword = true
            shadowOf(service).setRootInActiveWindow(node)
            assertEquals("SENSITIVE_INPUT", service.setTextNode(null, null, "示例").code)
            assertFalse(service.inputTextFocused("示例").ok)
            assertFalse(service.pasteText("示例").ok)
        } finally {
            controller.destroy()
        }
    }

    @Test fun restoreEvenAfterFailureAndRespectNewUserClipboard() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val clipboard = app.getSystemService(android.content.ClipboardManager::class.java)
        fun set(value: String) = clipboard.setPrimaryClip(android.content.ClipData.newPlainText("user", value))
        fun read() = clipboard.primaryClip!!.getItemAt(0).text.toString()
        set("用户的内容")
        val result = withTemporaryPaste(clipboard, "示例") { owned ->
            assertTrue(owned())
            assertEquals("示例", read())
            assertTrue(clipboard.primaryClip!!.description.extras!!.getBoolean("android.content.extra.IS_SENSITIVE"))
            AgentAccessibilityService.NodeActionResult.outcomeUnknown()
        }
        assertFalse(result.ok)
        assertEquals("用户的内容", read())
        withTemporaryPaste(clipboard, "示例") { owned ->
            set("新内容")
            assertFalse(owned())
            AgentAccessibilityService.NodeActionResult.outcomeUnknown()
        }
        assertEquals("新内容", read())
    }
}
