package io.github.mangi.eta.agent.remote

import io.github.mangi.eta.ui.components.parseActionCard
import io.github.mangi.eta.ui.components.parseTurnChanges
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.DiffLineKind
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.TodoStatusUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.screens.desktop.ActionCardFences
import io.github.mangi.eta.ui.screens.desktop.DesktopChatProjector
import io.github.mangi.eta.ui.screens.desktop.DesktopToolPresentation
import io.github.mangi.eta.ui.screens.desktop.LineDiff
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 插件 0.8.0 带来的工具详情、整轮改动、推荐卡与隐藏的内部提醒（21 号清单 D1–D5）。 */
@RunWith(RobolectricTestRunner::class)
class DesktopToolDetailTest {
    private fun items(text: String): List<DesktopItem> =
        DesktopBridgeProtocol.parseItems(Json.parseToJsonElement(text))

    private fun tools(text: String) = DesktopChatProjector.committed(items(text)).filterIsInstance<ToolActivityMessageUi>()

    @Test
    fun shellToolShowsDescriptionExitCodeAndBackground() {
        val tool = tools("""[
            {"k":"turn_start","seq":1,"time":1,"turn":1},
            {"k":"assistant","seq":2,"time":1,"id":"a1","turn":1,"step":1,"blocks":[{"type":"tool","id":"c1","name":"bash",
              "args":"{\"command\":\"npm test\"}","summary":{"command":"npm test","description":"跑测试","run_in_background":true}}]},
            {"k":"tool_result","seq":3,"time":2,"callId":"c1","isError":true,"text":"1 failing","exitCode":2}
        ]""").single()
        assertEquals("跑测试", tool.argumentsSummary)
        assertEquals("npm test", tool.command)
        assertEquals(2, tool.detail?.exitCode)
        assertTrue(tool.detail!!.background)
        assertEquals(ToolActivityStatusUi.Failed, tool.status)
    }

    @Test
    fun shellResultWithoutExitMarkerMeansZeroButUnknownExitStaysUnknown() {
        val (ok, unknown) = tools("""[
            {"k":"turn_start","seq":1,"time":1,"turn":1},
            {"k":"assistant","seq":2,"time":1,"id":"a1","turn":1,"step":1,"blocks":[
              {"type":"tool","id":"c1","name":"bash","args":"{}","summary":{"command":"ls"}},
              {"type":"tool","id":"c2","name":"bash","args":"{}","summary":{"command":"ls"}}]},
            {"k":"tool_result","seq":3,"time":2,"callId":"c1","isError":false,"text":"a\nb"},
            {"k":"tool_result","seq":4,"time":2,"callId":"c2","isError":false,"text":"x","exitCode":null}
        ]""")
        assertEquals(0, ok.detail?.exitCode)
        assertNull(unknown.detail?.exitCode)
    }

    @Test
    fun editToolShowsTitleAndLineDiffFromResultMeta() {
        val tool = tools("""[
            {"k":"turn_start","seq":1,"time":1,"turn":1},
            {"k":"assistant","seq":2,"time":1,"id":"a1","turn":1,"step":1,"blocks":[{"type":"tool","id":"c1","name":"edit",
              "args":"{}","summary":{"file_path":"/repo/app/src/App.kt","edit":{"oldText":"a\nb\nc","newText":"a\nB\nc"}}}]},
            {"k":"tool_result","seq":3,"time":2,"callId":"c1","isError":false,"text":"ok",
              "meta":{"path":"/repo/app/src/App.kt","diffs":[{"path":"/repo/app/src/App.kt","oldText":"a\nb\nc","newText":"a\nB\nc"}]}}
        ]""").single()
        assertTrue(tool.argumentsSummary, tool.argumentsSummary.contains("src/App.kt"))
        val file = tool.detail!!.files.single()
        assertEquals(1, file.added)
        assertEquals(1, file.deleted)
        assertEquals(listOf(DiffLineKind.Context, DiffLineKind.Removed, DiffLineKind.Added, DiffLineKind.Context), file.lines.map { it.kind })
    }

