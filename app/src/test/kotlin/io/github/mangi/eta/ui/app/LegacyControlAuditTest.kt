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
}
