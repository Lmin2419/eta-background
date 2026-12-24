package io.github.mangi.eta.ui.theme

import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadiusScale37Test {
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
            literal.findAll(file.readText()).forEach {
                problems += "${file.name} ${it.value}"
            }
        }
        assertTrue(problems.joinToString(), problems.isEmpty())
        assertTrue(literal.containsMatchIn("RoundedCornerShape(topStart = 22.dp)"))
    }
}