    @Test
    fun runningEditShowsWhatTheModelIntendsToChange() {
        val tool = tools("""[
            {"k":"turn_start","seq":1,"time":1,"turn":1},
            {"k":"assistant","seq":2,"time":1,"id":"a1","turn":1,"step":1,"blocks":[{"type":"tool","id":"c1","name":"edit",
              "args":"{\"file_path\":\"x.kt\",\"old_string\":\"one\",\"new_string\":\"two\"}"}]}
        ]""").single()
        assertEquals(ToolActivityStatusUi.Running, tool.status)
        val file = tool.detail!!.files.single()
        assertEquals("x.kt", file.path)
        assertEquals(1, file.added)
    }

    @Test
    fun todoWriteBecomesAChecklist() {
        val tool = tools("""[
            {"k":"turn_start","seq":1,"time":1,"turn":1},
            {"k":"assistant","seq":2,"time":1,"id":"a1","turn":1,"step":1,"blocks":[{"type":"tool","id":"c1","name":"todo_write",
              "args":"{}","summary":{"todos":[{"content":"读代码","status":"completed"},{"content":"改测试","status":"in_progress"},{"content":"提交","status":"pending"}]}}]},
            {"k":"tool_result","seq":3,"time":2,"callId":"c1","isError":false,"text":"ok"}
        ]""").single()
        assertEquals(listOf(TodoStatusUi.Completed, TodoStatusUi.InProgress, TodoStatusUi.Pending), tool.detail!!.todos.map { it.status })
    }

    @Test
    fun clippedResultOffersTheFullTextBySeq() {
        val tool = tools("""[
            {"k":"turn_start","seq":1,"time":1,"turn":1},
            {"k":"assistant","seq":2,"time":1,"id":"a1","turn":1,"step":1,"blocks":[{"type":"tool","id":"c1","name":"read","args":"{}","summary":{"file_path":"big.log"}}]},
            {"k":"tool_result","seq":7,"time":2,"callId":"c1","isError":false,"text":"head\n…\ntail","truncated":true,"omitted":5000,"length":11000}
        ]""").single()
        assertEquals(5000, tool.detail?.omittedChars)
        assertEquals(7L, tool.detail?.resultSeq)
        // 已有「中间省略」的说明，结果末尾不再多加一个省略号。
        assertFalse(tool.resultSummary.orEmpty().endsWith("\n…"))
    }

    private val editTurn = """
        {"k":"turn_start","seq":1,"time":1,"turn":1},
        {"k":"assistant","seq":2,"time":1,"id":"a1","turn":1,"step":1,"blocks":[{"type":"tool","id":"c1","name":"write","args":"{}","summary":{"file_path":"n.txt","lines":2}}]},
        {"k":"tool_result","seq":3,"time":2,"callId":"c1","isError":false,"text":"ok","meta":{"operation":"create","diffs":[{"path":"n.txt","newText":"x\ny"}]}},
        {"k":"assistant","seq":4,"time":3,"id":"a2","turn":1,"step":2,"blocks":[{"type":"text","text":"好了"}]},
        {"k":"turn_end","seq":5,"time":3,"turn":1,"reason":"completed"}
    """

    @Test
    fun turnWithFileEditsEndsWithAChangesCardThatPicksUpTheWorkspaceSeq() {
        val before = DesktopChatProjector.committed(items("[$editTurn]"))
        val marker = before.filterIsInstance<SystemNoticeMessageUi>().single { it.id == "changes-1" }
        assertTrue(marker.keepVisible)
        val parsed = parseTurnChanges(JSONObject(marker.detail!!).optJSONObject("changes"))!!
        assertNull(parsed.seq)
        assertEquals(2, parsed.added)
        assertEquals(2, (DesktopChatProjector.committed(items("[$editTurn]")).single { it is ToolActivityMessageUi } as ToolActivityMessageUi).detail?.createdLines)

        val after = DesktopChatProjector.committed(items("""[$editTurn, {"k":"changes","seq":6,"time":3,"turn":1}]"""))
        assertEquals(1, after.count { it.id == "changes-1" })
        val withSeq = parseTurnChanges(JSONObject((after.single { it.id == "changes-1" } as SystemNoticeMessageUi).detail!!).optJSONObject("changes"))!!
        assertEquals(6L, withSeq.seq)
        assertEquals("n.txt", withSeq.files.single().path)
    }

