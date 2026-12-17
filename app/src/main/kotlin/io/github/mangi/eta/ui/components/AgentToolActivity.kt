package io.github.mangi.eta.ui.components

import android.os.SystemClock
import io.github.mangi.eta.ui.components.EtaAnimatedVisibility as AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.agent.browser.BrowserSessionSnapshot
import io.github.mangi.eta.ui.screens.browser.BrowserReceiptStrip
import io.github.mangi.eta.agent.overlay.toolDisplayName
import io.github.mangi.eta.agent.subagent.AgentSubagentToolCatalog
import io.github.mangi.eta.agent.subagent.SubagentActivitySnapshot
import io.github.mangi.eta.agent.terminal.FileActivityPayload
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 工作过程之外单独出现的工具条目（例如旧会话或语音浮层），沿用时间线节点外观。
 */
@Composable
internal fun ToolActivityInline(
    message: ToolActivityMessageUi,
    onOpenBrowser: () -> Unit,
    showBrowserShortcut: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    if (compact) {
        ToolActivityRow(message, onOpenBrowser, showBrowserShortcut, modifier)
        return
    }
    Box(modifier = modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
        WorkTimelineNode(
            icon = iconForTool(message.toolName),
            tone = message.status.nodeTone(),
            isLast = true,
            connectTop = false,
        ) {
            ToolActivityRow(message, onOpenBrowser, showBrowserShortcut)
        }
    }
}

/**
 * 工具的折叠形态是两行：做了什么，以及一行结论。命令、完整结果和浏览器预览只在展开后
 * 组合，长会话中成百上千个工具行保持轻量。
 */
