package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopCardResult
import io.github.mangi.eta.agent.remote.DesktopChangesSummary
import io.github.mangi.eta.agent.remote.DesktopFileDiff
import io.github.mangi.eta.agent.remote.DesktopHunk
import io.github.mangi.eta.ui.model.DiffLineKind
import io.github.mangi.eta.ui.model.DiffLineUi
import io.github.mangi.eta.ui.model.FileDiffUi
import io.github.mangi.eta.ui.model.TodoItemUi
import io.github.mangi.eta.ui.model.TodoStatusUi
import io.github.mangi.eta.ui.model.ToolActivityDetailUi
import io.github.mangi.eta.ui.model.WebSourceUi
import io.github.mangi.eta.ui.screens.desktop.DesktopToolPresentation
import io.github.mangi.eta.ui.screens.desktop.LineDiff
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/**
 * 电脑会话页才有的取数动作：长结果全文、本轮改动、单个文件的对比、推荐卡按钮。
 * 只由电脑会话页提供；其他页面为空，相关按钮不出现。
 */
internal class DesktopChatActions(
    val fullToolResult: suspend (seq: Long) -> String?,
    val changesSummary: suspend (seq: Long) -> DesktopChangesSummary?,
    val changesDiff: suspend (seq: Long, index: Int) -> DesktopFileDiff?,
    val actOnCard: suspend (cardId: String, verb: String) -> DesktopCardResult,
)

internal val LocalDesktopChatActions = compositionLocalOf<DesktopChatActions?> { null }

/** 折叠时最多画多少行改动，再多点「还有 N 行」展开；展开后也有上限，避免一次组合几千行。 */
private const val DIFF_PREVIEW_LINES = 40
private const val DIFF_EXPANDED_LINES = 600

/** 工具卡展开后的分类内容：退出码、改动行、新建文件、待办、来源。 */
@Composable
internal fun DesktopToolDetailBlock(detail: ToolActivityDetailUi, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val badges = buildList {
            detail.exitCode?.let { add(stringResource(R.string.desktop_exit_code, it) to (it != 0)) }
            detail.exitSignal?.let { add(stringResource(R.string.desktop_exit_signal, it) to true) }
            if (detail.background) add(stringResource(R.string.desktop_background_command) to false)
        }
        if (badges.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                badges.forEach { (text, alarming) -> DetailBadge(text, alarming) }
            }
        }
        detail.createdLines?.let {
            Text(stringResource(R.string.desktop_created_lines, it), style = EtaTheme.type.caption,
                color = EtaTheme.colors.textTertiary)
        }
        detail.files.forEach { file -> FileDiffBlock(file) }
        if (detail.filesTruncated) {
            Text(stringResource(R.string.desktop_diff_truncated), style = EtaTheme.type.caption,
                color = EtaTheme.colors.textTertiary)
        }
        if (detail.todos.isNotEmpty()) TodoChecklist(detail.todos)
        if (detail.sources.isNotEmpty()) WebSourceList(detail.sources)
    }
}

@Composable
private fun DetailBadge(text: String, alarming: Boolean) {
    Text(
        text,
        style = EtaTheme.type.caption.copy(fontFeatureSettings = "tnum"),
        color = if (alarming) StatusError else EtaTheme.colors.textSecondary,
        modifier = Modifier.clip(EtaTheme.shapes.radiusFull)
            .background(if (alarming) EtaTheme.colors.dangerSoft else EtaTheme.colors.surfaceSunken)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** 一个文件的改动：文件名和 +A −D，下面是带颜色的改动行。 */
@Composable
internal fun FileDiffBlock(file: FileDiffUi, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().clip(EtaTheme.shapes.radiusMd).background(EtaTheme.colors.surfaceSunken),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                DesktopToolPresentation.shortPath(file.path),
                style = EtaTheme.type.caption,
                color = EtaTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            DiffStat(file.added, file.deleted)
        }
        DiffLines(file.lines, key = file.path)
        if (file.truncated) {
            Text(stringResource(R.string.desktop_diff_truncated), style = EtaTheme.type.caption,
                color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
        }
    }
}

/** 「+12 −3」：加的绿、删的红，都为 0 时不画。 */
@Composable
internal fun DiffStat(added: Int, deleted: Int, modifier: Modifier = Modifier) {
    if (added == 0 && deleted == 0) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (added > 0) Text("+$added", style = EtaTheme.type.caption.copy(fontFeatureSettings = "tnum"), color = StatusSuccess)
        if (deleted > 0) Text("−$deleted", style = EtaTheme.type.caption.copy(fontFeatureSettings = "tnum"), color = StatusError)
    }
}

