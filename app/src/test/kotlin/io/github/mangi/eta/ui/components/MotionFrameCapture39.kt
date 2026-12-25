package io.github.mangi.eta.ui.components

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import java.io.File

/**
 * The same logical test clock and raw bitmap per frame for every scene. Callers
 * supply actions on real application components, not interpolated geometry.
 */
internal fun Stage3TestPanel.captureMotion39(
    path: String,
    change: () -> Unit,
    frames: Int = 36,
    afterFrame: (Int) -> Unit = {},
) {
    val target = "motion39/$path"
    val labels = mutableListOf("frame\ttext\tleft\ttop\tright\tbottom")
    fun collect(index: Int) {
        capture("$target/" + index.toString().padStart(3, '0'))
        nodes().forEach { node ->
            val bounds = node.boundsInRoot
            val texts = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                listOfNotNull(node.config.getOrNull(SemanticsProperties.EditableText)?.text)
            for (text in texts.distinct()) {
                val label = text.replace('\t', ' ').replace('\n', ' ')
                labels += "$index\t$label\t${bounds.left}\t${bounds.top}\t${bounds.right}\t${bounds.bottom}"
            }
        }
    }
    collect(0)
    change()
    repeat(frames) { index ->
        advance()
        collect(index + 1)
        afterFrame(index + 1)
    }
    File("build/reports/eta-stage3/$target/labels.tsv").writeText(labels.joinToString("\n", postfix = "\n"))
}
