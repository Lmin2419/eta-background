package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 2026120911 真机反馈：已完成的对话里再点输入框，键盘弹起后输入框压住了最后的回答（生成中正常）。
 * 键盘把输入器顶高，列表的底部留白跟着变大；空闲时列表必须跟着上移同样的距离。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
class AgentChatKeyboardInsetTest {
    private val messages = List<AgentChatMessageUi>(24) { index ->
        if (index % 2 == 0) UserMessageUi("user-$index", "Question $index about the build.")
        else AgentMessageUi("answer-$index", "Answer $index. " + "The result is ready and explained in detail. ".repeat(6))
    }

    private fun LazyListState.lastContentBottom(): Int {
        val last = layoutInfo.visibleItemsInfo.last { it.key != ChatBottomSentinelKey }
        return last.offset + last.size
    }

    private fun LazyListState.composerTop(): Int = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding

    private fun render(streaming: Boolean = false, block: (Stage3TestPanel, LazyListState, (Int) -> Unit) -> Unit) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        lateinit var list: LazyListState
        var inset by mutableStateOf(120)
        val panel = Stage3TestPanel(controller.get()) {
            list = rememberLazyListState(initialFirstVisibleItemIndex = messages.size)
            AgentConversationMessages(messages, list, streaming, inset.dp, false, {})
        }
        try {
            panel.advance(30)
            block(panel, list) { inset = it }
        } finally {
            panel.close(); controller.pause().stop().destroy()
        }
    }

    @Test fun keyboardOpeningInAFinishedConversationKeepsTheLastAnswerAboveTheComposer() = render { panel, list, setInset ->
        assertTrue("conversation must be scrollable", list.canScrollBackward)
        assertTrue("at the bottom before the keyboard", list.lastContentBottom() <= list.composerTop())
        // 键盘逐帧升起（输入器 120dp → 420dp），每帧底部留白都变大一点。
        for (step in 1..10) { setInset(120 + step * 30); panel.advance() }
        panel.advance(10)
        assertTrue(
            "last answer bottom ${list.lastContentBottom()} must stay above composer top ${list.composerTop()}",
            list.lastContentBottom() <= list.composerTop(),
        )
        assertTrue("the last answer is still on screen", list.layoutInfo.visibleItemsInfo.any { it.key.toString().contains("answer-23") })
    }

    @Test fun keyboardOpeningWhileReadingHistoryKeepsTheLineAboveTheComposerInPlace() = render { panel, list, setInset ->
        list.requestScrollToItem(8)
        panel.advance(10)
        val composerTopBefore = list.composerTop()
        val edge = list.layoutInfo.visibleItemsInfo.first { it.offset + it.size > composerTopBefore - 40 }
        val gapBefore = composerTopBefore - edge.offset
        setInset(420)
        panel.advance(10)
        val moved = list.layoutInfo.visibleItemsInfo.first { it.key == edge.key }
        assertEquals("same distance from the composer top", gapBefore, list.composerTop() - moved.offset)
    }

    @Test fun keyboardClosingDoesNotJumpPastTheBottom() = render { panel, list, setInset ->
        setInset(420)
        panel.advance(10)
        setInset(120)
        panel.advance(10)
        assertTrue(list.lastContentBottom() <= list.composerTop())
        assertTrue("still at the bottom", !list.canScrollForward)
    }
}