    @Test
    fun internalRemindersAreHiddenAndSkillsGetANamedMarker() {
        val messages = DesktopChatProjector.committed(items("""[
            {"k":"turn_start","seq":1,"time":1,"turn":1},
            {"k":"trigger","seq":2,"time":1,"id":"r1","kind":"todo-reminder","text":"…","form":"notice"},
            {"k":"trigger","seq":3,"time":1,"id":"r2","kind":"tool-registry","text":"…","form":"notice"},
            {"k":"trigger","seq":4,"time":1,"id":"s1","kind":"skill-invocation","text":"…","form":"notice","name":"pdf"}
        ]"""))
        val markers = messages.filterIsInstance<SystemNoticeMessageUi>()
        assertEquals(1, markers.size)
        val detail = JSONObject(markers.single().detail!!)
        assertEquals("skill", detail.optString("icon"))
        assertTrue(detail.optString("title"), detail.optString("title").contains("pdf"))
    }

    @Test
    fun actionCardFenceIsHiddenAndBecomesACardWithItsProjectedPhase() {
        val text = "建议你启用插件。\\n\\n```action-card\\n{\\\"action\\\":\\\"enable_official_plugin\\\",\\\"title\\\":\\\"PDF\\\",\\\"brief\\\":\\\"读写 PDF\\\"}\\n```"
        val committed = DesktopChatProjector.committed(items("""[
            {"k":"turn_start","seq":1,"time":1,"turn":1},
            {"k":"assistant","seq":2,"time":1,"id":"m1","turn":1,"step":1,"blocks":[{"type":"text","text":"$text"}]}
        ]"""))
        assertEquals("建议你启用插件。", (committed.single { it is AgentMessageUi } as AgentMessageUi).content)
        val marker = committed.single { it.id == "card-m1" } as SystemNoticeMessageUi
        val card = parseActionCard(JSONObject(marker.detail!!))!!
        assertEquals("enable_official_plugin", card.action)
        assertEquals("PDF", card.title)
        assertNull(card.phase)

        val projected = DesktopChatProjector.withCards(committed,
            listOf(DesktopActionCard("m1", 1, "enable_official_plugin", "PDF", "读写 PDF", "enabled")))
        val updated = parseActionCard(JSONObject((projected.single { it.id == "card-m1" } as SystemNoticeMessageUi).detail!!))!!
        assertEquals("enabled", updated.phase)
    }

    @Test
    fun unclosedFenceIsHiddenWhileStreaming() {
        val (kept, cards) = ActionCardFences.split("前文\n```action-card\n{\"title\":\"半")
        assertEquals("前文", kept)
        assertEquals(1, cards.size)
        assertNull(ActionCardFences.parse("m", cards.single()))
        // 普通代码块原样保留。
        assertEquals("```kotlin\nval a = 1\n```", ActionCardFences.split("```kotlin\nval a = 1\n```").first)
    }

    @Test
    fun lineDiffCompareAndUnifiedNumberLines() {
        val compared = LineDiff.compare(null, "a\nb")
        assertEquals(listOf(DiffLineKind.Added, DiffLineKind.Added), compared.map { it.kind })
        val unified = LineDiff.unified(listOf(
            DesktopDiffHunk(10, 10, listOf(" keep", "-old", "+new", "+more")),
            DesktopDiffHunk(40, 41, listOf("-gone")),
        ))
        assertEquals(listOf(DiffLineKind.Context, DiffLineKind.Removed, DiffLineKind.Added, DiffLineKind.Added, DiffLineKind.Gap, DiffLineKind.Removed),
            unified.map { it.kind })
        assertEquals(10, unified[0].newNumber)
        assertEquals(11, unified[1].oldNumber)
        assertEquals(12, unified[3].newNumber)
        assertEquals(40, unified[5].oldNumber)
    }

