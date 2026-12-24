package io.github.mangi.eta.ui.app.hub

import io.github.mangi.eta.ui.components.etaAnimateItem
import io.github.mangi.eta.ui.components.EtaSymbols

import io.github.mangi.eta.ui.components.etaPageScroll
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text
import java.time.*
import java.time.format.*
import java.time.temporal.WeekFields
import androidx.compose.foundation.lazy.LazyListScope
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

/**
 * 手记首页（19 号方案）：标题行和另外两套主题一样（搜索、语音、新对话）；日期区默认只显示选中日期所在的一周，
 * 点月份展开整月——以前整月日历占掉大半屏，当天的对话要往下翻才看得到。
 */
@Composable
internal fun JournalHome(state: ConversationPaneUiState, actions: ChatHubActions, selectedEpoch: Long,
    onDay: (Long) -> Unit, openAll: () -> Unit) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    val selected = LocalDate.ofEpochDay(selectedEpoch)
    val month = YearMonth.from(selected)
    val byDate = remember(state.conversations, zone) {
        journalEntriesByDate(state.conversations, zone)
    }
    val activeDays = byDate.keys
    val dayEntries = byDate[selected].orEmpty()
    var monthOpen by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val monthFmt = remember(locale) {
        DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "yMMMM"), locale)
    }
    val weekdayFmt = remember(locale) {
        DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEE"), locale)
    }
    fun move(delta: Long) {
        if (monthOpen) {
            val target = month.plusMonths(delta)
            onDay(target.atDay(selected.dayOfMonth.coerceAtMost(target.lengthOfMonth())).toEpochDay())
        } else onDay(selected.plusWeeks(delta).toEpochDay())
    }
    Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas)) {
        // 手记首页的小节标题不在带边距的列表里，自己留 16 边距（以前「对话」贴屏幕左边 0.5dp）；
        // 「全部对话」文字自带 8 内边距，再留 8 正好离右边 16。
        ThemeSectionTitle(stringResource(R.string.hub_tab_chat), stringResource(R.string.theme_all_conversations), openAll,
            Modifier.padding(start = 16.dp, end = 8.dp))
        ThemeHomeHeader(stringResource(R.string.theme_journal_title), openAll, actions.onVoice, actions.onCompose,
            Modifier.padding(start = 16.dp, end = 4.dp))
        LazyColumn(Modifier.weight(1f).etaPageScroll().padding(horizontal = 16.dp)) {
            item(key = "calendar") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Text(selected.dayOfMonth.toString(), style = EtaTheme.type.display, color = EtaTheme.colors.textPrimary)
                    Text(weekdayFmt.format(selected), Modifier.padding(start = 10.dp, bottom = 6.dp),
                        style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ThemeAction(EtaSymbols.ChevronLeft, stringResource(if (monthOpen) R.string.journal_prev_month else R.string.journal_prev_week), onClick = { move(-1) })
                    val toggle = stringResource(if (monthOpen) R.string.journal_show_week else R.string.journal_show_month)
                    Row(Modifier.weight(1f).clip(EtaTheme.shapes.radiusSm)
                        .clickable(role = Role.Button, onClickLabel = toggle) { monthOpen = !monthOpen }
                        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center) {
                        Text(monthFmt.format(month.atDay(1)), style = EtaTheme.type.subhead, color = EtaTheme.colors.textPrimary)
                        top.yukonga.miuix.kmp.basic.Icon(if (monthOpen) EtaSymbols.ArrowDropUp else EtaSymbols.ArrowDropDown,
                            toggle, Modifier.size(20.dp), tint = EtaTheme.colors.textSecondary)
                    }
                    ThemeAction(EtaSymbols.ChevronRight, stringResource(if (monthOpen) R.string.journal_next_month else R.string.journal_next_week), onClick = { move(1) })
                }
                val minGridWidth = 7 * 44.dp
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val gridMod = if (maxWidth < minGridWidth) Modifier.horizontalScroll(rememberScrollState()).width(minGridWidth) else Modifier.fillMaxWidth()
                    Column(gridMod) { MonthGrid(month, selected, activeDays, weekOnly = !monthOpen) { onDay(it.toEpochDay()) } }
                }
            }
            journalDayEntries(dayEntries, actions.onConversationSelected)
        }
    }
}

