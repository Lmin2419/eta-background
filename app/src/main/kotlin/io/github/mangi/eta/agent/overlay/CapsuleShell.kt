package io.github.mangi.eta.agent.overlay

import io.github.mangi.eta.ui.components.EtaRollingNumber
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.mangi.eta.ui.components.EtaAnimatedContent as AnimatedContent
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.StatusRing
import io.github.mangi.eta.ui.components.clockOffset
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaTypography
import io.github.mangi.eta.ui.theme.etaElevation
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/*
 * 悬浮胶囊的壳（2026122205 重做）：手机任务和电脑任务共用一副样子。
 *
 * 以前不管浅色深色都是一条黑底长条，一句话占一整行、两边空着一大片。现在：
 * - 跟着系统浅色 / 深色走，浅色下是一粒白色小药丸，靠投影浮起来；
 * - 药丸贴着字，有多长画多宽，换一句话时平滑地伸缩；
 * - 左边一枚圆环：外圈是进度（有计划时按步数走，没有时转圈），中间是谁在干活（脚印 = 手机，电脑图标 = 电脑）；
 * - 需要用户处理时才换成蓝底蓝字，平时不抢眼；
 * - 点开后药丸原地长成一张卡片，圆角跟着变大。
 * 出现时先落下一个小圆点（圆环），再向右展开出文字。
 */

/** 圆角沿整条展开路径走，收起时完全对称。 */
private class CapsuleShape(val progress: () -> Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val radius = minOf(size.height / 2f, with(density) {
            lerp(CapsuleMetrics.headerHeightDp(fontScale).dp.toPx() / 2, 28.dp.toPx(), progress().coerceIn(0f, 1f))
        })
        return Outline.Rounded(RoundRect(size.toRect(), CornerRadius(radius)))
    }
}

/** 壳的底：浅色靠投影、深色靠描边，需要用户处理时换成蓝底。 */
@Composable
internal fun Modifier.capsuleSurface(attention: Boolean, progress: () -> Float = { 1f }): Modifier {
    val shape = remember(progress) { CapsuleShape(progress) }
    val colors = EtaTheme.colors
    val motion = EtaTheme.motion
    val wash = animateColorAsState(if (attention) colors.attentionSoft else colors.surfaceRaised,
        tween(motion.attentionWashMillis, easing = motion.standard), label = "attention_wash")
    val edge by animateColorAsState(if (attention) colors.attention.copy(alpha = .28f) else colors.outline,
        tween(motion.attentionWashMillis, easing = motion.standard), label = "attention_edge")
    return etaElevation(EtaElevation.E2, shape)
        .clip(shape)
        .background(wash.value)
        .border(0.75.dp, edge, shape)
}

/** 药丸四周留给投影的空。 */
internal fun Modifier.capsuleMargin(): Modifier = padding(
    start = CapsuleMetrics.MARGIN_SIDE_DP.dp, end = CapsuleMetrics.MARGIN_SIDE_DP.dp,
    top = CapsuleMetrics.MARGIN_TOP_DP.dp, bottom = CapsuleMetrics.MARGIN_BOTTOM_DP.dp,
)

/**
 * 药丸 ↔ 卡片。[progress] 0 是药丸、1 是卡片；[birth] 0 是刚落下的小圆点、1 是完整药丸。
 * 两个进度都只在测量和绘制阶段读，动画过程中不重组。
 * [body] 按展开后的宽度量、停在最终位置不动，药丸像拉开一样把它露出来，字不会跟着挪。
 */
