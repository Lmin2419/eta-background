package io.github.mangi.eta.agent.remote

import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.screens.desktop.DesktopSessionControls
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 插件 0.9.0 的会话控制：权限、计划模式、目标、后台任务和 Agent 预设（21 号清单 D6–D9）。 */
@RunWith(RobolectricTestRunner::class)
class DesktopSessionControlsTest {
    private fun push(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    private val snapshot = push("""{"t":"snapshot","sessionId":"s1","cursor":3,"items":[],
        "permission":{"currentValue":"workspace-write"},"plan":{"active":false,"pending":true},"preset":"standard",
        "goal":{"id":"g1","revision":2,"objective":"Ship v2","phase":"active","maxRounds":10,"rounds":3,"updatedAt":4},
        "jobs":[{"id":"bash-1","kind":"bash","label":"npm run dev","status":"running","progress":"watching","startedAt":5,"outputBytes":12},
                {"id":"bash-2","kind":"bash","label":"npm test","status":"completed","exitCode":1,"startedAt":6,"finishedAt":9,"outputBytes":40}]}""")

    @Test
    fun snapshotCarriesTheControls() {
        val state = DesktopSessionState("s1").reduce(snapshot)
        assertEquals("workspace-write", state.permission)
        assertEquals(DesktopPlanState(active = false, pending = true), state.plan)
        assertEquals("standard", state.preset)
        val goal = state.goal!!
        assertEquals("Ship v2", goal.objective)
        assertEquals(3, goal.rounds)
        assertEquals(10, goal.maxRounds)
        assertTrue(goal.active)
        assertEquals(listOf("bash-1", "bash-2"), state.jobs.map { it.id })
        assertTrue(state.jobs[0].live)
        assertFalse(state.jobs[1].live)
        assertEquals(1, state.jobs[1].exitCode)
    }

    @Test
    fun projectionsUpdateAndClearTheControls() {
        var state = DesktopSessionState("s1").reduce(snapshot)
        state = state.reduce(push("""{"t":"projection","sessionId":"s1","seq":5,"permission":{"currentValue":"danger-full-access"},
            "plan":{"active":true,"pending":false},"goal":{"id":"g1","revision":3,"objective":"Ship v2","phase":"blocked",
            "blockedReason":"needs a key","maxRounds":10,"rounds":4}}"""))
        assertEquals("danger-full-access", state.permission)
        assertTrue(state.plan!!.active)
        assertTrue(state.goal!!.paused)
        assertEquals("needs a key", state.goal!!.blockedReason)
        // 投影里没有的键不动；目标清除后为 null。
        state = state.reduce(push("""{"t":"projection","sessionId":"s1","seq":6,"goal":null}"""))
        assertNull(state.goal)
        assertEquals("danger-full-access", state.permission)
        assertEquals(2, state.jobs.size)
    }

    @Test
    fun jobsPushReplacesTheRoster() {
        val state = DesktopSessionState("s1").reduce(snapshot)
            .reduce(push("""{"t":"jobs","sessionId":"s1","jobs":[{"id":"bash-1","label":"npm run dev","status":"killed","startedAt":5}]}"""))
        assertEquals(1, state.jobs.size)
        assertEquals("killed", state.jobs.single().status)
        assertFalse(state.jobs.single().live)
    }

    @Test
    fun olderPluginsLeaveTheControlsEmpty() {
        val state = DesktopSessionState("s1").reduce(push("""{"t":"snapshot","sessionId":"s1","cursor":1,"items":[]}"""))
        assertNull(state.permission)
        assertNull(state.plan)
        assertNull(state.goal)
        assertTrue(state.jobs.isEmpty())
    }

    @Test
    fun catalogsAndOutputsParse() {
        val catalog = DesktopBridgeProtocol.parsePermissionCatalog(push("""{"defaultPreset":"read-only","options":[
            {"value":"read-only","name":"read-only"},{"value":"ops","name":"Ops team","description":"Ask for deploys"},{"name":"broken"}]}"""))
        assertEquals(listOf("read-only", "ops"), catalog.options.map { it.value })
        assertEquals("Ask for deploys", catalog.options[1].description)
        assertEquals("read-only", catalog.defaultPreset)

        val output = DesktopBridgeProtocol.parseJobOutput(push("""{"text":"hello\n","next":6,"gap":true,
            "job":{"id":"bash-1","label":"dev","status":"running","startedAt":1}}"""))
        assertEquals("hello\n", output.text)
        assertEquals(6L, output.next)
        assertTrue(output.gap)
        assertEquals("bash-1", output.job!!.id)

        val presets = DesktopBridgeProtocol.parsePresets(push("""{"presets":[{"id":"standard","name":"Standard","isDefault":true},
            {"id":"lab","broken":"missing plugin"}]}"""))
        assertEquals(listOf("Standard", "lab"), presets.map { it.name })
        assertTrue(presets[0].isDefault)
        assertEquals("missing plugin", presets[1].broken)
    }

    @Test
    fun sharedReadingRecordsParse() {
        val items = DesktopBridgeProtocol.parseReading(Json.parseToJsonElement("""[
            {"sessionId":"s1","unread":true,"manual":false,"failed":true,"completedTurn":3},
            {"sessionId":"s2","unread":false,"completedTurn":1},{"unread":true}]"""))
        assertEquals(listOf("s1", "s2"), items.map { it.sessionId })
        assertTrue(items[0].unread && items[0].failed && !items[0].manual)
        assertEquals(3, items[0].completedTurn)
        assertFalse(items[1].unread)
        assertTrue(DesktopBridgeProtocol.parseReading(null).isEmpty())
    }

    @Test
    @Config(qualifiers = "b+zh+Hans")
    fun builtInPresetsAndJobStatesReadInChinese() {
        val res = org.robolectric.RuntimeEnvironment.getApplication().resources
        assertEquals("完全访问", DesktopSessionControls.permissionName(res, "danger-full-access"))
        assertEquals("只读", DesktopSessionControls.permissionName(res, "read-only", "read-only"))
        assertEquals("Ops team", DesktopSessionControls.permissionName(res, "ops", "Ops team"))
        assertTrue(DesktopSessionControls.isDangerous("danger-full-access"))
        assertFalse(DesktopSessionControls.isDangerous("workspace-write"))
        val failedRun = DesktopJob("j", "bash", "npm test", "completed", null, null, 1, 0, 1, 0)
        assertEquals(TaskVisualStatus.Failed, DesktopSessionControls.jobVisual(failedRun))
        assertEquals("已结束，退出码 1", DesktopSessionControls.jobStatus(res, failedRun))
        val goal = DesktopGoal("g", 1, "Ship", "paused", null, 10, 3)
        assertEquals("第 3/10 轮", DesktopSessionControls.goalProgress(res, goal))
        assertEquals("1 个在运行", DesktopSessionControls.jobsSummary(res, listOf(failedRun, failedRun.copy(status = "running"))))
        assertEquals("标准模式", DesktopSessionControls.presetName(res, DesktopAgentPreset("standard", "standard", null, true, null)))
        assertEquals("Ops", DesktopSessionControls.presetName(res, DesktopAgentPreset("ops", "Ops", null, false, null)))
        // 计划模式：开着 + 待定 = 正在退出，关着 + 待定 = 正在进入。
        assertTrue(DesktopSessionControls.planTarget(DesktopPlanState(active = true, pending = false)))
        assertFalse(DesktopSessionControls.planTarget(DesktopPlanState(active = true, pending = true)))
        assertTrue(DesktopSessionControls.planTarget(DesktopPlanState(active = false, pending = true)))
        assertFalse(DesktopSessionControls.planTarget(null))
    }
}
