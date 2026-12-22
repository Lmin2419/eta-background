package io.github.mangi.eta.agent.overlay

import android.graphics.Region
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.areStatusBarsVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaTypography
import io.github.mangi.eta.ui.theme.darkEtaColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** 岛上写的字。窗口定宽和界面显示用同一份。 */
internal data class IslandCopy(
    /** 摄像头右边的步数或个数；没有数字可写时为 null，画三个小点。 */
    val tail: String?,
    /** 滴下来的那句话：换了就冒 [ISLAND_LINE_MS]，需要用户处理时一直留着。 */
    val line: String,
    /** 卡片的标题和说明。 */
    val title: String,
    val detail: String? = null,
)

/**
 * 灵动岛（2026122206）。三星这类系统不给第三方显示实况的手机，用它代替。
 *
 * - 平时：状态栏里一颗纯黑小岛，围着摄像头左右对称，左边圆环、右边步数，不写多余的字；
 * - 换了一步、来了新任务：从岛里滴下一句话，停在状态栏下面，过一会儿收回去；需要用户处理时一直留着；
 * - 点开：同一滴张成一张卡片，也在状态栏下面。岛和时间、系统图标都不动。
 *
 * 底色永远是黑的（和孔一样），里面的字按深色配色来。位置来自 [IslandPlan]，每一帧的形状见 [shape]，窗口的三档大小见 [windowSize]。
 */
