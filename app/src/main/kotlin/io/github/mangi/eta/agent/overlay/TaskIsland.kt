package io.github.mangi.eta.agent.overlay

import io.github.mangi.eta.ui.components.EtaRollingNumber
import android.graphics.Region
import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import kotlin.math.ceil
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaTypography
import io.github.mangi.eta.ui.theme.darkEtaColors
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
    /** 读屏提示。只有卓易通把它挂在岛下。 */
    val line: String,
    /** 卡片的标题和说明。 */
    val title: String,
    val detail: String? = null,
    /** 岛被状态栏盖住、点不到时，一直挂在下面的那句短话：这会儿在做什么。 */
    val hint: String = line,
)

/**
 * 灵动岛（2026122206）。三星这类系统不给第三方显示实况的手机，用它代替。
 *
 * - 平时：状态栏里一颗纯黑小岛，围着摄像头左右对称，左边圆环、右边步数，不写多余的字；
 * - 需要用户处理时两翼略微加宽，换成静止的提醒图标。只有卓易通在状态栏下面留一句能点的短话；
 * - 点开：岛往下伸过状态栏，化开成一张卡片，和岛始终是同一块（2026122301）。时间、系统图标都不动。
 *
 * 底色永远是黑的（和孔一样），里面的字按深色配色来。位置来自 [IslandPlan]，每一帧的形状见 [shape]，窗口的三档大小见 [windowSize]。
 *
 * 不卡的办法：排版只在内容变了、点开、收起那一下做，位置从一开始就是停稳以后的位置；动画的每一帧只改绘制（底下那块黑的画多大、
 * 每样东西挪多少、多透明），不重组也不重排。卡片的内容收着时就排好了，展开时整张先画成一张图再放大，不会每一帧把每个字按新的大小
 * 重画一遍；窗口在手指按下时就先放到够高（[onPress]），动画中途不再变。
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
    /** 卡片展开后从岛的上边量起有多高。收着的时候就知道了。 */
    onExpandedHeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onPress: () -> Unit = {},
    clearance: () -> Float = { 0f },
    /** 右边三个小点在动：任务在跑。 */
    busy: Boolean = true,
    /** 窗口里哪几块接触摸（窗口坐标），其余的地方照常点到后面的应用和状态栏。 */
    onTouchable: (List<IntRect>) -> Unit = {},
    /** 应用全屏了（看视频、玩游戏）：岛缩回摄像头里，不说话也不接触摸，状态栏回来再长出来。 */
    tucked: Boolean = false,
    taskInk: Modifier = Modifier,
    taskKey: String? = null,
    pages: CapsulePager? = null,
    links: (@Composable () -> Unit)? = null,
    expansion: CapsuleDrag = rememberCapsuleDrag(expanded, onPress, onCollapsedSettled),
    /** 卡片里正在翻页时，排好的内容比该露出来的多多少像素（见 [CapsuleTurn]）。只在绘制里读。 */
    trim: () -> Float = { 0f },
    body: @Composable () -> Unit,
) {
    val motion = EtaTheme.motion
    // 点开那一下和收完那一下各变一次，中间不变：多变一次就多一次重组。
    val wantOpen by rememberUpdatedState(expanded)
    val showing by remember { derivedStateOf { wantOpen || expansion.value > 0f } }
    val part = LocalCapsulePart.current
    // 盖上来的卡片一出现就是收起的样子，和下面挂着的那个一样，不再从摄像头里长一遍。
    val onTop = part == CapsulePart.Card
    val restored = LocalRestoredCapsule.current
    val birth = remember(plan) { Animatable(if (restored || motion.reduceMotion || expanded || onTop) 1f else 0f) }
    LaunchedEffect(tucked, plan, motion) { birth.animateTo(if (tucked) 0f else 1f, if (tucked) motion.calm() else motion.morph()) }
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val bulge = animateFloatAsState(if (pressed && !motion.reduceMotion) 1f else 0f, if (pressed) motion.pressDown() else motion.pressRelease(), label = "island_press")
    val haptic = LocalHapticFeedback.current
    val toggle by rememberUpdatedState { haptic.performHapticFeedback(HapticFeedbackType.ContextClick); onToggleExpanded() }
    // 往下划点开，往上划收起。窗口要等点开才变大时，卡片不跟着手指走：窗口外面的部分画不出来。
    val swipe = modifier.dragCapsule(expansion, expanded, { toggle() }, follow = expanded || (!plan.covered && !plan.compactWindow))

    val pressing by rememberUpdatedState(onPress)
    LaunchedEffect(pressed) { if (pressed) pressing() }

    // 只有卓易通会被状态栏截走点击。普通安卓无论什么状态，提示只留在读屏和展开的卡片里。
    val speaking = plan.covered
    val words = if (attention) copy.line else copy.hint
    var line by remember(speaking) { mutableStateOf(onTop && speaking && !tucked) }
    var said by remember(taskKey) { mutableStateOf(words) }
    val report by rememberUpdatedState(onLineShown)
    LaunchedEffect(taskKey, words, plan, tucked) {
        // 一直挂着的那句，卡片开着时也留在卡片后面：收起来时黑底直接停在它的大小，不会先瘪下去再鼓起来。
        if (speaking && !tucked) {
            said = words
            // 刚冒出来时等岛长全了再滴。
            if (birth.value < 1f) snapshotFlow { birth.value }.first { it >= 1f }
            report(true)
            line = true
            return@LaunchedEffect
        }
        line = false
        report(false)
    }
    val lineShown = animateFloatAsState(if (line) 1f else 0f, if (line) motion.drop() else motion.calm(), label = "island_line")
    val lineVisible by remember { derivedStateOf { lineShown.value > 0f } }

    // Measure the same Compose glyphs we actually draw, with the actual LocalDensity/font
    // scale. Platform Paint estimates can be narrower than the rolling per-digit layout.
    val tailDensity = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val rawTail = copy.tail
    val tailMaxWidth = with(tailDensity) { IslandPlan.TAIL_MAX_DP.dp.toPx() }
    val tailMaxHeight = (2f * minOf(plan.holeY, plan.band - plan.holeY) -
        with(tailDensity) { 4.dp.toPx() }).coerceAtLeast(1f)
    val targetTailSize = remember(rawTail, textMeasurer, tailDensity, motion.reduceMotion) {
        if (rawTail.isNullOrEmpty()) IntSize.Zero else {
            val parts = if (':' in rawTail || motion.reduceMotion || rawTail.none(Char::isDigit))
                listOf(rawTail) else rawTail.map(Char::toString)
            val sizes = parts.map { part ->
                textMeasurer.measure(part, style = IslandTailStyle, softWrap = false, maxLines = 1).size
            }
            IntSize(sizes.sumOf { it.width }, sizes.maxOf { it.height })
        }
    }
    val fittedTail = islandTailScale(targetTailSize.width, targetTailSize.height, tailMaxWidth, tailMaxHeight)
    // The tiny status-band count may fit down to its regular 13sp visual size, never
    // smaller just to cram an impossible number in. For those exceptional long values
    // retain the existing dots indicator and the complete count in the accessible title/card.
    val normalTextPx = with(Density(tailDensity.density, 1f)) { IslandTailStyle.fontSize.toPx() }
    val requestedTextPx = with(tailDensity) { IslandTailStyle.fontSize.toPx() }.coerceAtLeast(1f)
    val readableScale = (normalTextPx / requestedTextPx).coerceAtMost(1f)
    val tailText = rawTail?.takeIf { fittedTail + .01f >= readableScale }
    val fullWing = plan.wing(if (tailText == null) 0 else ceil(targetTailSize.width * fittedTail).toInt(), attention)
    val wing = animateFloatAsState(fullWing.toFloat(), motion.morph(), label = "island_wing")
    // 等岛长出来以后再排卡片，不和它抢那几帧。
    var warm by remember { mutableStateOf(onTop) }
    // 一直挂着的那一个从不张开，卡片不用排。
    if (part == CapsulePart.Whole) LaunchedEffect(Unit) { delay(WARM_UP_MS); warm = true }
    val height = remember { mutableStateOf(0) }
    val reportHeight by rememberUpdatedState(onExpandedHeight)
    LaunchedEffect(Unit) { snapshotFlow { height.value }.filter { it > 0 }.collect { reportHeight(it) } }
    val touch = remember { mutableStateOf<List<IntRect>?>(null) }
    val reportTouch by rememberUpdatedState(onTouchable)
    LaunchedEffect(Unit) { snapshotFlow { touch.value }.filterNotNull().collect { reportTouch(it) } }

    EtaTheme(remember { darkEtaColors() }, motion) {
        val colors = EtaTheme.colors
        // 那句话和卡片各多大，排版时量出来。
        val lineSize = remember { mutableStateOf(IntSize.Zero) }
        val cardSize = remember { mutableStateOf(IntSize.Zero) }
        // 一直挂着的那句会换字：黑底的宽度跟着变过去，不跳。第一次出现时直接就位。
        val lineWidth = remember { Animatable(0f) }
        if (plan.covered) LaunchedEffect(lineSize.value.width) {
            val next = lineSize.value.width.toFloat()
            if (lineWidth.value == 0f || next == 0f || motion.reduceMotion) lineWidth.snapTo(next) else lineWidth.animateTo(next, motion.morph())
        }
        val density = LocalDensity.current
        val cut by rememberUpdatedState(trim)
        val shape = remember(plan, density) {
            derivedStateOf {
                val card = cardSize.value.let { IntSize(it.width, (it.height - cut().roundToInt()).coerceAtLeast(0)) }
                val spoken = if (lineWidth.value > 0f) IntSize(lineWidth.value.roundToInt(), lineSize.value.height) else lineSize.value
                plan.shape(wing.value.roundToInt(), birth.value.coerceIn(0f, 1f), spoken, lineShown.value.coerceAtLeast(0f),
                    card, expansion.value.coerceAtLeast(0f), with(density) { CARD_RADIUS_DP.dp.toPx() }, bulge.value)
            }
        }
        val scratch = remember { Path() }
        val edge = remember(colors) { Color.White.copy(alpha = 0.12f).compositeOver(colors.island) }
        val bodyLimit = (LocalConfiguration.current.screenHeightDp * 0.7f).dp
        val ink = if (attention) colors.attentionText else colors.textPrimary
        Layout(
            contents = listOf(
                {
                    if (!tucked) Box(Modifier.testTag(tag).then(swipe).clickable(interactionSource = press, indication = null,
                        role = Role.Button) { toggle() }.semantics {
                            contentDescription = if (rawTail != null && tailText == null) "$description, $rawTail" else description
                            if (attention && !speaking) liveRegion = LiveRegionMode.Polite
                            this[IslandShapeKey] = shape::value
                        })
                },
                {
                    // 卡片自己有按钮，这一层只接那句话的点击。
                    if (!tucked && speaking && (line || lineVisible)) Box(Modifier.testTag(ISLAND_DROP_TAG).then(if (!expanded) swipe else Modifier)) {
                        if (!expanded) Box(Modifier.fillMaxSize().clearAndSetSemantics { }.clickable(
                            interactionSource = press, indication = null) { toggle() })
                    }
                },
                { Box(Modifier.size(IslandPlan.RING_DP.dp), contentAlignment = Alignment.Center) { ring() } },
                { androidx.compose.runtime.key(taskKey, busy) { IslandTail(tailText, ink) } },
                {
                    if (speaking && (line || lineVisible)) Text(said, if (showing) Modifier.clearAndSetSemantics { } else Modifier, color = ink, maxLines = 1, style = EtaTypography.footnote,
                        fontWeight = FontWeight.Medium, overflow = TextOverflow.Ellipsis)
                },
                {
                    // 收着时只排好、不画，读屏也读不到。
                    if (showing || warm) RevealRegion({ h -> h * CapsuleGrowth.height(expansion.value) }) { anchor ->
                        Column(if (showing) anchor.testTag(ISLAND_CARD_TAG) else anchor.clearAndSetSemantics { }) {
                            PageHeader(pages) { IslandCardHead(copy, attention, swipe, taskInk, links) { toggle() } }
                            body()
                        }
                    }
                },
            ),
            modifier = Modifier
                .fillMaxWidth()
                // 收起时仍会画几帧，读屏和触摸必须同时放开。
                .then(if (tucked) Modifier.clearAndSetSemantics { } else Modifier)
                .graphicsLayer {
                    val away = clearance()
                    alpha = (1f - away) * (birth.value * 4f).coerceIn(0f, 1f)
                    if (!motion.reduceMotion) { scaleX = 1f - 0.08f * away; scaleY = 1f - 0.08f * away }
                    transformOrigin = TransformOrigin(0.5f + plan.holeX / size.width.coerceAtLeast(1f), 0f)
                }
                .drawBehind { drawIsland(shape.value, size.width / 2, colors.island, edge, scratch) },
        ) { slots, constraints ->
            // 这里和下面的 layout 都不能读动画的值：读了就每一帧重排一遍。只在 placeWithLayer 和 drawBehind 里读。
            val loose = Constraints()
            val ringPlaced = slots[2].first().measure(loose)
            // Do not ask a rolling digit Row to wrap or clip its last glyph at the cap.
            // Fit the complete measured result into the existing bounded wing at placement.
            val tail = slots[3].first().measure(loose)
            val side = IslandPlan.LINE_SIDE_DP.dp.roundToPx()
            val sentence = slots[4].firstOrNull()?.measure(Constraints(maxWidth = plan.lineRoom))
            val content = slots[5].firstOrNull()?.measure(Constraints(minWidth = plan.cardWidth, maxWidth = plan.cardWidth,
                maxHeight = bodyLimit.roundToPx()))
            val small = plan.small(fullWing)
            // 挂着的那句不比岛窄，短到两三个字时也和岛一样宽。
            val spoken = sentence?.let { IntSize(maxOf(it.width + 2 * side, if (plan.covered) small.width else 0),
                it.height + 2 * IslandPlan.LINE_PAD_DP.dp.roundToPx()) } ?: IntSize.Zero
            val card = content?.let { IntSize(plan.cardWidth, it.height) } ?: IntSize.Zero
            if (lineSize.value != spoken) lineSize.value = spoken
            if (cardSize.value != card) cardSize.value = card
            if (content != null && height.value != plan.dropTop + card.height) height.value = plan.dropTop + card.height

            val middle = constraints.maxWidth / 2
            fun below(size: IntSize) = plan.under(size.width).let {
                IntRect(middle + it.left, plan.dropTop, middle + it.right, plan.dropTop + size.height)
            }
            val hintTouch = if (sentence != null) {
                // 分段取整后小窗可能比 44dp 少一像素。只向上借触摸空间，字、黑底和窗口都不动。
                val heightPx = maxOf(spoken.height, IslandPlan.LINE_TOUCH_DP.dp.roundToPx())
                val area = below(IntSize(spoken.width, heightPx))
                val shift = (area.bottom - constraints.maxHeight).coerceIn(0, area.top)
                area.translate(0, -shift)
            } else null
            val drop = if (showing && content != null) below(card) else hintTouch
            val island = IntRect(middle + small.left, 0, middle + small.right, plan.band)
            // 触摸的范围按停稳以后算，动画里不跟着变：每变一次系统都要重新登记一遍窗口。
            val hanging = if (expanded) drop else hintTouch
            // 岛和下面那块之间连着的一截也算：点在黑色上，不该点到后面的应用。
            val wantedTouch = if (tucked) emptyList() else listOfNotNull(if (hanging != null) island.copy(bottom = plan.dropTop) else island, hanging)
            if (touch.value != wantedTouch) touch.value = wantedTouch

            fun fixed(size: IntSize) = Constraints.fixed(size.width.coerceAtLeast(0), size.height.coerceAtLeast(0))
            val islandTouch = slots[0].firstOrNull()?.measure(fixed(island.size))
            val dropTouch = hintTouch?.let { slots[1].firstOrNull()?.measure(fixed(it.size)) }
            // 报的高度必须是窗口要求的高度：窗口比内容高（手指按下就先放高了）或者矮的时候，报别的数，
            // Compose 会把内容摆到窗口正中间，岛就从摄像头掉下去了（2026122208 真机）。
            layout(constraints.maxWidth, constraints.constrainHeight(maxOf(plan.band, drop?.bottom ?: 0))) {
                islandTouch?.place(island.topLeft)
                if (hintTouch != null) dropTouch?.place(hintTouch.topLeft)
                // 圆环和步数一开始就停在长全以后的地方，岛从摄像头往两边长开把它们露出来，不从摄像头底下穿过去。
                fun middle(height: Int) = plan.holeY - height / 2
                val inset = IslandPlan.WING_INSET_DP.dp.toPx()
                val reach = plan.gap / 2 + (fullWing - inset) / 2
                fun shown() = ((birth.value.coerceIn(0f, 1f) - 0.55f) / 0.4f).coerceIn(0f, 1f)
                /** 步数变宽变窄时，两边跟着岛的边缘挪。 */
                fun shift() = (wing.value - fullWing) / 2
                fun centered(at: Float, width: Int) = (middle + plan.holeX + at - width / 2f).roundToInt()
                ringPlaced.placeWithLayer(centered(-reach, ringPlaced.width), middle(ringPlaced.height)) { alpha = shown(); translationX = -shift() + (pages?.offset ?: 0f) * inset; alpha *= 1f - kotlin.math.abs(pages?.offset ?: 0f) }
                tail.placeWithLayer(centered(reach, tail.width), middle(tail.height)) {
                    val pageShift = (pages?.offset ?: 0f) * inset
                    val liveWing = (shape.value.island.right - plan.seed.right).coerceAtLeast(0f)
                    val room = (liveWing - inset - 2f * kotlin.math.abs(pageShift)).coerceIn(1f, tailMaxWidth)
                    val fit = islandTailScale(tail.width, tail.height, room, tailMaxHeight)
                    transformOrigin = TransformOrigin.Center
                    scaleX = fit; scaleY = fit
                    translationX = (liveWing - fullWing) / 2f + pageShift
                    alpha = shown() * (1f - kotlin.math.abs(pages?.offset ?: 0f))
                }
                sentence?.let {
                    val at = below(spoken)
                    val x = at.left + (spoken.width - it.width) / 2
                    val y = at.top + (spoken.height - it.height) / 2
                    it.placeWithLayer(x, y) {
                        val now = shape.value
                        val bounds = now.drop
                        // 跟着这一滴落下来，张成卡片时停在原处淡出。
                        val dy = if (bounds == null) 0f else bounds.top + (minOf(bounds.height, spoken.height.toFloat()) - spoken.height) / 2 - at.top
                        translationY = dy
                        alpha = if (bounds == null) 0f else
                            ((lineShown.value - 0.6f) / 0.35f).coerceIn(0f, 1f) * (1f - expansion.value * 6f).coerceIn(0f, 1f)
                        clip = true
                        this.shape = if (bounds == null) RectangleShape else DropClip(bounds.translate((middle - x).toFloat(), -y - dy), now.radius)
                    }
                }
                if (showing) content?.let {
                    // 整张内容跟着卡片一起放大（只改绘制，不重排），半路上不会切掉半个字；张开一半才浮现，下面多出来的裁掉。
                    // 先画成一张图再放大：直接放大的话，每一帧每个字都要按新的大小重画。
                    val at = below(card)
                    it.placeWithLayer(at.topLeft) {
                        val now = shape.value
                        val bounds = now.drop
                        alpha = if (bounds == null || expansion.value == 0f) 0f else 1f
                        clip = true
                        if (bounds != null) {
                            val grown = (bounds.width / card.width).coerceIn(0.1f, 1f)
                            val pivot = middle + bounds.center.x - at.left
                            scaleX = grown; scaleY = grown
                            transformOrigin = TransformOrigin((pivot / card.width).coerceIn(0f, 1f), 0f)
                            // 裁剪按放大之前的坐标算。
                            this.shape = DropClip(Rect(0f, 0f, card.width.toFloat(), (bounds.height / grown).coerceAtMost(card.height.toFloat())), now.radius / grown)
                        }
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                }
            }
        }
    }
}

private val IslandTailStyle = EtaTypography.tabular(EtaTypography.footnote).copy(fontWeight = FontWeight.SemiBold)

private fun islandTailScale(width: Int, height: Int, maxWidth: Float, maxHeight: Float): Float =
    minOf(1f, maxWidth / width.coerceAtLeast(1), maxHeight / height.coerceAtLeast(1))

/** 右边保留数字，没有数字时三点静止，只让左侧的圆环转。 */
@Composable
private fun IslandTail(text: String?, ink: Color) {
    val motion = EtaTheme.motion
    AnimatedContent(text, contentKey = { it != null }, transitionSpec = {
        (slideInVertically(tween(motion.short, motion.micro)) { it / 2 } + fadeIn(tween(motion.short, motion.micro))) togetherWith
            (slideOutVertically(motion.morph()) { -it / 2 } + fadeOut(tween(motion.micro))) using SizeTransform(clip = false) { _, _ -> motion.morph() }
    }, contentAlignment = Alignment.Center, label = "island_tail") { shown ->
        if (shown != null) EtaRollingNumber(shown, color = ink, timer = ':' in shown,
            style = IslandTailStyle)
        else IslandDots(ink)
    }
}

@Composable
private fun IslandDots(ink: Color) {
    Canvas(Modifier.size(width = 17.dp, height = IslandPlan.RING_DP.dp)) {
        val radius = 1.75.dp.toPx()
        for (index in 0..2) {
            drawCircle(ink.copy(alpha = ink.alpha * .61f), radius,
                Offset(radius + (size.width - 2 * radius) * index / 2, size.height / 2))
        }
    }
}

/** 卡片的头：标题和说明，右边一个收起。点这一行就收回去。 */
@Composable
private fun IslandCardHead(copy: IslandCopy, attention: Boolean, modifier: Modifier, taskInk: Modifier, links: (@Composable () -> Unit)?, onCollapse: () -> Unit) {
    val colors = EtaTheme.colors
    Row(
        Modifier.revealRow().fillMaxWidth().then(modifier).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onCollapse)
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f).then(taskInk).pageText(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(copy.title, color = if (attention) colors.attentionText else colors.textPrimary, style = EtaTypography.headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (copy.detail != null) Text(copy.detail, color = if (attention) colors.attentionText else colors.textSecondary,
                style = EtaTypography.footnote, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (links != null) links() else Icon(EtaSymbols.KeyboardArrowUp, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(22.dp))
    }
}

/**
 * 窗口里只有 [areas] 这几块接触摸。岛开着卡片时窗口横跨整条状态栏，不这样做的话从时间那里往下拉通知栏会拉不动。
 * 只用在无障碍浮层上：那是受信任的窗口，放过去的触摸系统不会拦。
 */
internal fun View.limitTouches(areas: List<IntRect>, plan: IslandPlan? = null) {
    // 卓易通把窗口交给鸿蒙去摆，这几块地方能不能原样传过去没人保证，传错了就点不到。窗口本来就只有看得见的那么大，
    // 所以不划范围，只在收起来的时候整个让开。
    if (plan?.compactWindow == true) return
    if (plan?.covered == true && areas.isNotEmpty()) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching { rootSurfaceControl?.setTouchableRegion(null) }
        return
    }
    val region = Region()
    for (area in areas) region.op(area.left, area.top, area.right, area.bottom, Region.Op.UNION)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching { rootSurfaceControl?.setTouchableRegion(region) }
    } else if (plan?.covered != true &&
        (rootView.layoutParams as? WindowManager.LayoutParams)?.type == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
        LegacyIslandInsets.update(this, region)
    }
}

/** 岛长出来多久以后把卡片的内容先排好。 */
private const val WARM_UP_MS = 600L
/** 这一刻画出来的样子（横坐标从窗口中线量起），给测试逐帧核对：动画只在绘制里，节点的位置看不出来。 */
internal val IslandShapeKey = SemanticsPropertyKey<() -> IslandShape>("IslandShape")
internal const val ISLAND_DROP_TAG = "island_drop"
internal const val ISLAND_CARD_TAG = "island_card"
private const val CARD_RADIUS_DP = 28
