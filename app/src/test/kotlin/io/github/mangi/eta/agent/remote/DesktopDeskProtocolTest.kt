package io.github.mangi.eta.agent.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 21 号 D12：插件 1.0.0 的定时任务、团队、上下文明细、账本和工作区文件的解析。 */
class DesktopDeskProtocolTest {
    private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    @Test
    fun scheduleListKeepsRuleTargetAndLastDelivery() {
        val list = DesktopDeskProtocol.parseScheduleList(json(
            """{"newSessionIntervalSeconds":3600,"items":[
              {"id":"a","title":"早报","prompt":"总结昨天的提交","kind":"weekly","status":"active","scheduledAt":"2026-12-08T01:00:00.000Z",
               "updatedAt":"2026-12-07T10:00:00.000Z","running":true,
               "rule":{"time":"09:00:00.000","timeZone":"Asia/Shanghai","weekdays":[1,2,3,4,5]},
               "target":{"kind":"session","sessionId":"s1"},
               "lastDelivery":{"scheduledAt":"2026-12-07T01:00:00.000Z","deliveredAt":"2026-12-07T01:00:02.000Z","targetSessionId":"s1"}},
              {"id":"","title":"没有 id 的丢掉"},
              {"id":"b","kind":"every","status":"paused","rule":{"everySeconds":1800}}
            ]}""",
        ))
        assertEquals(3600L, list.newSessionIntervalSeconds)
        assertEquals(listOf("a", "b"), list.items.map { it.id })
        val first = list.items[0]
        assertTrue(first.active && first.running)
        assertEquals("09:00", first.rule.clock)
        assertEquals(listOf(1, 2, 3, 4, 5), first.rule.weekdays)
        assertEquals(DesktopScheduleTarget("session", sessionId = "s1"), first.target)
        assertEquals("s1", first.lastDelivery?.targetSessionId)
        val second = list.items[1]
        assertTrue(second.paused)
        assertEquals(1800L, second.rule.everySeconds)
        assertNull(second.rule.clock)
        // 没写目标时按插件默认：第一次新建、之后都投到它。
        assertEquals("new_once", second.target.kind)
    }

    @Test
    fun historyDropsRecordsWithoutTargetSession() {
        val history = DesktopDeskProtocol.parseHistory(json(
            """{"pruned":true,"nextBefore":"2026-12-01T00:00:00.000Z","records":[
              {"scheduledAt":"x","deliveredAt":"y","targetSessionId":"s1","prompt":"p"},{"scheduledAt":"x","deliveredAt":"y"}]}""",
        ))
        assertEquals(1, history.records.size)
        assertTrue(history.pruned)
        assertEquals("2026-12-01T00:00:00.000Z", history.nextBefore)
    }

    @Test
    fun timingSerializesToPluginShape() {
        assertEquals(json("""{"kind":"daily","time":"09:30","timeZone":"Asia/Shanghai"}"""),
            DesktopScheduleTiming.Daily("09:30", "Asia/Shanghai").toJson())
        assertEquals(json("""{"kind":"weekly","time":"08:00","timeZone":"UTC","weekdays":[1,3]}"""),
            DesktopScheduleTiming.Weekly("08:00", "UTC", listOf(1, 3)).toJson())
        assertEquals(json("""{"kind":"every","everySeconds":7200}"""), DesktopScheduleTiming.Every(7200).toJson())
        assertEquals(json("""{"kind":"at","at":"2026-12-08T01:00:00Z"}"""), DesktopScheduleTiming.At("2026-12-08T01:00:00Z").toJson())
        assertEquals(json("""{"kind":"cron","expression":"0 9 * * 1-5","timeZone":"UTC"}"""),
            DesktopScheduleTiming.Cron("0 9 * * 1-5", "UTC").toJson())
    }

    @Test
    fun teamAndBreakdownProjections() {
        val team = DesktopDeskProtocol.parseTeam(Json.parseToJsonElement(
            """{"enabled":true,"tasks":[
              {"id":"1","subject":"写接口","description":"","status":"in_progress","owner":"alice","blockedBy":[],"ready":true},
              {"id":"2","subject":"补测试","status":"pending","blockedBy":["1"],"ready":false},
              {"subject":"没有 id"}]}""",
        ))!!
        assertTrue(team.enabled)
        assertEquals(listOf("1", "2"), team.tasks.map { it.id })
        assertEquals("alice", team.tasks[0].owner)
        assertEquals(listOf("1"), team.tasks[1].blockedBy)
        assertFalse(team.tasks[1].ready)
        assertNull(DesktopDeskProtocol.parseTeam(null))

        val breakdown = DesktopDeskProtocol.parseBreakdown(Json.parseToJsonElement("""{"system":1200,"tools":3400,"messages":5000}"""))!!
        assertEquals(9600L, breakdown.total)
    }