@Composable
internal fun TaskIsland(
    plan: IslandPlan,
    copy: IslandCopy,
    expanded: Boolean,
    attention: Boolean,
    description: String,
    tag: String,
    ring: @Composable () -> Unit,
    onToggleExpanded: () -> Unit,
    onLineShown: (Boolean) -> Unit,
    onCollapsedSettled: () -> Unit,
    onExpandedHeight: (Int) -> Unit,
    clearance: () -> Float = { 0f },
    /** 右边三个小点在动：任务在跑。 */
    busy: Boolean = true,
    /** 窗口里哪几块接触摸（窗口坐标），其余的地方照常点到后面的应用和状态栏。 */
    onTouchable: (List<IntRect>) -> Unit = {},
    /** 应用全屏了（看视频、玩游戏）：岛缩回摄像头里，不说话也不接触摸，状态栏回来再长出来。 */
    tucked: Boolean = false,
    /** 校正页的预览用：一直留着那句话，不自己收回去。 */
    holdLine: Boolean = false,
    body: @Composable () -> Unit,
) {
    val motion = EtaTheme.motion
    val expansion = animateFloatAsState(if (expanded) 1f else 0f, if (expanded) motion.drop() else motion.calm(), label = "island_expansion",
        finishedListener = { value -> if (value == 0f) onCollapsedSettled() })
    val opening by remember { derivedStateOf { expansion.value > 0f } }
    val birth = remember { Animatable(if (motion.reduceMotion || expanded) 1f else 0f) }
    LaunchedEffect(tucked) { birth.animateTo(if (tucked) 0f else 1f, if (tucked) motion.calm() else motion.morph()) }
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val bulge = animateFloatAsState(if (pressed && !motion.reduceMotion) 1f else 0f, if (pressed) motion.pressDown() else motion.pressRelease(), label = "island_press")
    val haptic = LocalHapticFeedback.current
    val toggle by rememberUpdatedState { haptic.performHapticFeedback(HapticFeedbackType.ContextClick); onToggleExpanded() }
    // 往下划点开，往上划收起。
    val swipe = Modifier.islandSwipe(expanded) { toggle() }

    // 滴一句话：换了内容才滴，收起卡片时不重说一遍。
    var line by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf(if (expanded) copy.line else null) }
    val report by rememberUpdatedState(onLineShown)
    LaunchedEffect(copy.line, attention, expanded, holdLine, tucked) {
        val stay = attention || holdLine
        if (tucked) { said = copy.line; line = false; report(false); return@LaunchedEffect }
        if (expanded) {
            said = copy.line
            // 等卡片接过去了再收，这一滴不会先缩一下。
            if (line) snapshotFlow { expansion.value }.first { it > 0.8f }
            line = false; report(false)
            return@LaunchedEffect
        }
        if (!stay && copy.line == said) { line = false; report(false); return@LaunchedEffect }
        if (said == null) delay(motion.medium.toLong())
        said = copy.line
        report(true)
        line = true
        if (stay) return@LaunchedEffect
        delay(ISLAND_LINE_MS)
        line = false
        report(false)
    }
    val lineShown = animateFloatAsState(if (line) 1f else 0f, if (line) motion.drop() else motion.calm(), label = "island_line")
    val lineVisible by remember { derivedStateOf { lineShown.value > 0f } }

    val context = LocalContext.current
    val wing by animateFloatAsState(plan.wing(CapsuleMetrics.textWidthPx(context, copy.tail)).toFloat(), motion.morph(), label = "island_wing")
    val height = remember { mutableStateOf(0) }
    val reportHeight by rememberUpdatedState(onExpandedHeight)
    LaunchedEffect(Unit) {
        snapshotFlow { if (expansion.value == 1f) height.value else 0 }.filter { it > 0 }.collect { reportHeight(it) }
    }
    val touch = remember { mutableStateOf<List<IntRect>?>(null) }
    val reportTouch by rememberUpdatedState(onTouchable)
    LaunchedEffect(Unit) { snapshotFlow { touch.value }.filterNotNull().collect { reportTouch(it) } }

    EtaTheme(remember { darkEtaColors() }, motion) {
        val colors = EtaTheme.colors
        val shape = remember { mutableStateOf<IslandShape?>(null) }
        val scratch = remember { Path() }
        val bodyLimit = (LocalConfiguration.current.screenHeightDp * 0.7f).dp
        val ink = if (attention) colors.attentionText else colors.textPrimary
        Layout(
            contents = listOf(
                {
                    if (!tucked) Box(Modifier.testTag(tag).then(swipe).clickable(interactionSource = press, indication = null,
                        role = Role.Button) { toggle() }.semantics { contentDescription = description })
                },
                {
                    // 卡片自己有按钮，这一层只接那句话的点击。
                    if (line || lineVisible || expanded || opening) Box(Modifier.testTag(ISLAND_DROP_TAG)) {
                        if (!expanded) Box(Modifier.fillMaxSize().clearAndSetSemantics { }.clickable(
                            interactionSource = press, indication = null) { toggle() })
                    }
                },
                { Box(Modifier.size(IslandPlan.RING_DP.dp), contentAlignment = Alignment.Center) { ring() } },
                { IslandTail(copy.tail, ink, busy) },
                {
                    if (line || lineVisible) Text(said ?: copy.line, color = ink, maxLines = 1, style = EtaTypography.footnote,
                        fontWeight = FontWeight.Medium, overflow = TextOverflow.Ellipsis)
                },
                { if (expanded || opening) Column { IslandCardHead(copy, attention, swipe) { toggle() }; body() } },
            ),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val away = clearance()
                    alpha = (1f - away) * (birth.value * 4f).coerceIn(0f, 1f)
                    if (!motion.reduceMotion) { scaleX = 1f - 0.08f * away; scaleY = 1f - 0.08f * away }
                    transformOrigin = TransformOrigin(0.5f + plan.holeX / size.width.coerceAtLeast(1f), 0f)
                }
                .drawBehind { shape.value?.let { drawIsland(it, size.width / 2, colors.island, Color.White.copy(alpha = 0.12f), scratch) } },
        ) { slots, constraints ->
            val open = expansion.value.coerceAtLeast(0f)
            val spoken = lineShown.value.coerceAtLeast(0f)
            val born = birth.value.coerceIn(0f, 1f)
            val loose = Constraints()
            val ringPlaced = slots[2].first().measure(loose)
            val tail = slots[3].first().measure(Constraints(maxWidth = IslandPlan.TAIL_MAX_DP.dp.roundToPx()))
            val side = IslandPlan.LINE_SIDE_DP.dp.roundToPx()
            val sentence = slots[4].firstOrNull()?.measure(Constraints(maxWidth = plan.cardWidth - 2 * side))
            val content = slots[5].firstOrNull()?.measure(Constraints(minWidth = plan.cardWidth, maxWidth = plan.cardWidth,
                maxHeight = bodyLimit.roundToPx()))
            val lineSize = sentence?.let { IntSize(it.width + 2 * side, it.height + 2 * IslandPlan.LINE_PAD_DP.dp.roundToPx()) } ?: IntSize.Zero
            val cardSize = content?.let { IntSize(plan.cardWidth, it.height) } ?: IntSize.Zero
            val now = plan.shape(wing.roundToInt(), born, lineSize, spoken, cardSize, open, CARD_RADIUS_DP.dp.toPx(), bulge.value)
            if (shape.value != now) shape.value = now

            val middle = constraints.maxWidth / 2
            val island = now.island.roundToIntRect().translate(middle, 0)
            val drop = now.drop?.roundToIntRect()?.translate(middle, 0)
            // 触摸的范围按停稳以后算，动画里不跟着变：一句话只是路过时不接触摸，后面应用的标题栏照样能点。
            val small = plan.small(wing.roundToInt())
            val wantedTouch = if (tucked) emptyList() else listOfNotNull(
                IntRect(middle + small.left, 0, middle + small.right, plan.band),
                when {
                    expanded && content != null -> plan.under(cardSize.width) to cardSize.height
                    attention && !expanded && sentence != null -> plan.under(lineSize.width) to lineSize.height
                    else -> null
                }?.let { (span, tall) -> IntRect(middle + span.left, plan.dropTop, middle + span.right, plan.dropTop + tall) },
            )
            if (touch.value != wantedTouch) touch.value = wantedTouch

            fun fixed(size: IntSize) = Constraints.fixed(size.width.coerceAtLeast(0), size.height.coerceAtLeast(0))
            val islandTouch = slots[0].firstOrNull()?.measure(fixed(island.size))
            val dropTouch = drop?.let { slots[1].firstOrNull()?.measure(fixed(it.size)) }
            val tall = maxOf(plan.band, drop?.bottom ?: 0)
            if (height.value != tall) height.value = tall
            layout(constraints.maxWidth, tall) {
                islandTouch?.place(island.topLeft)
                if (drop != null) dropTouch?.place(drop.topLeft)
                // 圆环和步数一开始就停在长全以后的地方，岛从摄像头往两边长开把它们露出来，不从摄像头底下穿过去。
                fun middle(height: Int) = plan.holeY - height / 2
                val reach = plan.gap / 2 + (wing - IslandPlan.WING_INSET_DP.dp.toPx()) / 2
                val shown = ((born - 0.55f) / 0.4f).coerceIn(0f, 1f)
                fun centered(at: Float, width: Int) = (middle + plan.holeX + at - width / 2f).roundToInt()
                ringPlaced.placeWithLayer(centered(-reach, ringPlaced.width), middle(ringPlaced.height)) { alpha = shown }
                tail.placeWithLayer(centered(reach, tail.width), middle(tail.height)) { alpha = shown }
                if (drop == null) return@layout
                sentence?.let {
                    val x = drop.left + (drop.width - it.width) / 2
                    // 跟着这一滴落下来，张成卡片时停在原处淡出。
                    val y = drop.top + (minOf(drop.height, lineSize.height) - it.height) / 2
                    it.placeWithLayer(x, y) {
                        alpha = ((spoken - 0.6f) / 0.35f).coerceIn(0f, 1f) * (1f - open * 3f).coerceIn(0f, 1f)
                        clip = true
                        this.shape = DropClip(now.drop!!.translate((middle - x).toFloat(), -y.toFloat()), now.radius)
                    }
                }
                content?.let {
                    // 整张内容跟着卡片一起放大（只改绘制，不重排），半路上不会切掉半个字；快到头了才浮现。
                    val bounds = now.drop!!
                    val x = middle + plan.under(cardSize.width).left
                    val grown = (bounds.width / cardSize.width).coerceIn(0.1f, 1f)
                    it.placeWithLayer(x, drop.top) {
                        alpha = ((open - 0.6f) / 0.35f).coerceIn(0f, 1f)
                        scaleX = grown; scaleY = grown
                        transformOrigin = TransformOrigin(((middle + bounds.center.x - x) / cardSize.width).coerceIn(0f, 1f), 0f)
                        clip = true
                        this.shape = RoundedCornerShape(CARD_RADIUS_DP.dp)
                    }
                }
            }
        }
    }
}

