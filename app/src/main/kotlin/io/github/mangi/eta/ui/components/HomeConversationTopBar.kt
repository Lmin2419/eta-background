package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.theme.EtaTypography
import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import io.github.mangi.eta.ui.components.coui.EtaMenuAnchor
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import io.github.mangi.eta.ui.theme.EtaElevation
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import io.github.mangi.eta.agent.overlay.localizedText
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import io.github.mangi.eta.ui.model.TaskVisualStatus
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.TtsProvider
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import io.github.mangi.eta.ui.model.*
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

internal val LocalChatToast = staticCompositionLocalOf<(String) -> Unit> { {} }

@Composable
internal fun HomeConversationTopBar(
    models: AgentModelPickerUiState, isStreaming: Boolean, isCompacting: Boolean,
    usage: AgentContextUsageUi,
    canCompact: Boolean,
    canExport: Boolean,
    character: RoleplayChatUi?,
    onHistory: () -> Unit, onNew: () -> Unit, onTasks: () -> Unit,
    onCharacter: () -> Unit, onModel: (String) -> Unit,
    onCompact: () -> Unit,
    onExport: () -> Unit,
    onManageModels: () -> Unit,
    conversationTitle: String? = null,
    currentConversationId: String? = null,
    onOpenConversation: ((String) -> Unit)? = null,
    onOpenDesktopSession: ((String) -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    // 09 第三期 3.1：模型预设。onApplyPreset 为 null 时菜单里不出现预设一段。
    presets: List<io.github.mangi.eta.data.model.ModelPreset> = emptyList(),
    reasoningEffort: io.github.mangi.eta.data.model.ReasoningEffort? = null,
    /** 当前模型能选的思考强度；少于两档时模型面板里不放滑块。 */
    efforts: List<io.github.mangi.eta.data.model.ReasoningEffort> = emptyList(),
    onEffort: ((io.github.mangi.eta.data.model.ReasoningEffort) -> Unit)? = null,
    onApplyPreset: ((io.github.mangi.eta.data.model.ModelPreset) -> Unit)? = null,
    onSavePreset: ((String) -> Unit)? = null,
    // 09 第四期 4.1：新对话页自己列出「正在进行」，顶部不再重复任务胶囊；完成提示条照常。
    showBackgroundCapsule: Boolean = true,
    // 09 第五期 5.1：标题胶囊菜单里的「多选消息」。
    onSelectMessages: (() -> Unit)? = null,
    onFindMessages: (() -> Unit)? = null,
    onConversationSettings: (() -> Unit)? = null,
    onShareConversation: (() -> Unit)? = null,
) {
    val moreAnchor = rememberEtaMenuAnchor()
    var more by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var savingPreset by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }
    val pillAnchor = rememberEtaMenuAnchor()
    var pendingModel by remember { mutableStateOf<String?>(null) }
    val toast = LocalChatToast.current
    val lockedText = stringResource(R.string.eta_model_locked)
    val changedText = stringResource(R.string.eta_model_changed, models.selectedModel?.displayName.orEmpty())
    LaunchedEffect(models.selectedModel?.id) {
        if (pendingModel != null && models.selectedModel?.id == pendingModel) { toast(changedText); pendingModel = null }
    }
    // 没有整条顶栏：左边返回、中间标题和模型、右边更多，浮在消息上面；后台有任务在跑时下方居中一枚任务胶囊。
    // 顶部控件的字最多放大 1.3 倍（CappedFontScale）：200% 字体时三个控件不挤、模型名不被截断。
    val historyButton: @Composable () -> Unit = {
        Box(Modifier.etaChromeScale()) {
                CircleIconButton(EtaSymbols.ChevronLeft, stringResource(R.string.action_back), onHistory, glass = true)
                // 别的对话 / 电脑会话有跑完没看的、等你处理的：右上角一个圆点（打开那个对话才清掉）。
                val localUnseen by io.github.mangi.eta.agent.runtime.FinishedUnseen.state.collectAsState()
                val desktopUnread by io.github.mangi.eta.agent.remote.DesktopBridge.unread.collectAsState()
                val approvals by io.github.mangi.eta.agent.remote.DesktopBridge.approvals.collectAsState()
                val questions by io.github.mangi.eta.agent.remote.DesktopBridge.questions.collectAsState()
                val level = remember(localUnseen, desktopUnread, approvals, questions, currentConversationId) {
                    unseenSummary(localUnseen, desktopUnread, approvals.mapTo(HashSet()) { it.sessionId } + questions.map { it.sessionId },
                        currentConversationId)
                }
                if (level != null) UnseenDot(level, Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp))
            }
    }
    Column(Modifier.fillMaxWidth()
        .windowInsetsPadding(WindowInsets.statusBars)
        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
        CappedFontScale {
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                historyButton()
                if (character != null) {
                    Row(Modifier.weight(1f).clip(EtaTheme.shapes.radiusMd).clickable(onClick = onCharacter).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CharacterAvatar(character.characterName, character.avatarPath, size = 24.dp, shape = EtaTheme.shapes.radiusFull)
                        Text(character.characterName, style = EtaTheme.type.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box((if (character == null) Modifier.weight(1f) else Modifier.weight(0.9f))
                    .etaMenuAnchor(pillAnchor), contentAlignment = Alignment.Center) {
                    // 回复进行中也能选模型：这一轮回复完后才换（AgentAppState.selectModel）；压缩和切换中仍锁住。
                    val locked = isCompacting || models.isChanging
                    val openModels = { if (locked) toast(lockedText) else pillAnchor.open { settings = true } }
                    // 与上游一致：对话有了标题时，中间上行标题、下行模型；新对话只显示模型胶囊。
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        val current = models.selectedModel?.displayName ?: stringResource(R.string.model_not_selected)
                        val model = models.queuedModel?.let { "${it.pillName} · ${stringResource(R.string.eta_model_next_turn)}" }
                            ?: models.selectedModel?.pillName ?: current
                        Column(Modifier.weight(1f).heightIn(min = 44.dp)
                            .semantics { contentDescription = current }
                            .clickable(role = Role.Button, onClick = openModels).padding(horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(conversationTitle?.takeIf { it.isNotBlank() } ?: stringResource(R.string.eta_new_session),
                                Modifier.semantics { heading() }, style = EtaTheme.type.topBarTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(model, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        }
                        if ((usage.progress ?: 0f) >= ContextRingThreshold || isCompacting)
                            AgentContextUsageButton(usage, onCompact, canCompact && !isStreaming && !isCompacting, backgroundCompacting = isCompacting)
                    }
                }
                Box(Modifier.etaMenuAnchor(moreAnchor)) {
                    CircleIconButton(EtaSymbols.MoreHoriz, stringResource(R.string.eta_more), { moreAnchor.open { more = true } })
                }
            }
        }
        CappedFontScale {
            if (onOpenConversation != null) HomeDoneNotice(currentConversationId, onOpenConversation, onOpenDesktopSession ?: {})
            if (showBackgroundCapsule) HomeTaskCapsule(currentConversationId, onTasks, onOpenConversation ?: {}, onOpenDesktopSession ?: {})
        }
    }
    // 09 第二期 2.2：标题胶囊是「这个对话」的总入口——有标题时菜单里多「重命名」「导出」。
    val titled = character == null && !conversationTitle.isNullOrBlank()
    val conversationActions = ConversationMenuActions(
        onRename = onRename?.takeIf { titled }?.let { rename -> { settings = false; rename() } },
        onExport = if (titled && canExport) ({ settings = false; onExport() }) else null,
        onSettings = onConversationSettings,
        onShare = onShareConversation?.takeIf { canExport },
        onFindMessages = onFindMessages?.let { find -> { settings = false; find() } },
        onSelectMessages = onSelectMessages?.takeIf { titled }?.let { select -> { settings = false; select() } },
    )
    val presetState = onApplyPreset?.let { apply ->
        PresetMenuState(presets, reasoningEffort,
            onApply = { preset -> settings = false; apply(preset) },
            onSaveRequest = onSavePreset?.let { { settings = false; presetName = ""; savingPreset = true } })
    }
    if (onSavePreset != null) io.github.mangi.eta.ui.components.coui.EtaCouiInputDialog(
        visible = savingPreset,
        title = stringResource(R.string.model_presets_save_title),
        value = presetName,
        onValueChange = { presetName = it },
        message = models.selectedModel?.displayName?.let { name ->
            reasoningEffort?.let { "$name · ${reasoningEffortLevelText(it)}" } ?: name
        },
        placeholder = stringResource(R.string.model_presets_name_hint),
        confirmText = stringResource(R.string.action_save),
        confirmEnabled = presetName.isNotBlank(),
        onConfirm = { savingPreset = false; onSavePreset(presetName.trim()) },
        onDismissRequest = { savingPreset = false },
    )
    EtaContextMenu(more, onDismiss = { more = false }, couiAnchor = moreAnchor) {
        EtaMenuItem(stringResource(R.string.action_new_conversation), onClick = { more = false; onNew() })
        ConversationMenuItems(conversationActions) { more = false }
    }
    ModelPanel(settings, models, isCompacting, presetState,
        effort = {
            if (onEffort != null && reasoningEffort != null) EtaEffortSlider(efforts, reasoningEffort, onEffort,
                Modifier.padding(bottom = 8.dp), enabled = !isStreaming)
        },
        onDismiss = { settings = false },
        onModel = { id ->
            settings = false
            if (id != models.selectedModel?.id) { pendingModel = id; onModel(id) }
            else if (models.queuedModel != null) { pendingModel = null; onModel(id) } // 回复中改回当前模型：取消排着的切换
        },
        onManageModels = { settings = false; onManageModels() })
}

/**
 * 模型面板（34 号第 4 节）：思考强度滑块、预设、按服务商分组的模型，末行「管理模型…」；模型多于 6 个时带搜索，
 * 配了语音朗读时多一项「自动朗读」。这里只管模型——重命名、导出、分享这些在右上角「…」里，不再放两份。
 */
@Composable
private fun ModelPanel(
    show: Boolean, models: AgentModelPickerUiState, busy: Boolean, presets: PresetMenuState?,
    effort: @Composable () -> Unit,
    onDismiss: () -> Unit, onModel: (String) -> Unit, onManageModels: () -> Unit,
) {
    val speech by remember { SpeechSettingsRepository.settingsFlow() }.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val autoRead = speech?.tts != null && speech?.tts != TtsProvider.NONE
    var query by remember(show) { mutableStateOf("") }
    val groups = remember(models.providerGroups, query) { models.filterGroups(query) }
    EtaSheet(show, title = stringResource(R.string.model_picker_title), onDismissRequest = onDismiss) {
        if (models.modelCount > ModelSearchThreshold) EtaSearchField(query, { query = it }, stringResource(R.string.ui_search_model_df5586), Modifier.padding(bottom = 8.dp))
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (query.isBlank()) effort()
            if (presets != null && query.isBlank()) {
                PresetMenuItems(presets, models, busy)
                EtaMenuDivider()
            }
            groups.forEach { group ->
                if (groups.size > 1) Text(group.providerName, style = EtaTheme.type.footnote, color = EtaTheme.colors.textTertiary,
                    modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                group.models.forEach { model ->
                    ModelPickerRow(model, selected = model.id == models.selectedModel?.id, onClick = { onModel(model.id) },
                        enabled = !busy && !models.isChanging, queued = model.id == models.queuedModel?.id)
                }
            }
            EtaMenuDivider()
            if (autoRead) EtaMenuItem(stringResource(R.string.eta_auto_read), selected = speech?.chatAutoSpeak == true, onClick = {
                speech?.let { value -> scope.launch { SpeechSettingsRepository.save(value.copy(chatAutoSpeak = !value.chatAutoSpeak)) } }
            })
            EtaMenuItem(stringResource(R.string.eta_manage_models_ellipsis), icon = EtaSymbols.ChevronRight, onClick = onManageModels)
        }
    }
}

/** 模型多于这个数，面板顶上才放搜索框。 */
private const val ModelSearchThreshold = 6

/** 标题胶囊菜单最上面的模型预设一段（09 第三期 3.1）。[onSaveRequest] 为 null 时不显示「存为预设…」。 */
internal class PresetMenuState(
    val presets: List<io.github.mangi.eta.data.model.ModelPreset>,
    val effort: io.github.mangi.eta.data.model.ReasoningEffort?,
    val onApply: (io.github.mangi.eta.data.model.ModelPreset) -> Unit,
    val onSaveRequest: (() -> Unit)?,
)

/**
 * 每个预设一项：标题是名字，说明是「模型名 · 思考强度」，模型和强度都对得上时打勾；
 * 模型已停用时置灰并注明「模型不可用」。COUI 菜单没有说明行，名字和说明并成一行。
 */
@Composable
private fun PresetMenuItems(state: PresetMenuState, models: AgentModelPickerUiState, busy: Boolean) {
    val unavailable = stringResource(R.string.model_presets_unavailable)
    state.presets.forEach { preset ->
        val model = models.providerGroups.firstNotNullOfOrNull { group -> group.models.firstOrNull { it.id == preset.modelId } }
        val summary = (model?.displayName ?: unavailable) + " · " + reasoningEffortLevelText(preset.effort)
        // COUI 2.1.0 菜单和半窗一样：预设名一行，模型和思考强度一行小字。
        EtaMenuItem(preset.name,
            onClick = { state.onApply(preset) },
            enabled = model != null && !busy && !models.isChanging,
            selected = io.github.mangi.eta.data.model.presetMatches(preset, models.selectedModel?.id, state.effort),
            summary = summary)
    }
    state.onSaveRequest?.let { save ->
        EtaMenuItem(stringResource(R.string.model_presets_save), onClick = save, enabled = models.selectedModel != null && !busy)
    }
}

/** 标题胶囊菜单里「这个对话」的操作；为 null 的不显示（新对话没有标题时两项都不显示）。 */
internal class ConversationMenuActions(val onRename: (() -> Unit)?, val onExport: (() -> Unit)?,
    val onSelectMessages: (() -> Unit)? = null, val onFindMessages: (() -> Unit)? = null, val onSettings: (() -> Unit)? = null, val onShare: (() -> Unit)? = null) {
    val any: Boolean get() = onRename != null || onExport != null || onSelectMessages != null || onFindMessages != null || onSettings != null || onShare != null
}

@Composable
private fun ConversationMenuItems(actions: ConversationMenuActions, close: () -> Unit = {}) {
    actions.onRename?.let { EtaMenuItem(stringResource(R.string.action_rename), onClick = { close(); it() }) }
    actions.onExport?.let { EtaMenuItem(stringResource(R.string.action_export), onClick = { close(); it() }) }
    actions.onShare?.let { EtaMenuItem(stringResource(R.string.hig_share_conversation), onClick = { close(); it() }) }
    actions.onSettings?.let { EtaMenuItem(stringResource(R.string.conversation_title_settings_title), onClick = { close(); it() }) }
    actions.onFindMessages?.let { EtaMenuItem(stringResource(R.string.find_chat_messages), onClick = { close(); it() }) }
    actions.onSelectMessages?.let { EtaMenuItem(stringResource(R.string.message_selection_start), onClick = { close(); it() }) }
}


