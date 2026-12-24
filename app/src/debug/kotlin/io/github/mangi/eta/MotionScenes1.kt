package io.github.mangi.eta

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.navigation.*
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaMotion
import top.yukonga.miuix.kmp.basic.Text

internal val motionScenes1 = listOf(
    Scene("conversation", EtaMotion.CalmDamping, EtaMotion.MorphStiffness) { progress ->
        val title = "本周进展"
        val delay = EtaTheme.motion.bodyDelayFraction
        BoxWithConstraints(Modifier.fillMaxSize().background(EtaTheme.colors.groupedCanvas)) {
            val width = constraints.maxWidth.toFloat()
            val height = constraints.maxHeight.toFloat()
            val source = Rect(width * .05f, height * .36f, width * .95f, height * .72f)
            Box(Modifier.fillMaxSize().graphicsLayer {
                rowFrame(source, progress())
            }.background(EtaTheme.colors.surfaceRaised, EtaTheme.shapes.radiusLg)) {
                Column(Modifier.fillMaxSize().graphicsLayer { alpha = rowBodyAlpha(progress(), delay) },
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(title, Modifier.padding(start = 52.dp, top = 40.dp),
                        style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary)
                    ChatMessageItem(UserMessageUi("question", "总结一下本周进展"), {}, {}, {}, false, showCopyAction = false)
                    ChatMessageItem(AgentMessageUi("answer", "已整理 3 项进展。\n周一，完成界面初稿。\n周三，核对配色。\n周五，完成联调。", renderMarkdown = false),
                        {}, {}, {}, false, showCopyAction = false)
                }
            }
            RowFlightTitle(title, source, progress)
            Text("3 项进展 · 周一到周五", Modifier.graphicsLayer {
                translationX = source.left + 16.dp.toPx()
                translationY = source.center.y + 14.dp.toPx()
                alpha = 1f - rowBodyAlpha(progress(), 0f)
            }, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
        }
    },
)
