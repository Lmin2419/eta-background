package io.github.mangi.eta.agent.operate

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
