package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.repository.CommonTask
import io.github.mangi.eta.ui.model.*
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.Scaffold

internal val Stage3Models = AgentModelPickerUiState(selectedModel = AgentModelOptionUi("model-a", "provider", "Provider", "openai", "gpt-test", "Example Model", 128000, true, true, true),
    providerGroups = listOf(AgentModelProviderGroupUi("provider", "Provider", "openai", listOf(
        AgentModelOptionUi("model-a", "provider", "Provider", "openai", "gpt-test", "Example Model", 128000, true, true, true),
        AgentModelOptionUi("model-b", "provider", "Provider", "openai", "gpt-small", "Small Model", 32000)))))

@Composable
internal fun Stage3ChatFixture(messages: List<AgentChatMessageUi> = emptyList(), streaming: Boolean = false,
    shortcuts: ChatHomeShortcuts = ChatHomeShortcuts(), onSubmit: (String) -> Unit = {}, onToast: (String) -> Unit = {}) {
    CompositionLocalProvider(LocalChatHomeShortcuts provides shortcuts, LocalChatToast provides onToast) {
        Scaffold(contentWindowInsets = WindowInsets(0.dp)) {
            Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas)) {
                HomeConversationTopBar(Stage3Models, streaming, false, AgentContextUsageUi(12500, 128000), true, messages.isNotEmpty(), null,
                    {}, {}, {}, {}, {}, {}, {}, {})
                AgentChatBody(messages, Stage3Models, false, "", streaming, ReasoningEffort.OFF, listOf(ReasoningEffort.OFF, ReasoningEffort.HIGH),
                    emptyList(), emptyList(), messageEdit = null, onReasoningEffortChange = {}, onCompactContext = {}, canCompactContext = true,
                    onModelSelected = {}, onSubmit = onSubmit, onStop = {}, onAttachImage = {}, onRemoveImage = {}, onAttachFiles = {}, onAttachFolder = {},
                    onAttachFilePath = {}, onRemoveFileReference = {}, onEditMessage = {}, onCancelMessageEdit = {}, onDeleteMessage = {},
                    onRegenerateMessage = {}, onSelectReplyCandidate = { _, _ -> }, onSuggestionClick = onSubmit, onRunTraceClick = {}, onOpenBrowser = {},
                    modifier = Modifier.weight(1f))
            }
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeConversationPresentationTest {
    @org.junit.Before fun initializeSettings() {
        io.github.mangi.eta.data.datastore.SettingsDataStore.init(org.robolectric.RuntimeEnvironment.getApplication())
    }
    @Test fun exampleFillsComposerWithoutSendingAndSavedTaskUsesItsExecutionCallback() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val submitted = mutableListOf<String>(); val run = mutableListOf<String>()
        val task = CommonTask("saved", "Saved task", "Read my agenda", "synthetic")
        val panel = Stage3TestPanel(controller.get()) {
            Stage3ChatFixture(shortcuts = ChatHomeShortcuts(tasks = listOf(task), onRunTask = { run += it.id }), onSubmit = { submitted += it })
        }
        try {
            panel.advance(30)
            val title = controller.get().getString(R.string.eta_example_coffee)
            panel.click(panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == title } == true })
            panel.advance(10)
            val input = panel.nodes().first { it.config.getOrNull(SemanticsProperties.EditableText) != null }
            assertEquals(controller.get().getString(R.string.eta_prompt_coffee), input.config[SemanticsProperties.EditableText].text)
            assertTrue(submitted.isEmpty())
            panel.click(panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == task.name } == true })
            assertEquals(listOf(task.id), run); assertTrue(submitted.isEmpty())
        } finally { panel.close(); controller.pause().stop().destroy() }
    }

    /** 07 第三期：回复进行中也能打开模型菜单，选中的模型这一轮回复完后才换（不再提示「锁定」）。 */
    @Test fun modelPillStillOpensWhileReplying() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val notices = mutableListOf<String>()
        val panel = Stage3TestPanel(controller.get()) { Stage3ChatFixture(streaming = true, onToast = { notices += it }) }
        try {
            panel.advance(20)
            panel.click(panel.nodes().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Example Model") == true })
            panel.advance(10)
            assertTrue("no lock notice while a reply is running: $notices", notices.isEmpty())
            assertTrue(panel.nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text.contains("Example Model") } == true })
        } finally { panel.close(); controller.pause().stop().destroy() }
    }

    @Test fun settingsModelSearchSelectionAndExistingCommandsStayReachable() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val actions = mutableListOf<String>()
        var selected by mutableStateOf(Stage3Models.selectedModel!!)
        val models = (1..9).map { selected.copy(id = "choice-$it", displayName = "Choice $it") }
        val panel = Stage3TestPanel(controller.get()) {
            EtaAppOverlayHost {
                HomeConversationTopBar(Stage3Models.copy(selectedModel = selected,
                    providerGroups = listOf(Stage3Models.providerGroups.single().copy(models = models))),
                    false, false, AgentContextUsageUi(12500, 128000), true, true, null,
                    {}, {}, {}, {}, { id -> actions += id; selected = models.first { it.id == id } },
                    { actions += "compact" }, { actions += "export" }, { actions += "manage" })
            }
        }
        fun open() {
            panel.click(panel.nodes().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(selected.displayName) == true })
            panel.advance(35)
        }
        fun search(query: String) {
            panel.nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null }
                .config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(query))
            panel.advance(8)
        }
        fun clickText(text: String) = panel.click(panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == text } == true })
        try {
            panel.advance(25); open(); search("Choice 9")
            assertFalse(panel.nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Choice 1" } == true })
            panel.capture("model-settings-search")
            clickText("Choice 9"); panel.advance(35)
            assertEquals(listOf("choice-9"), actions)
            // 「压缩」挪到上下文圆环、「导出」挪到侧栏长按；模型小窗里保留「管理模型…」。
            for ((id, action) in listOf(R.string.eta_manage_models_ellipsis to "manage")) {
                open(); search("no matching model")
                clickText(controller.get().getString(id)); panel.advance(35)
                assertEquals(action, actions.last())
            }
        } finally { panel.close(); controller.pause().stop().destroy() }
    }

    /** 09 第二期 2.2：有标题时，右上角「…」里有「重命名」「导出」；新对话没有。34 号第 4 节起模型面板里不再放第二份。 */
    @Test fun moreMenuRenamesAndExportsTheConversation() {
        for (modelCount in listOf(2, 9)) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val actions = mutableListOf<String>()
            val base = Stage3Models.selectedModel!!
            val models = (1..modelCount).map { base.copy(id = "m$it", displayName = "Model $it") }
            var title by mutableStateOf<String?>("修复登录校验")
            val panel = Stage3TestPanel(controller.get()) {
                EtaAppOverlayHost {
                    HomeConversationTopBar(Stage3Models.copy(selectedModel = models.first(),
                        providerGroups = listOf(Stage3Models.providerGroups.single().copy(models = models))),
                        false, false, AgentContextUsageUi(12500, 128000), true, true, null,
                        {}, {}, {}, {}, {}, {}, { actions += "export" }, {},
                        conversationTitle = title, onRename = { actions += "rename" })
                }
            }
            val rename = controller.get().getString(R.string.action_rename)
            val export = controller.get().getString(R.string.action_export)
            fun texts() = panel.nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }
            fun open() {
                panel.click(panel.nodes().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { d -> d == controller.get().getString(R.string.eta_more) } == true })
                panel.advance(35)
            }
            fun clickText(text: String) {
                panel.click(panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == text } == true })
                panel.advance(35)
            }
            try {
                panel.advance(25)
                open(); clickText(rename)
                open(); clickText(export)
                assertEquals("models=$modelCount", listOf("rename", "export"), actions)
                title = null; panel.advance(10)
                open()
                assertFalse("models=$modelCount: new conversation has no rename", rename in texts())
                assertFalse("models=$modelCount: new conversation has no export", export in texts())
            } finally { panel.close(); controller.pause().stop().destroy() }
        }
    }

    /** 09 第三期 3.1：标题胶囊菜单最上面一段是模型预设；点了走 onApplyPreset，模型停用的置灰。 */
    @Test fun titleCapsuleMenuAppliesModelPresets() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val applied = mutableListOf<String>()
        val base = Stage3Models.selectedModel!!
        val models = listOf(base.copy(id = "m1", displayName = "Model 1"), base.copy(id = "m2", displayName = "Model 2"))
        val presets = listOf(
            io.github.mangi.eta.data.model.ModelPreset("p1", "Daily", "m1", io.github.mangi.eta.data.model.ReasoningEffort.OFF),
            io.github.mangi.eta.data.model.ModelPreset("p2", "Deep", "m2", io.github.mangi.eta.data.model.ReasoningEffort.HIGH),
            io.github.mangi.eta.data.model.ModelPreset("p3", "Gone", "removed", io.github.mangi.eta.data.model.ReasoningEffort.HIGH),
        )
        val panel = Stage3TestPanel(controller.get()) {
            EtaAppOverlayHost {
                HomeConversationTopBar(Stage3Models.copy(selectedModel = models.first(),
                    providerGroups = listOf(Stage3Models.providerGroups.single().copy(models = models))),
                    false, false, AgentContextUsageUi(12500, 128000), true, true, null,
                    {}, {}, {}, {}, {}, {}, {}, {},
                    presets = presets, reasoningEffort = io.github.mangi.eta.data.model.ReasoningEffort.OFF,
                    onApplyPreset = { applied += it.id }, onSavePreset = {})
            }
        }
        fun node(text: String) = panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == text } == true }
        fun open() {
            panel.click(panel.nodes().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { d -> "Model 1" in d } == true })
            panel.advance(35)
        }
        try {
            panel.advance(25)
            open()
            assertTrue(panel.nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == controller.get().getString(R.string.model_presets_save) } == true })
            panel.click(node("Deep")); panel.advance(35)
            assertEquals(listOf("p2"), applied)
            open()
            // 模型已停用的预设不可点。
            var target: SemanticsNode? = node("Gone")
            while (target != null && target.config.getOrNull(SemanticsActions.OnClick) == null) target = target.parent
            assertTrue("unavailable preset must be disabled", target == null || target.config.contains(SemanticsProperties.Disabled))
        } finally { panel.close(); controller.pause().stop().destroy() }
    }

    /** 09 第三期 3.2：长按回答 →「换模型重答…」→ 在原位置选模型，回调带上这条回答和选的模型；不提供时没有这一项。 */
    @Test fun assistantLongPressRegeneratesWithAnotherModel() {
        for (supported in listOf(true, false)) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val picked = mutableListOf<Pair<String, String>>()
            val base = Stage3Models.selectedModel!!
            val models = Stage3Models.copy(selectedModel = base.copy(id = "m1", displayName = "Model 1"),
                providerGroups = listOf(Stage3Models.providerGroups.single().copy(models = listOf(
                    base.copy(id = "m1", displayName = "Model 1"), base.copy(id = "m2", displayName = "Model 2")))))
            val support = RegenerateWithModelSupport(models) { id, model -> picked += id to model }
            val panel = Stage3TestPanel(controller.get()) {
                EtaAppOverlayHost {
                    CompositionLocalProvider(LocalRegenerateWithModel provides support.takeIf { supported }) {
                        Box(Modifier.padding(top = 64.dp)) {
                            ChatMessageItem(AgentMessageUi("answer", "A completed answer"), {}, {}, {}, false, showMessageActions = true)
                        }
                    }
                }
            }
            val label = controller.get().getString(R.string.regenerate_with_model_ellipsis)
            fun clickText(text: String) {
                panel.click(panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == text } == true })
                panel.advance(35)
            }
            try {
                panel.advance(25)
                val point = panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "A completed answer" } == true }.boundsInRoot.center
                val down = android.os.SystemClock.uptimeMillis()
                panel.touch(android.view.MotionEvent.ACTION_DOWN, point.x, point.y, down)
                panel.advance(45)
                panel.touch(android.view.MotionEvent.ACTION_UP, point.x, point.y, down)
                panel.advance(35)
                if (!supported) {
                    assertFalse("desktop sessions must not offer it", label in popupTexts())
                    continue
                }
                assertTrue("missing $label in ${popupTexts()}", label in popupTexts())
                clickText(label)
                clickText("Model 2")
                assertEquals(listOf("answer" to "m2"), picked)
            } finally { panel.close(); controller.pause().stop().destroy() }
        }
    }

    /** 09 第四期 4.1：新对话页工作台的每一行都走对应的回调；没有任务和最近对话时不出现。 */
    @Test fun homeWorkbenchRowsOpenTheirTargets() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val context = controller.get()
        val opened = mutableListOf<String>()
        io.github.mangi.eta.agent.runtime.AgentExecutionService.updateTasks(context, listOf(
            io.github.mangi.eta.agent.runtime.TaskNotificationState("wb-run", "other", "Running elsewhere",
                io.github.mangi.eta.agent.overlay.AgentOverlayStatus.Reasoning)))
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val recent = listOf(ConversationSummaryUi("r1", "Recent one", "", "13:20", 2L, ConversationModeUi.Chat),
            ConversationSummaryUi("r2", "Recent two", "", "Yesterday", 1L, ConversationModeUi.Chat))
        var shortcuts by mutableStateOf(ChatHomeShortcuts(recent = recent, onOpenConversation = { opened += "conv:$it" },
            onOpenDesktopSession = { opened += "desk:$it" }, onOpenTasks = { opened += "tasks" }))
        val panel = Stage3TestPanel(context) {
            EtaAppOverlayHost { CompositionLocalProvider(LocalChatHomeShortcuts provides shortcuts) { HomeEmptyState(true, {}) } }
        }
        fun texts() = panel.nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }
        fun clickText(text: String) { panel.click(panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == text } == true }); panel.advance(5) }
        try {
            panel.advance(40)
            assertTrue(context.getString(R.string.home_workbench_running) in texts())
            clickText("Running elsewhere"); clickText("Recent two")
            assertEquals(listOf("conv:other", "conv:r2"), opened)
            // 没有任务、没有最近对话：保持原来的空白页（不出现两段标题）。
            io.github.mangi.eta.agent.runtime.AgentExecutionService.updateTasks(context, emptyList())
            io.github.mangi.eta.agent.runtime.dismissRetainedTaskCardsForTest(context)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            shortcuts = shortcuts.copy(recent = emptyList()); panel.advance(20)
            assertFalse(context.getString(R.string.home_workbench_running) in texts())
            assertFalse(context.getString(R.string.home_workbench_recent) in texts())
        } finally {
            io.github.mangi.eta.agent.runtime.AgentExecutionService.updateTasks(context, emptyList())
            io.github.mangi.eta.agent.runtime.dismissRetainedTaskCardsForTest(context)
            panel.close(); controller.pause().stop().destroy()
        }
    }

    @Test fun assistantLongPressExposesCopyRegenerateAndDelete() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get()) {
            EtaAppOverlayHost { Box(Modifier.padding(top = 64.dp)) { ChatMessageItem(AgentMessageUi("answer", "A completed answer"), {}, {}, {}, false, showMessageActions = true) } }
        }
        try {
            panel.advance(25)
            val node = panel.nodes().first { it.config.getOrNull(SemanticsActions.OnLongClick) != null }
            val point = panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "A completed answer" } == true }.boundsInRoot.center
            val down = android.os.SystemClock.uptimeMillis()
            panel.touch(android.view.MotionEvent.ACTION_DOWN, point.x, point.y, down)
            panel.advance(45)
            panel.touch(android.view.MotionEvent.ACTION_UP, point.x, point.y, down)
            panel.advance(35)
            // 阶段 11：长按菜单是贴着回答弹出的气泡（独立弹窗窗口），在所有窗口里找。
            val texts = popupTexts()
            for (id in listOf(R.string.copy_answer, R.string.ui_regenerate_reply_84a7d9, R.string.ui_delete_3755f5))
                assertTrue("Missing assistant action $id in $texts", controller.get().getString(id) in texts)
        } finally { panel.close(); controller.pause().stop().destroy() }
    }

    /** 2026120303 反馈：长按回答 →「选择文本」以前没反应（点菜单项时菜单把 menu 关了，面板条件是 menu && selectingText）。 */
    @Test fun assistantLongPressSelectTextOpensTheSelectionSheet() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get()) {
            EtaAppOverlayHost { Box(Modifier.padding(top = 64.dp)) { ChatMessageItem(AgentMessageUi("answer", "A completed answer"), {}, {}, {}, false, showMessageActions = true) } }
        }
        val selectText = controller.get().getString(R.string.eta_select_text)
        val copyAll = controller.get().getString(R.string.eta_copy_all)
        try {
            panel.advance(25)
            val point = panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "A completed answer" } == true }.boundsInRoot.center
            val down = android.os.SystemClock.uptimeMillis()
            panel.touch(android.view.MotionEvent.ACTION_DOWN, point.x, point.y, down)
            panel.advance(45)
            panel.touch(android.view.MotionEvent.ACTION_UP, point.x, point.y, down)
            panel.advance(35)
            assertTrue("missing $selectText in ${popupTexts()}", selectText in popupTexts())
            panel.click(panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == selectText } == true })
            panel.advance(60)
            val texts = panel.nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } } + popupTexts()
            assertTrue("selection sheet did not open: $texts", copyAll in texts)
        } finally { panel.close(); controller.pause().stop().destroy() }
    }

    /** 2026120401 反馈：长按菜单字大、框大。条目 17sp（与页面行同号），小窗不超过 240dp 宽。 */
    @Test @org.robolectric.annotation.Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun longPressMenuUsesMenuTypeAndCompactWidth() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get()) {
            EtaAppOverlayHost { Box(Modifier.padding(top = 64.dp)) { ChatMessageItem(AgentMessageUi("answer", "好的，本周三个项目的进展如下"), {}, {}, {}, false, showMessageActions = true) } }
        }
        val copy = controller.get().getString(R.string.copy_answer)
        try {
            panel.advance(25)
            val point = panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text.startsWith("好的") } == true }.boundsInRoot.center
            val down = android.os.SystemClock.uptimeMillis()
            panel.touch(android.view.MotionEvent.ACTION_DOWN, point.x, point.y, down)
            panel.advance(45)
            panel.touch(android.view.MotionEvent.ACTION_UP, point.x, point.y, down)
            panel.advance(40)
            panel.capture("menu-compact-zh")
            val item = panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == copy } == true }
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            item.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            assertEquals(17f, layouts.single().layoutInput.style.fontSize.value, 0.01f)
            // 条目所在的整行（可点的那一层）就是小窗内容宽度。
            val density = controller.get().resources.displayMetrics.density
            val row = panel.nodes().filter { it.config.getOrNull(SemanticsActions.OnClick) != null && item.boundsInRoot.center.let { c -> it.boundsInRoot.contains(c) } }
                .minByOrNull { it.boundsInRoot.width }!!
            assertTrue("menu row ${row.boundsInRoot.width / density}dp", row.boundsInRoot.width <= 240 * density + 1)
        } finally { panel.close(); controller.pause().stop().destroy() }
    }

    @Test fun inlineEditorSendsOnlyTheEditedTextThroughTheExistingCallback() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val submitted = mutableListOf<String>()
        val panel = Stage3TestPanel(controller.get()) {
            CompositionLocalProvider(LocalChatInlineEditor provides ChatInlineEditor("user", "Original", false, { submitted += it }, {})) {
                ChatMessageItem(UserMessageUi("user", "Original"), {}, {}, {}, false, isEditing = true, messageActionsEnabled = false)
            }
        }
        try {
            panel.advance(20)
            panel.nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null }.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("Edited"))
            panel.advance(2)
            assertTrue(submitted.isEmpty())
            panel.click(panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == controller.get().getString(R.string.eta_edit_resend) } == true })
            assertEquals(listOf("Edited"), submitted)
        } finally { panel.close(); controller.pause().stop().destroy() }
    }

    @Test fun captureHomeLightDarkAndLargeType() {
        for ((name, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font-200", false, 2f))) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val panel = Stage3TestPanel(controller.get(), dark, scale) { Stage3ChatFixture() }
            try { panel.advance(40); panel.capture("home-$name") }
            finally { panel.close(); controller.pause().stop().destroy() }
        }
    }

    @Test fun captureConversationAndSidebar() {
        for (dark in listOf(false, true)) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val panel = Stage3TestPanel(controller.get(), dark) {
                Stage3ChatFixture(listOf(UserMessageUi("u", "请比较这两种方案，并给出示例代码。"),
                    ThinkingMessageUi("t", "检查了两个方案的执行步骤。", false, 3),
                    AgentMessageUi("a", "### 方案比较\n\n两种方案都支持离线处理。\n\n| 方案 | 优点 |\n| --- | --- |\n| A | 简单易用 |\n| B | 灵活配置 |\n\n```kotlin\nval result = tasks.map { it.title }\n```")))
            }
            try { panel.advance(50); panel.capture("conversation-${if (dark) "dark" else "light"}") }
            finally { panel.close(); controller.pause().stop().destroy() }
        }
    }

    /** 所有窗口（含弹窗）里 Compose 语义树上的文字。 */
    private fun popupTexts(): List<String> {
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        @Suppress("UNCHECKED_CAST")
        val roots = global.javaClass.getMethod("getWindowViews").invoke(global) as List<android.view.View>
        val out = mutableListOf<String>()
        fun walk(view: android.view.View) {
            if (view is androidx.compose.ui.platform.ViewRootForTest) {
                view.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false).forEach { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
                }
            }
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        roots.forEach(::walk)
        return out
    }
}
