package io.github.mangi.eta.ui.components

import androidx.compose.ui.platform.LocalDensity
import io.github.mangi.eta.ui.model.UserMessageUi
import android.os.SystemClock
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.delay

/**
 * 发出消息到模型吐出第一个字之间（连接、排队、长上下文预填充）列表尾部原本一片空白。
 * 这一行只在该轮还没有任何助手输出时出现，第一个思考、正文或工具事件到达即被替换。
 */
internal enum class PendingReplyPhase { Waiting, Counting, SlowStart }

internal data class PendingReplyLabel(val phase: PendingReplyPhase, val seconds: Long)

/** 3 秒内只说「正在等待回复」；之后显示秒数；20 秒起明确告诉用户是模型首字慢，而不是卡死。 */
internal fun pendingReplyLabel(elapsedMillis: Long): PendingReplyLabel {
    val seconds = (elapsedMillis / 1000).coerceAtLeast(0)
    val phase = when {
        seconds < PendingReplyShowSecondsAfter -> PendingReplyPhase.Waiting
        seconds < PendingReplySlowStartSeconds -> PendingReplyPhase.Counting
        else -> PendingReplyPhase.SlowStart
    }
    return PendingReplyLabel(phase, seconds)
}

/** 计时按用户消息 id 记在进程内：切会话、侧栏开合或列表回收后回来，秒数接着走而不是归零。 */
internal object PendingReplyClock {
    private const val MaxEntries = 32
    private val startedAt = LinkedHashMap<String, Long>()

    @Synchronized
    fun startedAt(messageId: String, now: Long): Long {
        startedAt[messageId]?.let { return it }
        startedAt[messageId] = now
        while (startedAt.size > MaxEntries) startedAt.remove(startedAt.keys.first())
        return now
    }
}

@Composable
internal fun PendingReplyIndicator(
    pendingMessageId: String,
    modifier: Modifier = Modifier,
    assistantOverlay: Boolean = false,
    nowElapsedRealtime: () -> Long = SystemClock::elapsedRealtime,
) {
    val start = remember(pendingMessageId) { PendingReplyClock.startedAt(pendingMessageId, nowElapsedRealtime()) }
    val waitMillis = EtaTheme.motion.skeletonDelayMillis
    var ready by remember(pendingMessageId, waitMillis) { mutableStateOf(nowElapsedRealtime() - start >= waitMillis) }
    if (!ready) {
        LaunchedEffect(pendingMessageId, waitMillis) {
            delay((waitMillis - (nowElapsedRealtime() - start)).coerceAtLeast(0))
            ready = true
        }
    }
    val announcement = stringResource(R.string.chat_waiting_reply)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (assistantOverlay) 16.dp else 20.dp)
            .heightIn(min = with(LocalDensity.current) { EtaTheme.type.body.lineHeight.toDp() })
            .testTag(PendingReplyTestTag)
            // 读屏只在出现时读一次固定文案，不随秒数每秒播报。
            .clearAndSetSemantics {
                contentDescription = announcement
                liveRegion = LiveRegionMode.Polite
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ready) EtaPawPair(PawMood.Thinking, size = 22.dp)
    }
}

internal const val PendingReplyTestTag = "pending_reply"
internal const val PendingReplyShowSecondsAfter = 3L
internal const val PendingReplySlowStartSeconds = 20L

internal const val ChatPendingReplyKey = "agent-chat-pending-reply"

/**
 * 正在运行、且时间线最后一项是用户消息（本轮还没有思考、正文或工具输出）时返回该消息 id。
 * 工具调用之后的下一轮等待由「工作过程」行的运行态承担，不重复显示。
 */
internal fun pendingReplyMessageId(entries: List<AgentTimelineEntry>, isStreaming: Boolean): String? {
    if (!isStreaming) return null
    val tail = (entries.lastOrNull() as? AgentTimelineEntry.Message)?.message
    return (tail as? UserMessageUi)?.id
}
