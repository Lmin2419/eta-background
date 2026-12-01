package io.github.mangi.eta.ui.components

import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.ui.graphics.Color
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

private fun titleOf(content: String): String =
    AgentFileReferencePromptCodec.parse(content).request.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()

private fun statusRes(status: ToolActivityStatusUi): Int = when (status) {
    ToolActivityStatusUi.Running -> R.string.board_tool_running
    ToolActivityStatusUi.Success -> R.string.board_tool_success
    ToolActivityStatusUi.Failed -> R.string.board_tool_failed
    ToolActivityStatusUi.Unknown -> R.string.board_tool_unknown
}

@Composable
internal fun ExecutionLogBar(messages: List<AgentChatMessageUi>, onJump: (String) -> Unit) {
    val tools = remember(messages) { messages.filterIsInstance<ToolActivityMessageUi>() }
    val shown = remember(tools) { tools.takeLast(8) }
    var open by rememberSaveable { mutableStateOf(shown.isNotEmpty()) }
    Column(
        Modifier.fillMaxWidth()
            .background(Color(0xFF14263A))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = shown.isNotEmpty()) { open = !open },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.board_log_count, tools.size),
                style = EtaTheme.type.body,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.weight(1f)
            )
            if (shown.isEmpty()) {
                Text(
                    stringResource(R.string.board_log_empty),
                    style = EtaTheme.type.footnote,
                    color = Color.White.copy(alpha = 0.6f)
                )
            } else {
                Icon(
                    if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    null,
                    Modifier.size(24.dp),
                    tint = Color.White.copy(alpha = 0.8f)
                )
            }
        }
        if (open && shown.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 160.dp)
                    .verticalScroll(rememberScrollState()).padding(top = 6.dp)
            ) {
                shown.forEach { tool ->
                    Row(
                        Modifier.fillMaxWidth().clickable { open = false; onJump(tool.id) }.padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            tool.toolName,
                            style = EtaTheme.type.body,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            stringResource(statusRes(tool.status)),
                            style = EtaTheme.type.footnote,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun JournalChapterBar(messages: List<AgentChatMessageUi>, starts: List<Int>, chapter: Int, hasEarlier: Boolean, select: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val ink = EtaTheme.colors.textPrimary
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.journal_chapter_position, chapter + 1, starts.size),
                Modifier.weight(1f).clickable { open = !open }.padding(vertical = 12.dp),
                color = ink, style = EtaTheme.type.headline.copy(fontFamily = FontFamily.Serif))
            for (delta in listOf(-1, 1)) {
                val enabled = chapter + delta in starts.indices || (delta < 0 && chapter == 0 && hasEarlier)
                Box(Modifier.size(48.dp).clip(EtaTheme.shapes.radiusFull).clickable(enabled = enabled) { open = false; select(chapter + delta) },
                    contentAlignment = Alignment.Center) {
                    Icon(if (delta < 0) Icons.Outlined.ChevronLeft else Icons.Outlined.ChevronRight,
                        stringResource(if (delta < 0) R.string.journal_prev_chapter else R.string.journal_next_chapter),
                        Modifier.size(20.dp), tint = if (enabled) ink else EtaTheme.colors.outlineStrong)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(EtaTheme.colors.outline))
        if (open) {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 192.dp)) {
                items(starts.size, key = { messages[starts[it]].id }) { index ->
                    val message = messages[starts[index]] as UserMessageUi
                    val title = remember(message.content) { titleOf(message.content) }
                    Text(title.ifBlank { stringResource(R.string.journal_untitled) },
                        Modifier.fillMaxWidth().clickable { open = false; select(index) }.padding(vertical = 12.dp),
                        style = EtaTheme.type.body.copy(fontFamily = FontFamily.Serif),
                        color = if (chapter == index) ink else EtaTheme.colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
