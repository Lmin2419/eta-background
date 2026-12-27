package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.ui.components.EtaFormPage
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.agent.remote.DesktopSessionsState
import java.util.Locale
import java.time.LocalDate
import java.time.LocalTime
import androidx.compose.ui.text.input.ImeAction
import io.github.mangi.eta.ui.components.EtaPreferenceGroupFooter
import io.github.mangi.eta.ui.components.EtaWeekdayPicker
import io.github.mangi.eta.ui.components.EtaInlineDateTime
import io.github.mangi.eta.ui.components.EtaStepper
import io.github.mangi.eta.ui.components.EtaSegmented
import io.github.mangi.eta.ui.components.EtaOverlayDropdownPreference
import io.github.mangi.eta.ui.components.EtaSymbols

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.agent.remote.DesktopBridgeClient
import io.github.mangi.eta.agent.remote.DesktopConnectionIssue
import io.github.mangi.eta.agent.remote.DesktopBridgeException
import io.github.mangi.eta.agent.remote.DesktopSchedule
import io.github.mangi.eta.agent.remote.DesktopScheduleDelivery
import io.github.mangi.eta.agent.remote.DesktopScheduleList
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaButtonSize
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaCheckmarkRow
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.StatusRing
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaTextField
import java.time.Instant
import java.time.ZoneId

/**
 * 电脑上的定时任务（21 号 D12，插件 1.0.0）：和桌面「自动化」页是同一份。能看下次什么时候跑、
 * 立即执行、暂停和恢复、修改、删除、看执行记录（点一条进对应的电脑会话），也能新建。
 */
