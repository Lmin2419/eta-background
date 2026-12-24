package io.github.mangi.eta.data.db

import java.io.File
import org.junit.Test

class UiBlockingGuardTest {
    @Test fun noUiBlockingBridge() {
        val ui = File("src/main/kotlin/io/github/mangi/eta/ui")
        check(ui.isDirectory)
        val call = Regex("""\brunBlocking\s*[({]""")
        val bad = ui.walkTopDown().filter { it.extension == "kt" && call.containsMatchIn(it.readText()) }.toList()
        check(bad.isEmpty()) { bad.joinToString() }
    }
}
