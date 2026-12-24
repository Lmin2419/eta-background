package io.github.mangi.eta.ui.theme

import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadiusScale37Test {
    // Frozen until other worktrees are integrated. A new literal in a listed file also fails.
    private val legacy = mapOf(
        "AgentOverlayContent.kt" to listOf("24.dp"),
        "EtaPreviewWindow.kt" to listOf("16.dp", "16.dp"),
        "PreviewTypingBar.kt" to listOf("24.dp"),
        "EtaSpeechFeedback.kt" to listOf("12.dp"),
        "ChatHubTab.kt" to listOf("24.dp", "18.dp"),
        "HubBarEditor.kt" to listOf("18.dp", "14.dp"),
        "OnboardingScreen.kt" to listOf("20.dp"),
        "ProjectsHubTab.kt" to listOf("18.dp", "16.dp", "12.dp"),
        "ThemeHubActions.kt" to listOf("24.dp"),
        "AgentChatFileAttachments.kt" to listOf("16.dp"),
        "AgentChatQueueStrip.kt" to listOf("8.dp", "6.dp"),
        "AgentToolActivity.kt" to listOf("10.dp", "10.dp"),
        "AgentWorkProcess.kt" to listOf("8.dp", "8.dp"),
        "ChatComposerSurface.kt" to listOf("28.dp"),
        "ChatMessageItem.kt" to listOf("8.dp", "10.dp", "10.dp", "10.dp", "10.dp", "10.dp"),
        "ChatStatsPopover.kt" to listOf("6.dp"),
        "ConversationPanePanel.kt" to listOf("16.dp", "16.dp"),
        "EtaContextMenu.kt" to listOf("16.dp"),
        "EtaGlassWindow.kt" to listOf("36.dp"),
        "EtaOverlay.kt" to listOf("24.dp"),
        "GeneratedImageMessageCard.kt" to listOf("18.dp", "12.dp", "16.dp", "14.dp"),
        "ListLift.kt" to listOf("12.dp"),
        "MessageSelection.kt" to listOf("28.dp"),
        "MessageSourcesSheet.kt" to listOf("16.dp"),
        "SubagentActivitySheet.kt" to listOf("10.dp", "8.dp"),
        "EtaCouiOverlays.kt" to listOf("14.dp"),
        "MarkdownContent.kt" to listOf("12.dp", "8.dp"),
    )
    private val literal = Regex("""\bRoundedCornerShape\s*\(\s*(?:\w+\s*=\s*)?(\d+(?:\.\d+)?\.dp)\b""")

    @Test fun innerCornerCentresStayAligned() {
        with(EtaShapes) {
            assertEquals(md, insetRadius(xl, md))
            assertEquals(sm, insetRadius(lg, sm))
            assertEquals(0.dp, insetRadius(xs, xl))
            assertEquals(xs, insetRadius(xs, (-1).dp))
        }
    }

    @Test fun fiveStepsAndNoNewFixedRadii() {
        assertEquals(listOf(6, 10, 14, 20, 28).map { it.dp },
            listOf(EtaShapes.xs, EtaShapes.sm, EtaShapes.md, EtaShapes.lg, EtaShapes.xl))
        val directory = File("src/main/kotlin/io/github/mangi/eta")
        assertTrue(directory.isDirectory)
        val problems = mutableListOf<String>()
        directory.walk().filter { it.extension == "kt" && it.name != "EtaShapes.kt" }.forEach { file ->
            val allowed = legacy[file.name].orEmpty().toMutableList()
            literal.findAll(file.readText()).forEach {
                if (!allowed.remove(it.groupValues[1])) problems += "${file.name} ${it.value}"
            }
        }
        assertTrue(problems.joinToString(), problems.isEmpty())
        assertTrue(literal.containsMatchIn("RoundedCornerShape(topStart = 22.dp)"))
    }
}