@Composable
internal fun ToolActivityRow(
    message: ToolActivityMessageUi,
    onOpenBrowser: () -> Unit,
    showBrowserShortcut: Boolean,
    modifier: Modifier = Modifier,
    showTitle: Boolean = true,
) {
    val running = message.status == ToolActivityStatusUi.Running
    val elapsedSeconds = rememberRunningSeconds(message.id, running)
    if (message.toolName == AgentSubagentToolCatalog.TOOL_NAME) {
        val snapshot = remember(message.command, message.argumentsSummary, message.resultSummary, message.status) {
            SubagentActivitySnapshot.decode(message.command) ?: SubagentActivitySnapshot(
                subagentType = message.argumentsSummary.substringBefore(" · ").ifBlank { "subagent" },
                description = message.argumentsSummary.substringAfter(" · ", message.argumentsSummary),
                status = when (message.status) {
                    ToolActivityStatusUi.Running -> SubagentActivitySnapshot.STATUS_RUNNING
                    ToolActivityStatusUi.Failed -> SubagentActivitySnapshot.STATUS_FAILED
                    ToolActivityStatusUi.Unknown -> SubagentActivitySnapshot.STATUS_CANCELLED
                    ToolActivityStatusUi.Success -> SubagentActivitySnapshot.STATUS_COMPLETED
                },
                output = message.resultSummary.orEmpty(),
            )
        }
        SubagentActivityRow(
            message = message,
            snapshot = snapshot,
            elapsedSeconds = elapsedSeconds,
            modifier = modifier,
        )
        return
    }
    var expanded by rememberSaveable(message.id) { mutableStateOf(false) }
    var showFileSheet by rememberSaveable(message.id) { mutableStateOf(false) }
    // 只有「当前浏览器」条目订阅实时会话快照，避免每个工具行都跟随快照重组。
    val browser = LocalAgentBrowserSession.current
    val browserSnapshot = if (showBrowserShortcut && browser != null) {
        browser.snapshots.collectAsState().value
    } else {
        null
    }
    val failed = message.status == ToolActivityStatusUi.Failed
    val outcome = remember(message.status, message.resultSummary) { message.outcomeLine() }
    val browserLine = browserSnapshot?.let { snapshot ->
        when {
            snapshot.isLoading -> stringResource(R.string.tool_browser_loading, snapshot.progress)
            snapshot.host.isNotBlank() && snapshot.title.isNotBlank() -> "${snapshot.host} · ${snapshot.title}"
            snapshot.host.isNotBlank() -> snapshot.host
            else -> null
        }
    }
    val detail = message.detail
    // 电脑会话的改文件工具：副标题是改动行数；待办正在做的那一项。
    val diffAdded = detail?.files?.sumOf { it.added } ?: 0
    val diffDeleted = detail?.files?.sumOf { it.deleted } ?: 0
    val activeTodo = detail?.todos?.firstOrNull { it.status == io.github.mangi.eta.ui.model.TodoStatusUi.InProgress }?.content
    val filePayload = remember(message.command) { FileActivityPayload.decode(message.command) }
    val isEncodedFilePayload = remember(message.command) { FileActivityPayload.isEncoded(message.command) }
    val filePresentation = filePayload?.let { payload ->
        rememberFileActivityRowPresentation(
            payload = payload,
            argumentsSummary = message.argumentsSummary,
            outcome = outcome,
            running = running,
            failed = failed,
        )
    }
    val isTerminal = message.isTerminalTool()
    val terminalFirstCmd = remember(isTerminal, message.command) {
        if (isTerminal) extractTerminalFirstCommand(message.command) else null
    }
    val terminalExitCode = remember(isTerminal, failed, message.resultSummary) {
        if (isTerminal && failed) extractTerminalExitCode(message.resultSummary) else null
    }
    val title = when {
        filePresentation != null -> filePresentation.title
        terminalFirstCmd != null -> {
            val baseLabel = toolDisplayName(message.toolName)
            if (message.argumentsSummary.contains("Linux", ignoreCase = true)) {
                "$baseLabel (Linux) · $terminalFirstCmd"
            } else {
                "$baseLabel · $terminalFirstCmd"
            }
        }
        else -> message.argumentsSummary.ifBlank { toolDisplayName(message.toolName) }
    }
    val subtitle = when {
        browserLine != null -> browserLine
        filePresentation != null -> filePresentation.subtitle
        activeTodo != null -> activeTodo
        terminalExitCode != null -> terminalFailureDetailLine(message.resultSummary)
        else -> outcome
    }
    val trailingBadge: ToolRowBadgeUi? = when {
        filePresentation != null -> filePresentation.badge
        terminalExitCode != null -> ToolRowBadgeUi.ErrorPill(
            stringResource(R.string.terminal_exit_code_badge, terminalExitCode),
        )
        else -> null
    }
    // 结果只有一行且已作为结论显示时，展开不会带来新信息，不提供展开入口。
    val resultDetail = message.resultSummary?.trim()?.takeIf { it.isNotEmpty() && it != outcome }
    val hasDetail = when {
        filePayload != null -> filePayload.hasExpandableBody ||
            (failed && (!outcome.isNullOrBlank() || resultDetail != null)) ||
            showBrowserShortcut
        else -> (!message.command.isNullOrBlank() && !isEncodedFilePayload) ||
            resultDetail != null ||
            showBrowserShortcut ||
            detail != null
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WorkRowHeight)
                .clip(RoundedCornerShape(10.dp))
                .then(if (hasDetail) Modifier.clickable { expanded = !expanded } else Modifier)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (showTitle) {
                    ShimmerText(
                        text = title,
                        active = running,
                        style = EtaTheme.type.footnote,
                        color = if (running) {
                            EtaTheme.colors.textPrimary
                        } else {
                            EtaTheme.colors.textSecondary
                        },
                    )
                }
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = if (isTerminal && browserLine == null) {
                            EtaTheme.type.mono
                        } else {
                            EtaTheme.type.caption.copy(fontFeatureSettings = "tnum")
                        },
                        color = if (failed) {
                            StatusError
                        } else {
                            EtaTheme.colors.textTertiary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = if (showTitle) 1.dp else 0.dp),
                    )
                }
            }
            if (trailingBadge != null) {
                ToolRowTrailingBadge(
                    badge = trailingBadge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            } else if (diffAdded > 0 || diffDeleted > 0) {
                DiffStat(diffAdded, diffDeleted, Modifier.padding(start = 8.dp))
            }
            if (elapsedSeconds != null && elapsedSeconds >= RUNNING_TIMER_THRESHOLD_SECONDS) {
                Text(
                    text = stringResource(R.string.tool_elapsed_seconds, elapsedSeconds),
                    style = EtaTheme.type.caption.copy(fontFeatureSettings = "tnum"),
                    color = EtaTheme.colors.textTertiary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (hasDetail) {
                ExpandChevron(
                    expanded = expanded,
                    contentDescription = stringResource(
                        if (expanded) R.string.tool_details_collapse else R.string.tool_details_expand,
                    ),
                    modifier = Modifier.padding(start = 6.dp, end = 8.dp),
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            if (filePayload != null) {
                FileActivityInlineCard(
                    payload = filePayload,
                    failed = failed,
                    failureSummary = resultDetail ?: outcome,
                    onOpenFull = { showFileSheet = true },
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp, end = 4.dp),
                )
            } else {
                ToolActivityDetail(
                    message = message,
                    browserSnapshot = browserSnapshot,
                    showBrowserShortcut = showBrowserShortcut,
                    onOpenBrowser = onOpenBrowser,
                )
            }
        }
    }

    if (filePayload != null && filePresentation != null) {
        FileActivitySheet(
            show = showFileSheet,
            payload = filePayload,
            title = filePresentation.sheetTitle,
            onDismiss = { showFileSheet = false },
        )
    }
}

/**
 * 连续调用同一工具的分组：标题汇总次数，展开后每次调用只占一行，失败的调用仍可单独展开。
 */
@Composable
internal fun ToolGroupRow(
    group: AgentWorkStep.ToolGroup,
    onOpenBrowser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSubagentGroup = group.toolName == AgentSubagentToolCatalog.TOOL_NAME
    var manualExpanded by rememberSaveable(group.key) { mutableStateOf<Boolean?>(null) }
    val running = group.running
    val expanded = manualExpanded ?: (isSubagentGroup && running)
    val latest = group.calls.last()
    val title = if (isSubagentGroup) {
        if (running) {
            stringResource(R.string.subagent_group_running, group.calls.size)
        } else {
            stringResource(R.string.subagent_group_completed, group.calls.size)
        }
    } else {
        toolDisplayName(group.toolName) + " · " +
            pluralStringResource(R.plurals.tool_group_calls, group.calls.size, group.calls.size)
    }
    val groupFileNames = remember(group.calls) {
        group.calls.mapNotNull { call ->
            FileActivityPayload.decode(call.command)?.let { p ->
                p.fileName.ifBlank { p.query.takeIf { it.isNotBlank() } }
            }
        }.distinct()
    }
    val subtitle = when {
        isSubagentGroup && running -> stringResource(
            R.string.subagent_group_active_count,
            group.calls.count { it.status == ToolActivityStatusUi.Running },
        )
        running -> FileActivityPayload.decode(latest.command)?.oneLineSummary()?.takeIf(String::isNotBlank)
            ?: (if (latest.isTerminalTool()) extractTerminalFirstCommand(latest.command) else null)
            ?: latest.argumentsSummary.takeIf(String::isNotBlank)
        group.failedCount > 0 -> pluralStringResource(
            R.plurals.work_summary_failed,
            group.failedCount,
            group.failedCount,
        )
        groupFileNames.isNotEmpty() -> {
            val sep = stringResource(R.string.trace_list_separator)
            val head = groupFileNames.take(3).joinToString(sep)
            if (groupFileNames.size > 3) "$head…" else head
        }
        else -> null
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WorkRowHeight)
                .clip(RoundedCornerShape(10.dp))
                .clickable { manualExpanded = !expanded }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                ShimmerText(
                    text = title,
                    active = running,
                    style = EtaTheme.type.footnote,
                    color = if (running) {
                        EtaTheme.colors.textPrimary
                    } else {
                        EtaTheme.colors.textSecondary
                    },
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = EtaTheme.type.caption.copy(fontFeatureSettings = "tnum"),
                        color = if (!running && group.failedCount > 0) {
                            StatusError
                        } else {
                            EtaTheme.colors.textTertiary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
            ExpandChevron(
                expanded = expanded,
                contentDescription = stringResource(
                    if (expanded) R.string.tool_details_collapse else R.string.tool_details_expand,
                ),
                modifier = Modifier.padding(start = 6.dp, end = 8.dp),
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(bottom = 4.dp)) {
                group.calls.forEach { call ->
                    Row(verticalAlignment = Alignment.Top) {
                        Box(
                            modifier = Modifier
                                .padding(top = 13.dp, end = 8.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(call.status.dotColor()),
                        )
                        ToolActivityRow(
                            message = call,
                            onOpenBrowser = onOpenBrowser,
                            showBrowserShortcut = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolActivityDetail(
    message: ToolActivityMessageUi,
    browserSnapshot: BrowserSessionSnapshot?,
    showBrowserShortcut: Boolean,
    onOpenBrowser: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 8.dp, end = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!message.command.isNullOrBlank() && !FileActivityPayload.isEncoded(message.command)) {
            ToolCommandBlock(command = message.command, context = message.argumentsSummary)
        }
        message.detail?.let { DesktopToolDetailBlock(it) }
        // 改文件的工具已经画了改动行，结果那句「已修改」不再重复。
        val result = message.resultSummary?.takeIf(String::isNotBlank)
            ?.takeUnless { message.detail?.files?.isNotEmpty() == true && it.lines().size <= 2 }
        if (result != null) {
            SelectionContainer {
                Text(
                    text = result,
                    style = if (message.isTerminalTool()) {
                        EtaTheme.type.mono
                    } else {
                        EtaTheme.type.caption.copy(fontFeatureSettings = "tnum")
                    },
                    color = EtaTheme.colors.textSecondary,
                    maxLines = MAX_RESULT_LINES,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .squircleSurface(
                            color = EtaTheme.colors.surfaceSunken,
                            cornerRadius = 10.dp,
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
        message.detail?.images?.takeIf { it.isNotEmpty() }?.let { images -> MessageImageRow(images, message.id, size = 96.dp) }
        message.detail?.hiddenImages?.takeIf { it > 0 }?.let { count ->
            Text(
                text = pluralStringResource(R.plurals.desktop_tool_images_on_computer, count, count),
                style = EtaTheme.type.footnote,
                color = EtaTheme.colors.textTertiary,
            )
        }
        val omitted = message.detail?.omittedChars ?: 0
        val seq = message.detail?.resultSeq
        if (omitted > 0 && seq != null) {
            DesktopFullResultLink(seq = seq, omitted = omitted, terminal = message.isTerminalTool())
        }
        if (showBrowserShortcut) {
            val session = LocalAgentBrowserSession.current
            val receipts = session?.receipts?.collectAsStateWithLifecycle()?.value.orEmpty()
            if (receipts.isNotEmpty()) {
                BrowserReceiptStrip(
                    receipts = receipts,
                    onOpenBrowser = onOpenBrowser,
                )
            } else {
                browserSnapshot?.takeIf { it.available }?.let { snapshot ->
                    BrowserPagePreview(snapshot = snapshot)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    text = stringResource(R.string.ui_open_current_browser_58358e),
                    onClick = onOpenBrowser,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    minHeight = 44.dp,
                    textStyle = EtaTheme.type.footnote,
                )
            }
        }
    }
}

/**
 * 运行计时只在工具执行中组合，每秒仅使这一小段文字重组。起点按条目身份保存，
 * 滚出视口再回来时继续计时；它是界面侧的近似值，不写入归档。
 */
@Composable
private fun rememberRunningSeconds(id: String, running: Boolean): Int? {
    if (!running) return null
    val startedAt = rememberSaveable(id) { SystemClock.elapsedRealtime() }
    var seconds by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(id, startedAt) {
        while (true) {
            seconds = ((SystemClock.elapsedRealtime() - startedAt) / 1_000).toInt()
            delay(1_000)
        }
    }
    return seconds
}

internal fun ToolActivityMessageUi.isTerminalTool(): Boolean =
    toolName in TERMINAL_TOOLS

private val TERMINAL_TOOLS = setOf("terminal", "terminal_job", "terminal_daemon", "run_command", "bash", "pwsh")

@Composable
private fun ToolActivityStatusUi.dotColor() = when (this) {
    ToolActivityStatusUi.Running -> StatusRunning
    ToolActivityStatusUi.Success -> EtaTheme.colors.textSecondary.copy(alpha = 0.45f)
    ToolActivityStatusUi.Failed -> StatusError
    ToolActivityStatusUi.Unknown -> EtaTheme.colors.textSecondary.copy(alpha = 0.45f)
}

private const val RUNNING_TIMER_THRESHOLD_SECONDS = 3
private const val MAX_RESULT_LINES = 12

/**
 * 浏览器工具的实时页面预览：迷你地址条 + 当前视口截图。
 *
 * 截图只在页面加载中或内容稳定后的低频节拍刷新；组合销毁即停止，
 * 不做后台轮询。截图不可用时退化为图标占位。
 */
@Composable
private fun BrowserPagePreview(
    snapshot: BrowserSessionSnapshot,
    modifier: Modifier = Modifier,
) {
    val browser = LocalAgentBrowserSession.current ?: return
    val liveFrame by browser.liveFrames.collectAsStateWithLifecycle()
    LaunchedEffect(browser, snapshot.url, snapshot.isLoading) {
        if (liveFrame == null) {
            withContext(Dispatchers.IO) { browser.refreshLiveFrame() }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleSurface(
                color = EtaTheme.colors.surfaceSunken,
                cornerRadius = 10.dp,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (snapshot.isLoading) StatusRunning else StatusSuccess),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = snapshot.host.ifBlank { snapshot.displayUrl },
                style = EtaTheme.type.caption.copy(fontFeatureSettings = "tnum"),
                color = EtaTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val image = liveFrame?.bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = stringResource(R.string.tool_browser_preview),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = EtaSymbols.Language,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MiuixTheme.colorScheme.outline,
                )
            }
        }
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            if (snapshot.title.isNotBlank()) {
                Text(
                    text = snapshot.title,
                    style = EtaTheme.type.footnote,
                    color = EtaTheme.colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (snapshot.displayUrl.isNotBlank()) {
                Text(
                    text = snapshot.displayUrl,
                    style = EtaTheme.type.caption.copy(fontFeatureSettings = "tnum"),
                    color = EtaTheme.colors.textSecondary.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ToolCommandBlock(
    command: String,
    context: String,
    modifier: Modifier = Modifier,
) {
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    var copied by remember(command) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(1_400)
            copied = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleSurface(
                color = MiuixTheme.colorScheme.surface,
                cornerRadius = 10.dp,
            )
            .squircleBorder(
                width = 0.5.dp,
                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.5f),
                cornerRadius = 10.dp,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = context.ifBlank { stringResource(R.string.shell_command) },
                style = EtaTheme.type.caption.copy(fontFeatureSettings = "tnum"),
                color = EtaTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    @Suppress("DEPRECATION")
                    clipboardManager.setText(AnnotatedString(command))
                    copied = true
                },
                minWidth = 32.dp,
                minHeight = 32.dp,
            ) {
                Icon(
                    imageVector = if (copied) EtaSymbols.Check
                        else EtaSymbols.ContentCopy,
                    contentDescription = stringResource(
                        if (copied) R.string.copy_copied else R.string.copy_command,
                    ),
                    modifier = Modifier.size(14.dp),
                    tint = if (copied) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        EtaTheme.colors.textSecondary.copy(alpha = 0.8f)
                    },
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .height(0.5.dp)
                .background(MiuixTheme.colorScheme.outline.copy(alpha = 0.45f)),
        )
        SelectionContainer {
            Text(
                text = command,
                style = EtaTheme.type.mono,
                color = EtaTheme.colors.textPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}
