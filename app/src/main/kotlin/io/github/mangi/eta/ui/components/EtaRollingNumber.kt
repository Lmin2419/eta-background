package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

/** Count from the units column so that entering a new decade never restarts unchanged digits. */
@Composable
internal fun EtaRollingNumber(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = EtaTheme.type.body,
    color: Color = EtaTheme.colors.textPrimary,
    timer: Boolean = false,
) {
    val motion = EtaTheme.motion
    val tabular = style.copy(fontFeatureSettings = "tnum")
    if (timer || motion.reduceMotion || text.none(Char::isDigit)) {
        Text(text, modifier, style = tabular, color = color, maxLines = 1)
        return
    }
    val spoken = AnnotatedString(text)
    Row(modifier.clearAndSetSemantics { this.text = spoken }, verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { index, digit ->
            key(text.lastIndex - index) {
                if (!digit.isDigit()) {
                    Text(digit.toString(), style = tabular, color = color)
                } else {
                    var from by remember { mutableStateOf(digit) }
                    var to by remember { mutableStateOf(digit) }
                    val turn = remember { Animatable(1f) }
                    LaunchedEffect(digit) {
                        if (digit != to) {
                            if (turn.value >= .5f) from = to
                            to = digit
                            turn.snapTo(0f)
                            turn.animateTo(1f, motion.calm())
                            from = digit
                        }
                    }
                    RollingDigit(from, to, tabular, color) { turn.value }
                }
            }
        }
    }
}

@Composable
internal fun RollingDigit(from: Char, to: Char, style: TextStyle, color: Color, progress: () -> Float) {
    Box(Modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        if (from != to) {
            Text(from.toString(), Modifier.graphicsLayer { translationY = -size.height * progress() },
                style = style, color = color, maxLines = 1)
        }
        Text(to.toString(), Modifier.graphicsLayer {
            translationY = if (from == to) 0f else size.height * (1f - progress())
        }, style = style, color = color, maxLines = 1)
    }
}
