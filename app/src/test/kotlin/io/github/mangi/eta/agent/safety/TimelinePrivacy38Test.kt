package io.github.mangi.eta.agent.safety

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TimelinePrivacy38Test {
    @Test fun onlyExactCommonTargetsKeepTheirText() {
        for (tool in listOf("tap", "tap_element", "long_press", "long_press_element")) {
            fun detail(text: String, description: String = "") =
                ActionTimeline.describe(tool, JSONObject(), ActionTarget(text, description, "sample"))

            assertEquals("发送", detail("发送", "不应写入的描述"))
            assertEquals("Search", detail("", "Search"))
            assertEquals("", detail(" "))
            for (label in listOf("发送给示例甲", "测试会话", "123456", "Search sample", "示例🍋")) {
                val expected = "… ×${label.codePointCount(0, label.length)}"
                assertEquals(expected, detail(label))
                assertEquals(expected, detail("", label))
                val entry = TimelineEntry(1L, "c", tool, "sample", requireNotNull(detail(label)),
                    TimelineEntry.Outcome.PROTECTED, false)
                assertFalse(entry.toJson().toString().contains(label))
            }
        }
    }
}
