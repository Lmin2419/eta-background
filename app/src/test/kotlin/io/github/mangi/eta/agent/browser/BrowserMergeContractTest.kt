package io.github.mangi.eta.agent.browser

import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.model.AgentBrowserToolCatalog
import io.github.mangi.eta.ui.components.browserCompanionPaneWidth
import io.github.mangi.eta.ui.components.isBrowserCompanionSupported
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 引擎 2.0 与我们原有 batch、开放 Shadow DOM 选择器合并后的契约。 */
class BrowserMergeContractTest {
    private fun browserToolParameters(): JSONObject {
        val tools = JSONArray()
        AgentBrowserToolCatalog.appendTo(tools)
        return tools.getJSONObject(0).getJSONObject("function").getJSONObject("parameters")
    }

    private fun JSONArray.strings(): Set<String> = (0 until length()).map(::getString).toSet()

    @Test
    fun catalogActionsMatchEngineActionsAndBatchStaysTopLevelOnly() {
        val properties = browserToolParameters().getJSONObject("properties")
        val topLevel = properties.getJSONObject("action").getJSONArray("enum").strings()
        assertEquals(BrowserActionBatch.singleActions + "batch", topLevel)

        val stepActions = properties.getJSONObject("actions").getJSONObject("items")
            .getJSONObject("properties").getJSONObject("action").getJSONArray("enum").strings()
        assertEquals(BrowserActionBatch.singleActions, stepActions)
        assertFalse("batch 内不允许嵌套 batch", "batch" in stepActions)
    }

    @Test
    fun batchStepsAcceptSnapshotRefsAndNewEngineActions() {
        val steps = BrowserActionBatch.parse(
            JSONObject().put(
                "actions",
                JSONArray()
                    .put(JSONObject().put("action", "snapshot"))
                    .put(JSONObject().put("action", "fill").put("ref", "e3").put("snapshot_id", "s1").put("text", "PANG"))
                    .put(JSONObject().put("action", "click").put("ref", "f1:e2").put("snapshot_id", "s1"))
                    .put(JSONObject().put("action", "wait_for").put("text", "完成"))
                    .put(JSONObject().put("action", "set_viewport_mode").put("mode", "mobile")),
            ),
        )
        assertEquals(listOf("snapshot", "fill", "click", "wait_for", "set_viewport_mode"), steps.map { it.getString("action") })
        assertTrue("fill" in BrowserActionBatch.inputActions)
        assertTrue("handle_dialog" in BrowserActionBatch.inputActions)
    }

    @Test
    fun fillWithoutTextOrTargetIsRejectedBeforeAnyStepRuns() {
        assertThrows(JSONException::class.java) {
            BrowserActionBatch.parse(JSONObject().put("actions", JSONArray().put(JSONObject().put("action", "fill").put("ref", "e1"))))
        }
        assertThrows(JSONException::class.java) {
            BrowserActionBatch.parse(JSONObject().put("actions", JSONArray().put(JSONObject().put("action", "fill").put("text", "x"))))
        }
    }

    @Test
    fun selectorBasedSnapshotScriptsResolveOpenShadowPaths() {
        val selector = "my-app >>> #email"
        val scripts = listOf(
            BrowserSnapshotScript.prepareTarget(null, null, selector, null, null),
            BrowserSnapshotScript.fillOrType(null, null, selector, null, null, "a", replace = true, submit = false),
            BrowserSnapshotScript.clickFallback(null, null, selector, null, null),
            BrowserSnapshotScript.selectOption(null, null, selector, "v", null, null),
            BrowserSnapshotScript.setChecked(null, null, selector, true),
            BrowserSnapshotScript.inspectWaitCondition(selector, null, null, null, "visible"),
        )
        scripts.forEach { script ->
            assertTrue(script.contains("function __etaQuery(sel)"))
            assertTrue(script.contains("__etaQuery(SEL)"))
            assertTrue(script.contains("' >>> '"))
            assertFalse(script.contains("document.querySelector(SEL)"))
        }
    }

    @Test
    fun companionPaneUsesChatAreaWidthSoTheDockedConversationListDoesNotSqueezeChat() {
        // 900dp 窗口：左侧 320dp 会话栏常驻，聊天区只有 580dp，改用输入框上方的浏览舞台。
        assertFalse(isBrowserCompanionSupported(900.dp - 320.dp))
        assertFalse(isBrowserCompanionSupported(380.dp))
        // 1280dp 横屏平板：聊天区 960dp，放伴随栏后聊天仍至少 460dp。
        val chatArea = 1280.dp - 320.dp
        assertTrue(isBrowserCompanionSupported(chatArea))
        assertTrue(chatArea - browserCompanionPaneWidth(chatArea) >= 460.dp)
        assertEquals(380.dp, browserCompanionPaneWidth(840.dp))
        assertEquals(540.dp, browserCompanionPaneWidth(2000.dp))
    }
}
