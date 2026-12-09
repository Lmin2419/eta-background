package io.github.mangi.eta.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 23 号第 19.3 节：同一分组里要么每行都有图标块，要么都没有，文字左边缘和分隔线缩进才对得齐。
 * 设置首页每一行（`put(R.string.…) { … }`）都要带图标：直接写 `startAction`，或调用自带图标的封装。
 */
class SettingsIconConsistencyTest {
    @Test fun everySettingsHomeRowHasAnIcon() {
        val main = File("src/main/kotlin")
        val sources = main.walkTopDown().filter { it.extension == "kt" }.associateWith { it.readText() }
        // 自带图标的封装：函数体里画了 EtaPreferenceIcon。
        val iconWrappers = sources.values.flatMap { source ->
            Regex("""(?m)^(?:internal |private )?fun (\w+)\(""").findAll(source).mapNotNull { match ->
                val body = source.substring(match.range.last, source.indexOf("\n}\n", match.range.last).let { if (it < 0) source.length else it })
                match.groupValues[1].takeIf { "EtaPreferenceIcon" in body }
            }.toList()
        }.toSet()
        val screen = sources.entries.first { it.key.name == "SettingsScreen.kt" }.value
        val starts = Regex("""\n\s*put\(R\.string\.(\w+)\)""").findAll(screen).toList()
        val missing = starts.mapIndexedNotNull { index, match ->
            val end = starts.getOrNull(index + 1)?.range?.first ?: screen.indexOf("settingGroup(", match.range.last).let { if (it < 0) screen.length else it }
            val block = screen.substring(match.range.last, minOf(end, screen.indexOf("settingGroup(", match.range.last).takeIf { it > 0 } ?: end))
            val hasIcon = "startAction" in block || iconWrappers.any { Regex("""\b$it\(""").containsMatchIn(block) }
            match.groupValues[1].takeUnless { hasIcon }
        }
        assertTrue("设置首页这些行没有图标块：$missing", missing.isEmpty())
    }
}
