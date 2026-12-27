package io.github.mangi.eta.core.compat

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class BlurApi42Test {
    @Test fun noUnconditionalBackdropOnOldDevices() {
        val root = File("src/main/kotlin/io/github/mangi/eta")
        val calls = Regex("""\b(rememberLayerBackdrop|textureBlur|progressiveTextureBlur)\(""")
        val guard = Regex("""(isRuntimeShaderSupported\(\)|EtaCouiSupport\.|etaGlassBlurOn\(\))""")
        var visited = 0
        for (file in root.walkTopDown().filter { it.extension == "kt" }) {
            val code = file.readText()
            if (!code.contains("top.yukonga.miuix.kmp.blur.")) continue
            for (call in calls.findAll(code)) {
                val block = code.substring(0, call.range.first).substringAfterLast("fun ").takeLast(1200)
                assertTrue("Missing runtime gate in ${file.name} at ${call.range.first}", guard.containsMatchIn(block))
                visited++
            }
        }
        assertTrue("No blur calls inspected", visited > 0)
    }
}
