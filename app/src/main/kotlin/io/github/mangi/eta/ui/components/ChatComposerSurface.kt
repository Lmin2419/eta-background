package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.layout.rememberFloatingBottomBarInsets
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.etaElevation

/** 输入卡的圆角：单行时正好是一枚胶囊，里面的圆钮和它同心（28 = 8 边距 + 20 半径）。 */
private val ComposerCardShape = RoundedCornerShape(28.dp)

/**
 * 首页和对话页的输入卡是同一块（34 号第 3 节）：实色浮起的底、一根细边、一层很淡的投影。
 * 加号、文字、圆钮都放在里面，外面不再散着别的控件。
 */
@Composable
internal fun Modifier.composerCard(): Modifier {
    val colors = EtaTheme.colors
    return etaElevation(EtaElevation.E2, ComposerCardShape).clip(ComposerCardShape).background(colors.surfaceRaised)
        // 深色下 etaElevation 自己就是一根细边，不再叠第二根。
        .then(if (colors.isDark) Modifier else Modifier.border(0.5.dp, colors.outline, ComposerCardShape))
        .padding(4.dp)
}

/** The fade occupies layout space above every composer element, including task and queue strips. */
@Composable
internal fun ChatComposerSurface(
    showFade: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val canvas = EtaTheme.colors.canvas
    Column(
        modifier.fillMaxWidth().imePadding().drawWithCache {
            val fade = if (showFade) 24.dp.toPx().coerceAtMost(size.height) else 0f
            val brush = if (fade > 0f) Brush.verticalGradient(
                listOf(canvas.copy(alpha = 0f), canvas), startY = 0f, endY = fade,
            ) else null
            onDrawBehind {
                if (brush != null) drawRect(brush, size = Size(size.width, fade))
                drawRect(canvas, topLeft = Offset(0f, fade), size = Size(size.width, size.height - fade))
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showFade) Spacer(Modifier.height(24.dp))
        // 屏幕底部圆角较大时把输入胶囊抬离弧线，避免圆角裁掉胶囊两端。
        val bottomInsets = rememberFloatingBottomBarInsets(
            baseInsets = WindowInsets.navigationBars,
            fixedBottomPadding = 8.dp,
        )
        Column(
            Modifier.widthIn(max = 720.dp).fillMaxWidth().windowInsetsPadding(bottomInsets)
                .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
            content = content,
        )
    }
}
