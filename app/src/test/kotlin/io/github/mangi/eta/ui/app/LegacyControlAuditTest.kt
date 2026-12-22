package io.github.mangi.eta.ui.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyControlAuditTest {
    @Test fun productUsesRoundedSymbolsAndCurrentSelectionControls() {
        val root = File("src/main")
        assertTrue(root.isDirectory)
        val retired = listOf("EtaChoiceChip", "EtaRadioButtonPreference", "EtaCheckboxPreference",
            "EtaWindowSpinnerPreference", "DatePickerDialog", "RadioButton(", "import androidx.compose.material.icons",
            "PressFeedbackType.Sink", "import top.yukonga.miuix.kmp.icon.")
        val hits = root.walkTopDown().filter { it.extension in setOf("kt", "java") }.flatMap { file ->
            val source = file.readText()
            retired.filter { it in source }.map { "${file.relativeTo(root)}: $it" }
        }.toList()
        assertTrue(hits.joinToString("\n"), hits.isEmpty())
    }

    /** 23 号第 16 节第 9 条：实心填充用主色；正文色只能带透明度做按压或选中底（黑底胶囊已作废）。 */
    @Test fun noOpaqueTextColorFills() {
        val root = File("src/main/kotlin")
        val fill = Regex("""\.background\(([^()]|\([^()]*\))*colors\.textPrimary(?!\.copy)""")
        val hits = root.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            file.readLines().withIndex().filter { (_, line) -> fill.containsMatchIn(line) }
                .map { (index, line) -> "${file.relativeTo(root)}:${index + 1}: ${line.trim()}" }
        }.toList()
        assertTrue(hits.joinToString("\n"), hits.isEmpty())
    }

    /** 每次重画都新建一条数据流会让监听一直重启，偶尔漏掉更新（存上了、页面还显示旧值）：流要先 remember。 */
    @Test fun repositoryFlowsAreRememberedBeforeCollecting() {
        val root = File("src/main/kotlin")
        val unremembered = Regex("""by \w+Repository\.\w+Flow\(\)\s*\.collectAsState""")
        val hits = root.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            unremembered.findAll(file.readText()).map { "${file.relativeTo(root)}: ${it.value}" }
        }.toList()
        assertTrue(hits.joinToString("\n"), hits.isEmpty())
    }
}
