package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.theme.EtaArtworkColors
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlin.math.PI
import kotlin.math.sin

/*
 * PANG 的爪印，与桌面图标同一套几何（etax/design/brand/pangxiaopang-icon.svg）：
 * 掌心肉垫 + 四颗脚趾，设计坐标 320×320（原点在 96,96）。这里用 Canvas 画，
 * 让每颗脚趾能单独动——「思考中」依次按下、首页依次冒出、下拉刷新随手指逐颗出现。
 * 动画值只在绘制阶段读取，不触发重组。
 */

private const val PawBox = 320f
private const val PawOrigin = 96f
private val PadPath: Path = PathParser().parsePathString(
    "M256,268 C306,268 350,302 367,344 C381,380 364,414 334,414 C316,414 306,406 290,406 " +
        "C276,406 268,414 256,414 C244,414 236,406 222,406 C206,406 196,414 178,414 " +
        "C148,414 131,380 145,344 C162,302 206,268 256,268 Z",
).toPath()
private val Toes = listOf(Triple(158f, 230f, -20f), Triple(218f, 172f, -7f), Triple(294f, 172f, 7f), Triple(354f, 230f, 20f))

/** 每颗脚趾（0..3）与掌心的状态：[appear] 0→1 冒出来，[press] 0→1 按下去。 */
internal class PawPose(
    val appear: (Int) -> Float = { 1f },
    val press: (Int) -> Float = { 0f },
    val padAppear: () -> Float = { 1f },
)

private fun DrawScope.drawPaw(pose: PawPose) {
    val s = size.minDimension / PawBox
    // 爪印的视觉中心比几何中心略低，往上提一点让它在圆框里居中。
    translate(left = (size.width - PawBox * s) / 2f, top = (size.height - PawBox * s) / 2f - 14f * s) {
        scale(s, s, pivot = Offset.Zero) {
            translate(-PawOrigin, -PawOrigin) { drawPawShape(pose) }
        }
    }
}

/** 一只爪印，画在设计坐标里（掌心底边中点 256,414）。 */
private fun DrawScope.drawPawShape(pose: PawPose) {
    // 扁平：整只爪印一个纯色，不画渐变和高光（2026121001 起，和桌面图标一致）。
    val fill = EtaArtworkColors.Paw
    val pad = pose.padAppear().coerceIn(0f, 1.2f)
    if (pad > 0.01f) {
        val maxPress = (0..3).maxOf { pose.press(it) }
        val squash = 1f - 0.04f * maxPress
        scale(pad * (2f - squash), pad * squash, pivot = Offset(256f, 414f)) {
            drawPath(PadPath, fill)
        }
    }
    Toes.forEachIndexed { i, (cx, cy, deg) ->
        val a = pose.appear(i).coerceIn(0f, 1.25f)
        if (a <= 0.01f) return@forEachIndexed
        val p = pose.press(i).coerceIn(0f, 1f)
        translate(top = 12f * p) {
            scale(a * (1f - 0.1f * p), pivot = Offset(cx, cy)) {
                rotate(deg, pivot = Offset(cx, cy)) {
                    drawOval(fill, topLeft = Offset(cx - 37f, cy - 45f), size = Size(74f, 90f))
                }
            }
        }
    }
}

/*
 * 两个脚印（2026121801 起的品牌标记）：和桌面图标同一组参数（etax/design/brand/pang-glyph.svg）。
 * 每只以 (256,290) 为中心缩放、转 22°，再移到 (x,y)；整组外框 99.5..408.3 × 83.8..412，中心 (253.9,247.9)。
 */
private data class PawPlacement(val x: Float, val y: Float, val scale: Float)
private val TwoPaws = listOf(PawPlacement(190f, 318f, 0.64f), PawPlacement(322f, 178f, 0.56f))
private const val TwoPawsRotation = 22f
private val TwoPawsCenter = Offset(253.9f, 247.9f)
private const val TwoPawsExtent = 328.2f