@Composable
internal fun CapsuleReveal(
    progress: () -> Float,
    birth: () -> Float,
    modifier: Modifier,
    anchorBody: Boolean = false,
    /** 卡片里正在翻页时，排好的内容比该露出来的多多少像素。 */
    trim: () -> Float = { 0f },
    /** 卡片停稳以后多高，翻页途中按高的那一页算。窗口按它定大小，不跟着动画一帧一帧地变。 */
    onFullHeight: (Int) -> Unit = {},
    header: @Composable (CapsuleOpenedHeight) -> Unit,
    body: @Composable () -> Unit,
) {
    val opened = remember { CapsuleOpenedHeight() }
    val natural = remember { mutableIntStateOf(0) }
    val pill = remember { Animatable(0f) }
    val motion = EtaTheme.motion
    val spec = motion.calm<Float>()
    LaunchedEffect(spec) {
        snapshotFlow { natural.intValue }.filter { it > 0 }.collectLatest { wanted ->
            if (pill.value == 0f) pill.snapTo(wanted.toFloat()) else pill.animateTo(wanted.toFloat(), spec)
        }
    }
    val bodyLimit = (LocalConfiguration.current.screenHeightDp * 0.7f).dp
    Layout(contents = listOf({ header(opened) }, {
        RevealRegion({ h -> h * CapsuleGrowth.height(progress()) }) { anchor ->
            Box(anchor) { body() }
        }
    }), modifier = modifier) { (headerSlot, bodySlot), constraints ->
        val open = progress().coerceIn(0f, 1f)
        val full = constraints.maxWidth
        val wanted = headerSlot.first().maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(full)
        if (natural.intValue != wanted) natural.intValue = wanted
        val settled = if (pill.value > 0f) pill.value.roundToInt().coerceAtMost(full) else wanted
        val dot = headerSlot.first().minIntrinsicHeight(wanted)
        val collapsed = lerp(dot.coerceAtMost(settled), settled, birth().coerceIn(0f, 1f))
        // 和窗口宽度差成偶数：居中时两边一样多，不会因为取整左右抖 1 像素。
        val width = lerp(collapsed, full, CapsuleGrowth.width(open)).let { it + (full - it) % 2 }
        // 长出来的过程里按终点宽度排字，只是还没露出来，免得字先挤成「…」再展开。
        val top = headerSlot.first().measure(Constraints.fixedWidth(maxOf(width, if (open == 0f && birth() < 1f) wanted else 0)))
        val content = bodySlot.firstOrNull()?.measure(
            Constraints(minWidth = full, maxWidth = full, maxHeight = bodyLimit.roundToPx()))
        val growth = CapsuleGrowth.height(open)
        val bodyTop = if (anchorBody) opened.px else top.height
        val tall = bodyTop + (content?.height ?: 0)
        if (content != null) onFullHeight(tall)
        val height = lerp(top.height, (tall - trim()).roundToInt(), growth)
        layout(width, height) {
            top.place(0, 0)
            // 桌面列表始终在终点上排版，窗口居中时 (width - full) 必为偶数。
            content?.placeWithLayer((width - full) / 2, bodyTop) {
                if (!anchorBody) scaleX = width.toFloat() / full.coerceAtLeast(1)
            }
        }
    }
}

/** 标题行完全展开后有多高：标题行每次测量时写进来，下面的内容直接放到终点，不跟着标题行往下挪。 */
internal data class CardCopy(val main: String, val detail: String?)
internal val LocalCardCopy = androidx.compose.runtime.compositionLocalOf<CardCopy?> { null }

internal class CapsuleOpenedHeight { var px = 0 }

/**
 * 胶囊那一行：圆环 + 一句话 + 右边的小字（第几步 / 共几个）。
 * 展开时 [title] 从上面长出来当标题，右边露出收起箭头。
 */
