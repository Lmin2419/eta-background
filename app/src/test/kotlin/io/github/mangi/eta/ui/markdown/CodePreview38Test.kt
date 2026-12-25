package io.github.mangi.eta.ui.markdown

import io.github.mangi.eta.ui.theme.darkEtaColors
import io.github.mangi.eta.ui.theme.lightEtaColors
import org.junit.Assert.*
import org.junit.Test

class CodePreview38Test {
    @Test fun foldOnlyAfterTwentyAndKeepTheSourceIntact() {
        val twenty = (1..20).joinToString("\n") { "    val n = $it // count" }
        assertEquals(twenty.length, codePreviewEnd(twenty))
        val source = twenty + "\n" + """    println("// quoted")"""
        assertEquals(twenty, source.take(codePreviewEnd(source)))
        for (palette in listOf(lightEtaColors(), darkEtaColors())) {
            val painted = codeInk(source, "kotlin", palette)
            assertEquals(source, painted.text)
            assertEquals(61, painted.spanStyles.size)
            assertEquals(palette.successText, painted.spanStyles.last().item.color)
        }
    }

    @Test fun largeFileFallsBackToReadablePlainText() {
        val source = "def f(): pass\n".repeat(3000)
        assertTrue(codeInk(source, "python", darkEtaColors()).spanStyles.isEmpty())
        assertEquals(20, source.take(codePreviewEnd(source)).lines().size)
    }
}
