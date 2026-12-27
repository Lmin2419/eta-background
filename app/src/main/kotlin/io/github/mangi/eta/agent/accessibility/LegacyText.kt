package io.github.mangi.eta.agent.accessibility

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Rect
import android.os.Build
import android.os.PersistableBundle
import android.view.accessibility.AccessibilityNodeInfo
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService.NodeActionResult
import java.util.concurrent.atomic.AtomicLong

internal fun AccessibilityNodeInfo.platformNodeId(): String =
    if (Build.VERSION.SDK_INT >= 33) uniqueId.orEmpty() else ""

/** 仅用于本次快照内核对。同一个位置能换内容，内容代次一变必须重新观察。 */
internal fun AccessibilityNodeInfo.observedNodeId(): String {
    if (Build.VERSION.SDK_INT >= 33) return platformNodeId()
    val bounds = Rect().also(::getBoundsInScreen)
    val label = if (isPassword || isShowingHintText) "" else text?.toString().orEmpty().take(120)
    return "$windowId|$className|${bounds.flattenToString()}|$label"
}

private val pasteId = AtomicLong()

/** 临时占用剪贴板。操作期间用户复制了新内容时保留用户的新内容。 */
internal fun withTemporaryPaste(
    clipboard: ClipboardManager,
    text: String,
    paste: (stillOwned: () -> Boolean) -> NodeActionResult,
): NodeActionResult {
    val unavailable = NodeActionResult.failure("CLIPBOARD_UNAVAILABLE", "无法保存原剪贴板，未尝试粘贴")
    val original = runCatching { clipboard.primaryClip }.getOrElse { return unavailable }
    if (original == null && runCatching { clipboard.hasPrimaryClip() }.getOrDefault(true)) return unavailable
    val label = "PANG-paste-${pasteId.incrementAndGet()}"
    val clip = ClipData.newPlainText(label, text).apply {
        description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
    }
    fun owned() = clipboard.primaryClip?.description?.label?.toString() == label
    try {
        clipboard.setPrimaryClip(clip)
    } catch (_: RuntimeException) {
        return NodeActionResult.failure("CLIPBOARD_WRITE_FAILED", "写入剪贴板失败")
    }
    val result = try {
        if (owned()) paste(::owned) else NodeActionResult.outcomeUnknown()
    } catch (cancelled: InterruptedException) {
        throw cancelled
    } catch (_: Exception) {
        NodeActionResult.outcomeUnknown()
    } finally {
        try {
            if (owned()) {
                if (original != null) clipboard.setPrimaryClip(original) else clipboard.clearPrimaryClip()
            }
        } catch (_: RuntimeException) {
            return NodeActionResult.outcomeUnknown().copy(clipboardWritten = true)
        }
    }
    return result.copy(clipboardWritten = true)
}
