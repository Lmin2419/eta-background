package io.github.mangi.eta.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.etaElevation
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text

/** 思考强度每一档的名字，按界面语言给；要在非界面代码里拼文字时用 `getString`。 */
@StringRes
internal fun ReasoningEffort.labelRes(): Int = when (this) {
    ReasoningEffort.OFF -> R.string.eta_effort_off
    ReasoningEffort.DEFAULT -> R.string.eta_effort_auto
    ReasoningEffort.MINIMAL -> R.string.eta_effort_minimal
    ReasoningEffort.LOW -> R.string.eta_effort_low
    ReasoningEffort.MEDIUM -> R.string.eta_effort_medium
    ReasoningEffort.HIGH -> R.string.eta_effort_high
    ReasoningEffort.XHIGH -> R.string.eta_effort_xhigh
    ReasoningEffort.MAX -> R.string.eta_effort_max
}

/**
 * 思考强度滑块（34 号第 4 节）：一块灰底小卡，左边标题、右边当前这档的名字，下面一条细轨、每档一个点。
 * 拖动时圆钮跟手，每过一档轻震一下、名字跟着变，松手吸到最近的一档才生效；点轨道直接到那一档。
 */
@Composable
internal fun EtaEffortSlider(
    levels: List<ReasoningEffort>,
    selected: ReasoningEffort,
    onSelect: (ReasoningEffort) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (levels.size < 2) return
    val colors = EtaTheme.colors
    val motion = EtaTheme.motion
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val last = levels.lastIndex
    val current = levels.indexOf(selected).coerceAtLeast(0)
    // 位置以「第几档」为单位；shown 是正在显示名字的那一档，拖动中先变，松手才通知外面。
    val position = remember(levels) { Animatable(current.toFloat()) }
    var shown by remember(levels) { mutableStateOf(current) }
    var dragging by remember { mutableStateOf(false) }
    var width by remember { mutableFloatStateOf(0f) }
    val currentSelect by rememberUpdatedState(onSelect)
    // 手势协程活得比一次重组久，比较时要拿最新的选中值，不然「拖走再拖回原来那档」会被当成没变。
    val currentSelected by rememberUpdatedState(selected)
    LaunchedEffect(current, levels) { if (!dragging) { shown = current; position.animateTo(current.toFloat(), motion.settle()) } }

    fun commit(index: Int) {
        val target = index.coerceIn(0, last)
        shown = target
        scope.launch { position.animateTo(target.toFloat(), motion.settle()) }
        if (levels[target] != currentSelected) currentSelect(levels[target])
    }

    val thumbScale = androidx.compose.animation.core.animateFloatAsState(
        if (dragging && !motion.reduceMotion) motion.sliderPressScale else 1f,
        if (dragging) motion.pressDown() else motion.settle(), label = "effortThumb",
    )
    val title = stringResource(R.string.hig_reasoning)
    val name = stringResource(levels[shown].labelRes())
    val ink = if (enabled) colors.textPrimary else colors.textQuiet
    val rail = colors.textPrimary.copy(alpha = 0.16f)
    Column(modifier.fillMaxWidth().background(colors.controlFill, EtaTheme.shapes.radiusLg).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = EtaTheme.type.rowTitle, color = colors.textPrimary)
            Spacer(Modifier.weight(1f))
            Text(name, style = EtaTheme.type.subhead, color = colors.textSecondary)
        }
        Box(
            Modifier.fillMaxWidth().height(44.dp).testTag("effort-slider")
                .onSizeChanged { width = it.width.toFloat() }
                .semantics {
                    contentDescription = title
                    stateDescription = name
                    progressBarRangeInfo = ProgressBarRangeInfo(shown.toFloat(), 0f..last.toFloat(), (last - 1).coerceAtLeast(0))
                    if (!enabled) disabled() else setProgress { value -> commit(value.roundToInt()); true }
                }
                .then(if (!enabled) Modifier else Modifier.pointerInput(levels) {
                    val inset = ThumbSize.toPx() / 2f
                    fun at(x: Float): Float = ((x - inset) / (size.width - inset * 2f).coerceAtLeast(1f) * last).coerceIn(0f, last.toFloat())
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        fun follow(x: Float) {
                            val value = at(x)
                            scope.launch { position.snapTo(value) }
                            val nearest = value.roundToInt()
                            if (nearest != shown) { shown = nearest; EtaHaptics.tick(view) }
                        }
                        val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume(); dragging = true; follow(change.position.x) }
                        if (start == null) {
                            // 没拖起来：手指已经抬起就是点一下；被面板的上下滚动抢走时什么都不做。
                            val change = currentEvent.changes.firstOrNull { it.id == down.id }
                            if (change != null && !change.pressed && !change.isConsumed) {
                                val nearest = at(change.position.x).roundToInt()
                                if (nearest != shown) EtaHaptics.tick(view)
                                commit(nearest)
                            }
                        } else {
                            horizontalDrag(start.id) { change -> change.consume(); follow(change.position.x) }
                            dragging = false
                            commit(shown)
                        }
                    }
                })
                .drawBehind {
                    val inset = ThumbSize.toPx() / 2f
                    val span = size.width - inset * 2f
                    val y = size.height / 2f
                    val x = inset + span * position.value / last
                    drawLine(rail, Offset(inset, y), Offset(size.width - inset, y), 4.dp.toPx(), StrokeCap.Round)
                    drawLine(ink, Offset(inset, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
                    for (index in 0..last) {
                        val dot = inset + span * index / last
                        drawCircle(if (dot <= x) ink else rail, 4.dp.toPx(), Offset(dot, y))
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier
                .offset { IntOffset(((width - ThumbSize.toPx()) * position.value / last).roundToInt(), 0) }
                .graphicsLayer { val scale = thumbScale.value; scaleX = scale; scaleY = scale }
                .size(ThumbSize)
                .etaElevation(EtaElevation.E2, EtaTheme.shapes.radiusFull)
                .background(if (colors.isDark) colors.primaryButton else colors.surfaceRaised, EtaTheme.shapes.radiusFull))
        }
        Row(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.eta_effort_faster), style = EtaTheme.type.caption, color = colors.textTertiary)
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.eta_effort_deeper), style = EtaTheme.type.caption, color = colors.textTertiary)
        }
    }
}

private val ThumbSize = 26.dp
