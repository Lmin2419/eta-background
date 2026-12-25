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
        val step = saved.getJSONArray("steps").getJSONObject(0)
        assertEquals(48, step.getInt("ms"))
        val nodes = step.getJSONArray("nodes")
        assertEquals(4, nodes.length())
        assertEquals(nodes.getJSONObject(2).getString("text"), nodes.getJSONObject(3).getString("text"))
        assertEquals(21, nodes.getJSONObject(0).getJSONArray("box").getInt(1))
    }
}
