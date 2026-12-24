package io.github.mangi.eta

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import io.github.mangi.eta.agent.runtime.RunPerformanceSummary
import io.github.mangi.eta.ui.markdown.*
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
    Scene("image") { p ->
        val resources = androidx.compose.ui.platform.LocalResources.current
        val bitmap = remember(resources) {
            val art = checkNotNull(androidx.core.content.res.ResourcesCompat.getDrawable(resources, R.drawable.ic_eta_mark, null))
            android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888).also {
                art.setBounds(0, 0, it.width, it.height)
                art.draw(android.graphics.Canvas(it))
            }.asImageBitmap()
        }
        HeroZoomableImageCanvas(bitmap, p, false, Rect(16f, 40f, 84f, 108f), 8f,
            true, {}, {}, "显示操作", {})
    },
    markdownScene("thought", "正在核对每周进展，按日期整理完成的工作。", MarkdownTone.Thinking),
    markdownScene("code", "```kotlin\nval days = listOf(1, 3, 5)\nprintln(days.size)\n```"),
    markdownScene("table", "| 日期 | 进展 |\n|---|---|\n| 周一 | 界面初稿 |\n| 周三 | 核对配色 |"),
    markdownScene("formula", "每周平均完成量\n\n$$\n\\frac{15}{5}=3\n$$"),
) + RunPerformanceSummary.Outcome.entries.map { outcome ->
    Scene("outcome-${outcome.key}", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { progress ->
        val summary = remember(outcome) {
            RunPerformanceSummary(2400, 0, 1800, 600, 0, 0, 1, 0, 2, 0, 0, 0, 0, 0, 0,
                emptyList(), outcome = outcome)
        }
        TaskCompletionCard(summary, AgentMessageUi("reply", "整理本周进展"), false, previewProgress = progress)
    }
}

private fun markdownScene(name: String, content: String, tone: MarkdownTone = MarkdownTone.Answer) =
    Scene(name, EtaMotion.CalmDamping, EtaMotion.MorphStiffness) { p ->
        val style = rememberMarkdownStyle(tone)
        val document = remember(content, style) { staticMarkdownDocumentCache.parse(content, style.inline) }
        val delay = EtaTheme.motion.bodyDelayFraction
        StaticMarkdown(content, tone, Modifier.fillMaxWidth().padding(16.dp).graphicsLayer {
            alpha = rowBodyAlpha(p(), delay)
        }, parsed = document)
    }