internal fun DrawScope.drawTwoPaws(near: PawPose, far: PawPose) {
    val s = size.minDimension / TwoPawsExtent
    translate(left = size.width / 2f - TwoPawsCenter.x * s, top = size.height / 2f - TwoPawsCenter.y * s) {
        scale(s, s, pivot = Offset.Zero) {
            TwoPaws.zip(listOf(near, far)).forEach { (at, pose) ->
                translate(left = at.x - 256f, top = at.y - 290f) {
                    rotate(TwoPawsRotation, pivot = Offset(256f, 290f)) {
                        scale(at.scale, at.scale, pivot = Offset(256f, 290f)) { drawPawShape(pose) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EtaPaw(pose: PawPose, modifier: Modifier = Modifier) {
    Canvas(modifier) { drawPaw(pose) }
}

/** 两只脚印共用原图的掌心、脚趾和颜色，姿势只改落点与朝向。 */
internal enum class PawMood { Rest, Listening, Thinking, Working, Done, Blocked }

private data class PawStep(val x: Float, val y: Float, val angle: Float)

private fun PawMood.step(far: Boolean): PawStep = when (this) {
    PawMood.Rest -> if (far) PawStep(322f, 178f, 22f) else PawStep(190f, 318f, 22f)
    PawMood.Listening -> if (far) PawStep(345f, 215f, -12f) else PawStep(167f, 286f, 20f)
    PawMood.Thinking -> if (far) PawStep(345f, 210f, -35f) else PawStep(166f, 305f, 10f)
    PawMood.Working -> if (far) PawStep(341f, 188f, 57f) else PawStep(174f, 302f, 49f)
    PawMood.Done -> if (far) PawStep(346f, 245f, 23f) else PawStep(160f, 245f, -23f)
    PawMood.Blocked -> if (far) PawStep(345f, 275f, 83f) else PawStep(162f, 255f, -83f)
}

private val StepConverter = androidx.compose.animation.core.TwoWayConverter<PawStep, androidx.compose.animation.core.AnimationVector3D>(
    { androidx.compose.animation.core.AnimationVector3D(it.x, it.y, it.angle) },
    { PawStep(it.v1, it.v2, it.v3) },
)

private fun PawMood.cycle(phase: Float, far: Boolean): Float {
    val delay = if (!far) 0f else when (this) {
        PawMood.Listening -> .1f
        PawMood.Thinking -> .28f
        else -> .5f
    }
    val time = (phase - delay + 1f) % 1f
    val duration = if (this == PawMood.Listening) .65f else .42f
    if (time > duration) return 0f
    val wave = sin(time / duration * PI).toFloat()
    return wave * wave
}

private fun DrawScope.footstep(step: PawStep, far: Boolean, mood: PawMood, phase: Float, paw: PawPose) {
    val motion = mood.cycle(phase, far)
    val rise = when (mood) {
        PawMood.Listening -> 22f
        PawMood.Thinking -> 14f
        PawMood.Working -> 28f
        else -> 0f
    } * motion
    val turn = when (mood) {
        PawMood.Listening -> if (far) -8f else 8f
        PawMood.Thinking -> if (far) 14f else -14f
        PawMood.Working -> 6f
        else -> 0f
    } * motion
    val center = Offset(256f, 290f)
    val factor = TwoPaws[if (far) 1 else 0].scale
    translate(step.x - center.x, step.y - center.y - rise) {
        rotate(step.angle + turn, center) {
            scale(factor, factor, center) { drawPawShape(paw) }
        }
    }
}

// 同一窗口同时出现多个等待位置时，只让第一对循环。弱键与值均不持有窗口。
private val walkers = java.util.WeakHashMap<android.view.View, androidx.compose.runtime.snapshots.SnapshotStateList<Any>>()

@Composable
internal fun EtaPawPair(
    mood: PawMood,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    animate: Boolean = true,
) {
    val motion = EtaTheme.motion
    val view = androidx.compose.ui.platform.LocalView.current.rootView
    val queue = remember(view) { walkers.getOrPut(view) { androidx.compose.runtime.mutableStateListOf() } }
    val token = remember { Any() }
    val running = animate && !motion.reduceMotion &&
        (mood == PawMood.Thinking || mood == PawMood.Working || mood == PawMood.Listening)
    androidx.compose.runtime.DisposableEffect(queue, running) {
        if (running) queue.add(token)
        onDispose { queue.remove(token) }
    }
    val phase = if (running && queue.firstOrNull() === token) rememberInfiniteTransition(label = "paw_pair")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(motion.pawPeriod, easing = LinearEasing)), label = "step") else null
    val near = androidx.compose.animation.core.animateValueAsState(mood.step(false), StepConverter,
        animationSpec = motion.calm(), label = "paw_near")
    val far = androidx.compose.animation.core.animateValueAsState(mood.step(true), StepConverter,
        animationSpec = motion.calm(), label = "paw_far")
    val paw = remember { PawPose() }
    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension / 420f
        val p = phase?.value ?: 0f
        translate(this.size.width / 2f - TwoPawsCenter.x * unit, this.size.height / 2f - TwoPawsCenter.y * unit) {
            scale(unit, unit, Offset.Zero) {
                footstep(near.value, false, mood, p, paw)
                footstep(far.value, true, mood, p, paw)
            }
        }
    }
}

@Composable
internal fun EtaThinkingMark(modifier: Modifier = Modifier, size: Dp = 18.dp) =
    EtaPawPair(PawMood.Thinking, modifier, size)

@Composable
internal fun EtaPawArrival(modifier: Modifier = Modifier, size: Dp = 60.dp) {
    val name = androidx.compose.ui.res.stringResource(io.github.mangi.eta.R.string.app_name)
    EtaPawPair(PawMood.Rest, modifier.semantics { contentDescription = name }, size)
}
