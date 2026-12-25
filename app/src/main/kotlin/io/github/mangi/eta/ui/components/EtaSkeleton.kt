package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import top.yukonga.miuix.kmp.basic.Text
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.mangi.eta.ui.theme.EtaTheme

@Composable
internal fun EtaSkeleton(modifier: Modifier = Modifier, visible: Boolean = true, lines: Int = 3) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val view = LocalView.current
    var inViewport by remember { mutableStateOf(false) }
    val animate = visible && inViewport && lifecycle.isAtLeast(Lifecycle.State.STARTED) && !EtaTheme.motion.reduceMotion
    val pulse = if (animate) rememberInfiniteTransition(label = "skeleton").animateFloat(0.5f, 1f,
        infiniteRepeatable(tween(EtaTheme.motion.skeletonPulse), RepeatMode.Reverse), label = "skeletonOpacity") else null
    val color = EtaTheme.colors.textSecondary.copy(alpha = .18f)
    val lineCount = lines.coerceIn(1, 3)
    Box(modifier.fillMaxWidth().height((lineCount * 24).dp).onGloballyPositioned {
        val bounds = it.boundsInWindow()
        inViewport = bounds.width > 0 && bounds.height > 0 && bounds.right > 0 && bounds.bottom > 0 &&
            bounds.left < view.width && bounds.top < view.height
    }.drawWithContent {
        drawContent()
        listOf(0.92f, 0.72f, 0.5f).take(lineCount).forEachIndexed { index, fraction ->
            drawRoundRect(color, Offset(0f, index * 24.dp.toPx()), Size(size.width * fraction, 12.dp.toPx()),
                CornerRadius(6.dp.toPx()), alpha = pulse?.value ?: 1f)
        }
    })
}

/** 和内容复用同一个行容器、字号与字号缩放。只有需要留图标位的文件行向右缩进。 */
internal enum class LoadingLayout { Group, Files, Skills, Task, Document, Portrait }

@Composable
internal fun EtaListSkeleton(modifier: Modifier = Modifier, rows: Int = 4) {
    LoadingRows(modifier, rows, delayedInk())
}

@Composable
internal fun EtaListSkeleton(layout: LoadingLayout, modifier: Modifier = Modifier, rows: Int = 4) {
    ShapedPlaceholder(layout, modifier, rows, delayedInk())
}

@Composable
private fun delayedInk(): () -> Float {
    val motion = EtaTheme.motion
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(motion.reduceMotion) {
        kotlinx.coroutines.delay(motion.skeletonDelayMillis)
        pulse.animateTo(1f, motion.calm())
    }
    return { pulse.value }
}

@Composable
internal fun LoadingRows(modifier: Modifier, rows: Int, opacity: () -> Float) {
    ShapedPlaceholder(LoadingLayout.Group, modifier, rows, opacity)
}

@Composable
private fun ShapedPlaceholder(layout: LoadingLayout, modifier: Modifier, rows: Int, opacity: () -> Float) {
    val label = stringResource(R.string.list_loading)
    val loading = modifier.fillMaxWidth().graphicsLayer { alpha = opacity() }
        .clearAndSetSemantics { contentDescription = label }
    val count = rows.coerceIn(1, 8)
    val colors = EtaTheme.colors
    val type = EtaTheme.type
    val leading = layout == LoadingLayout.Files
    when (layout) {
        LoadingLayout.Portrait -> Box(loading.background(colors.surfaceSunken, EtaTheme.shapes.radiusLg))
        LoadingLayout.Document -> Column(loading.padding(horizontal = 16.dp, vertical = 14.dp)) {
            repeat(count) { index -> LoadingLine(type.body, if (index == count - 1) .55f else .9f) }
        }
        LoadingLayout.Task -> Column(loading) {
            repeat(count) {
                EtaCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    insideMargin = PaddingValues(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp)) {
                    Column(Modifier.heightIn(min = 44.dp), verticalArrangement = Arrangement.Center) {
                        LoadingLine(type.rowTitle, .42f)
                        Spacer(Modifier.height(2.dp))
                        LoadingLine(type.footnote, .62f)
                    }
                }
            }
        }
        else -> Column(loading) {
            repeat(count) { index ->
                EtaPreferenceGroupItem(isFirst = index == 0, isLast = index == count - 1, hasLeading = leading) {
                    EtaPreference(startAction = if (leading) {{
                        Box(Modifier.size(EtaPreferenceDefaults.IconSize).background(colors.surfaceSunken, EtaTheme.shapes.radiusSm))
                    }} else null) {
                        LoadingLine(type.rowTitle, .46f)
                        Spacer(Modifier.height(2.dp))
                        LoadingLine(if (layout == LoadingLayout.Skills) type.subhead else type.footnote, .72f)
                    }
                }
            }
        }
    }
}

/** 空格只参与字体测量，墨迹在行盒中央，跟真实文字一起变高。 */
@Composable
private fun LoadingLine(style: androidx.compose.ui.text.TextStyle, fraction: Float) {
    val color = EtaTheme.colors.textSecondary.copy(alpha = .16f)
    Text(" ", style = style, modifier = Modifier.fillMaxWidth(fraction).drawWithContent {
        val h = size.height / 2
        drawRoundRect(color, Offset(0f, h / 2), Size(size.width, h), CornerRadius(6.dp.toPx()))
    })
}
