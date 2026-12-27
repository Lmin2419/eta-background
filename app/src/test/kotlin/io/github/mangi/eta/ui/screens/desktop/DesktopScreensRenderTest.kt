package io.github.mangi.eta.ui.screens.desktop

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import android.app.Application
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopApproval
import io.github.mangi.eta.agent.remote.DesktopBridgeClient
import io.github.mangi.eta.agent.remote.DesktopEcho
import io.github.mangi.eta.agent.remote.DesktopSessionRow
import io.github.mangi.eta.agent.remote.DesktopSessionState
import io.github.mangi.eta.agent.remote.DesktopSessionsState
import io.github.mangi.eta.agent.remote.DesktopWorkspace
import io.github.mangi.eta.ui.components.AgentChatBody
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import io.github.mangi.eta.data.datastore.SettingsDataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import androidx.compose.runtime.remember
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesktopScreensRenderTest {
    @Before fun init() { SettingsDataStore.init(RuntimeEnvironment.getApplication()) }

    private val now = System.currentTimeMillis()

    private val sessions = DesktopSessionsState(
        rows = listOf(
            DesktopSessionRow("s1", "修复登录页的空指针", now - 60_000, running = true, blank = false, live = true, cwd = "/repo/web", parentId = null, subagent = false, workspaceId = "w1", pinned = false),
            DesktopSessionRow("s2", "整理 CI 缓存", now - 3_600_000, running = false, blank = false, live = false, cwd = "/repo/web", parentId = null, subagent = false, workspaceId = "w1", pinned = true),
            DesktopSessionRow("s3", null, now - 86_400_000, running = false, blank = true, live = false, cwd = "/tmp", parentId = null, subagent = false, workspaceId = null, pinned = false),
            DesktopSessionRow("s4", "生成周报", now - 7_200_000, running = false, blank = false, live = false, cwd = "/repo/docs", parentId = null, subagent = false, workspaceId = null, pinned = false),
            DesktopSessionRow("s5", "迁移旧数据库", now - 172_800_000, running = false, blank = false, live = false, cwd = "/repo/web", parentId = null, subagent = false, workspaceId = "w1", pinned = false, archived = true),
            DesktopSessionRow("s6", "设计新首页", now - 1_800_000, running = false, blank = false, live = false, cwd = "/repo/web", parentId = null, subagent = false, workspaceId = "w1", pinned = false),
        ),
        workspaces = listOf(DesktopWorkspace("w1", "web", "/repo/web")),
        loaded = true,
    )

    private fun chatState(): DesktopSessionState {
        val snapshot = Json.parseToJsonElement(
            """
            {"t":"snapshot","sessionId":"s1","cursor":9,"hasMore":false,"title":"修复登录页的空指针",
             "queue":[{"id":"q1","text":"顺便看看注册页有没有同样的问题","placement":"steering"}],
             "stats":{"turns":1,"steps":2,"llmMs":6200,"toolMs":800,"ttftMs":1400,"ttftSteps":2,"decodeMs":3000,"decodeTokens":180},
             "usage":{"uncachedInputTokens":3200,"outputTokens":180,"cacheReadTokens":18000,"cacheWriteTokens":0},
             "pressure":{"pressureTokens":21200,"contextWindow":1000000},
             "subagents":[{"id":"c9","mode":"continuable","label":"检查注册页","createdAt":1}],
             "items":[
              {"k":"turn_start","seq":1,"time":1794200000000,"turn":1},
              {"k":"user","seq":2,"time":1794200000000,"id":"u","text":"登录页点提交会崩，帮我查一下","source":"user"},
              {"k":"step_start","seq":3,"time":1794200000100,"turn":1,"step":1},
              {"k":"assistant","seq":4,"time":1794200002000,"id":"a","turn":1,"step":1,"firstTokenAt":1794200000800,"model":{"provider":"deepseek","model":"deepseek-v4-pro"},"blocks":[
                {"type":"reasoning","text":"先看看提交按钮的处理函数和最近的修改。"},
                {"type":"tool","id":"c1","name":"bash","args":"{\"command\":\"git log -3 --oneline -- src/login\",\"description\":\"查看登录模块最近的提交\"}"}],"usage":{"input":1200,"output":60,"cacheRead":9000}},
              {"k":"tool_call","seq":5,"time":1794200002100,"callId":"c1","name":"bash"},
              {"k":"tool_result","seq":6,"time":1794200002900,"callId":"c1","isError":false,"text":"a1b2c3 refactor(login): 提取表单校验\n9f8e7d fix: 记住账号"},
              {"k":"step_start","seq":7,"time":1794200003000,"turn":1,"step":2},
              {"k":"assistant","seq":8,"time":1794200006000,"id":"b","turn":1,"step":2,"firstTokenAt":1794200003700,"model":{"provider":"deepseek","model":"deepseek-v4-pro"},"blocks":[{"type":"text","text":"问题出在 `validate()` 返回 `null` 时没有判空，最近一次重构引入的。"}],"usage":{"input":2000,"output":120,"cacheRead":9000}},
              {"k":"turn_end","seq":9,"time":1794200006200,"turn":1,"reason":"completed"},
              {"k":"trigger","seq":10,"time":1794200007000,"id":"t1","kind":"subagent-settled","text":"Background subagent c9 finished.","summary":"检查注册页 已完成"}
            ]}
            """,
        ).jsonObject
        val live = Json.parseToJsonElement(
            """{"t":"live","op":"delta","sessionId":"s1","attemptId":"x","deltas":[{"index":0,"kind":"text","text":"我先补上判空并加一个单测，"}]}""",
        ).jsonObject
        return DesktopSessionState("s1")
            .reduce(snapshot)
            .reduce(Json.parseToJsonElement("""{"t":"live","op":"start","sessionId":"s1","attemptId":"x","turn":2,"step":1}""").jsonObject)
            .reduce(live)
            .addEcho(DesktopEcho("r9", "再补一个单测", queued = true))
    }

    private val question = io.github.mangi.eta.agent.remote.DesktopBridgeProtocol.parseQuestion(Json.parseToJsonElement(
        """{"id":"q1","sessionId":"s4","callId":"call","timed":false,"questions":[
          {"id":"fmt","question":"周报用什么格式？","options":[{"label":"Markdown","description":"直接贴进飞书"},{"label":"PDF"}],"multiSelect":false},
          {"id":"parts","question":"要包含哪些部分？","options":[{"label":"进度"},{"label":"风险"},{"label":"下周计划"}],"multiSelect":true}]}""",
    ).jsonObject)!!

    private fun renderSessions(name: String, dark: Boolean, query: String = "", collapsed: Set<String> = emptySet()) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get(), dark = dark) {
            DesktopSessionsContent(
                configured = true,
                connection = DesktopBridgeClient.State.Connected("my-mac", "0.3.0", 38),
                sessions = sessions,
                approvals = listOf(DesktopApproval("p1", "s1", "bash", "c1", "允许本次操作使用 danger-full-access 权限", 0)),
                questions = listOf(question),
                unread = setOf("s6"),
                toggled = collapsed,
                creating = false,
                query = query,
                contentHits = if (query.isEmpty()) emptyMap() else mapOf("s5" to "…把旧数据库的用户表迁移到…"),
                onBack = {},
                onOpenSession = {},
                onOpenSettings = {},
                onCreate = {},
                onRetry = {},
            )
        }
        try {
            panel.advance(30)
            val labels = panel.nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString() }
            if (query.isEmpty() && collapsed.isEmpty()) {
                assertTrue(labels.toString(), labels.any { "修复登录页的空指针" in it })
                assertTrue(labels.toString(), labels.any { it == "Recent" || it == "最近" })
                // 桌面预建的空白「新对话」和归档会话都不在主列表里。
                assertTrue(labels.toString(), labels.none { "迁移旧数据库" in it })
                // 搜索框常驻列表顶上；顶栏只有新建和设置两个钮，不再收进「⋯」（2026120911 真机反馈：搜索框没了）。
                val descriptions = panel.nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() }
                assertTrue(descriptions.toString(), descriptions.any { it == "Search titles and messages" || it == "搜索标题和聊天内容" })
                assertTrue(descriptions.toString(), descriptions.none { it == "More" || it == "更多" })
                assertTrue(descriptions.toString(), descriptions.any { it == "New session" || it == "新建会话" })
            } else if (query.isEmpty()) {
                // 收起的分组只剩标题、会话数和运行状态；归档在底部。
                assertTrue(labels.toString(), labels.none { "修复登录页的空指针" in it })
                assertTrue(labels.toString(), labels.any { it.startsWith("Archived") || it.startsWith("已归档") })
            } else {
                assertTrue(labels.toString(), labels.any { "迁移旧数据库" in it })
                assertTrue(labels.toString(), labels.none { "修复登录页的空指针" in it })
            }
            panel.capture(name)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }

    private fun renderChat(name: String, dark: Boolean) {
        val state = chatState()
        val messages: List<AgentChatMessageUi> = DesktopChatProjector.messages(state)
        assertTrue(messages.first() is UserMessageUi)
        assertTrue(messages.any { it is ToolActivityMessageUi })
        assertTrue(messages.filterIsInstance<AgentMessageUi>().last().isStreaming)
        assertTrue((messages.last() as UserMessageUi).id == "steer-q1")
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get(), dark = dark) {
          androidx.compose.foundation.layout.Column {
            androidx.compose.runtime.CompositionLocalProvider(
                io.github.mangi.eta.ui.components.LocalRemoteComposer provides io.github.mangi.eta.ui.components.RemoteComposer("电脑正在执行…", aboveInput = { DesktopRunStrip(72_000, {}, {}) }),
            ) {
            AgentChatBody(
                messages = messages,
                modelPickerState = DesktopChatProjector.modelPicker(null, state),
                isCompacting = false,
                input = "也检查一下忘记密码页",
                isStreaming = state.running,
                reasoningEffort = io.github.mangi.eta.data.model.ReasoningEffort.DEFAULT,
                availableReasoningEfforts = emptyList(),
                pendingImages = emptyList(),
                pendingFileReferences = emptyList(),
                queuedMessages = DesktopChatProjector.queued(state),
                messageEdit = null,
                onReasoningEffortChange = {},
                onCompactContext = {},
                canCompactContext = false,
                onModelSelected = {},
                onSubmit = {},
                onStop = {},
                onAttachImage = {},
                onRemoveImage = {},
                onAttachFiles = {},
                onAttachFolder = {},
                onAttachFilePath = {},
                onRemoveFileReference = {},
                onEditMessage = {},
                onCancelMessageEdit = {},
                onDeleteMessage = {},
                onRegenerateMessage = {},
                onSelectReplyCandidate = { _, _ -> },
                onSuggestionClick = {},
                onRunTraceClick = {},
                onOpenBrowser = {},
            )
            }
          }
        }
        try {
            panel.advance(40)
            panel.capture(name)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }

    private fun workflowCards(): List<Pair<String, io.github.mangi.eta.ui.components.WorkflowRunView>> {
        val items = io.github.mangi.eta.agent.remote.DesktopBridgeProtocol.parseItems(Json.parseToJsonElement("""[
          {"k":"turn_start","seq":1,"time":1,"turn":1},
          {"k":"workflow","seq":2,"time":1,"op":"run-start","runId":"run","name":"fix-local-6"},
          {"k":"workflow","seq":3,"time":1,"op":"agent-start","runId":"run","member":1,"label":"定位崩溃","phase":"执行","childId":"c9"},
          {"k":"workflow","seq":4,"time":1,"op":"agent-end","runId":"run","member":1,"outcome":"completed"},
          {"k":"workflow","seq":5,"time":1,"op":"agent-start","runId":"run","member":2,"label":"补单测","phase":"执行","childId":"c8"},
          {"k":"workflow","seq":6,"time":1,"op":"agent-start","runId":"run","member":3,"label":"复核改动","phase":"复核"},
          {"k":"workflow","seq":7,"time":1,"op":"run-start","runId":"done","name":"fix-local-round2"},
          {"k":"workflow","seq":8,"time":1,"op":"agent-start","runId":"done","member":1,"label":"回归测试","phase":"执行"},
          {"k":"workflow","seq":9,"time":1,"op":"agent-end","runId":"done","member":1,"outcome":"completed"},
          {"k":"workflow","seq":10,"time":1,"op":"run-end","runId":"done","stopReason":"completed"},
          {"k":"turn_start","seq":11,"time":1,"turn":2},
          {"k":"workflow","seq":12,"time":1,"op":"run-start","runId":"bad","name":"migrate-db"},
          {"k":"workflow","seq":13,"time":1,"op":"agent-start","runId":"bad","member":1,"label":"导出旧表"},
          {"k":"workflow","seq":14,"time":1,"op":"agent-end","runId":"bad","member":1,"outcome":"failed"},
          {"k":"workflow","seq":15,"time":1,"op":"agent-start","runId":"bad","member":2,"label":"写入新表"},
          {"k":"turn_end","seq":16,"time":1,"turn":2,"reason":"interrupted"}
        ]"""))
        return DesktopChatProjector.committed(items).filterIsInstance<io.github.mangi.eta.ui.model.SystemNoticeMessageUi>()
            .filter { it.id.startsWith("workflow-") }
            .map { it.id to io.github.mangi.eta.ui.components.parseWorkflowRun(org.json.JSONObject(it.detail!!).optJSONObject("workflow"))!! }
    }

    private fun renderWorkflow(name: String, dark: Boolean) {
        val cards = workflowCards()
        assertTrue(cards.map { it.second.status } == listOf("running", "completed", "interrupted"))
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val links = io.github.mangi.eta.ui.components.ChildSessionLinks(canOpen = { it == "c8" }, open = {})
        val panel = Stage3TestPanel(controller.get(), dark = dark) {
            androidx.compose.runtime.CompositionLocalProvider(io.github.mangi.eta.ui.components.LocalChildSessionLinks provides links) {
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(top = 24.dp)) {
                    cards.forEach { (id, run) -> io.github.mangi.eta.ui.components.WorkflowRunCard(id, run) }
                }
            }
        }
        try {
            panel.advance(30)
            panel.capture(name)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }

    private fun renderToolDetails(name: String, dark: Boolean) {
        val items = io.github.mangi.eta.agent.remote.DesktopBridgeProtocol.parseItems(Json.parseToJsonElement("""[
          {"k":"turn_start","seq":1,"time":1,"turn":1},
          {"k":"assistant","seq":2,"time":1,"id":"a1","turn":1,"step":1,"blocks":[
            {"type":"tool","id":"c1","name":"bash","args":"{}","summary":{"command":"npm test -- --watch=false","description":"跑一遍单元测试"}},
            {"type":"tool","id":"c2","name":"edit","args":"{}","summary":{"file_path":"/repo/web/src/login/Form.tsx"}},
            {"type":"tool","id":"c3","name":"todo_write","args":"{}","summary":{"todos":[{"content":"定位空指针","status":"completed"},{"content":"补单元测试","status":"in_progress"},{"content":"提交修复","status":"pending"}]}}]},
          {"k":"tool_result","seq":3,"time":2,"callId":"c1","isError":true,"text":"1 failing\n  login › submits","exitCode":1},
          {"k":"tool_result","seq":4,"time":2,"callId":"c2","isError":false,"text":"ok","meta":{"diffs":[{"path":"/repo/web/src/login/Form.tsx","oldText":"const result = validate(form)\nif (result.ok) submit()","newText":"const result = validate(form)\nif (result?.ok) submit()\nelse showError(result)"}]}},
          {"k":"tool_result","seq":5,"time":2,"callId":"c3","isError":false,"text":"ok"},
          {"k":"assistant","seq":6,"time":3,"id":"m1","turn":1,"step":2,"blocks":[{"type":"text","text":"修好了。\n\n```action-card\n{\"action\":\"enable_official_plugin\",\"title\":\"浏览器测试插件\",\"brief\":\"让我在真实浏览器里点一遍登录流程。\"}\n```"}]},
          {"k":"turn_end","seq":7,"time":3,"turn":1,"reason":"completed"}
        ]"""))
        val messages = DesktopChatProjector.committed(items)
        val tools = messages.filterIsInstance<ToolActivityMessageUi>()
        val changes = messages.filterIsInstance<io.github.mangi.eta.ui.model.SystemNoticeMessageUi>().single { it.id == "changes-1" }
        val card = messages.filterIsInstance<io.github.mangi.eta.ui.model.SystemNoticeMessageUi>().single { it.id == "card-m1" }
        val actions = io.github.mangi.eta.ui.components.DesktopChatActions(
            fullToolResult = { null }, changesSummary = { null }, changesDiff = { _, _ -> null },
            actOnCard = { _, _ -> io.github.mangi.eta.agent.remote.DesktopCardResult("settled", null, "dismissed") },
        )
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get(), dark = dark) {
            androidx.compose.runtime.CompositionLocalProvider(io.github.mangi.eta.ui.components.LocalDesktopChatActions provides actions) {
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(top = 24.dp)) {
                    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(horizontal = 20.dp)) {
                        tools.forEach { tool ->
                            io.github.mangi.eta.ui.components.ToolActivityRow(tool, onOpenBrowser = {}, showBrowserShortcut = false)
                            tool.detail?.let { io.github.mangi.eta.ui.components.DesktopToolDetailBlock(it, androidx.compose.ui.Modifier.padding(bottom = 8.dp)) }
                        }
                    }
                    io.github.mangi.eta.ui.components.TurnChangesCard(changes.id,
                        io.github.mangi.eta.ui.components.parseTurnChanges(org.json.JSONObject(changes.detail!!).optJSONObject("changes"))!!)
                    io.github.mangi.eta.ui.components.ActionCardBlock(
                        io.github.mangi.eta.ui.components.parseActionCard(org.json.JSONObject(card.detail!!))!!)
                }
            }
        }
        try {
            panel.advance(30)
            panel.capture(name)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }

    /** D10 工具结果里的图片 + D13 用户消息里的密钥打码。 */
    @Test fun imagesAndSecretsLight() = renderSheet("desktop-images-secrets-light") { _ ->
        val png = remember {
            val bitmap = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.rgb(90, 140, 220))
            val out = java.io.ByteArrayOutputStream()
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            "data:image/png;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
        }
        androidx.compose.runtime.CompositionLocalProvider(io.github.mangi.eta.ui.components.LocalRemoteImageLoader provides { _ -> png }) {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(20.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                io.github.mangi.eta.ui.components.MaskedUserText(
                    "部署用这个 key：sk-proj4f9a8b7c6d5e4f3a2b1c0d 和 postgres://app:hunter2@db/prod",
                    style = io.github.mangi.eta.ui.theme.EtaTheme.type.body,
                    color = io.github.mangi.eta.ui.theme.EtaTheme.colors.textPrimary,
                    linkColor = io.github.mangi.eta.ui.theme.EtaTheme.colors.textSecondary,
                )
                io.github.mangi.eta.ui.components.MessageImageRow(listOf("dsh-image:a", "dsh-image:b"), "t-shot", size = 96.dp)
            }
        }
    }

    @Test fun toolDetailsLight() = renderToolDetails("desktop-tool-details-light", dark = false)
    @Test fun toolDetailsDark() = renderToolDetails("desktop-tool-details-dark", dark = true)

    @Test fun workflowLight() = renderWorkflow("desktop-workflow-light", dark = false)
    @Test fun workflowDark() = renderWorkflow("desktop-workflow-dark", dark = true)

    @Test fun pairingHintNamesBothSourcesInAllLanguages() {
        val app = RuntimeEnvironment.getApplication()
        for ((language, admin) in mapOf("en" to "admin", "zh-CN" to "管理员", "zh-TW" to "管理員")) {
            val config = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
            val hint = app.createConfigurationContext(config).getString(R.string.desktop_pairing_hint)
            assertTrue("$language: $hint", listOf("pxp://", "deploy/server/setup.sh", admin).all { it in hint })
        }
    }

    @Test fun settingsLight() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get()) { DesktopBridgeSettingsScreen(onBack = {}) }
        try {
            panel.advance(30)
            val labels = panel.nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString() }
            assertTrue(labels.toString(), labels.any { it == controller.get().getString(io.github.mangi.eta.R.string.desktop_paste_pair) })
            assertTrue(labels.toString(), controller.get().getString(R.string.desktop_pairing_hint) in labels)
            panel.capture("desktop-settings-light")
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }

    private fun renderSheet(name: String, dark: Boolean = false, content: @androidx.compose.runtime.Composable (Boolean) -> Unit) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val show = androidx.compose.runtime.mutableStateOf(false)
        val panel = Stage3TestPanel(controller.get(), dark = dark) {
            top.yukonga.miuix.kmp.basic.Scaffold { content(show.value) }
        }
        try {
            panel.advance(10)
            show.value = true
            panel.advance(60)
            panel.capture(name, windows = true)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }

    @Test fun sessionSheetLight() {
        val state = chatState()
        val catalog = io.github.mangi.eta.agent.remote.DesktopBridgeProtocol.parseCatalog(Json.parseToJsonElement(
            """{"default":{"provider":"deepseek","model":"deepseek-v4-pro"},"groups":[{"id":"deepseek","name":"DeepSeek","models":[
              {"id":"deepseek-flash","name":"DeepSeek Flash","reasoning":{"efforts":[{"id":"off"}],"defaultEffort":"off"}},
              {"id":"deepseek-v4-pro","name":"DeepSeek V4 Pro","reasoning":{"efforts":[{"id":"off"},{"id":"low"},{"id":"high"},{"id":"max"}],"defaultEffort":"high"}}]}]}""",
        ).jsonObject)
        val picker = DesktopChatProjector.modelPicker(catalog, state)
        val (efforts, effort) = DesktopChatProjector.reasoningEfforts(catalog, state)
        assertTrue(efforts.size == 4)
        renderSheet("desktop-session-sheet-light") { show ->
            DesktopSessionSheet(show, state, picker, efforts, effort, allowModelChange = true, busy = false, onDismiss = {}, onModel = {}, onEffort = {},
                onBranch = {}, onCompact = {}, onExport = {})
        }
    }

    private val controlGoal = io.github.mangi.eta.agent.remote.DesktopGoal("g1", 3, "把登录流程的单测补齐并全部跑通", "paused", null, 10, 4)
    private val controlJobs = listOf(
        io.github.mangi.eta.agent.remote.DesktopJob("bash-1", "bash", "npm run dev -- --port 5173", "running", "watching for changes", null, null, 1, null, 1200),
        io.github.mangi.eta.agent.remote.DesktopJob("bash-2", "bash", "npm test", "completed", null, null, 1, 1, 2, 4000),
        io.github.mangi.eta.agent.remote.DesktopJob("wf-1", "workflow", "release-check", "killed", null, null, null, 1, 3, 10),
    )

    @Test fun sessionSheetControlsLight() {
        val state = chatState().copy(permission = "workspace-write", goal = controlGoal, jobs = controlJobs,
            plan = io.github.mangi.eta.agent.remote.DesktopPlanState(active = true, pending = false))
        val catalog = io.github.mangi.eta.agent.remote.DesktopBridgeProtocol.parseCatalog(Json.parseToJsonElement(
            """{"default":{"provider":"deepseek","model":"deepseek-v4-pro"},"groups":[{"id":"deepseek","name":"DeepSeek","models":[
              {"id":"deepseek-v4-pro","name":"DeepSeek V4 Pro","reasoning":{"efforts":[{"id":"off"},{"id":"high"}],"defaultEffort":"high"}}]}]}""",
        ).jsonObject)
        val picker = DesktopChatProjector.modelPicker(catalog, state)
        val (efforts, effort) = DesktopChatProjector.reasoningEfforts(catalog, state)
        renderSheet("desktop-session-controls-light") { show ->
            val res = androidx.compose.ui.platform.LocalResources.current
            DesktopSessionSheet(show, state, picker, efforts, effort, allowModelChange = true, busy = false, onDismiss = {}, onModel = {}, onEffort = {},
                controls = DesktopControlRows(
                    permission = DesktopSessionControls.permissionName(res, "workspace-write"),
                    planOn = true,
                    goal = controlGoal.objective,
                    jobs = DesktopSessionControls.jobsSummary(res, controlJobs),
                ))
        }
    }

    @Test fun goalDialogLight() = renderSheet("desktop-goal-dialog-light") { show ->
        DesktopGoalDialog(show, "s1", controlGoal, onDismiss = {})
    }

    @Test fun goalDialogEmptyLight() = renderSheet("desktop-goal-dialog-empty-light") { show ->
        DesktopGoalDialog(show, "s1", null, onDismiss = {})
    }

    @Test fun jobsSheetLight() = renderSheet("desktop-jobs-sheet-light") { show ->
        DesktopJobsSheet(show, "s1", controlJobs, onDismiss = {})
    }

    @Test fun presetDialogLight() = renderSheet("desktop-preset-dialog-light") { show ->
        DesktopPresetDialog(if (show) listOf(
            io.github.mangi.eta.agent.remote.DesktopAgentPreset("standard", "standard", null, isDefault = true, broken = null),
            io.github.mangi.eta.agent.remote.DesktopAgentPreset("ptc", "ptc", null, isDefault = false, broken = null),
            io.github.mangi.eta.agent.remote.DesktopAgentPreset("lab", "Lab", null, isDefault = false, broken = "missing plugin"),
        ) else null, onDismiss = {}, onPick = {})
    }

    @Test fun modeStripLight() = renderSheet("desktop-mode-strip-light") { _ ->
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(top = 120.dp)) {
            DesktopModeStrip(plan = true, goal = controlGoal.copy(phase = "active"), onPlan = {}, onGoal = {}, liveJobs = 1)
            DesktopModeStrip(plan = false, goal = controlGoal, onPlan = {}, onGoal = {})
        }
    }

    @Test fun inputCardsLight() = renderSheet("desktop-input-cards-light") { _ ->
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(top = 120.dp)) {
            DesktopCommandSuggestions(listOf(
                io.github.mangi.eta.agent.remote.DesktopCommand("compact", "Compact the conversation history"),
                io.github.mangi.eta.agent.remote.DesktopCommand("goal", "Set or manage the session goal", "[<objective>|clear]"),
            )) {}
            DesktopRetryCard("rate limited: try again later", busy = false) {}
        }
    }

    @Test fun explicitRateLimitCardExplainsAndRetryRemainsUserAction() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var retries = 0
        val panel = Stage3TestPanel(controller.get()) {
            top.yukonga.miuix.kmp.basic.Scaffold {
                DesktopRetryCard("rate limited: try again later", busy = false) { retries++ }
            }
        }
        try {
            panel.advance(30)
            panel.capture("desktop-rate-limit39-light", windows = true)
            val context = controller.get()
            fun node(id: Int) = panel.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == context.getString(id) }
            }
            node(io.github.mangi.eta.R.string.desktop_connection_rate_limit)
            node(io.github.mangi.eta.R.string.desktop_failure_details)
            assertEquals(0, retries)
            panel.click(node(io.github.mangi.eta.R.string.desktop_retry_action))
            assertEquals(1, retries)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }

    @Test fun subagentSheetLight() = renderSheet("desktop-subagent-sheet-light") { show ->
        DesktopSubagentSheet(show, listOf(
            io.github.mangi.eta.agent.remote.DesktopSubagent("c9", "continuable", "检查注册页", "checker", 1, running = true,
                usage = io.github.mangi.eta.agent.remote.DesktopTokenTotals(1200, 300, 8000, 0)),
            io.github.mangi.eta.agent.remote.DesktopSubagent("c8", "one-shot", "整理依赖列表", null, 1,
                timing = io.github.mangi.eta.agent.remote.DesktopSubagentTiming(42_000, null, null, true)),
            io.github.mangi.eta.agent.remote.DesktopSubagent("x1", "external", "Codex 任务", null, 1),
        ), onDismiss = {}, onOpen = {})
    }

    @Test fun linkSettingsLight() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get()) {
            io.github.mangi.eta.ui.components.MiuixScaffoldPage(title = "电脑", onBack = {}) {
                desktopLinkSections(io.github.mangi.eta.agent.remote.DesktopLinkPrefs())
            }
        }
        try {
            panel.advance(30)
            val labels = panel.nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString() }
            // 2026122105：流光、胶囊、流体云搬进外观页「运行提示」，这里只留一行入口。
            assertTrue(labels.toString(), labels.any { it == "运行提示" || it == "Run Indicators" })
            assertTrue(labels.toString(), labels.none { "流体云" in it || it.contains("fluid", ignoreCase = true) })
            panel.capture("desktop-link-settings-light")
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }

    @Test fun sessionsLight() = renderSessions("desktop-sessions-light", dark = false)

    @Test fun sessionsCollapsedLight() = renderSessions("desktop-sessions-collapsed-light", dark = false, collapsed = setOf(RECENT_GROUP))

    @Test fun sessionsSearchLight() = renderSessions("desktop-sessions-search-light", dark = false, query = "数据库")

    @Test fun questionSheetLight() = renderSheet("desktop-question-sheet-light") { show ->
        DesktopQuestionSheet(if (show) DesktopAsk("q:q1", "s4", question.items, questionId = "q1") else null, onDismiss = {})
    }

    @Test fun planReviewSheetLight() {
        val plan = io.github.mangi.eta.agent.remote.DesktopBridgeProtocol.parseQuestionItems(Json.parseToJsonElement(
            """[{"id":"plan","question":"批准这个计划吗？","detail":"## 计划\n1. 给 `validate()` 加判空\n2. 补充登录表单单测\n3. 跑一遍回归","options":[{"label":"批准"},{"label":"修改"}],"intent":{"kind":"plan-review","approve":"批准"}}]""",
        ))
        renderSheet("desktop-plan-sheet-light") { show ->
            DesktopQuestionSheet(if (show) DesktopAsk("q:p", "s1", plan, questionId = "p") else null, onDismiss = {})
        }
    }

    @Test fun sessionsDark() = renderSessions("desktop-sessions-dark", dark = true)

    @Test fun chatLight() = renderChat("desktop-chat-light", dark = false)

    @Test fun chatDark() = renderChat("desktop-chat-dark", dark = true)

    /** 插件 1.1.0：会话自己这一轮结束、子代理还在后台跑。运行条照样亮着，写几个子代理在跑，按钮换成「查看」。 */
    @Test fun runStripWaitsForSubagents() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var stopped = 0
        var opened = 0
        val panel = Stage3TestPanel(controller.get()) {
            DesktopRunStrip(null, onStop = { stopped++ }, onDetails = {}, subagentsOnly = 2, onSubagents = { opened++ })
        }
        try {
            panel.advance(20)
            val res = controller.get().resources
            val texts = panel.nodes().flatMap { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().map { t -> t.text } }
            assertTrue(texts.toString(), res.getQuantityString(io.github.mangi.eta.R.plurals.desktop_subagents_working, 2, 2) in texts)
            assertTrue(texts.toString(), res.getString(io.github.mangi.eta.R.string.action_stop) !in texts)
            val view = res.getString(io.github.mangi.eta.R.string.task_notice_view)
            panel.click(panel.nodes().last { node -> node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().any { it.text == view } })
            panel.advance(5)
            assertEquals(1, opened)
            assertEquals(0, stopped)
            panel.capture("desktop-run-strip-subagents")
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }

    // —— 21 号 D12：定时任务、团队看板、上下文占用、耗时统计、文件 ——

    private val deskSchedules = listOf(
        io.github.mangi.eta.agent.remote.DesktopSchedule("a", "早报", "总结昨天合并的提交和还开着的 PR", "weekly", "active",
            scheduledAt = java.time.Instant.ofEpochMilli(now).plusSeconds(3_600).toString(),
            rule = io.github.mangi.eta.agent.remote.DesktopScheduleRule("09:00:00.000", java.time.ZoneId.systemDefault().id, listOf(1, 2, 3, 4, 5)),
            target = io.github.mangi.eta.agent.remote.DesktopScheduleTarget("session", sessionId = "s2")),
        io.github.mangi.eta.agent.remote.DesktopSchedule("b", "盯 CI", "看一眼主分支 CI，失败就把原因写下来", "every", "active",
            scheduledAt = java.time.Instant.ofEpochMilli(now).plusSeconds(600).toString(), running = true,
            rule = io.github.mangi.eta.agent.remote.DesktopScheduleRule(everySeconds = 1_800)),
        io.github.mangi.eta.agent.remote.DesktopSchedule("c", "周报", "生成本周周报", "cron", "paused", scheduledAt = null,
            rule = io.github.mangi.eta.agent.remote.DesktopScheduleRule(expression = "0 17 * * 5", timeZone = java.time.ZoneId.systemDefault().id)),
        io.github.mangi.eta.agent.remote.DesktopSchedule("d", "发版提醒", "提醒我检查发版清单", "at", "ended", scheduledAt = null,
            lastDelivery = io.github.mangi.eta.agent.remote.DesktopScheduleDelivery("x", java.time.Instant.ofEpochMilli(now).minusSeconds(86_400).toString(), "s4")),
    )

    private fun renderScheduleList(name: String, dark: Boolean) = renderSheet(name, dark) { _ ->
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(top = 24.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
            val grouped = DesktopScheduleText.ordered(deskSchedules).groupBy { if (it.active) 0 else if (it.paused) 1 else 2 }
            for ((group, rows) in grouped.toSortedMap()) {
                io.github.mangi.eta.ui.components.EtaListGroup(title = listOf("进行中", "已暂停", "已结束")[group]) {
                    rows.forEachIndexed { index, row ->
                        if (index > 0) io.github.mangi.eta.ui.components.EtaPreferenceDivider(false)
                        DesktopScheduleRow(row, onClick = {})
                    }
                }
            }
        }
    }

    @Test @Config(qualifiers = "+b+zh+Hans") fun deskSchedulesLight() = renderScheduleList("desk-schedules-light", dark = false)
    @Test @Config(qualifiers = "+b+zh+Hans") fun deskSchedulesDark() = renderScheduleList("desk-schedules-dark", dark = true)
    @Test fun deskSchedulesEnglish() = renderScheduleList("desk-schedules-en", dark = false)

    @Test @Config(qualifiers = "+b+zh+Hans") fun deskScheduleDetailLight() = renderSheet("desk-schedule-detail-light") { show ->
        if (show) DesktopScheduleDetail(deskSchedules[0], sessionTitle = { "整理 CI 缓存" }, onDismiss = {}, onEdit = {}, onOpenSession = {})
    }

    @Test @Config(qualifiers = "+b+zh+Hans") fun deskScheduleEditorLight() = renderSheet("desk-schedule-editor-light") { show ->
        if (show) DesktopScheduleEditor(null, onDismiss = {})
    }

    @Test @Config(qualifiers = "+b+zh+Hans") fun deskScheduleEditorWeeklyLight() = renderSheet("desk-schedule-editor-weekly-light") { show ->
        if (show) DesktopScheduleEditor(deskSchedules[0], onDismiss = {})
    }

    @Test @Config(qualifiers = "+b+zh+Hans") fun deskScheduleEditorWeeklyDark() = renderSheet("desk-schedule-editor-weekly-dark", dark = true) { show ->
        if (show) DesktopScheduleEditor(deskSchedules[0], onDismiss = {})
    }

    /** 折叠屏的小外屏：七个圆要在一行里，按钮要在屏幕内。 */
    @Test @Config(qualifiers = "+b+zh+Hans-w250dp-h380dp") fun deskScheduleEditorWeeklyNarrow() = renderSheet("desk-schedule-editor-weekly-narrow") { show ->
        if (show) DesktopScheduleEditor(deskSchedules[0], onDismiss = {})
    }

    /** 星期几：点一下选上、再点一下取消，读屏读完整的名字。 */
    @Test @Config(qualifiers = "+b+zh+Hans") fun weekdayPickerToggles() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val picked = androidx.compose.runtime.mutableStateOf(setOf(1, 2))
        val panel = Stage3TestPanel(controller.get(), dark = false) {
            io.github.mangi.eta.ui.components.EtaWeekdayPicker(picked.value, { day -> picked.value = if (day in picked.value) picked.value - day else picked.value + day })
        }
        try {
            panel.advance(10)
            fun day(name: String) = panel.nodes().single { node -> node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.contains(name) == true }
            assertTrue(day("星期六").boundsInRoot.height >= 48 * controller.get().resources.displayMetrics.density - 1)
            panel.click(day("星期六"))
            panel.click(day("星期一"))
            org.junit.Assert.assertEquals(setOf(2, 6), picked.value)
            org.junit.Assert.assertEquals(androidx.compose.ui.state.ToggleableState.On,
                day("星期六").config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ToggleableState))
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }

    /** 2026121708：DSH 0.2.1 的会话提醒——详情里没有「立即执行」「暂停」，新建只能选已有会话。 */
    @Test @Config(qualifiers = "+b+zh+Hans") fun deskReminderDetailLight() = renderSheet("desk-reminder-detail-light") { show ->
        if (show) DesktopScheduleDetail(deskSchedules[0], sessionTitle = { "整理 CI 缓存" }, onDismiss = {}, onEdit = {}, onOpenSession = {}, reminders = true)
    }

    @Test @Config(qualifiers = "+b+zh+Hans") fun deskReminderEditorLight() = renderSheet("desk-reminder-editor-light") { show ->
        if (show) DesktopScheduleEditor(null, onDismiss = {}, reminders = true)
    }

    @Test @Config(qualifiers = "+b+zh+Hans") fun deskReminderEditExistingLight() = renderSheet("desk-reminder-edit-existing-light") { show ->
        if (show) DesktopScheduleEditor(deskSchedules[0], onDismiss = {}, reminders = true)
    }

    @androidx.compose.runtime.Composable
    private fun deskPreview(show: Boolean, initial: DesktopDeskPart, state: io.github.mangi.eta.agent.remote.DesktopSessionState) {
        val selected = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(initial) }
        DesktopDeskSheet(selected.value.takeIf { show }, DesktopDeskPart.entries, state, true, { selected.value = it }, {})
    }

    private val deskTeam = io.github.mangi.eta.agent.remote.DesktopTeamBoard(true, listOf(
        io.github.mangi.eta.agent.remote.DesktopTeamTask("1", "拆分登录表单校验", "把 validate() 拆成独立函数", "completed", "alice", emptyList(), true),
        io.github.mangi.eta.agent.remote.DesktopTeamTask("2", "补注册页单测", "", "in_progress", "bob", emptyList(), true),
        io.github.mangi.eta.agent.remote.DesktopTeamTask("3", "更新 CHANGELOG", "", "pending", null, listOf("2"), false),
        io.github.mangi.eta.agent.remote.DesktopTeamTask("4", "检查埋点", "", "pending", null, emptyList(), true),
    ))

    @Test @Config(qualifiers = "+b+zh+Hans") fun deskTeamLight() = renderSheet("desk-team-light") { show ->
        deskPreview(show, DesktopDeskPart.Team, chatState().copy(team = deskTeam))
    }

    @Test @Config(qualifiers = "+b+zh+Hans") fun deskTeamOffLight() = renderSheet("desk-team-off-light") { show ->
        deskPreview(show, DesktopDeskPart.Team, chatState().copy(team = io.github.mangi.eta.agent.remote.DesktopTeamBoard(false, emptyList())))
    }

    private fun deskContextState() = chatState().copy(breakdown = io.github.mangi.eta.agent.remote.DesktopContextBreakdown(9_800, 14_600, 21_000))
        .let { it.copy(pressure = it.pressure?.copy(pressureTokens = 45_400, contextWindow = 128_000)) }

    @Test @Config(qualifiers = "+b+zh+Hans") fun deskContextLight() = renderSheet("desk-context-light") { show ->
        deskPreview(show, DesktopDeskPart.Context, deskContextState())
    }

    @Test @Config(qualifiers = "+b+zh+Hans") fun deskContextDark() = renderSheet("desk-context-dark", dark = true) { show ->
        deskPreview(show, DesktopDeskPart.Context, deskContextState())
    }

    @Test @Config(qualifiers = "+b+zh+Hans") fun deskLedgerRowsLight() = renderSheet("desk-ledger-rows-light") { _ ->
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(top = 24.dp)) {
            io.github.mangi.eta.ui.components.EtaListGroup {
                val base = io.github.mangi.eta.agent.remote.DesktopTurnLedger(
                    turn = 3, seq = 41, startedAt = 0, endedAt = 75_000, prompt = "跑一遍单测，把失败的修掉", scheduled = false, steps = 4,
                    llmMs = 60_000, toolMs = 9_500, toolCalls = 3, ttftMs = 2_000, ttftSteps = 4, decodeMs = 4_000, decodeTokens = 220,
                    inputTokens = 42_000, outputTokens = 1_800, cacheReadTokens = 36_000, cacheWriteTokens = 0, peakContext = 45_000,
                )
                LedgerTurnRow(base.copy(turn = 4, seq = 60, endedAt = null, prompt = "继续"))
                io.github.mangi.eta.ui.components.EtaPreferenceDivider(false)
                LedgerTurnRow(base)
                io.github.mangi.eta.ui.components.EtaPreferenceDivider(false)
                LedgerTurnRow(base.copy(turn = 2, seq = 20, scheduled = true, prompt = "总结昨天合并的提交和还开着的 PR", toolCalls = 1, toolMs = 800))
            }
        }
    }

    @Test @Config(qualifiers = "+b+zh+Hans") fun deskFileRowsLight() = renderSheet("desk-file-rows-light") { _ ->
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(top = 24.dp)) {
            io.github.mangi.eta.ui.components.EtaListGroup {
                FileRow("src", null, directory = true, kind = DesktopFileKind.Kind.Text, onClick = {})
                io.github.mangi.eta.ui.components.EtaPreferenceDivider(false)
                FileRow("README.md", "2.4 KB", directory = false, kind = DesktopFileKind.of("README.md"), onClick = {})
                io.github.mangi.eta.ui.components.EtaPreferenceDivider(false)
                FileRow("screenshot.png", "318 KB", directory = false, kind = DesktopFileKind.of("screenshot.png"), onClick = {})
                io.github.mangi.eta.ui.components.EtaPreferenceDivider(false)
                FileRow("spec.pdf", "1.2 MB", directory = false, kind = DesktopFileKind.of("spec.pdf"), onClick = {})
                io.github.mangi.eta.ui.components.EtaPreferenceDivider(false)
                FileRow("build.gradle.kts", "6 KB", directory = false, kind = DesktopFileKind.of("build.gradle.kts"), onClick = {})
            }
        }
    }
}
