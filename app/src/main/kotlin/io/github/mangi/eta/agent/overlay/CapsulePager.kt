package io.github.mangi.eta.agent.overlay

import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.agent.runtime.TaskNotificationState
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.model.toTaskVisualStatus
import kotlinx.coroutines.flow.StateFlow
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaTypography
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import kotlin.math.abs

/** Only presentation data crosses the page boundary. Never copy a preview or step from the owner. */
internal data class AdjacentProgress(val status: TaskVisualStatus, val fraction: Float?, val count: String?)

internal fun adjacentProgress(id: String, cards: List<TaskNotificationState>): AdjacentProgress? {
    val card = cards.singleOrNull { it.runId == id && it.runtimeAuthoritative && !it.completed } ?: return null
    val status = card.toTaskVisualStatus()
    if (status == TaskVisualStatus.Success || status == TaskVisualStatus.Failed) return null
    val step = card.plan?.takeIf { status == TaskVisualStatus.Running && it.current in 1..it.total }
    return AdjacentProgress(status, step?.let { it.current.toFloat() / it.total }, step?.let { "${it.current}/${it.total}" })
}

/** Updating a plan must not reset the offset or restart pointerInput during a swipe. */
internal class CapsulePager(val tasks: List<OverlayTaskItem>, val index: Int) {
    var offset by mutableFloatStateOf(0f)
    var direction by mutableStateOf(0)
    var settling: Job? = null
    var expanded = false

    fun move(fraction: Float) {
        offset = fraction.coerceIn(-1f, 1f)
        direction = offset.compareTo(0f)
    }

    val adjacent get() = tasks[(index - direction).mod(tasks.size)]
}

@Composable
internal fun Modifier.pageCapsule(pages: CapsulePager?, select: (String) -> Unit): Modifier {
    if (pages == null) return this
    val scope = rememberCoroutineScope()
    val motion = EtaTheme.motion
    val latest by rememberUpdatedState(select)
    DisposableEffect(pages) { onDispose { pages.settling?.cancel() } }
    return pointerInput(pages) {
        fun finish(commit: Boolean) {
            val target = if (commit) pages.direction.toFloat() else 0f
            pages.settling = scope.launch {
                animate(pages.offset, target, animationSpec = motion.calm()) { value, _ -> pages.move(value) }
                if (commit) {
                    latest(pages.adjacent.id)
                    // The selected run owns the new header. If the task vanished, restore the current one.
                    androidx.compose.runtime.withFrameNanos { }
                    pages.move(0f)
                }
            }
        }
        detectHorizontalDragGestures(
            onDragStart = { pages.settling?.cancel() },
            onDragCancel = { finish(false) },
            onDragEnd = { finish(abs(pages.offset) >= .18f) },
        ) { change, dx ->
            change.consume()
            pages.move(pages.offset + dx / size.width.coerceAtLeast(1))
        }
    }
}

private val LocalPage = compositionLocalOf<CapsulePager?> { null }

@Composable
internal fun Modifier.pageText(shift: Boolean = true): Modifier {
    val page = LocalPage.current ?: return this
    val steady = EtaTheme.motion.reduceMotion
    return graphicsLayer {
        if (!steady && shift) translationX = 8.dp.toPx() * page.offset
        alpha = ((.42f - abs(page.offset)) / .12f).coerceIn(0f, 1f)
    }
}

/** 换页只移动文字。环留在原位，标题先退后进。边缘只在有拖动时才需要额外的图层。 */
@Composable
internal fun PageHeader(pages: CapsulePager?, current: @Composable () -> Unit) {
    PageHeader(pages, null, current)
}

@Composable
internal fun PageHeader(
    pages: CapsulePager?,
    snapshots: StateFlow<List<TaskNotificationState>>?,
    current: @Composable () -> Unit,
) {
    if (pages == null) {
        current()
        return
    }
    val reduce = EtaTheme.motion.reduceMotion
    val ink = EtaTheme.colors.textPrimary.copy(alpha = 1f)
    val clear = ink.copy(alpha = 0f)
    val swiping = pages.direction != 0
    Box(Modifier.graphicsLayer {
        compositingStrategy = if (swiping) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }.drawWithCache {
        val edge = (12.dp.toPx() / size.width.coerceAtLeast(1f)).coerceAtMost(.5f)
        val mask = Brush.horizontalGradient(0f to clear, edge to ink, 1f - edge to ink, 1f to clear)
        onDrawWithContent {
            drawContent()
            if (swiping) drawRect(mask, blendMode = BlendMode.DstIn)
        }
    }) {
        CompositionLocalProvider(LocalPage provides pages) {
            Box(Modifier.graphicsLayer { alpha = 1f - abs(pages.offset) }) { current() }
        }
        if (pages.direction != 0) {
            // Observe the existing, read-only feed only for the lifetime of the drag.
            val neighbour = pages.adjacent
            val cards by (snapshots ?: AgentExecutionService.taskSnapshots).collectAsState()
            val progress = adjacentProgress(neighbour.id, cards)
            Row(Modifier.matchParentSize().clearAndSetSemantics { }.graphicsLayer {
                alpha = abs(pages.offset)
            }.padding(start = if (pages.expanded) 16.dp else CapsuleMetrics.RING_INSET_DP.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                key(neighbour.id) {
                    Box(Modifier.size(CapsuleMetrics.RING_DP.dp), contentAlignment = Alignment.Center) {
                        if (progress == null) {
                            Icon(EtaSymbols.Chat, contentDescription = null, tint = EtaTheme.colors.textSecondary, modifier = Modifier.size(20.dp))
                        } else {
                            CapsuleRing(progress.status, progress.fraction, painterResource(R.drawable.ic_notification))
                        }
                    }
                    Text(neighbour.title, Modifier.weight(1f).padding(start = 8.dp, end = 8.dp).graphicsLayer {
                        alpha = ((abs(pages.offset) - .42f) / .12f).coerceIn(0f, 1f)
                        if (!reduce) translationX = 8.dp.toPx() * (pages.offset - pages.direction)
                    },
                        color = EtaTheme.colors.textPrimary, style = if (pages.expanded) EtaTypography.headline else EtaTypography.footnote, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    progress?.count?.let { count ->
                        Box(Modifier.graphicsLayer {
                            alpha = ((abs(pages.offset) - .42f) / .12f).coerceIn(0f, 1f)
                        }) {
                            Text(count, color = EtaTheme.colors.textSecondary, style = EtaTypography.tabular(EtaTypography.footnote))
                        }
                    }
                }
            }
        }
    }
}
