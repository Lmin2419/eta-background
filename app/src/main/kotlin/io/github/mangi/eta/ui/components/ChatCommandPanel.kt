package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.roleplay.CharacterProfile
import io.github.mangi.eta.data.repository.CommonTask
import io.github.mangi.eta.ui.model.SkillItemUi
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.ScrollBarDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.verticalScrollBar
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi

internal enum class ChatCommandKind(val label: Int) {
    Task(R.string.command_task), Skill(R.string.command_skill), Character(R.string.command_character),
    File(R.string.composer_reference_file), Conversation(R.string.composer_reference_chat), Memory(R.string.composer_reference_memory), Mcp(R.string.composer_reference_mcp)
}

internal data class ChatCommand(val kind: ChatCommandKind, val id: String, val name: String, val draft: String = "") {
    val key get() = "${kind.name}/$id"
}

internal fun chatCommands(tasks: List<CommonTask>, skills: List<SkillItemUi>, characters: List<CharacterProfile>): List<ChatCommand> {
    val groups = listOf(
        tasks.map { ChatCommand(ChatCommandKind.Task, it.id, it.name, it.instruction) },
        skills.filter { it.enabled && it.installed }.map { ChatCommand(ChatCommandKind.Skill, it.id, it.name) },
        characters.map { ChatCommand(ChatCommandKind.Character, it.id, it.card.name) },
    )
    // Offer one item from each source before the rest of the catalog.
    return buildList {
        groups.forEach { group -> group.firstOrNull()?.let(::add) }
        groups.forEach { group -> addAll(group.drop(1)) }
    }
}

internal class ChatCommandSource(
    val refresh: () -> Unit,
    val entries: () -> List<ChatCommand>,
    val openCharacter: (String) -> Unit,
)

internal fun commandQuery(text: CharSequence): String? {
    if (text.length !in 1..100 || text[0] != '/') return null
    val query = text.subSequence(1, text.length).toString()
    if (query.firstOrNull()?.isWhitespace() == true || query.any { it in "/\\\r\n\t" }) return null
    return query
}

internal fun matchingCommands(entries: List<ChatCommand>, query: String): List<ChatCommand> {
    if (query.isEmpty()) return entries
    val needle = query.lowercase().trimEnd()
    fun rank(label: String): Int {
        val name = label.lowercase()
        if (name == needle) return 0
        if (name.startsWith(needle)) return 1
        if (needle in name) return 2
        var offset = 0
        for (ch in needle) {
            offset = name.indexOf(ch, offset) + 1
            if (offset == 0) return 4
        }
        return 3
    }
    return entries.map { it to rank(it.name) }.filter { it.second < 4 }.sortedBy { it.second }.map { it.first }
}

internal class ChatCommandMenu(
    val items: List<ChatCommand>, val active: Int, val highlight: (Int) -> Unit,
    val choose: (ChatCommand) -> Unit, val dismiss: () -> Unit,
    val references: Boolean = false, val atLimit: Boolean = false,
) {
    fun handle(event: KeyEvent, composing: Boolean): Boolean {
        if (composing || event.type != KeyEventType.KeyDown || event.isCtrlPressed ||
            event.isAltPressed || event.isMetaPressed || event.isShiftPressed) return false
        when (event.key) {
            Key.Escape -> dismiss()
            Key.DirectionDown, Key.DirectionUp -> {
                if (items.isEmpty()) return false
                val delta = if (event.key == Key.DirectionDown) 1 else -1
                highlight((active + delta).coerceIn(items.indices))
            }
            Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> {
                val item = items.getOrNull(active) ?: return false
                if (event.nativeKeyEvent.repeatCount == 0) choose(item)
            }
            else -> return false
        }
        return true
    }
}

