package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.theme.EtaArtworkColors
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

/**
 * 「正在思考」：四颗脚趾从左到右依次轻轻按下，像猫在踩键盘，约 1.4 秒一轮；掌心随之微微一沉。
 * 减少动画时静止显示。
 */
@Composable
internal fun EtaThinkingMark(modifier: Modifier = Modifier, size: Dp = 18.dp) {
    val motion = EtaTheme.motion
    val phase: State<Float>? = if (motion.reduceMotion) null else rememberInfiniteTransition(label = "pawThinking")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(EtaTheme.motion.pawPeriod, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    val pose = remember(phase) {
        PawPose(press = { i ->
            val t = (phase?.value ?: 0f) - i * 0.14f
            if (t in 0f..0.28f) sin(PI * t / 0.28f).toFloat() else 0f
        })
    }
    EtaPaw(pose, modifier.size(size))
}

/**
 * 首页的两个脚印：左下那只先落（掌心先落，四颗脚趾依次带一点回弹地冒出来），右上那只跟上，
 * 和启动画面同一个节奏。减少动画时直接显示。
 */
@Composable
internal fun EtaPawArrival(modifier: Modifier = Modifier, size: Dp = 60.dp) {
    val motion = EtaTheme.motion
    val start = if (motion.reduceMotion) 1f else 0f
    val pads = remember { List(2) { Animatable(start) } }
    val toes = remember { List(2) { List(4) { Animatable(start) } } }
    LaunchedEffect(Unit) {
        if (motion.reduceMotion) return@LaunchedEffect
        pads.forEachIndexed { paw, pad ->
            launch {
                delay(paw * 330L)
                launch { pad.animateTo(1f, motion.pop()) }
                delay(110)
                toes[paw].forEachIndexed { i, toe -> launch { delay(i * 45L); toe.animateTo(1f, motion.pop()) } }
            }
        }
    }
    val near = remember { PawPose(appear = { toes[0][it].value }, padAppear = { pads[0].value }) }
    val far = remember { PawPose(appear = { toes[1][it].value }, padAppear = { pads[1].value }) }
    val name = androidx.compose.ui.res.stringResource(io.github.mangi.eta.R.string.app_name)
    Canvas(modifier.size(size).semantics { contentDescription = name }) { drawTwoPaws(near, far) }
}