/** 改动行：加的行浅绿底，删的行浅红底，两段之间一行「⋯」。先画前 [DIFF_PREVIEW_LINES] 行。 */
@Composable
private fun DiffLines(lines: List<DiffLineUi>, key: String) {
    if (lines.isEmpty()) return
    var showAll by rememberSaveable(key, lines.size) { mutableStateOf(false) }
    val limit = if (showAll) DIFF_EXPANDED_LINES else DIFF_PREVIEW_LINES
    val shown = if (lines.size > limit) lines.subList(0, limit) else lines
    val colors = EtaTheme.colors
    val style = EtaTheme.type.mono.copy(fontSize = EtaTheme.type.caption.fontSize, lineHeight = EtaTheme.type.footnote.lineHeight)
    // 电脑给的整轮对比带行号；文件工具的改动没有，不留空的行号栏。
    val numbered = remember(lines) { lines.any { it.oldNumber != null || it.newNumber != null } }
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        shown.forEach { line ->
            val (sign, background, ink) = when (line.kind) {
                DiffLineKind.Added -> Triple("+", colors.successSoft, colors.textPrimary)
                DiffLineKind.Removed -> Triple("−", colors.dangerSoft, colors.textPrimary)
                DiffLineKind.Context -> Triple(" ", null, colors.textSecondary)
                DiffLineKind.Gap -> Triple("⋯", null, colors.textTertiary)
            }
            Row(
                Modifier.fillMaxWidth().then(if (background != null) Modifier.background(background) else Modifier)
                    .padding(horizontal = 10.dp),
            ) {
                val number = line.newNumber ?: line.oldNumber
                if (numbered) {
                    Text(number?.toString().orEmpty(), style = style, color = colors.textTertiary, maxLines = 1,
                        modifier = Modifier.widthIn(min = 28.dp).padding(end = 6.dp))
                }
                Text(sign, style = style, color = ink, modifier = Modifier.padding(end = 4.dp))
                Text(line.text, style = style, color = ink)
            }
        }
        val hidden = lines.size - shown.size
        if (hidden > 0 && !showAll) {
            Text(
                stringResource(R.string.desktop_diff_more, hidden),
                style = EtaTheme.type.caption,
                color = EtaTheme.colors.brand,
                modifier = Modifier.fillMaxWidth().clickable { showAll = true }.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        } else if (hidden > 0) {
            Text(stringResource(R.string.desktop_diff_more, hidden), style = EtaTheme.type.caption,
                color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
        }
    }
}

/** todo_write 写下的待办：完成的划掉，进行中的高亮。 */
@Composable
private fun TodoChecklist(todos: List<TodoItemUi>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        todos.forEach { todo ->
            Row(verticalAlignment = Alignment.Top) {
                val (icon, tint) = when (todo.status) {
                    TodoStatusUi.Completed -> EtaSymbols.CheckCircle to StatusSuccess
                    TodoStatusUi.InProgress -> EtaSymbols.Timelapse to StatusRunning
                    TodoStatusUi.Pending -> EtaSymbols.RadioButtonUnchecked to EtaTheme.colors.textTertiary
                }
                Icon(icon, null, Modifier.padding(top = 1.dp, end = 8.dp).size(15.dp), tint = tint)
                Text(
                    todo.content,
                    style = EtaTheme.type.footnote.copy(
                        textDecoration = if (todo.status == TodoStatusUi.Completed) TextDecoration.LineThrough else null,
                        fontWeight = if (todo.status == TodoStatusUi.InProgress) FontWeight.Medium else null,
                    ),
                    color = when (todo.status) {
                        TodoStatusUi.Completed -> EtaTheme.colors.textTertiary
                        TodoStatusUi.InProgress -> EtaTheme.colors.textPrimary
                        TodoStatusUi.Pending -> EtaTheme.colors.textSecondary
                    },
                )
            }
        }
    }
}