@Composable
internal fun CapsuleHeader(
    ring: @Composable () -> Unit,
    text: String,
    trailing: String?,
    title: String?,
    attention: Boolean,
    progress: () -> Float,
    description: String,
    opened: CapsuleOpenedHeight,
    modifier: Modifier = Modifier,
    links: (@Composable () -> Unit)? = null,
    titleModifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = EtaTheme.colors
    val motion = EtaTheme.motion
    val card = LocalCardCopy.current
    // 展开后有了标题，这句话就退成说明；没有标题时它自己就是标题。
    val opening by remember(title) { derivedStateOf { title != null && progress() > 0.5f } }
    val ink by animateColorAsState(
        when {
            attention -> colors.attentionText
            opening -> colors.textSecondary
            else -> colors.textPrimary
        }, motion.inkIn(), label = "capsule_ink")
    Layout(
        contents = listOf(
            { Box(Modifier.size(CapsuleMetrics.RING_DP.dp), contentAlignment = Alignment.Center) { ring() } },
            {
                if (card != null) androidx.compose.foundation.layout.Column(titleModifier.pageText(),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
                    val lines = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.4f) 3 else 2
                    Text(card.main, color = if (attention) colors.attentionText else colors.textPrimary,
                        style = EtaTypography.headline, maxLines = lines, overflow = TextOverflow.Ellipsis)
                    if (card.detail != null) Text(card.detail, color = colors.textSecondary, style = EtaTypography.footnote,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else if (title != null) Text(title, modifier = titleModifier.pageText(), color = colors.textPrimary, style = EtaTypography.subhead,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            {
                AnimatedContent(
                    targetState = text,
                    transitionSpec = {
                        // 旧的先走、新的后到，两句话不叠在一起。
                        (slideInVertically(tween(motion.short, motion.micro, motion.standard)) { it / 3 } +
                            fadeIn(tween(motion.short, motion.micro, motion.standard))) togetherWith
                            (slideOutVertically(tween(motion.micro, easing = motion.accelerate)) { -it / 3 } +
                                fadeOut(tween(motion.micro, easing = motion.accelerate))) using
                            SizeTransform(clip = false) { _, _ -> motion.calm() }
                    },
                    label = "capsule_text",
                ) { shown ->
                    Text(shown, modifier = Modifier.pageText(), color = ink, style = EtaTypography.footnote, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            {
                if (trailing != null) Box(Modifier.pageText(shift = false)) {
                    EtaRollingNumber(trailing, color = if (attention) ink else colors.textSecondary,
                        timer = ':' in trailing, style = EtaTypography.tabular(EtaTypography.footnote))
                }
            },
            {
                Box(Modifier.graphicsLayer { alpha = motion.capsuleInk(CapsuleGrowth.height(progress())) }) {
                    if (links != null) links()
                    else Icon(EtaSymbols.KeyboardArrowUp, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                }
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
                role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    ) { (ringSlot, titleSlot, textSlot, tailSlot, arrowSlot), constraints ->
        // 不限宽就是在问「药丸要多宽」：只按收起时算。算进箭头的话，收起时宽度要追着变，会比高度慢半拍。
        val open = if (constraints.hasBoundedWidth) progress().coerceIn(0f, 1f) else 0f
        val loose = Constraints()
        val ringPlaced = ringSlot.first().measure(loose)
        val tail = tailSlot.firstOrNull()?.measure(loose)
        val arrow = arrowSlot.first().measure(loose)
        val inset = CapsuleMetrics.RING_INSET_DP.dp.toPx()
        val start = lerp(inset, 16.dp.toPx(), open).roundToInt()
        val end = lerp(14.dp.toPx(), 16.dp.toPx(), open).roundToInt()
        val gap = lerp(8.dp.toPx(), 12.dp.toPx(), open).roundToInt()
        val arrowWidth = ((arrow.width + 6.dp.toPx()) * CapsuleGrowth.width(open)).roundToInt()
        val tailWidth = tail?.let { it.width + 10.dp.roundToPx() } ?: 0
        val left = start + ringPlaced.width + gap
        val taken = left + tailWidth + arrowWidth + end
        val room = if (constraints.hasBoundedWidth) (constraints.maxWidth - taken).coerceAtLeast(0) else Constraints.Infinity
        val line = textSlot.first().measure(Constraints(maxWidth = room))
        val headRoom = if (card != null && constraints.hasBoundedWidth)
            (constraints.maxWidth - 32.dp.roundToPx() - arrow.width).coerceAtLeast(0) else room
        val head = titleSlot.firstOrNull()?.measure(Constraints(maxWidth = headRoom))
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else taken + line.width
        val growth = CapsuleGrowth.height(open)
        val rise = motion.capsuleLineDown(growth)
        val headHeight = ((head?.height ?: 0) * rise).roundToInt()
        val block = headHeight + line.height
        val minimum = CapsuleMetrics.headerHeightDp(fontScale).dp.toPx()
        fun heightAt(open: Float, block: Int) = maxOf(lerp(minimum, minimum + 8.dp.toPx(), open), block + 2 * inset * open).roundToInt()
        if (card != null && head != null) {
            opened.px = maxOf(arrow.height, head.height) + 24.dp.roundToPx()
            val height = lerp(minimum.roundToInt(), opened.px, rise)
            // 原文留到标题接手前，不能在胶囊还没展开时就只剩一条进度。
            val faded = CapsuleGrowth.headerOpacity(growth, expanded = false)
            return@Layout layout(width, height) {
                if (faded > 0f) {
                    ringPlaced.placeWithLayer(start, (height - ringPlaced.height) / 2) { alpha = faded }
                    line.placeWithLayer(left, (height - line.height) / 2) { alpha = faded }
                    tail?.placeWithLayer(width - end - tail.width, (height - tail.height) / 2) { alpha = faded }
                }
                val shown = CapsuleGrowth.headerOpacity(growth, expanded = true)
                if (shown > 0f) {
                    head.placeWithLayer(16.dp.roundToPx(), (height - head.height) / 2) { alpha = shown }
                }
                if (motion.capsuleInk(growth) > 0f) arrow.place(width - end - arrow.width, (height - arrow.height) / 2)
            }
        }
        val height = heightAt(rise, block)
        opened.px = heightAt(1f, (head?.height ?: 0) + line.height)
        layout(width, height) {
            ringPlaced.place(start, (height - ringPlaced.height) / 2)
            // 说明那行前半程就让到终点，标题再在它上面浮现：两行字任何一刻都不叠在一起。
            val headTop = (opened.px - (head?.height ?: 0) - line.height) / 2
            head?.placeWithLayer(left, headTop) { alpha = motion.capsuleInk(CapsuleGrowth.height(progress())) }
            line.place(left, lerp((minimum - line.height) / 2, (headTop + (head?.height ?: 0)).toFloat(), rise).roundToInt())
            tail?.place(width - end - arrowWidth - tail.width, (height - tail.height) / 2)
            if (motion.capsuleInk(CapsuleGrowth.height(open)) > 0f) arrow.place(width - end - arrow.width, (height - arrow.height) / 2)
        }
    }
}

/**
 * 圆环。[fraction] 有值时按步数画一段（换步时平滑地走过去），没有时转圈；中间是「谁在干活」的小图标。
 * 暂停、出错、等你处理这些状态直接用状态图标，不再套圈。
 */
@Composable
internal fun CapsuleRing(status: TaskVisualStatus, fraction: Float?, glyph: Painter) {
    CapsuleRing(status, fraction, glyph, moving = true)
}

@Composable
internal fun CapsuleRing(status: TaskVisualStatus, fraction: Float?, glyph: Painter, moving: Boolean) {
    val colors = EtaTheme.colors
    val lastFraction = remember { androidx.compose.runtime.mutableFloatStateOf(.74f) }
    if (status == TaskVisualStatus.Running) {
        androidx.compose.runtime.SideEffect { lastFraction.floatValue = fraction?.coerceIn(.03f, 1f) ?: .74f }
    }
    if (status == TaskVisualStatus.Success || status == TaskVisualStatus.Failed) {
        val motion = EtaTheme.motion
        val success = status == TaskVisualStatus.Success
        val arc = remember(status) { Animatable(if (motion.reduceMotion && success) 1f else lastFraction.floatValue) }
        val mark = remember(status) { Animatable(if (motion.reduceMotion) 1f else 0f) }
        LaunchedEffect(status, motion) {
            if (motion.reduceMotion) {
                if (success) arc.snapTo(1f)
                mark.snapTo(1f)
                return@LaunchedEffect
            }
            if (success) {
                kotlinx.coroutines.delay(motion.micro.toLong())
                arc.animateTo(1f, motion.inkIn())
            }
            mark.animateTo(1f, tween(motion.alertExit, easing = motion.standard))
        }
        val tint = if (success) colors.textPrimary else colors.danger
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val p = mark.value.coerceIn(0f, 1f)
            val stroke = 1.8.dp.toPx()
            val box = Size(size.width - stroke, size.height - stroke)
            drawArc(tint, -90f, 360f * arc.value, false, Offset(stroke / 2, stroke / 2), box,
                alpha = if (success) 1f - p else 1f - .68f * p, style = Stroke(stroke, cap = StrokeCap.Round))
            if (p > 0f) {
                val angle = (arc.value + 1f) * PI - PI / 2
                val origin = if (success) center else center + Offset(kotlin.math.cos(angle).toFloat(),
                    sin(angle).toFloat()) * (.44f * size.minDimension * (1f - p))
                val scale = if (success) .90f + .10f * p + .12f * sin(PI * p).toFloat() else p
                fun point(x: Float, y: Float) = origin + Offset(size.width * x, size.height * y) * scale
                if (success) {
                    val start = point(-.29f, 0f)
                    val joint = point(-.085f, .2f)
                    val end = point(.3f, -.2f)
                    drawLine(tint, start, start + (joint - start) * (p * 3).coerceAtMost(1f), stroke, StrokeCap.Round)
                    if (p > 1f / 3) drawLine(tint, joint, joint + (end - joint) * ((3 * p - 1) / 2), stroke, StrokeCap.Round)
                } else {
                    drawLine(tint, point(0f, -.27f), point(0f, -.27f + .34f * p), stroke, StrokeCap.Round)
                    if (p > .65f) drawCircle(tint, stroke * .62f, point(0f, .25f))
                }
            }
        }
        return
    }
    if (status != TaskVisualStatus.Running) {
        StatusRing(status, Modifier.semantics { }, size = 18.dp, contentDescription = null)
        return
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (fraction == null) {
            StatusRing(TaskVisualStatus.Running, size = CapsuleMetrics.RING_DP.dp, visible = moving, contentDescription = null, clocked = true)
        } else {
            StepRing(fraction, moving)
        }
        Icon(glyph, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(11.dp))
    }
}

/**
 * 有步数时：走过的一段是实的，换步时平滑地走过去；一道柔光沿着走过的这段从头滑到尾，到头淡掉，隔一会儿再来一次，
 * 看得出还在做。每一帧只重画，不重组。
 */
@Composable
private fun StepRing(fraction: Float, moving: Boolean) {
    val colors = EtaTheme.colors
    val motion = EtaTheme.motion
    val swept = animateFloatAsState(fraction.coerceIn(0f, 1f), motion.morph(), label = "capsule_steps")
    val glide = if (!moving || motion.reduceMotion || !overlayStarted()) null else rememberInfiniteTransition(label = "capsule_glide").animateFloat(0f, 1f,
        infiniteRepeatable(tween(motion.ringBreathMillis, easing = LinearEasing), initialStartOffset = clockOffset(motion.ringBreathMillis)), label = "capsule_glide")
    val track = colors.textPrimary.copy(alpha = 0.12f)
    val aurora = colors.aurora
    // 浅色底上用浅橘：纯白会和背景混在一起，看着像断了一截。
    val shine = if (colors.isDark) Color.White.copy(alpha = 0.85f) else aurora.honey
    Box(Modifier.fillMaxSize().drawWithCache {
        val width = 2.dp.toPx()
        val round = Stroke(width, cap = StrokeCap.Round)
        val box = Size(size.width - width, size.height - width)
        val origin = Offset(width / 2, width / 2)
        val done = Brush.sweepGradient(0f to aurora.rose, 0.75f to aurora.peach, 1f to aurora.rose)
        // 柔光以 180 度为中心，两边淡出去。
        val half = GLIDE_DEGREES / 2
        val light = Brush.sweepGradient(0f to shine.copy(alpha = 0f), (180f - half) / 360f to shine.copy(alpha = 0f),
            0.5f to shine, (180f + half) / 360f to shine.copy(alpha = 0f), 1f to shine.copy(alpha = 0f))
        onDrawBehind {
            // 刚开始也露出一小点，看得出从哪走起。
            val end = (360f * swept.value).coerceIn(8f, 360f)
            drawArc(track, 0f, 360f, false, origin, box, style = Stroke(width))
            rotate(-90f) { drawArc(done, 0f, end, false, origin, box, style = round) }
            // 前七成时间滑过去，后面三成歇着。
            val at = glide?.value?.div(0.7f)?.takeIf { it < 1f } ?: return@onDrawBehind
            val eased = at * at * (3 - 2 * at)
            val middle = eased * end
            val from = (middle - half).coerceAtLeast(0f)
            val to = (middle + half).coerceAtMost(end)
            if (to > from) rotate(middle - 180f - 90f) {
                drawArc(light, from - middle + 180f, to - from, false, origin, box, alpha = sin(at * PI).toFloat(), style = Stroke(width))
            }
        }
    })
}

@Composable
internal fun overlayStarted(): Boolean =
    LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.STARTED)

private const val GLIDE_DEGREES = 90f

/** 出现：先是一个小圆点从上面落下来，再向右展开。返回（展开成药丸的进度，落下的进度）。 */
@Composable
internal fun rememberCapsuleBirth(): Pair<Animatable<Float, *>, Animatable<Float, *>> {
    val motion = EtaTheme.motion
    val card = LocalCapsulePart.current == CapsulePart.Card
    val grow = remember { Animatable(if (motion.reduceMotion || card) 1f else 0f) }
    val drop = remember { Animatable(if (card) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (motion.reduceMotion) drop.animateTo(1f, motion.inkIn())
        else drop.animateTo(1f, motion.calm())
    }
    LaunchedEffect(Unit) {
        if (!motion.reduceMotion) {
            kotlinx.coroutines.delay(motion.micro.toLong())
            grow.animateTo(1f, motion.morph())
        }
    }
    return grow to drop
}

/** 落下：缩着、略高一点进来，落定时不回弹。 */
@Composable
internal fun Modifier.capsuleDrop(drop: () -> Float): Modifier {
    val still = EtaTheme.motion.reduceMotion
    return graphicsLayer {
        val p = drop()
        alpha = (p * 2f).coerceIn(0f, 1f)
        if (!still) {
            translationY = -20.dp.toPx() * (1f - p)
            scaleX = lerp(0.6f, 1f, p)
            scaleY = lerp(0.6f, 1f, p)
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
        }
    }
}


// 这里只是无新进度的业务超时，不改变任务生命周期。
private const val INACTIVE_AFTER_MS = 30_000L

@Composable
internal fun rememberIdleCapsule(enabled: Boolean, identity: Any?, progress: Any?): Boolean {
    val quiet = remember(identity) { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(enabled, identity, progress) {
        quiet.value = false
        if (enabled) {
            kotlinx.coroutines.delay(INACTIVE_AFTER_MS)
            quiet.value = true
        }
    }
    return quiet.value
}