internal fun LazyListScope.journalDayEntries(dayEntries: List<ConversationSummaryUi>, open: (String) -> Unit) {
    if (dayEntries.isEmpty()) {
        item { Text(stringResource(R.string.journal_empty_day), style = EtaTheme.type.body, color = EtaTheme.colors.textSecondary, modifier = Modifier.padding(vertical = 24.dp)) }
    } else {
        items(dayEntries, key = { "entry-" + it.id }) { entry ->
            val longPress = LocalThemeConversationLongPress.current
            val moreLabel = stringResource(R.string.action_more)
            Column(etaAnimateItem().fillMaxWidth().heightIn(min = 48.dp).padding(top = 8.dp).clip(EtaTheme.shapes.radiusXs)
                .themeConversationClick(entry, open, longPress, moreLabel).padding(vertical = 10.dp)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(EtaTheme.colors.outline))
                Text(entry.title, modifier = Modifier.padding(top = 10.dp), style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(entry.preview, style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, selected: LocalDate, activeDays: Set<LocalDate>, weekOnly: Boolean = false, onSelect: (LocalDate) -> Unit) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val firstDow = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val weekdayFmt = remember(locale) { DateTimeFormatter.ofPattern("EEEEE", locale) }
    val offset = (month.atDay(1).dayOfWeek.value - firstDow.value + 7) % 7
    val days = month.lengthOfMonth()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            repeat(7) { i ->
                Text(weekdayFmt.format(firstDow.plus(i.toLong())), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).padding(vertical = 4.dp))
            }
        }
        if (weekOnly) {
            // 只显示选中日期这一周（可以跨月：周首按当地习惯）。
            val start = selected.minusDays(((selected.dayOfWeek.value - firstDow.value + 7) % 7).toLong())
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { i ->
                    val day = start.plusDays(i.toLong())
                    DayCell(day, day == selected, day in activeDays, { onSelect(day) }, Modifier.weight(1f))
                }
            }
        } else repeat((offset + days + 6) / 7) { row ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { col ->
                    val n = row * 7 + col - offset + 1
                    if (n in 1..days) {
                        val day = month.atDay(n)
                        DayCell(day, day == selected, day in activeDays, { onSelect(day) }, Modifier.weight(1f))
                    } else Spacer(Modifier.weight(1f).heightIn(min = 48.dp))
                }
            }
        }
    }
}

@Composable
private fun DayCell(day: LocalDate, isSelected: Boolean, hasEntry: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val dateLabel = remember(day, locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).format(day) }
    val description = if (hasEntry) stringResource(R.string.journal_day_with_entries, dateLabel) else dateLabel
    val interaction = remember(day) { MutableInteractionSource() }
    val dial = if (LocalDensity.current.fontScale >= 1.5f) 40.dp else 32.dp
    Box(modifier.heightIn(min = 48.dp)
        .selectable(selected = isSelected, role = Role.RadioButton, interactionSource = interaction,
            indication = null, onClick = onClick)
        .semantics { contentDescription = description },
        contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(dial).clip(CircleShape)
                .then(if (isSelected) Modifier.border(1.dp, EtaTheme.colors.accent, CircleShape)
                    .background(EtaTheme.colors.accentSoft) else Modifier)
                .indication(interaction, LocalIndication.current), contentAlignment = Alignment.Center) {
                Text(day.dayOfMonth.toString(), style = EtaTheme.type.footnote, maxLines = 1,
                    color = if (isSelected) EtaTheme.colors.onAccentSoft else EtaTheme.colors.textPrimary)
            }
            Box(Modifier.padding(top = 2.dp).size(3.dp)
                .background(if (hasEntry) EtaTheme.colors.textSecondary else Color.Transparent, CircleShape))
        }
    }
}
