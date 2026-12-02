package io.github.mangi.eta.ui.app.hub

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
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

@Composable
internal fun JournalHome(state: ConversationPaneUiState, actions: ChatHubActions, selectedEpoch: Long,
    onDay: (Long) -> Unit, openHistory: () -> Unit) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    val selected = LocalDate.ofEpochDay(selectedEpoch)
    val month = YearMonth.from(selected)
    val byDate = remember(state.conversations, zone) {
        journalEntriesByDate(state.conversations, zone)
    }
    val activeDays = byDate.keys
    val dayEntries = byDate[selected].orEmpty()
    val monthFmt = remember(locale) {
        DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "yMMMM"), locale)
    }
    val weekdayFmt = remember(locale) {
        DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEE"), locale)
    }
    fun move(delta: Long) {
        val target = month.plusMonths(delta)
        onDay(target.atDay(selected.dayOfMonth.coerceAtMost(target.lengthOfMonth())).toEpochDay())
    }
    Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.theme_journal_title), style = EtaTheme.type.title1, color = EtaTheme.colors.textPrimary, modifier = Modifier.weight(1f))
            ThemeAction(Icons.Outlined.Mic, stringResource(R.string.hub_compose_voice), actions.onVoice)
            ThemeAction(Icons.Outlined.Add, stringResource(R.string.eta_new_session), actions.onCompose)
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            item(key = "calendar") {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.Bottom) {
                    Text(selected.dayOfMonth.toString(), style = EtaTheme.type.title1.copy(fontSize = 72.sp, lineHeight = 78.sp), color = EtaTheme.colors.textPrimary)
                    Column(Modifier.padding(start = 12.dp, bottom = 6.dp)) {
                        Text(weekdayFmt.format(selected), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ThemeAction(Icons.Outlined.ChevronLeft, stringResource(R.string.journal_prev_month), onClick = { move(-1) })
                    val dateIndex = stringResource(R.string.journal_date_index)
                    Row(Modifier.weight(1f).clip(EtaTheme.shapes.radiusSm)
                        .clickable(role = Role.Button, onClickLabel = dateIndex, onClick = openHistory)
                        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center) {
                        Text(monthFmt.format(month.atDay(1)), style = EtaTheme.type.subhead, color = EtaTheme.colors.textPrimary)
                        top.yukonga.miuix.kmp.basic.Icon(Icons.Outlined.ArrowDropDown, dateIndex, Modifier.size(20.dp),
                            tint = EtaTheme.colors.textSecondary)
                    }
                    ThemeAction(Icons.Outlined.ChevronRight, stringResource(R.string.journal_next_month), onClick = { move(1) })
                }
                val minGridWidth = 7 * 48.dp
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val gridMod = if (maxWidth < minGridWidth) Modifier.horizontalScroll(rememberScrollState()).width(minGridWidth) else Modifier.fillMaxWidth()
                    Column(gridMod) { MonthGrid(month, selected, activeDays) { onDay(it.toEpochDay()) } }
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
            Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 8.dp).clip(EtaTheme.shapes.radiusXs)
                .clickable(role = Role.Button) { open(entry.id) }.padding(vertical = 10.dp)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(EtaTheme.colors.outline))
                Text(entry.title, modifier = Modifier.padding(top = 10.dp), style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(entry.preview, style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, selected: LocalDate, activeDays: Set<LocalDate>, onSelect: (LocalDate) -> Unit) {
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
        repeat((offset + days + 6) / 7) { row ->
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