@Composable
internal fun DesktopSchedulesScreen(onBack: () -> Unit, onOpenSession: (String) -> Unit, onOpenSettings: () -> Unit = {}) {
    val context = LocalContext.current
    val res = LocalResources.current
    DisposableEffect(Unit) {
        DesktopBridge.acquire(context)
        onDispose { DesktopBridge.release() }
    }
    val connection by DesktopBridge.client.state.collectAsState()
    val server by DesktopBridge.server.collectAsState()
    val changes by DesktopBridge.scheduleChanges.collectAsState()
    val connected = connection is DesktopBridgeClient.State.Connected
    val supported = server?.supports("schedule") == true
    // DSH 0.2.1：定时任务是绑在会话上的提醒，没有立即执行、暂停，也不能投到新会话（插件 1.0.1）。
    val reminders = server?.supports("schedule-reminders") == true
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<DesktopScheduleList?>(null) }
    var loading by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var openId by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<DesktopSchedule?>(null) }
    var creating by remember { mutableStateOf(false) }

    suspend fun reload() {
        loading = true
        try {
            list = DesktopBridge.schedules()
            failure = null
        } catch (error: DesktopBridgeException) {
            failure = error.display(res)
        } finally {
            loading = false
        }
    }
    // 电脑上的任务一变（包括手机自己的修改）插件就推一次，这里跟着重拉。
    LaunchedEffect(connected, supported, changes) { if (connected && supported) reload() }

    val sessionTitle = { id: String -> DesktopBridge.sessions.value.rows.firstOrNull { it.id == id }?.title?.takeIf { it.isNotBlank() } }
    val items = list?.items?.let(DesktopScheduleText::ordered).orEmpty()
    MiuixScaffoldPage(
        title = stringResource(R.string.desktop_schedule_title),
        onBack = onBack,
        refreshing = loading,
        onRefresh = if (connected && supported) ({ scope.launch { reload() }; Unit }) else null,
        actions = {
            if (connected && supported) EtaIconButton(onClick = { creating = true }) {
                Icon(EtaSymbols.Add, contentDescription = stringResource(R.string.desktop_schedule_new))
            }
        },
        overlay = {
            val open = openId?.let { id -> items.firstOrNull { it.id == id } }
            if (open != null) DesktopScheduleDetail(
                schedule = open,
                sessionTitle = sessionTitle,
                onDismiss = { openId = null },
                onEdit = { openId = null; editing = open },
                onOpenSession = { id -> openId = null; onOpenSession(id) },
                reminders = reminders,
            )
            if (creating || editing != null) DesktopScheduleEditor(
                schedule = editing,
                onDismiss = { creating = false; editing = null },
                reminders = reminders,
            )
        },
    ) {
        when {
            !connected -> item(key = "offline") {
                ListEmptyState(
                    title = stringResource(R.string.desktop_schedule_offline),
                    summary = DesktopConnectionIssue.from(connection)?.let { stringResource(it.label) },
                    icon = EtaSymbols.Schedule,
                    // 空状态的按钮要能解决问题（苹果 ContentUnavailableView 的写法）：去连电脑，而不是「返回」（顶栏已有返回）。
                    action = { EtaButton(stringResource(R.string.desktop_configure), onOpenSettings) },
                )
            }
            server != null && !supported -> item(key = "old") {
                ListEmptyState(
                    title = stringResource(R.string.desktop_schedule_unsupported),
                    summary = stringResource(R.string.desktop_plugin_update_hint, "1.0.0"),
                    icon = EtaSymbols.Schedule,
                )
            }
            list == null -> item(key = "loading") {
                failure?.let { message ->
                    ListEmptyState(title = message, icon = EtaSymbols.Schedule,
                        action = { EtaButton(stringResource(R.string.action_retry), { scope.launch { reload() } }) })
                } ?: Row(Modifier.fillMaxWidth().padding(32.dp), horizontalArrangement = Arrangement.Center) { InfiniteProgressIndicator() }
            }
            items.isEmpty() -> item(key = "empty") {
                ListEmptyState(
                    title = stringResource(R.string.desktop_schedule_empty),
                    summary = stringResource(R.string.desktop_schedule_empty_summary),
                    icon = EtaSymbols.Schedule,
                    action = { EtaButton(stringResource(R.string.desktop_schedule_new), { creating = true }) },
                )
            }
            else -> {
                failure?.let { message ->
                    item(key = "failure") {
                        Text(message, style = EtaTheme.type.footnote, color = EtaTheme.colors.dangerText, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                }
                val groups = items.groupBy { if (it.active) 0 else if (it.paused) 1 else 2 }
                for ((group, rows) in groups.toSortedMap()) {
                    item(key = "group-$group") {
                        EtaListGroup(title = res.getString(when (group) {
                            0 -> R.string.desktop_schedule_group_active
                            1 -> R.string.desktop_schedule_group_paused
                            else -> R.string.desktop_schedule_group_ended
                        })) {
                            rows.forEachIndexed { index, schedule ->
                                if (index > 0) EtaPreferenceDivider(false)
                                DesktopScheduleRow(schedule, onClick = { openId = schedule.id })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DesktopScheduleRow(schedule: DesktopSchedule, onClick: () -> Unit) {
    val res = LocalResources.current
    val facts = listOfNotNull(
        DesktopScheduleText.rule(res, schedule),
        when {
            schedule.running -> res.getString(R.string.desktop_schedule_running)
            schedule.active -> DesktopScheduleText.moment(res, schedule.scheduledAt)?.let { res.getString(R.string.desktop_schedule_next, it) }
            schedule.ended -> DesktopScheduleText.moment(res, schedule.lastDelivery?.deliveredAt)?.let { res.getString(R.string.desktop_schedule_last, it) }
            else -> null
        },
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StatusRing(visual(schedule), size = 16.dp, contentDescription = null)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(schedule.title.ifBlank { schedule.prompt }, style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(facts, style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun visual(schedule: DesktopSchedule): TaskVisualStatus = when {
    schedule.running -> TaskVisualStatus.Running
    schedule.active -> TaskVisualStatus.Queued
    schedule.paused -> TaskVisualStatus.Paused
    else -> TaskVisualStatus.Success
}

/** 一个任务的详情：规则、下次时间、投到哪里、上次执行，以及操作。 */
@Composable
internal fun DesktopScheduleDetail(
    schedule: DesktopSchedule,
    sessionTitle: (String) -> String?,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onOpenSession: (String) -> Unit,
    reminders: Boolean = false,
) {
    val res = LocalResources.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }

    fun act(done: Int? = null, close: Boolean = false, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
                done?.let { EtaToastCenter.show(context, res.getString(it), Toast.LENGTH_SHORT) }
                if (close) onDismiss()
            } catch (error: DesktopBridgeException) {
                // 详情里只有「立即执行」会遇到 busy：任务上一次还没跑完。
                val text = if (error.code == "busy") res.getString(R.string.desktop_schedule_busy) else error.display(res)
                EtaToastCenter.show(context, text, Toast.LENGTH_SHORT)
            } finally {
                busy = false
            }
        }
    }

    EtaSheet(show = !confirmDelete && !history, title = schedule.title.ifBlank { stringResource(R.string.desktop_schedule_title) }, onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                schedule.prompt, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary,
                modifier = Modifier.fillMaxWidth().background(EtaTheme.colors.surfaceSunken, EtaTheme.shapes.radiusMd).padding(12.dp),
            )
            val facts = buildList {
                add(res.getString(R.string.desktop_schedule_when) to DesktopScheduleText.rule(res, schedule))
                if (schedule.active) DesktopScheduleText.moment(res, schedule.scheduledAt)?.let { add(res.getString(R.string.desktop_schedule_next_label) to it) }
                add(res.getString(R.string.desktop_schedule_where) to DesktopScheduleText.target(res, schedule.target, sessionTitle))
                schedule.target.cwd?.let { add(res.getString(R.string.desktop_schedule_cwd) to it) }
                schedule.lastDelivery?.let { last ->
                    DesktopScheduleText.moment(res, last.deliveredAt)?.let { add(res.getString(R.string.desktop_schedule_last_label) to it) }
                }
                add(res.getString(R.string.desktop_schedule_status) to res.getString(when {
                    schedule.running -> R.string.desktop_schedule_running
                    schedule.active -> R.string.desktop_schedule_group_active
                    schedule.paused -> R.string.desktop_schedule_group_paused
                    else -> R.string.desktop_schedule_group_ended
                }))
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                facts.forEach { (label, value) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(label, style = EtaTheme.type.footnote, color = EtaTheme.colors.textTertiary, modifier = Modifier.weight(0.32f))
                        Text(value, style = EtaTheme.type.footnote, color = EtaTheme.colors.textPrimary, modifier = Modifier.weight(0.68f))
                    }
                }
            }
            // 旧版 DSH 的提醒不能立即执行、不能暂停：整行不显示，说明放在底下。
            if (!reminders) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EtaButton(stringResource(R.string.desktop_schedule_run_now), {
                    act(R.string.desktop_schedule_run_started) { DesktopBridge.runSchedule(schedule.id) }
                }, kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small, enabled = !busy && !schedule.running && !schedule.ended, modifier = Modifier.weight(1f))
                if (!schedule.ended) EtaButton(
                    stringResource(if (schedule.paused) R.string.desktop_schedule_resume else R.string.desktop_schedule_pause),
                    { act { DesktopBridge.editSchedule(schedule.id, schedule.updatedAt, active = schedule.paused) } },
                    kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small, enabled = !busy, modifier = Modifier.weight(1f),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EtaButton(stringResource(R.string.desktop_schedule_history), { history = true }, kind = EtaButtonKind.Ghost,
                    size = EtaButtonSize.Small, enabled = !busy, modifier = Modifier.weight(1f))
                // 已经结束的提醒改不了（DSH 0.2.1 会拒绝）。
                if (!(reminders && schedule.ended)) EtaButton(stringResource(R.string.desktop_schedule_edit), onEdit, kind = EtaButtonKind.Ghost,
                    size = EtaButtonSize.Small, enabled = !busy, modifier = Modifier.weight(1f))
                EtaButton(stringResource(R.string.action_delete), { confirmDelete = true }, kind = EtaButtonKind.Ghost,
                    size = EtaButtonSize.Small, enabled = !busy, modifier = Modifier.weight(1f))
            }
            if (reminders) Text(stringResource(R.string.desktop_schedule_reminders_note), style = EtaTheme.type.caption,
                color = EtaTheme.colors.textTertiary)
        }
    }
    if (confirmDelete) {
        EtaWindowDialog(show = true, title = stringResource(R.string.desktop_schedule_delete_title),
            summary = stringResource(R.string.desktop_schedule_delete_body), onDismissRequest = { confirmDelete = false }) {
            MiuixDialogActions(
                confirmText = stringResource(R.string.action_delete),
                destructive = true,
                onCancel = { confirmDelete = false },
                onConfirm = {
                    confirmDelete = false
                    act(R.string.desktop_schedule_deleted, close = true) { DesktopBridge.deleteSchedule(schedule.id, schedule.updatedAt) }
                },
            )
        }
    }
    if (history) DesktopScheduleHistoryDialog(schedule, sessionTitle, onDismiss = { history = false }, onOpenSession = onOpenSession)
}

/** 执行记录：每次投递的时间和投到的会话，点一条打开那个会话。 */
@Composable
private fun DesktopScheduleHistoryDialog(
    schedule: DesktopSchedule,
    sessionTitle: (String) -> String?,
    onDismiss: () -> Unit,
    onOpenSession: (String) -> Unit,
) {
    val res = LocalResources.current
    val scope = rememberCoroutineScope()
    var records by remember(schedule.id) { mutableStateOf<List<DesktopScheduleDelivery>?>(null) }
    var next by remember(schedule.id) { mutableStateOf<String?>(null) }
    var pruned by remember(schedule.id) { mutableStateOf(false) }
    var failure by remember(schedule.id) { mutableStateOf<String?>(null) }
    var loading by remember(schedule.id) { mutableStateOf(false) }

    suspend fun load(before: String?) {
        loading = true
        try {
            val page = DesktopBridge.scheduleHistory(schedule.id, before)
            records = (if (before == null) emptyList() else records.orEmpty()) + page.records
            next = page.nextBefore
            pruned = page.pruned
            failure = null
        } catch (error: DesktopBridgeException) {
            failure = error.display(res)
            if (records == null) records = emptyList()
        } finally {
            loading = false
        }
    }
    LaunchedEffect(schedule.id) { load(null) }

    EtaSheet(show = true, title = stringResource(R.string.desktop_schedule_history), onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val list = records
            when {
                list == null -> Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { InfiniteProgressIndicator() }
                list.isEmpty() -> Text(failure ?: stringResource(R.string.desktop_schedule_history_empty), style = EtaTheme.type.footnote,
                    color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(vertical = 12.dp))
                else -> EtaListGroup(modifier = Modifier.fillMaxWidth()) {
                    list.forEachIndexed { index, record ->
                        if (index > 0) EtaPreferenceDivider(false)
                        Column(
                            Modifier.fillMaxWidth().clickable { onOpenSession(record.targetSessionId) }.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(DesktopScheduleText.moment(res, record.deliveredAt) ?: record.deliveredAt, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
                            Text(sessionTitle(record.targetSessionId) ?: stringResource(R.string.desktop_schedule_open_session),
                                style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (next != null) EtaButton(stringResource(R.string.desktop_load_older), { scope.launch { load(next) } }, kind = EtaButtonKind.Ghost,
                enabled = !loading, modifier = Modifier.fillMaxWidth())
            else if (pruned) Text(stringResource(R.string.desktop_schedule_history_pruned), style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary)
        }
    }
}

/** 新建（[schedule] 为空）或修改一个定时任务。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopScheduleEditor(schedule: DesktopSchedule?, onDismiss: () -> Unit, reminders: Boolean = false) {
    val res = LocalResources.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val original = remember(schedule?.id) {
        if (schedule == null) DesktopScheduleDraft.blank(zone, Instant.now()).let { if (reminders) it.copy(targetKind = "session") else it }
        else DesktopScheduleDraft.of(schedule, zone, Instant.now())
    }
    var draft by remember(schedule?.id) { mutableStateOf(original) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val sessions = remember { DesktopBridge.sessions.value }

    fun save() {
        val checked = draft.check(zone, Instant.now())
        if (checked is DesktopScheduleDraft.Checked.Bad) {
            problem = DesktopScheduleText.problem(res, checked.problem)
            return
        }
        val timing = (checked as DesktopScheduleDraft.Checked.Ok).timing
        problem = null
        busy = true
        scope.launch {
            try {
                if (schedule == null) {
                    DesktopBridge.createSchedule(draft.title.trim(), draft.prompt.trim(), timing!!, draft.target())
                } else {
                    val timingChanged = timing != null && draft.timingFields() != original.timingFields()
                    val targetChanged = draft.target() != original.target()
                    DesktopBridge.editSchedule(
                        schedule.id, schedule.updatedAt,
                        title = draft.title.trim().takeIf { it != schedule.title },
                        prompt = draft.prompt.trim().takeIf { it != schedule.prompt },
                        timing = timing.takeIf { timingChanged },
                        target = draft.target().takeIf { targetChanged },
                    )
                }
                EtaToastCenter.show(context, res.getString(R.string.desktop_schedule_saved), Toast.LENGTH_SHORT)
                onDismiss()
            } catch (error: DesktopBridgeException) {
                problem = error.display(res)
            } finally {
                busy = false
            }
        }
    }

    EtaFormPage(
        show = true,
        title = stringResource(if (schedule == null) R.string.desktop_schedule_new else R.string.desktop_schedule_edit),
        onDismissRequest = onDismiss,
        grouped = true,
    ) {
        // 34 号第 5 节：和手机定时任务的编辑页同一种排法，一组一张卡；只有中间滚动，按钮一直在底部。
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                EtaListGroup(title = stringResource(R.string.scheduled_editor_section_content)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        EtaTextField(draft.title, { draft = draft.copy(title = it) }, label = stringResource(R.string.desktop_schedule_field_title),
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done))
                        EtaTextField(draft.prompt, { draft = draft.copy(prompt = it) }, label = stringResource(R.string.desktop_schedule_field_prompt),
                            modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 6,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Default))
                    }
                }
                EtaListGroup(title = stringResource(R.string.desktop_schedule_when)) { ScheduleTiming(schedule, draft) { draft = it } }
                ScheduleTarget(schedule, draft, sessions, reminders) { draft = it }
                if (reminders) EtaPreferenceGroupFooter(stringResource(R.string.desktop_schedule_reminders_note))
            }
            problem?.let {
                Text(it, Modifier.padding(horizontal = 32.dp, vertical = 8.dp), style = EtaTheme.type.footnote, color = EtaTheme.colors.dangerText)
            }
            MiuixDialogActions(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                confirmText = stringResource(R.string.action_save),
                onCancel = onDismiss,
                onConfirm = ::save,
                confirmEnabled = !busy,
            )
        }
    }
}

/** 什么时候执行：先选方式，下面跟着这种方式要填的那几样。 */
@Composable
private fun ScheduleTiming(schedule: DesktopSchedule?, draft: DesktopScheduleDraft, onChange: (DesktopScheduleDraft) -> Unit) {
    val kinds = DesktopScheduleDraft.Kind.entries
    EtaOverlayDropdownPreference(title = stringResource(R.string.schedule_trigger_kind),
        items = kinds.map { kindLabel(it) }, selectedIndex = if (draft.keepTiming) -1 else kinds.indexOf(draft.kind),
        onSelectedIndexChange = { onChange(draft.copy(kind = kinds[it], keepTiming = false)) })
    EtaPreferenceDivider(hasLeading = false)
    val clock = remember(draft.time) { runCatching { LocalTime.parse(draft.time.padStart(5, '0')) }.getOrDefault(LocalTime.of(9, 0)) }
    val date = remember(draft.date) { runCatching { LocalDate.parse(draft.date) }.getOrElse { LocalDate.now() } }
    val setTime = { hour: Int, minute: Int -> onChange(draft.copy(time = "%02d:%02d".format(Locale.ROOT, hour, minute))) }
    if (draft.keepTiming && schedule != null) {
        Text(stringResource(R.string.desktop_schedule_keep_timing, DesktopScheduleText.rule(LocalResources.current, schedule)),
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
    } else when (draft.kind) {
        DesktopScheduleDraft.Kind.Daily -> EtaInlineDateTime(stringResource(R.string.scheduled_editor_trigger_time),
            null, clock.hour, clock.minute, onTime = setTime)
        DesktopScheduleDraft.Kind.Weekly -> {
            EtaWeekdayPicker(draft.weekdays, onToggle = { day ->
                onChange(draft.copy(weekdays = if (day in draft.weekdays) draft.weekdays - day else draft.weekdays + day))
            })
            EtaPreferenceDivider(hasLeading = false)
            EtaInlineDateTime(stringResource(R.string.scheduled_editor_trigger_time), null, clock.hour, clock.minute, onTime = setTime)
        }
        DesktopScheduleDraft.Kind.Every -> Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EtaStepper(stringResource(R.string.desktop_schedule_field_every), draft.every.toIntOrNull() ?: 1, 1..99999,
                { onChange(draft.copy(every = it.toString())) })
            val units = DesktopScheduleDraft.EveryUnit.entries
            EtaSegmented(units.map { unitLabel(it) }, units.indexOf(draft.everyUnit), { onChange(draft.copy(everyUnit = units[it])) })
        }
        DesktopScheduleDraft.Kind.Once -> EtaInlineDateTime(stringResource(R.string.scheduled_editor_trigger_time), date, clock.hour, clock.minute,
            onDate = { onChange(draft.copy(date = it.toString())) }, onTime = setTime)
        DesktopScheduleDraft.Kind.Cron -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EtaTextField(draft.cron, { onChange(draft.copy(cron = it)) }, label = stringResource(R.string.desktop_schedule_field_cron),
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done))
            Text(stringResource(R.string.desktop_schedule_cron_hint), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        }
    }
}

/** 发到哪里：新会话（可以挑工作区）或已有的会话。DSH 0.2.1 的提醒只能发到已有会话，建好后也不能换会话。 */
@Composable
private fun ScheduleTarget(schedule: DesktopSchedule?, draft: DesktopScheduleDraft, sessions: DesktopSessionsState, reminders: Boolean,
    onChange: (DesktopScheduleDraft) -> Unit) {
    val targets = listOf(
        "new_once" to R.string.desktop_schedule_target_new_once,
        "new" to R.string.desktop_schedule_target_new,
        "session" to R.string.desktop_schedule_target_session,
    )
    val pickable = remember(sessions) { sessions.rows.filter { it.listed && !it.archived }.take(30) }
    val workspaces = sessions.workspaces
    EtaListGroup(title = if (reminders) stringResource(R.string.desktop_schedule_where) else null) {
        if (!reminders) EtaOverlayDropdownPreference(title = stringResource(R.string.desktop_schedule_where),
            items = targets.map { stringResource(it.second) }, selectedIndex = targets.indexOfFirst { it.first == draft.targetKind },
            onSelectedIndexChange = { onChange(draft.copy(targetKind = targets[it].first)) })
        if (reminders && schedule != null) {
            Text(listOfNotNull(schedule.target.sessionId?.let { id -> sessions.rows.firstOrNull { it.id == id }?.title?.takeIf(String::isNotBlank) },
                stringResource(R.string.desktop_schedule_reminders_fixed)).joinToString(" · "),
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)
        } else if (draft.targetKind == "session") {
            if (!reminders) EtaPreferenceDivider(hasLeading = false)
            if (pickable.isEmpty()) {
                Text(stringResource(R.string.desktop_schedule_no_sessions), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)
            } else Column(Modifier.heightIn(max = 264.dp).verticalScroll(rememberScrollState())) {
                pickable.forEachIndexed { index, row ->
                    if (index > 0) EtaPreferenceDivider(false)
                    EtaCheckmarkRow(
                        title = row.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.desktop_untitled),
                        selected = draft.sessionId == row.id,
                        onClick = { onChange(draft.copy(sessionId = row.id)) },
                    )
                }
            }
        }
    }
    if (!reminders && draft.targetKind != "session" && (workspaces.size > 1 || (workspaces.isNotEmpty() && draft.cwd == null))) {
        EtaListGroup(title = stringResource(R.string.desktop_schedule_cwd)) {
            workspaces.forEachIndexed { index, workspace ->
                if (index > 0) EtaPreferenceDivider(false)
                EtaCheckmarkRow(workspace.title.ifBlank { workspace.path.substringAfterLast('/') }, draft.cwd == workspace.path,
                    { onChange(draft.copy(cwd = if (draft.cwd == workspace.path) null else workspace.path)) })
            }
        }
    }
}

@Composable
private fun kindLabel(kind: DesktopScheduleDraft.Kind): String = stringResource(when (kind) {
    DesktopScheduleDraft.Kind.Daily -> R.string.desktop_schedule_kind_daily
    DesktopScheduleDraft.Kind.Weekly -> R.string.desktop_schedule_kind_weekly
    DesktopScheduleDraft.Kind.Every -> R.string.desktop_schedule_kind_every
    DesktopScheduleDraft.Kind.Once -> R.string.desktop_schedule_kind_once
    DesktopScheduleDraft.Kind.Cron -> R.string.desktop_schedule_kind_cron
})

@Composable
private fun unitLabel(unit: DesktopScheduleDraft.EveryUnit): String = stringResource(when (unit) {
    DesktopScheduleDraft.EveryUnit.Minutes -> R.string.desktop_schedule_unit_minutes
    DesktopScheduleDraft.EveryUnit.Hours -> R.string.desktop_schedule_unit_hours
    DesktopScheduleDraft.EveryUnit.Days -> R.string.desktop_schedule_unit_days
})

/** 只比较时间相关的字段，判断修改时要不要把时间发给电脑。 */
private fun DesktopScheduleDraft.timingFields(): List<Any?> = listOf(kind, time, weekdays, every, everyUnit, date, cron, keepTiming)
