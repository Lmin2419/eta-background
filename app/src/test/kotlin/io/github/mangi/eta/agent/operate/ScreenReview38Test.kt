package io.github.mangi.eta.agent.operate

import io.github.mangi.eta.agent.model.AgentModelClient
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject

class ScreenReview38Test {
    @Test fun keepsPositionAndTaskLocalAliasesWithoutCopyingText() {
        val view = JSONArray()
        for (word in listOf("18123456789", "验证码643111", "私聊正文", "私聊正文", "密码")) {
            view.put(JSONObject().put("text", word).put("password", word == "密码")
                .put("clickable", true).put("bounds", "[8,21][94,52]"))
        }
        val trace = ScreenReview()
        trace.decide(ScreenAct.Point(21, 32, "输入名字"), null, view)
        trace.called("tap")
        trace.result("NO_CHANGE", 48)
        val saved = trace.finish("NO_CHANGE", view, 62)
        for (word in listOf("18123456789", "643111", "私聊正文", "密码", "输入名字")) assertFalse(word in saved.toString())
        saved.put("detail", JSONObject().put("labels", JSONArray().put("私聊正文")))
            .put("private", "token-should-never-be-shared")
        assertFalse("私聊正文" in ReviewArchive.export(saved, false))
        assertTrue("私聊正文" in ReviewArchive.export(saved, true))
        assertFalse("token-should-never-be-shared" in ReviewArchive.export(saved, true))
        val step = saved.getJSONArray("steps").getJSONObject(0)
        assertEquals(48, step.getInt("ms"))
        val nodes = step.getJSONArray("nodes")
        assertEquals(4, nodes.length())
        assertEquals(nodes.getJSONObject(2).getString("text"), nodes.getJSONObject(3).getString("text"))
        assertEquals(21, nodes.getJSONObject(0).getJSONArray("box").getInt(1))
    }

    @Test fun exportsDecisionBeforeRecoveryAndOnlyOneTerminalResult() {
        val dir = java.nio.file.Files.createTempDirectory("recovery").toFile()
        val old = ReviewArchive.directory
        try {
            ReviewArchive.directory = dir
            for (event in listOf(Disturbance.Keyboard, Disturbance.Crash)) {
                val phone = ExamPhone(examCases.first(), event)
                val tools = AgentModelClient.ToolExecutor { call ->
                    if (call.name == "launch_app") AgentModelClient.ToolResult("""{"ok":false,"code":"APP_NOT_FOUND"}""")
                    else phone.execute(call)
                }
                var first = true
                val loop = ScreenLoop(tools, ask = { _, _, _ ->
                    if (first) {
                        first = false
                        """{"tap":2}"""
                    } else """{"done":"ready"}"""
                }, sleep = {})
                val args = """{"goal":"open section","execution_location":"background"}"""
                loop.execute(AgentModelClient.ToolCall("review", ScreenOperator.NAME, args))
                val file = ReviewArchive.recent().single()
                val task = JSONObject(ReviewArchive.export(JSONObject(file.readText()), false))
                val steps = task.getJSONArray("steps")
                // 键盘收起来以后直接接着点原来那一项，不再多问一次模型（2026122602）。
                assertEquals(if (event == Disturbance.Keyboard) 3 else 2, steps.length())
                val tap = steps.getJSONObject(0)
                val recovery = steps.getJSONObject(1)
                assertEquals("tap", tap.getString("decision"))
                assertEquals(2, tap.getInt("target"))
                assertEquals("SKIPPED", tap.getString("result"))
                if (event == Disturbance.Keyboard) {
                    assertEquals(0, tap.getJSONArray("calls").length())
                    assertEquals("back", recovery.getString("decision"))
                    assertEquals("press_key", recovery.getJSONArray("calls").getString(0))
                    assertEquals("tap", steps.getJSONObject(2).getString("decision"))
                    assertEquals(2, steps.getJSONObject(2).getInt("target"))
                    assertEquals("tap_element", steps.getJSONObject(2).getJSONArray("calls").getString(0))
                    assertEquals("DONE", task.getString("stop"))
                } else {
                    assertEquals("tap_element", tap.getJSONArray("calls").getString(0))
                    assertEquals("open", recovery.getString("decision"))
                    assertEquals("launch_app", recovery.getJSONArray("calls").getString(0))
                    assertEquals(ScreenLoop.ACTION_FAILED, recovery.getString("result"))
                    assertEquals(ScreenLoop.ACTION_FAILED, task.getString("stop"))
                }
                assertTrue(file.delete())
            }
        } finally { ReviewArchive.directory = old; dir.deleteRecursively() }
    }

    @Test fun recordsScrollOnASpecificList() {
        val trace = ScreenReview()
        trace.decide(ScreenAct.Scroll("down", 8), 8, JSONArray())
        trace.called("scroll_element")
        trace.result("RETURNED", 1)
        val steps = trace.finish("DONE", null, 1).getJSONArray("steps")
        assertEquals("scroll_element", steps.getJSONObject(0).getJSONArray("calls").getString(0))
    }

    @Test fun optedInStillRejectsSensitiveScreens() {
        val safe = JSONArray().put(JSONObject().put("text", "title"))
        assertTrue(ReviewArchive.permitted("sample", safe, emptySet()))
        assertFalse(ReviewArchive.permitted("sample", safe, setOf("sample")))
        assertFalse(ReviewArchive.permitted("com.icbc", safe, emptySet()))
        assertFalse(ReviewArchive.permitted("sample", JSONArray(), emptySet()))
        assertFalse(ReviewArchive.permitted("sample", safe.put(JSONObject().put("password", true)), emptySet()))
    }

    @Test fun enforcesEachLimitAndClears() {
        val dir = java.nio.file.Files.createTempDirectory("review").toFile()
        val old = ReviewArchive.directory
        try {
            ReviewArchive.directory = dir
            repeat(22) { ReviewArchive.save(JSONObject().put("n", it)) }
            assertEquals(20, ReviewArchive.recent().size)
            ReviewArchive.recent().last().setLastModified(1L)
            assertEquals(19, ReviewArchive.recent().size)
            java.io.RandomAccessFile(ReviewArchive.recent().first(), "rw").use { it.setLength(51L * 1024 * 1024) }
            assertTrue(ReviewArchive.recent().sumOf { it.length() } <= 50L * 1024 * 1024)
            ReviewArchive.clear()
            assertTrue(ReviewArchive.recent().isEmpty())
        } finally { ReviewArchive.directory = old; dir.deleteRecursively() }
    }
}