    @Test
    fun protocolParsesChangesDiffAndCards() {
        val summary = DesktopBridgeProtocol.parseChangesSummary(Json.parseToJsonElement("""
            {"available":true,"turn":1,"total":3,"added":5,"deleted":1,"files":[{"path":"a.kt","display":"a.kt","added":5,"deleted":1},{"path":"img.png","binary":true}]}
        """).jsonObject)!!
        assertEquals(3, summary.total)
        assertTrue(summary.files[1].binary)
        assertNull(DesktopBridgeProtocol.parseChangesSummary(Json.parseToJsonElement("""{"available":false}""").jsonObject))
        val diff = DesktopBridgeProtocol.parseFileDiff(Json.parseToJsonElement("""
            {"available":true,"kind":"text","path":"a.kt","before":false,"after":true,"hunks":[{"oldStart":0,"newStart":1,"lines":["+x"]}],"truncated":true}
        """).jsonObject)!!
        assertTrue(diff.created)
        assertTrue(diff.truncated)
        assertEquals("+x", diff.hunks.single().lines.single())
        val cards = DesktopBridgeProtocol.parseCards(Json.parseToJsonElement("""[{"cardId":"m1","turn":2,"action":"x","title":"T","brief":"B","phase":"dismissed"},{"title":"no id"}]"""))
        assertEquals(1, cards.size)
        assertEquals("dismissed", cards.single().phase)
    }

    @Test
    fun presentationTitlesForCommonDshTools() {
        fun title(name: String, json: String) = DesktopToolPresentation.title(name,
            DesktopToolPresentation.fields(Json.parseToJsonElement(json).jsonObject, "{}"), null)
        assertEquals(DesktopToolPresentation.TitleKind.Read, title("read", """{"file_path":"/a/b/c.kt"}""").kind)
        assertEquals("b/c.kt", title("read", """{"file_path":"/a/b/c.kt"}""").target)
        assertEquals(DesktopToolPresentation.TitleKind.Grep, title("grep", """{"pattern":"TODO"}""").kind)
        val patch = title("apply_patch", """{"files":[{"op":"update","path":"a.kt"},{"op":"add","path":"b.kt"}]}""")
        assertEquals(DesktopToolPresentation.TitleKind.PatchFiles, patch.kind)
        assertEquals(2, patch.count)
        assertNotNull(DesktopToolPresentation.command("bash", Json.parseToJsonElement("""{"command":"ls"}""").jsonObject))
    }

    @Test
    fun toolAndAssistantImagesBecomeRemotePreviews() {
        val shot = """{"attachmentId":"sha256:abc","mediaType":"image/png","width":10,"height":20}"""
        val out = DesktopChatProjector.committed(items("""[
            {"k":"turn_start","seq":1,"time":1,"turn":1},
            {"k":"assistant","seq":2,"time":1,"id":"a1","turn":1,"step":1,"blocks":[
              {"type":"tool","id":"c1","name":"screenshot","args":"{}"},{"type":"tool","id":"c2","name":"screenshot","args":"{}"}]},
            {"k":"tool_result","seq":3,"time":2,"callId":"c1","isError":false,"text":"ok","images":2,"imageRefs":[$shot]},
            {"k":"tool_result","seq":4,"time":2,"callId":"c2","isError":false,"text":"ok","images":3},
            {"k":"assistant","seq":5,"time":3,"id":"a2","turn":1,"step":2,"blocks":[{"type":"text","text":"看图"}],"imageRefs":[$shot]},
            {"k":"assistant","seq":6,"time":3,"id":"a3","turn":1,"step":3,"blocks":[],"imageRefs":[$shot]}
        ]"""))
        val (withRefs, older) = out.filterIsInstance<ToolActivityMessageUi>()
        val address = withRefs.detail!!.images.single()
        assertTrue(address.startsWith(DesktopBridge.IMAGE_SCHEME))
        // 另一张没带引用（超出上限或插件旧）：只能在电脑上看。
        assertEquals(1, withRefs.detail!!.hiddenImages)
        assertTrue(older.detail!!.images.isEmpty())
        assertEquals(3, older.detail!!.hiddenImages)
        val answers = out.filterIsInstance<AgentMessageUi>()
        assertEquals("看图", answers[0].content)
        assertEquals(listOf(address), answers[0].images)
        assertEquals("", answers[1].content)
        assertEquals(listOf(address), answers[1].images)
    }
}