/** 右边：数字换了往上翻一格；没有数字时三个小点轮流亮，表示在动。 */
@Composable
private fun IslandTail(text: String?, ink: Color, busy: Boolean) {
    val motion = EtaTheme.motion
    AnimatedContent(text, transitionSpec = {
        (slideInVertically(motion.morph()) { it / 2 } + fadeIn(tween(motion.short))) togetherWith
            (slideOutVertically(motion.morph()) { -it / 2 } + fadeOut(tween(motion.micro))) using SizeTransform(clip = false) { _, _ -> motion.morph() }
    }, contentAlignment = Alignment.Center, label = "island_tail") { shown ->
        if (shown != null) Text(shown, color = ink, maxLines = 1, softWrap = false, style = EtaTypography.tabular(EtaTypography.footnote),
            fontWeight = FontWeight.SemiBold, overflow = TextOverflow.Clip)
        else IslandDots(ink, busy && !motion.reduceMotion)
    }
}

@Composable
private fun IslandDots(ink: Color, moving: Boolean) {
    val phase = if (!moving) null else rememberInfiniteTransition(label = "island_dots").animateFloat(0f, 1f,
        infiniteRepeatable(tween(EtaTheme.motion.pawPeriod, easing = LinearEasing)), label = "island_dots_phase")
    Canvas(Modifier.size(width = 17.dp, height = IslandPlan.RING_DP.dp)) {
        val radius = 1.75.dp.toPx()
        for (index in 0..2) {
            val wave = phase?.let { (1f + cos(2 * PI * (it.value - index * 0.18f)).toFloat()) / 2 } ?: 0.4f
            drawCircle(ink.copy(alpha = ink.alpha * (0.35f + 0.65f * wave)), radius,
                Offset(radius + (size.width - 2 * radius) * index / 2, size.height / 2))
        }
    }
}