@Composable
internal fun rememberChatCommandMenu(field: TextFieldState, source: ChatCommandSource?, focused: Boolean): ChatCommandMenu? {
    if (source == null) return null
    val resources = LocalResources.current
    val query by remember(field) { derivedStateOf {
        if (field.selection.collapsed && field.selection.end == field.text.length) commandQuery(field.text) else null
    } }
    var dismissedQuery by remember { mutableStateOf<String?>(null) }
    SideEffect { if (dismissedQuery != query) dismissedQuery = null }
    val filter = query ?: return null
    if (!focused || dismissedQuery == filter) return null
    LaunchedEffect(Unit) { source.refresh() }
    val currentSource by rememberUpdatedState(source)
    val entries by remember { derivedStateOf { currentSource.entries() } }
    val matches = remember(entries, filter) { matchingCommands(entries, filter) }
    var activeKey by remember(filter) { mutableStateOf<String?>(null) }
    val active = matches.indexOfFirst { it.key == activeKey }.coerceAtLeast(0)
    return ChatCommandMenu(matches, active, { activeKey = matches[it].key }, { item ->
        when (item.kind) {
            ChatCommandKind.Task -> field.setTextAndPlaceCursorAtEnd(item.draft)
            ChatCommandKind.Skill -> field.setTextAndPlaceCursorAtEnd(resources.getString(R.string.command_skill_draft, item.name))
            ChatCommandKind.Character -> source.openCharacter(item.id)
            else -> Unit
        }
        dismissedQuery = commandQuery(field.text)
    }, { dismissedQuery = filter })
}

@OptIn(ExperimentalScrollBarApi::class)
@Composable
internal fun ChatCommandPanel(menu: ChatCommandMenu) {
    val resources = LocalResources.current
    val colors = EtaTheme.colors
    val shape = EtaTheme.shapes.radiusLg
    val list = rememberLazyListState()
    LaunchedEffect(menu.active, menu.items) {
        if (menu.items.isNotEmpty() && list.layoutInfo.visibleItemsInfo.none { it.index == menu.active }) {
            list.scrollToItem(menu.active)
        }
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(shape)
        .background(colors.surface).border(1.dp, colors.outline, shape).testTag(if (menu.references) "chat-reference-panel" else "chat-command-panel")) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(when {
                menu.atLimit -> R.string.composer_reference_limit
                menu.references -> R.string.composer_reference_header
                else -> R.string.command_panel
            }), modifier = Modifier.weight(1f),
                style = EtaTheme.type.subhead, color = colors.textSecondary)
            Box(Modifier.clickable(onClick = menu.dismiss).heightIn(min = 48.dp).padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.action_close), style = EtaTheme.type.footnote, color = colors.textSecondary)
            }
        }
        if (menu.items.isEmpty()) {
            Text(stringResource(R.string.command_empty), modifier = Modifier.padding(start = 16.dp, bottom = 12.dp),
                style = EtaTheme.type.subhead, color = colors.textSecondary)
        } else {
            val maxHeight = (io.github.mangi.eta.ui.layout.rememberWindowHeight() / 4).coerceIn(96.dp, 220.dp)
            // 用列表原有的侧边留白提示下方还有引用，手势和读屏滚动都交给列表。
            val hint = if (menu.references && list.canScrollForward) {
                Modifier.testTag("chat-reference-scroll-hint").verticalScrollBar(
                    state = list, interactive = false, isFadeEnabled = false,
                    colors = ScrollBarDefaults.scrollBarColors(thumbColor = colors.textTertiary),
                    thumbWidth = 2.dp, endPadding = 2.dp, trackPadding = PaddingValues(vertical = 12.dp),
                )
            } else Modifier
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = maxHeight).then(hint).padding(horizontal = 6.dp),
                state = list, contentPadding = PaddingValues(bottom = 6.dp)) {
                itemsIndexed(menu.items, key = { _, item -> item.key }) { index, item ->
                    val active = index == menu.active
                    // 连续筛选时延迟退场的行会与新结果重叠，稳定键保留仍可读的同一行。
                    val placement = if (menu.references) Modifier else etaAnimateItem()
                    Row(placement.fillMaxWidth().clip(EtaTheme.shapes.radiusMd)
                        .background(if (active) colors.surfaceSunken else colors.surface)
                        .then(if (menu.references) Modifier.testTag("chat-reference-${item.kind.name.lowercase()}") else Modifier)
                        .clickable { menu.choose(item) }.semantics {
                            selected = active
                            if (menu.references) contentDescription = resources.getString(
                                R.string.composer_reference_announce, resources.getString(item.kind.label), item.name,
                            )
                        }
                        .heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(item.name, modifier = Modifier.weight(1f), style = EtaTheme.type.body,
                            color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(item.kind.label), style = EtaTheme.type.footnote, color = colors.textSecondary)
                    }
                }
            }
        }
    }
}