/** 网页工具的来源：站点 · 标题，点一下用浏览器打开。 */
@Composable
private fun WebSourceList(sources: List<WebSourceUi>) {
    val uri = LocalUriHandler.current
    Column {
        Text(stringResource(R.string.desktop_sources_title), style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary,
            modifier = Modifier.padding(bottom = 2.dp))
        sources.forEach { source ->
            Row(
                Modifier.fillMaxWidth().clip(EtaTheme.shapes.radiusSm)
                    .clickable { runCatching { uri.openUri(source.url) } }.padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(EtaSymbols.Language, null, Modifier.padding(end = 8.dp).size(14.dp), tint = EtaTheme.colors.textTertiary)
                Text(
                    DesktopToolPresentation.host(source.url) + (source.title?.let { " · $it" }.orEmpty()),
                    style = EtaTheme.type.footnote,
                    color = EtaTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 结果被插件截过：「中间省略了 N 字 · 看全文」，点开从电脑上取完整输出。 */
@Composable
internal fun DesktopFullResultLink(seq: Long, omitted: Int, terminal: Boolean) {
    val actions = LocalDesktopChatActions.current ?: return
    var open by remember(seq) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.desktop_omitted, omitted), style = EtaTheme.type.caption.copy(fontFeatureSettings = "tnum"),
            color = EtaTheme.colors.textTertiary, modifier = Modifier.weight(1f))
        EtaButton(
            text = stringResource(R.string.desktop_full_result),
            onClick = { open = true },
            minHeight = 32.dp,
            textStyle = EtaTheme.type.footnote,
        )
    }
    if (open) {
        var text by remember(seq) { mutableStateOf<String?>(null) }
        var failed by remember(seq) { mutableStateOf(false) }
        LaunchedEffect(seq) {
            try {
                text = actions.fullToolResult(seq)
                failed = text == null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            }
        }
        io.github.mangi.eta.ui.components.EtaSheet(show = true, title = stringResource(R.string.desktop_full_result_title), onDismissRequest = { open = false }) {
            val body = text
            Box(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                when {
                    body != null -> SelectionContainer {
                        Text(
                            body,
                            style = if (terminal) EtaTheme.type.mono else EtaTheme.type.footnote,
                            color = EtaTheme.colors.textSecondary,
                            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                        )
                    }
                    failed -> Text(stringResource(R.string.desktop_full_result_failed), style = EtaTheme.type.footnote,
                        color = EtaTheme.colors.textTertiary)
                    else -> Text(stringResource(R.string.desktop_changes_loading), style = EtaTheme.type.footnote,
                        color = EtaTheme.colors.textTertiary)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// 一轮结束时的「改动了 N 个文件」卡
// ---------------------------------------------------------------------------------------------

/** 投影写进标记里的改动（文件工具带回来的部分），DSH 的整轮对比取不到时用它兜底。 */
@Immutable
internal data class TurnChangesView(val turn: Int, val seq: Long?, val files: List<TurnChangedFile>) {
    val added: Int get() = files.sumOf { it.added }
    val deleted: Int get() = files.sumOf { it.deleted }
}

@Immutable
internal data class TurnChangedFile(val path: String, val added: Int, val deleted: Int, val hunks: List<DesktopHunk>)

internal fun parseTurnChanges(json: JSONObject?): TurnChangesView? {
    json ?: return null
    val files = json.optJSONArray("files") ?: return null
    return TurnChangesView(
        turn = json.optInt("turn"),
        seq = if (json.has("seq")) json.optLong("seq") else null,
        files = (0 until files.length()).mapNotNull { index ->
            val file = files.optJSONObject(index) ?: return@mapNotNull null
            val path = file.optString("path").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val hunks = file.optJSONArray("hunks")
            TurnChangedFile(
                path = path,
                added = file.optInt("added"),
                deleted = file.optInt("deleted"),
                hunks = (0 until (hunks?.length() ?: 0)).mapNotNull { h ->
                    val hunk = hunks?.optJSONObject(h) ?: return@mapNotNull null
                    DesktopHunk(path, if (hunk.isNull("o")) null else hunk.optString("o"), hunk.optString("n"))
                },
            )
        },
    )
}

/** 读取状态：还没读 / 读到了（DSH 记着整轮改动） / DSH 已没有这轮的对比（用工具改动兜底）。 */
private sealed interface ChangesLoad {
    data object Loading : ChangesLoad
    data class Ready(val summary: DesktopChangesSummary) : ChangesLoad
    data object Fallback : ChangesLoad
}

@Composable
internal fun TurnChangesCard(id: String, changes: TurnChangesView, modifier: Modifier = Modifier) {
    val actions = LocalDesktopChatActions.current
    var expanded by rememberSaveable(id) { mutableStateOf(false) }
    val seq = changes.seq
    var load by remember(id, seq) { mutableStateOf<ChangesLoad>(ChangesLoad.Loading) }
    var limit by rememberSaveable(id, seq) { mutableStateOf(ChangeBatch) }
    if (expanded) {
        LaunchedEffect(id, seq) {
            if (load != ChangesLoad.Loading) return@LaunchedEffect
            load = if (seq == null || actions == null) ChangesLoad.Fallback else try {
                actions.changesSummary(seq)?.takeIf { it.files.isNotEmpty() }?.let(ChangesLoad::Ready) ?: ChangesLoad.Fallback
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ChangesLoad.Fallback
            }
        }
    }
    val ready = load as? ChangesLoad.Ready
    val total = ready?.summary?.total ?: changes.files.size
    val added = ready?.summary?.added ?: changes.added
    val deleted = ready?.summary?.deleted ?: changes.deleted
    val colors = EtaTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(EtaTheme.shapes.radiusMd).background(colors.surfaceSunken),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(EtaSymbols.ChangeCircle, null, Modifier.size(16.dp), tint = colors.textSecondary)
            Spacer(Modifier.width(8.dp))
            Text(
                pluralStringResource(R.plurals.desktop_changes_files, total, total),
                style = EtaTheme.type.subhead.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            DiffStat(added, deleted, Modifier.weight(1f))
            ActionGlyph(StrokeKind.Disclose, expanded, colors.textTertiary, Modifier.padding(start = 4.dp).size(16.dp))
        }
        EtaAnimatedVisibility(visible = expanded) {
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (val state = load) {
                    ChangesLoad.Loading -> Text(stringResource(R.string.desktop_changes_loading), style = EtaTheme.type.footnote,
                        color = colors.textTertiary)
                    is ChangesLoad.Ready -> {
                        val files = state.summary.files
                        for (index in 0 until minOf(files.size, limit)) {
                            val file = files[index]
                            ChangedFileRow(
                                key = "$id/$seq/$index",
                                title = file.display,
                                added = file.added,
                                deleted = file.deleted,
                                note = when {
                                    file.binary -> stringResource(R.string.desktop_changes_binary)
                                    file.oversized -> stringResource(R.string.desktop_changes_oversized)
                                    else -> null
                                },
                            ) { RemoteFileDiff(seq = seq ?: return@ChangedFileRow, index = index, path = file.path) }
                        }
                        MoreChangedFiles(limit, files.size) { limit = it }
                        val more = state.summary.total - files.size
                        if (more > 0) Text(stringResource(R.string.desktop_changes_more, more), style = EtaTheme.type.caption,
                            color = colors.textTertiary)
                    }
                    ChangesLoad.Fallback -> {
                        if (seq != null && actions != null) Text(stringResource(R.string.desktop_changes_fallback),
                            style = EtaTheme.type.caption, color = colors.textTertiary)
                        for (index in 0 until minOf(changes.files.size, limit)) {
                            val file = changes.files[index]
                            ChangedFileRow(key = "$id/$seq/f$index", title = file.path, added = file.added, deleted = file.deleted, note = null) {
                                val diff = remember(file) { DesktopToolPresentation.fileDiffs(file.hunks).firstOrNull() }
                                if (diff != null) DiffBlockBody(diff)
                            }
                        }
                        MoreChangedFiles(limit, changes.files.size) { limit = it }
                    }
                }
            }
        }
    }
}

private const val ChangeBatch = 40

/** Always reveal an ordered prefix. The remote diff endpoint expects an absolute file index. */
internal fun nextFileLimit(limit: Int, total: Int): Int =
    limit.coerceIn(0, total).let { it + minOf(total - it, ChangeBatch) }

@Composable
private fun MoreChangedFiles(limit: Int, total: Int, reveal: (Int) -> Unit) {
    if (limit >= total) return
    EtaButton(stringResource(R.string.desktop_files_more_lines), { reveal(nextFileLimit(limit, total)) },
        modifier = Modifier.fillMaxWidth(), kind = EtaButtonKind.Tonal)
}

@Composable
private fun ChangedFileRow(
    key: String,
    title: String,
    added: Int,
    deleted: Int,
    note: String?,
    body: @Composable () -> Unit,
) {
    var open by rememberSaveable(key) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(EtaTheme.shapes.radiusSm).background(EtaTheme.colors.surface)) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = note == null) { open = !open }.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(DesktopToolPresentation.shortPath(title), style = EtaTheme.type.footnote, color = EtaTheme.colors.textPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (note != null) Text(note, style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary)
            }
            DiffStat(added, deleted, Modifier.padding(start = 8.dp))
        }
        if (open) body()
    }
}

/** 从电脑上取一个文件的完整对比。 */
@Composable
private fun RemoteFileDiff(seq: Long, index: Int, path: String) {
    val actions = LocalDesktopChatActions.current ?: return
    var diff by remember(seq, index) { mutableStateOf<DesktopFileDiff?>(null) }
    var failed by remember(seq, index) { mutableStateOf(false) }
    LaunchedEffect(seq, index) {
        try {
            diff = actions.changesDiff(seq, index)
            failed = diff == null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    val value = diff
    when {
        value != null -> {
            val note = when {
                value.kind == "binary" -> stringResource(R.string.desktop_changes_binary)
                value.kind != "text" -> stringResource(R.string.desktop_changes_oversized)
                value.created -> stringResource(R.string.desktop_changes_new)
                value.deleted -> stringResource(R.string.desktop_changes_removed)
                value.coarse -> stringResource(R.string.desktop_changes_coarse)
                else -> null
            }
            if (note != null) Text(note, style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
            if (value.kind == "text") {
                val lines = remember(value) { LineDiff.unified(value.hunks) }
                DiffBlockBody(FileDiffUi(path, lines, lines.count { it.kind == DiffLineKind.Added },
                    lines.count { it.kind == DiffLineKind.Removed }, truncated = value.truncated))
            }
        }
        failed -> Text(stringResource(R.string.desktop_changes_failed), style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
        else -> Text(stringResource(R.string.desktop_changes_loading), style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
    }
}

@Composable
private fun DiffBlockBody(file: FileDiffUi) {
    DiffLines(file.lines, key = file.path)
    if (file.truncated) {
        Text(stringResource(R.string.desktop_diff_truncated), style = EtaTheme.type.caption,
            color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
    }
}

// ---------------------------------------------------------------------------------------------
// 回答末尾的推荐卡（DSH action-card）
// ---------------------------------------------------------------------------------------------

@Immutable
internal data class ActionCardView(val cardId: String, val action: String, val title: String, val brief: String, val phase: String?)

internal fun parseActionCard(root: JSONObject): ActionCardView? {
    val card = root.optJSONObject("card") ?: return null
    val id = card.optString("cardId").takeIf { it.isNotBlank() } ?: return null
    return ActionCardView(
        cardId = id,
        action = card.optString("action"),
        title = root.optString("title"),
        brief = root.optString("details"),
        phase = card.optString("phase").takeIf { it.isNotBlank() },
    )
}

private const val ACTION_ENABLE_PLUGIN = "enable_official_plugin"
private const val ACTION_PERSONALIZED_PAGE = "create_personalized_page"

/** 已经有结果、不用再按的阶段。 */
private val SETTLED_PHASES = setOf("dismissed", "enabled", "restart_required", "restart", "created", "removed", "cancelled")

@Composable
internal fun ActionCardBlock(card: ActionCardView, modifier: Modifier = Modifier) {
    val actions = LocalDesktopChatActions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var working by remember(card.cardId) { mutableStateOf(false) }
    // 按完马上显示结果；投影里的阶段一到就以投影为准。
    var localPhase by remember(card.cardId, card.phase) { mutableStateOf(card.phase) }
    var confirmEnable by remember(card.cardId) { mutableStateOf(false) }
    val phase = localPhase
    val settled = phase in SETTLED_PHASES || phase == "creating"
    fun act(verb: String) {
        val bridge = actions ?: return
        working = true
        scope.launch {
            val result = try {
                bridge.actOnCard(card.cardId, verb)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            working = false
            when {
                result == null -> EtaToastCenter.show(context, R.string.desktop_card_failed)
                result.status == "refused" || result.status == "unconfirmed" -> {
                    if (result.status == "unconfirmed") localPhase = "unconfirmed"
                    EtaToastCenter.show(context, resources.getString(R.string.desktop_card_refused, result.reason.orEmpty().ifBlank { result.status }))
                }
                result.phase != null -> localPhase = result.phase
            }
        }
    }
    val colors = EtaTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(EtaTheme.shapes.radiusMd).background(colors.surfaceSunken).padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(EtaSymbols.Lightbulb, null, Modifier.size(16.dp), tint = colors.textSecondary)
            Spacer(Modifier.width(8.dp))
            Text(card.title, style = EtaTheme.type.subhead.copy(fontWeight = FontWeight.Medium), color = colors.textPrimary,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        if (card.brief.isNotBlank()) {
            Text(card.brief, style = EtaTheme.type.footnote, color = colors.textSecondary, modifier = Modifier.padding(top = 4.dp))
        }
        val phaseText = phase?.let { cardPhaseText(it) }
        if (phaseText != null) {
            Text(phaseText, style = EtaTheme.type.caption, color = if (phase == "failed" || phase == "unconfirmed") StatusError else colors.textTertiary,
                modifier = Modifier.padding(top = 6.dp))
        }
        if (working) {
            Text(stringResource(R.string.desktop_card_working), style = EtaTheme.type.caption, color = colors.textTertiary,
                modifier = Modifier.padding(top = 6.dp))
        } else if (!settled && actions != null) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (card.action == ACTION_PERSONALIZED_PAGE) {
                    Text(stringResource(R.string.desktop_card_on_computer), style = EtaTheme.type.caption, color = colors.textTertiary,
                        modifier = Modifier.weight(1f))
                }
                EtaButton(text = stringResource(R.string.desktop_card_dismiss), onClick = { act("dismiss") }, minHeight = 32.dp,
                    textStyle = EtaTheme.type.footnote)
                if (card.action == ACTION_ENABLE_PLUGIN) {
                    EtaButton(
                        text = stringResource(if (phase == "failed" || phase == "unconfirmed") R.string.desktop_card_retry else R.string.desktop_card_enable),
                        onClick = { confirmEnable = true },
                        kind = EtaButtonKind.Primary,
                        minHeight = 32.dp,
                        textStyle = EtaTheme.type.footnote,
                    )
                }
            }
        }
    }
    if (confirmEnable) {
        EtaWindowDialog(
            show = true,
            title = stringResource(R.string.desktop_card_enable_confirm_title),
            summary = stringResource(R.string.desktop_card_enable_confirm_body, card.title),
            onDismissRequest = { confirmEnable = false },
        ) {
            MiuixDialogActions(
                confirmText = stringResource(R.string.desktop_card_enable),
                onCancel = { confirmEnable = false },
                onConfirm = { confirmEnable = false; act("enable") },
            )
        }
    }
}

@Composable
private fun cardPhaseText(phase: String): String? = when (phase) {
    "dismissed" -> stringResource(R.string.desktop_card_phase_dismissed)
    "enabled" -> stringResource(R.string.desktop_card_phase_enabled)
    "restart_required", "restart" -> stringResource(R.string.desktop_card_phase_restart)
    "failed" -> stringResource(R.string.desktop_card_phase_failed)
    "unconfirmed" -> stringResource(R.string.desktop_card_phase_unconfirmed)
    "created" -> stringResource(R.string.desktop_card_phase_created)
    "creating" -> stringResource(R.string.desktop_card_phase_creating)
    "removed" -> stringResource(R.string.desktop_card_phase_removed)
    "cancelled" -> stringResource(R.string.desktop_card_phase_cancelled)
    else -> null
}
