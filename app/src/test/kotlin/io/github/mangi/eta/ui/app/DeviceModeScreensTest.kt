package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.getOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 主要页面的真机模式截图：浅色、深色、200% 字体，存到 build/reports/device-mode/。
 * 每张图都检查「不是整页空白」，PixelCopy 成功。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DeviceModeScreensTest {
    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    private fun check(name: String, shot: DeviceModeScreens.Shot, minInk: Int = 300) {
        assertEquals("$name: PixelCopy", android.view.PixelCopy.SUCCESS, shot.result)
        assertTrue("$name must not be blank (ink=${shot.ink})", shot.ink > minInk)
    }

    private fun variants(name: String, deviceMode: Boolean = true, minInk: Int = 300, content: @androidx.compose.runtime.Composable () -> Unit) {
        check("$name-light", DeviceModeScreens.capture("$name-light", deviceMode = deviceMode, content = content), minInk)
        check("$name-dark", DeviceModeScreens.capture("$name-dark", dark = true, deviceMode = deviceMode, content = content), minInk)
        check("$name-font200", DeviceModeScreens.capture("$name-font200", fontScale = 2f, deviceMode = deviceMode, content = content), minInk)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun sharedSkillImport() = variants("skills-transfer", deviceMode = false) {
        val timer = io.github.mangi.eta.ui.model.SkillItemUi("timer", "日程提醒", "提醒我处理日常事项。", "user", true, true, emptyList())
        io.github.mangi.eta.ui.screens.skills.AgentSkillsScreen(io.github.mangi.eta.ui.model.AgentSkillsUiState(listOf(timer)), {})
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun storageCleanup() = variants("storage-cleanup", deviceMode = false) {
        val usages = io.github.mangi.eta.agent.runtime.StorageCategory.entries.associateWith { category ->
            io.github.mangi.eta.core.StorageUsage(category.ordinal + 1, 1024L * 300 * category.ordinal + 256)
        }
        io.github.mangi.eta.ui.StorageCleanupContent(usages, null, null, {}, {}, {})
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun storageCleanupConfirmation() {
        val category = io.github.mangi.eta.agent.runtime.StorageCategory.GENERATED
        val cleared = mutableListOf<io.github.mangi.eta.agent.runtime.StorageCategory>()
        val shot = DeviceModeScreens.capture("storage-confirmation", deviceMode = false, act = { panel ->
            fun tap(label: String) {
                val node = panel.nodes().first { n ->
                    n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.any { it.text == label } == true
                }
                panel.click(node)
                panel.advance(30)
            }
            tap("生成的图片")
            tap("取消")
            assertTrue(cleared.isEmpty())
            tap("生成的图片")
            tap("确认清理")
            assertEquals(listOf(category), cleared)
            tap("生成的图片")
        }) {
            DeviceModeScreens.SettingsProviders {
                io.github.mangi.eta.ui.StorageCleanupContent(
                    mapOf(category to io.github.mangi.eta.core.StorageUsage(2, 2048)), null, null, {}, {}, cleared::add,
                )
            }
        }
        check("storage-confirmation", shot)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun dataBackupActions() = variants("backup-encryption", deviceMode = false) {
        DeviceModeScreens.SettingsProviders {
            io.github.mangi.eta.ui.screens.backup.DataBackupScreen(
                context = androidx.compose.ui.platform.LocalContext.current, onBack = {}, onReviewDevice = {},
                onExport = { _, _ -> error("Unexpected export") }, onImport = { _, _ -> error("Unexpected import") },
                onImportChats = { _, _, _ -> error("Unexpected chat import") },
            )
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    // 30 号：压暗 20%、输入框浅灰，整张图墨迹少，阈值放低。
    fun dataBackupPasswordPrompt() = variants("backup-password", deviceMode = false, minInk = 100) {
        DeviceModeScreens.SettingsProviders {
            io.github.mangi.eta.ui.screens.backup.BackupDialog(exporting = true, encrypted = true, onCancel = {}, onConfirm = {})
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun localCrashDiagnostics() = variants("local-crash-diagnostics", deviceMode = false) {
        io.github.mangi.eta.ui.LocalDiagnosticsContent(
            records = listOf(io.github.mangi.eta.agent.runtime.CrashRecord(1700000000000L, ":voice", "anr")),
            failed = false, onBack = {}, onRefresh = {}, onClear = {},
            // 31.2：最近启动耗时（三条冷启动出中位数，一条界面重开）。
            startups = listOf(
                io.github.mangi.eta.agent.runtime.StartupRecord(1700000400000L, "cold", 840, 120, 160, 560, 2026122201,
                    listOf("prefs" to 24L, "root" to 9L)),
                io.github.mangi.eta.agent.runtime.StartupRecord(1700000300000L, "warm", 310, 0, 0, 310, 2026122201),
                io.github.mangi.eta.agent.runtime.StartupRecord(1700000200000L, "cold", 1020, 140, 180, 700, 2026122201),
                io.github.mangi.eta.agent.runtime.StartupRecord(1700000100000L, "cold", 910, 130, 170, 610, 2026122201),
            ),
        )
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun safeMode() = variants("safe-mode", deviceMode = false) {
        io.github.mangi.eta.ui.SafeModeContent(crashes = 2, onContinue = {}, onShowDiagnostics = {}, onLeave = {})
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun powerKeyWake() {
        val base = io.github.mangi.eta.assistant.NativeAssistantUiState()
        variants("power-wake-off", deviceMode = false) { PowerWakeShot(base) }
        check("power-wake-pending", DeviceModeScreens.capture("power-wake-pending-light", deviceMode = false) {
            PowerWakeShot(base.copy(status = "AWAITING_KEY_TEST", backupExists = true, configured = true, canEnable = false,
                route = "adb", estimated = true))
        })
        check("power-wake-changed", DeviceModeScreens.capture("power-wake-changed-light", deviceMode = false) {
            PowerWakeShot(base.copy(status = "CONFIGURATION_CHANGED", backupExists = true, canEnable = false, canReapply = true,
                route = "root", error = "ADB_WIRELESS_DEBUGGING_OFF", adapter = io.github.mangi.eta.assistant.PowerKeyAdapter.HYPEROS))
        })
        check("power-wake-done", DeviceModeScreens.capture("power-wake-done-dark", dark = true, deviceMode = false) {
            PowerWakeShot(base.copy(status = "CONFIRMED_BY_USER", backupExists = true, configured = true, canEnable = false, route = "root"))
        })
    }

    /** 2026122205：悬浮胶囊重做。底下垫一页别的 App，看它浮在上面的样子；窗口宽度照真的那套算法来。 */
    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun phoneCapsule() {
        val running = io.github.mangi.eta.agent.overlay.AgentOverlayState.Initial
        val plan = running.copy(plan = io.github.mangi.eta.agent.tool.PlanTool.Progress(2, 5, "整理清单"),
            thought = "先看一下附近哪家还开着，再把常点的那杯加进购物车")
        val attention = running.copy(status = io.github.mangi.eta.agent.overlay.AgentOverlayStatus.ContinuationUnavailable)
        val paused = running.copy(phase = io.github.mangi.eta.agent.overlay.AgentOverlayPhase.PAUSED,
            status = io.github.mangi.eta.agent.overlay.AgentOverlayStatus.Paused)
        val one = listOf(io.github.mangi.eta.agent.overlay.OverlayTaskItem("a", "帮我点一杯冰拿铁送到公司"))
        val two = one + io.github.mangi.eta.agent.overlay.OverlayTaskItem("b", "把会议纪要改成待办清单")
        variants("capsule-thinking", deviceMode = false, minInk = 100) { CapsuleShot { PhoneCapsule(running, false, one) } }
        variants("capsule-plan", deviceMode = false, minInk = 100) { CapsuleShot { PhoneCapsule(plan, false, one) } }
        variants("capsule-attention", deviceMode = false, minInk = 100) { CapsuleShot { PhoneCapsule(attention, false, one) } }
        variants("capsule-active-plan", deviceMode = false) { CapsuleShot { PhoneCapsule(plan, true, one) } }
        variants("capsule-paused-two", deviceMode = false) { CapsuleShot { PhoneCapsule(paused, true, two) } }
    }

    /** 2026122105：电脑任务的悬浮胶囊，收起是一行，点开列出在跑的任务。 */
    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun desktopCapsule() {
        val tasks = listOf(
            io.github.mangi.eta.agent.overlay.DesktopCapsuleTask("s1", "整理本周周报"),
            io.github.mangi.eta.agent.overlay.DesktopCapsuleTask("s2", "修复登录页样式"),
        )
        variants("desktop-capsule-one", deviceMode = false, minInk = 100) {
            CapsuleShot { io.github.mangi.eta.agent.overlay.DesktopTaskCapsule(tasks.take(1), expanded = false,
                onToggleExpanded = {}, onOpenTask = {}, onOpenList = {}) }
        }
        variants("desktop-capsule-expanded", deviceMode = false) {
            CapsuleShot { io.github.mangi.eta.agent.overlay.DesktopTaskCapsule(tasks, expanded = true,
                onToggleExpanded = {}, onOpenTask = {}, onOpenList = {}) }
        }
    }

    @androidx.compose.runtime.Composable
    private fun PhoneCapsule(state: io.github.mangi.eta.agent.overlay.AgentOverlayState, expanded: Boolean,
        tasks: List<io.github.mangi.eta.agent.overlay.OverlayTaskItem>) =
        io.github.mangi.eta.agent.overlay.AgentOverlayCapsule(state = state, expanded = expanded, yielded = false,
            onToggleExpanded = {}, onCollapsedSettled = {}, onPause = {}, onResume = {}, onStop = {},
            onSupplementModeChange = {}, onSupplement = {}, tasks = tasks, selectedTaskId = tasks.first().id)

    /** 测试窗口最上面约 112px 不计入，胶囊往下挪一点再截；下面垫几条假的列表行。 */
    @androidx.compose.runtime.Composable
    private fun CapsuleShot(content: @androidx.compose.runtime.Composable () -> Unit) {
        val colors = io.github.mangi.eta.ui.theme.EtaTheme.colors
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(colors.canvas)) {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(start = 20.dp, end = 20.dp, top = 88.dp)) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size(108.dp, 22.dp).background(colors.textPrimary))
                repeat(7) { row ->
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(top = 16.dp)
                        .size((if (row % 3 == 2) 220 else 340).dp, 14.dp).background(colors.surfaceSunken))
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(top = 8.dp)
                        .size((if (row % 2 == 0) 260 else 180).dp, 14.dp).background(colors.surfaceSunken))
                }
            }
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(top = 84.dp)
                .width(360.dp).align(androidx.compose.ui.Alignment.TopCenter)) { content() }
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun taskCompletionCards() {
        val completed = io.github.mangi.eta.agent.runtime.RunPerformanceSummary(
            12700, 500, 7000, 4500, 0, 700, 2, 0, 3, 0, 0, 0, 0, 500, 1, emptyList(),
            reportedTokens = 1460, outcome = io.github.mangi.eta.agent.runtime.RunPerformanceSummary.Outcome.SUCCESS,
        )
        val answer = io.github.mangi.eta.ui.model.AgentMessageUi("assistant-card-1", "已整理好本次会议的三项待办。")
        val withSource = answer.copy(sources = listOf(io.github.mangi.eta.ui.model.MessageSourceUi("https://example.org/notes", "会议记录")))
        val failed = io.github.mangi.eta.ui.model.SystemNoticeMessageUi("assistant-card-1", io.github.mangi.eta.ui.model.SystemNoticeCode.RuntimeFailed,
            "第 2 步未能打开会议记录。")
        for ((name, metric, terminal) in listOf(
            Triple("success", completed, withSource),
            Triple("failure", completed.copy(outcome = io.github.mangi.eta.agent.runtime.RunPerformanceSummary.Outcome.FAILED), failed),
            Triple("no-evidence", completed.copy(reportedTokens = null), answer),
        )) {
            val store = io.github.mangi.eta.agent.runtime.TaskEvidenceStore.get(org.robolectric.RuntimeEnvironment.getApplication())
            val runId = "card-$name"
            if (name == "success") {
                val bitmap = android.graphics.Bitmap.createBitmap(360, 240, android.graphics.Bitmap.Config.ARGB_8888)
                try {
                    val canvas = android.graphics.Canvas(bitmap)
                    canvas.drawColor(android.graphics.Color.WHITE)
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.rgb(44, 85, 66)
                        textSize = 24f
                    }
                    canvas.drawText("Meeting notes", 24f, 60f, paint)
                    canvas.drawText("3 items", 24f, 100f, paint)
                    store.saveScreenshot(runId, store.generation(), bitmap)
                } finally { bitmap.recycle() }
                val call = io.github.mangi.eta.agent.model.AgentModelClient.ToolCall("call", "write_file", """{"content":"Agenda"}""")
                store.recordFile(runId, store.generation(), call, io.github.mangi.eta.agent.model.AgentModelClient.ToolResult(
                    """{"ok":true,"tool":"write_file","environment":"android","path":"/sdcard/Documents/会议待办.txt","mode":"overwrite","bytes_written":6,"size_bytes":6}"""))
            }
            variants("task-completion-$name", deviceMode = false) {
                androidx.compose.runtime.CompositionLocalProvider(io.github.mangi.eta.ui.components.LocalTurnReuse provides
                    io.github.mangi.eta.ui.components.TurnReuseSupport({}, {}, {})) {
                    val marker = io.github.mangi.eta.ui.model.SystemNoticeMessageUi(
                        "assistant-$runId-performance", io.github.mangi.eta.ui.model.SystemNoticeCode.RunPerformance,
                        org.json.JSONObject(metric.toJson()).put("answer_id", terminal.id).toString(),
                    )
                    DeviceModeScreens.Home(listOf(io.github.mangi.eta.ui.model.UserMessageUi("user-card", "帮我整理会议的待办事项。"),
                        terminal, marker), title = "会议待办")
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun roleplayFirstTurnTitle() = variants("roleplay-first-turn-title", deviceMode = false) {
        DeviceModeScreens.Home(
            listOf(
                io.github.mangi.eta.ui.model.UserMessageUi("roleplay-user", "雨停之前，我可以在书店看看星图吗？"),
                io.github.mangi.eta.ui.model.AgentMessageUi("roleplay-reply", "当然。窗边那本星图上有一行手写的坐标。"),
            ),
            title = "雨夜书店初遇",
        )
    }

    @Test fun homeNewConversation() = variants("home-new") { DeviceModeScreens.Home(emptyList(), title = null) }

    /** 09 第四期 4.1：有在跑的任务、最近的对话时，新对话页是工作台（问候一行 +「正在进行」「接着做」）。 */
    @Test fun homeWorkbench() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        DeviceModeScreens.seedWorkbenchTasks(context)
        try { variants("home-workbench") { DeviceModeScreens.HomeWorkbench() } }
        finally { DeviceModeScreens.clearWorkbenchTasks(context) }
    }

    @Test fun homeConversation() = variants("home-chat") {
        DeviceModeScreens.Home(DeviceModeScreens.sampleMessages, title = "整理本周工作进展")
    }

    @Test fun recheckAfterGivingUp() = check("home-recheck-light", DeviceModeScreens.capture("home-recheck-light") {
        DeviceModeScreens.Home(DeviceModeScreens.gaveUpMessages, title = "安装 Python 依赖")
    })

    /** 回复中选了别的模型：标题胶囊第二行是「→ 新模型 · 下一轮」（2026111601）。 */
    @Test fun modelQueuedForNextTurn() = check("home-queued-light", DeviceModeScreens.capture("home-queued-light") {
        val models = io.github.mangi.eta.ui.components.Stage3Models
        DeviceModeScreens.Home(DeviceModeScreens.sampleMessages, title = "整理本周工作进展",
            models = models.copy(queuedModel = models.providerGroups.single().models.last()), streaming = true)
    })

    /** 09 第二期 2.1：完成的一轮，思考和步骤收成一行；点一下展开。 */
    @Test fun processFolded() {
        check("home-fold-light", DeviceModeScreens.capture("home-fold-light") {
            DeviceModeScreens.Home(DeviceModeScreens.processMessages, title = "修复登录校验")
        })
        check("home-fold-expanded-light", DeviceModeScreens.capture("home-fold-expanded-light", act = { panel ->
            val row = panel.nodes().first { node ->
                node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)
                    ?.any { it.text.startsWith("过程") || it.text.startsWith("Process") } == true
            }
            panel.click(row)
        }) {
            DeviceModeScreens.Home(DeviceModeScreens.processMessages, title = "修复登录校验")
        })
    }

    /** 2026111610 真机反馈：点任务胶囊，详情固定在胶囊正下方居中弹出（以前跟着手指落点偏左偏右）。 */
    @Test fun taskCapsuleDetails() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val tasks = listOf(
            io.github.mangi.eta.agent.runtime.TaskNotificationState("capsule-a", "c2", "查一下明天的天气",
                io.github.mangi.eta.agent.overlay.AgentOverlayStatus.Reasoning),
            io.github.mangi.eta.agent.runtime.TaskNotificationState("capsule-b", "c3", "把会议纪要改成待办清单",
                io.github.mangi.eta.agent.overlay.AgentOverlayStatus.Reasoning),
        )
        io.github.mangi.eta.agent.runtime.AgentExecutionService.updateTasks(context, tasks)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        try {
            check("task-capsule-open-light", DeviceModeScreens.capture("task-capsule-open-light", act = { panel ->
                // 故意点胶囊靠左的位置：详情仍应在胶囊正下方居中。
                val capsule = panel.nodes().first { node ->
                    node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick) != null &&
                        node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)
                            ?.any { it.contains("2") } == true && node.boundsInRoot.height < 140f
                }
                val b = capsule.boundsInRoot
                val down = android.os.SystemClock.uptimeMillis()
                panel.touch(android.view.MotionEvent.ACTION_DOWN, b.left + 8f, b.center.y, down)
                panel.advance(2)
                panel.touch(android.view.MotionEvent.ACTION_UP, b.left + 8f, b.center.y, down)
                panel.advance(40)
            }) {
                // 与 App 一样放在浮层宿主里：小窗画在宿主层，不另开窗口。
                io.github.mangi.eta.ui.components.EtaAppOverlayHost {
                    DeviceModeScreens.Home(DeviceModeScreens.sampleMessages, title = "整理本周工作进展")
                }
            })
        } finally {
            io.github.mangi.eta.agent.runtime.AgentExecutionService.updateTasks(context, emptyList())
            io.github.mangi.eta.agent.runtime.dismissRetainedTaskCardsForTest(context)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
    }

    /** 09 第五期 5.1：消息多选——选中的消息浅色底 + 右上角对勾，输入框换成「已选 N 条 · 复制 · 分享 · 取消」。 */
    @Test fun messageMultiSelect() {
        for (dark in listOf(false, true)) {
            val name = if (dark) "home-multiselect-dark" else "home-multiselect-light"
            val state = io.github.mangi.eta.ui.components.MessageSelectionState()
            check(name, DeviceModeScreens.capture(name, dark = dark, act = { state.start("u1"); state.toggle("a1") }) {
                androidx.compose.runtime.CompositionLocalProvider(io.github.mangi.eta.ui.components.LocalMessageSelection provides state) {
                    DeviceModeScreens.Home(DeviceModeScreens.sampleMessages, title = "整理本周工作进展")
                }
            })
        }
    }

    /** 提示条跟随页面颜色：浅色页白色胶囊、深色页深灰胶囊（2026111606 用户反馈：浅色页上弹出黑胶囊不协调）。 */
    @Test fun toastFollowsPage() {
        for (dark in listOf(false, true)) {
            val name = if (dark) "toast-dark" else "toast-light"
            check(name, DeviceModeScreens.capture(name, dark = dark) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                    DeviceModeScreens.Home(DeviceModeScreens.sampleMessages, title = "整理本周工作进展")
                    io.github.mangi.eta.ui.components.EtaToast("已切换到 Example Model", {},
                        androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top = 8.dp, start = 16.dp, end = 16.dp),
                        durationMillis = 60_000)
                }
            })
        }
    }

    /** 电脑会话页与首页统一：顶部玻璃控件浮在消息上，没有实底顶栏。 */
    @Test fun desktopChat() = variants("desktop-chat") { DeviceModeScreens.DesktopChat() }

    @Test fun homeUnseenDot() {
        try { check("home-unseen-light", DeviceModeScreens.capture("home-unseen-light") { DeviceModeScreens.HomeWithUnseen() }) }
        finally { io.github.mangi.eta.agent.runtime.FinishedUnseen.resetForTest() }
    }

    /** 选择文字面板的内容：整轮思考与回答在同一个可选区域（09 第零期 0.4）。 */
    @Test fun turnSelectionPanel() = variants("selection-panel", deviceMode = false) {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()
            .background(io.github.mangi.eta.ui.theme.EtaTheme.colors.surface).padding(16.dp)) {
            io.github.mangi.eta.ui.components.TurnSelectionContent(listOf(
                io.github.mangi.eta.ui.components.TurnSegment("先看一下登录页的报错：密码框校验把空格也算成了字符。", thinking = true),
                io.github.mangi.eta.ui.components.TurnSegment("我先读一下校验函数，再改。", thinking = false),
                io.github.mangi.eta.ui.components.TurnSegment("改完要跑一遍测试，确认没有别的地方依赖原来的行为。", thinking = true),
                io.github.mangi.eta.ui.components.TurnSegment("修好了：去掉首尾空格后再校验，测试 12 项全部通过。", thinking = false),
            ))
        }
    }

    /** 终端页顶部换成玻璃控件（返回圆钮 + 标题胶囊）。 */
    // 终端占位是深色底、少量浅色字，深色模式下「反差像素」本来就少，门槛放低。
    @Test fun terminalTopBar() = variants("terminal", minInk = 60) { DeviceModeScreens.TerminalShell() }

    @Test fun sidebarOpen() = variants("sidebar") {
        DeviceModeScreens.Home(DeviceModeScreens.sampleMessages, title = "整理本周工作进展", paneOpen = true)
    }

    // 设置类页面：COUI 顶栏着色器本机编译不了，走测试骨架（见 DeviceModeScreens.capture）。
    @Test fun settings() = variants("settings", deviceMode = false) { DeviceModeScreens.Settings() }

    @Test fun appearanceSettings() = variants("appearance", deviceMode = false) { DeviceModeScreens.Appearance() }
    /** 外观页的运行流光开关（第 7 期起只剩屏幕边光）。 */
    @Test fun runningLightAppearance() = variants("running-light", deviceMode = false) { DeviceModeScreens.RunningLightAppearance() }

    /** 2026122105：外观页的「运行提示」——手机任务、电脑任务在跑时的流光和进度显示放在一起（滚到电脑任务那组）。 */
    @Test fun runIndicatorsAppearance() {
        val shot = DeviceModeScreens.capture("run-indicators-light", deviceMode = false, act = { panel ->
            val list = panel.nodes().first { it.config.contains(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex) }
            list.config[androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex].action!!.invoke(3)
        }) { DeviceModeScreens.Appearance() }
        check("run-indicators-light", shot)
    }

    /** 09 第三期 3.1：设置 › 模型预设（改名、删除在点一行弹出的菜单里）。 */
    @Test fun modelPresets() {
        kotlinx.coroutines.runBlocking {
            io.github.mangi.eta.data.repository.ModelPresetRepository.save(listOf(
                io.github.mangi.eta.data.model.ModelPreset("p1", "日常", "missing-a", io.github.mangi.eta.data.model.ReasoningEffort.OFF),
                io.github.mangi.eta.data.model.ModelPreset("p2", "深度", "missing-b", io.github.mangi.eta.data.model.ReasoningEffort.HIGH),
            ))
        }
        try {
            check("model-presets-light", DeviceModeScreens.capture("model-presets-light", deviceMode = false) {
                DeviceModeScreens.SettingsProviders { io.github.mangi.eta.ui.screens.settings.ModelPresetsScreen(onBack = {}) }
            })
        } finally {
            kotlinx.coroutines.runBlocking { io.github.mangi.eta.data.repository.ModelPresetRepository.save(emptyList()) }
        }
    }
}

/** 宽屏（平板、横屏）：侧栏常驻在左边。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w900dp-h700dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DeviceModeWideScreensTest {
    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    @Test fun homeWide() {
        val shot = DeviceModeScreens.capture("wide-home-chat") {
            DeviceModeScreens.Home(DeviceModeScreens.sampleMessages, title = "整理本周工作进展")
        }
        assertTrue("wide home must not be blank (ink=${shot.ink})", shot.ink > 300)
    }

    @Test fun settingsWide() {
        val shot = DeviceModeScreens.capture("wide-settings", deviceMode = false) { DeviceModeScreens.Settings() }
        assertTrue("wide settings must not be blank (ink=${shot.ink})", shot.ink > 300)
    }
}

@androidx.compose.runtime.Composable
private fun PowerWakeShot(state: io.github.mangi.eta.assistant.NativeAssistantUiState) {
    androidx.compose.foundation.layout.Column(
        androidx.compose.ui.Modifier.fillMaxSize().background(io.github.mangi.eta.ui.theme.EtaTheme.colors.surface)
            .verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp),
    ) {
        io.github.mangi.eta.ui.NativeAssistantSheetContent(state, samsung = true, actions = io.github.mangi.eta.ui.NativeAssistantActions())
    }
}