/** 卡片的头：标题和说明，右边一个收起。点这一行就收回去。 */
@Composable
private fun IslandCardHead(copy: IslandCopy, attention: Boolean, swipe: Modifier, onCollapse: () -> Unit) {
    val colors = EtaTheme.colors
    Row(
        Modifier.fillMaxWidth().then(swipe).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onCollapse)
            .padding(start = 18.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(copy.title, color = colors.textPrimary, style = EtaTypography.headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (copy.detail != null) Text(copy.detail, color = if (attention) colors.attentionText else colors.textSecondary,
                style = EtaTypography.footnote, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(EtaSymbols.KeyboardArrowUp, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(22.dp))
    }
}

/** 收着时往下划、开着时往上划，过了 20dp 就算数，一次手势只算一次。 */
private fun Modifier.islandSwipe(expanded: Boolean, onSwipe: () -> Unit): Modifier = pointerInput(expanded) {
    var moved = 0f
    var done = false
    detectVerticalDragGestures(onDragStart = { moved = 0f; done = false }) { change, amount ->
        change.consume()
        moved += if (expanded) -amount else amount
        if (!done && moved > 20.dp.toPx()) { done = true; onSwipe() }
    }
}

/** 应用是不是全屏：状态栏被它藏起来了。悬浮窗和别的窗口一样会收到这个状态。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberFullscreen(): Boolean = !WindowInsets.areStatusBarsVisible

/**
 * 窗口里只有 [areas] 这几块接触摸。岛开着卡片时窗口横跨整条状态栏，不这样做的话从时间那里往下拉通知栏会拉不动。
 * 只用在无障碍浮层上：那是受信任的窗口，放过去的触摸系统不会拦。
 */
internal fun View.limitTouches(areas: List<IntRect>) {
    val region = Region()
    for (area in areas) region.op(area.left, area.top, area.right, area.bottom, Region.Op.UNION)
    runCatching { rootSurfaceControl?.setTouchableRegion(region) }
}

/** 滴下来的那句话停多久。 */
internal const val ISLAND_LINE_MS = 2_600L
internal const val ISLAND_DROP_TAG = "island_drop"
private const val CARD_RADIUS_DP = 28
