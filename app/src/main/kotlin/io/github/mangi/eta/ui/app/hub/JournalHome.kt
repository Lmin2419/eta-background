package io.github.mangi.eta.ui.app.hub

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

@Composable
internal fun JournalHome(state: ConversationPaneUiState, actions: ChatHubActions, openHistory: () -> Unit) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    var selectedEpoch by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    val selected = LocalDate.ofEpochDay(selectedEpoch)
    val month = YearMonth.from(selected)
    val byDate = remember(state.conversations, zone) {
        state.conversations.filter { it.archivedAt == null && it.updatedAtMillis > 0 }
            .sortedByDescending { it.updatedAtMillis }
            .groupBy { Instant.ofEpochMilli(it.updatedAtMillis).atZone(zone).toLocalDate() }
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
        selectedEpoch = target.atDay(selected.dayOfMonth.coerceAtMost(target.lengthOfMonth())).toEpochDay()
    }
    Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.theme_journal_title), style = EtaTheme.type.title1, color = EtaTheme.colors.textPrimary, modifier = Modifier.weight(1f))
            ThemeAction(Icons.Outlined.History, stringResource(R.string.theme_history), openHistory)
            ThemeAction(Icons.Outlined.Mic, stringResource(R.string.hub_compose_voice), actions.onVoice)
            ThemeAction(Icons.Outlined.Add, stringResource(R.string.eta_new_session), actions.onCompose)
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            item(key = "calendar") {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.Bottom) {
                    Text(selected.dayOfMonth.toString(), style = EtaTheme.type.title1.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 72.sp, lineHeight = 78.sp), color = EtaTheme.colors.textPrimary)
                    Column(Modifier.padding(start = 12.dp, bottom = 6.dp)) {

                        Text(weekdayFmt.format(selected), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ThemeAction(Icons.Outlined.ChevronLeft, stringResource(R.string.journal_prev_month), onClick = { move(-1) })
                    Text(monthFmt.format(month.atDay(1)), style = EtaTheme.type.subhead, color = EtaTheme.colors.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    ThemeAction(Icons.Outlined.ChevronRight, stringResource(R.string.journal_next_month), onClick = { move(1) })
                }
                val minGridWidth = 7 * 48.dp
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val gridMod = if (maxWidth < minGridWidth) Modifier.horizontalScroll(rememberScrollState()).width(minGridWidth) else Modifier.fillMaxWidth()
                    Column(gridMod) { MonthGrid(month, selected, activeDays) { selectedEpoch = it.toEpochDay() } }
                }
            }
            if (dayEntries.isEmpty()) {
                item { Text(stringResource(R.string.journal_empty_day), style = EtaTheme.type.body, color = EtaTheme.colors.textSecondary, modifier = Modifier.padding(vertical = 24.dp)) }
            } else {
                items(dayEntries, key = { "entry-" + it.id }) { entry ->
                    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 8.dp)
                        .clickable(role = Role.Button) { actions.onConversationSelected(entry.id) }.padding(vertical = 10.dp)) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(EtaTheme.colors.outline))
                        Text(entry.title, modifier = Modifier.padding(top = 10.dp), style = EtaTheme.type.headline.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif), color = EtaTheme.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(entry.preview, style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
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
    val description = remember(day, locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).format(day) }
    Box(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
        .background(if (isSelected) EtaTheme.colors.accent else Color.Transparent)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = description; selected = isSelected }, contentAlignment = Alignment.Center) {
        Column(Modifier.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(day.dayOfMonth.toString(), style = EtaTheme.type.footnote, color = if (isSelected) EtaTheme.colors.onAccent else EtaTheme.colors.textPrimary)
            Box(Modifier.padding(top = 2.dp).size(4.dp).background(
                if (hasEntry) (if (isSelected) EtaTheme.colors.onAccent else EtaTheme.colors.textSecondary) else Color.Transparent,
                CircleShape,
            ))
        }
    }
}
