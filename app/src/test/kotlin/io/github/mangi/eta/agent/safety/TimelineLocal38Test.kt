package io.github.mangi.eta.agent.safety

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TimelineLocal38Test {
    @Test fun privateLogRetainsButtonsButExportAndInputsDoNot() {
        val file = File.createTempFile("local-buttons", ".jsonl")
        try {
            ActionTimeline.useFileForTest(file)
            val gate = ActionSafetyGate("c", "r", { error("unused") })
            fun tap(text: String, desc: String = "", field: Boolean = false) =
                gate.record("tap_element", JSONObject(), false, ActionTarget(text, desc, "app", field), null)
            tap("", "添加设备")
            tap("123456")
            tap("hidden-input", field = true)
            tap("sensitive", "动态验证码")
            tap("PIN ３５ ７１")
            val rows = ActionTimeline.recent()
            assertEquals(listOf("", "", "", "", "添加设备"), rows.map { it.detail })
            assertEquals("… ×4", rows.last().toJson().getString("detail"))
            for (value in listOf("123456", "hidden-input", "sensitive", "３５")) {
                assertFalse(file.readText().contains(value))
            }
        } finally {
            ActionTimeline.useFileForTest(null)
            file.delete()
        }
    }
}