    @Test
    fun ledgerTurnDerivedValues() {
        val page = DesktopDeskProtocol.parseLedger(json(
            """{"hasMore":true,"nextBefore":40,"turns":[
              {"turn":3,"seq":41,"startedAt":1000,"endedAt":13000,"prompt":"跑测试","scheduled":true,"steps":4,"llmMs":8000,"toolMs":3000,
               "toolCalls":2,"ttftMs":1200,"ttftSteps":4,"decodeMs":2000,"decodeTokens":100,"inputTokens":20000,"outputTokens":800,
               "cacheReadTokens":15000,"cacheWriteTokens":0,"peakContext":21000},
              {"turn":4,"seq":60,"startedAt":20000},
              {"seq":61}]}""",
        ))
        assertTrue(page.hasMore)
        assertEquals(40L, page.nextBefore)
        assertEquals(2, page.turns.size)
        val done = page.turns[0]
        assertEquals(12_000L, done.wallMs)
        assertEquals(300L, done.averageTtftMs)
        assertEquals(50.0, done.tokensPerSecond!!, 0.001)
        assertEquals(75, done.cacheHitPercent)
        assertTrue(done.scheduled)
        val open = page.turns[1]
        assertNull(open.wallMs)
        assertNull(open.averageTtftMs)
        assertNull(open.tokensPerSecond)
        assertNull(open.cacheHitPercent)
    }

    @Test
    fun workspaceFiles() {
        val dir = DesktopDeskProtocol.parseDirectory(json(
            """{"path":"src","truncated":true,"entries":[{"name":"main","type":"directory"},{"name":"a.kt","type":"file","size":120},{"type":"file"}]}""",
        ))
        assertEquals("src", dir.path)
        assertTrue(dir.truncated)
        assertEquals(listOf("main", "a.kt"), dir.entries.map { it.name })
        assertTrue(dir.entries[0].directory)
        assertEquals(120L, dir.entries[1].size)

        val page = DesktopDeskProtocol.parseTextPage(json("""{"path":"README.md","text":"# hi","offset":1,"lines":1,"eof":true,"bytes":4}"""))
        assertEquals("# hi", page.text)
        assertTrue(page.eof)
        assertFalse(page.truncated)

        val (matches, more) = DesktopDeskProtocol.parseSearch(json("""{"truncated":true,"matches":[{"path":"src/a.kt","type":"file"},{"path":""}]}"""))
        assertEquals(listOf(DesktopSearchMatch("src/a.kt", "file")), matches)
        assertTrue(more)

        assertEquals("a.kt", DesktopDeskProtocol.child("", "a.kt"))
        assertEquals("src/a.kt", DesktopDeskProtocol.child("src", "a.kt"))
        assertEquals("src", DesktopDeskProtocol.parent("src/a.kt"))
        assertEquals("", DesktopDeskProtocol.parent("a.kt"))
    }

    @Test
    fun sessionStateFollowsBreakdownAndTeam() {
        var state = DesktopSessionState("s").reduce(json(
            """{"t":"snapshot","sessionId":"s","cursor":0,"hasMore":false,"resumed":false,"items":[],"queue":[],
              "breakdown":{"system":10,"tools":20,"messages":30},"team":{"enabled":false,"tasks":[]}}""",
        ))
        assertEquals(60L, state.breakdown?.total)
        assertEquals(false, state.team?.enabled)

        // 投影里没带的字段不动；带了就换。
        state = state.reduce(json("""{"t":"projection","sessionId":"s","seq":1,"queue":[]}"""))
        assertEquals(60L, state.breakdown?.total)
        state = state.reduce(json("""{"t":"projection","sessionId":"s","seq":2,"team":{"enabled":true,"tasks":[{"id":"1","subject":"a","status":"pending"}]}}"""))
        assertEquals(true, state.team?.enabled)
        assertEquals(1, state.team?.tasks?.size)
        state = state.reduce(json("""{"t":"projection","sessionId":"s","seq":3,"breakdown":null}"""))
        assertNull(state.breakdown)

        // 重连后的续传快照没带这两项时保留原值。
        state = state.reduce(json("""{"t":"snapshot","sessionId":"s","cursor":3,"hasMore":false,"resumed":true,"items":[],"queue":[]}"""))
        assertEquals(true, state.team?.enabled)
    }
}
