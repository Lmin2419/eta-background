package io.github.mangi.eta.ui.components

import android.text.format.DateFormat
import androidx.compose.ui.platform.LocalConfiguration
import java.time.format.TextStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.*
import java.time.*
import java.time.format.*
import java.time.temporal.WeekFields
import java.util.Locale

/** Edits the screen draft, so the screen's Save and Back retain their usual effects. */
@Composable
internal fun EtaInlineDateTime(title: String, date: LocalDate?, hour: Int, minute: Int,
    onDate: (LocalDate) -> Unit = {}, onTime: (Int, Int) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    var panel by rememberSaveable { mutableStateOf("") }
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        // 左边名字、右边时间，和别的设置行一样；一行放不下（小外屏、大字号）时时间换到下一行。
        FlowRow(Modifier.fillMaxWidth().heightIn(min = 44.dp), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.padding(end = 12.dp), style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (date != null) EtaButton(date.format(dateFormat), { panel = if (panel == "date") "" else "date" }, size = EtaButtonSize.Small)
            EtaButton("%02d:%02d".format(locale,hour,minute), { panel = if (panel == "time") "" else "time" }, size = EtaButtonSize.Small)
        }
        }
        if (panel == "date" && date != null) EtaMonthGrid(date,locale,onDate)
        if (panel == "time") {
            // Existing non-five-minute times stay intact until a minute is picked.
            val minutes = ((0..55 step 5).toList() + minute).distinct().sorted()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                NumberPicker(value=hour, onValueChange={ onTime(it,minute) }, range=0..23,
                    label={ "%02d".format(locale,it) }, visibleItemCount=3, wrapAround=true, modifier=Modifier.width(80.dp))
                NumberPicker(value=minutes.indexOf(minute), onValueChange={ onTime(hour,minutes[it]) }, range=minutes.indices,
                    label={ "%02d".format(locale,minutes[it]) }, visibleItemCount=3, wrapAround=true, modifier=Modifier.width(80.dp))
            }
        }
    }
}

@Composable
private fun EtaMonthGrid(date: LocalDate, locale: Locale, onDate: (LocalDate) -> Unit) {
    var offset by rememberSaveable(date.year,date.monthValue) { mutableIntStateOf(0) }
    val month = YearMonth.from(date).plusMonths(offset.toLong())
    val first = WeekFields.of(locale).firstDayOfWeek
    val prefix = Math.floorMod(month.atDay(1).dayOfWeek.value-first.value,7)
    val monthFormat = remember(locale) { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale,"yMMMM"), locale) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween, verticalAlignment=Alignment.CenterVertically) {
        val previous = month.minusMonths(1).format(monthFormat)
        EtaIconButton(onClick={offset--}) { Icon(EtaSymbols.ChevronLeft, previous) }
        Text(month.format(monthFormat),modifier=Modifier.semantics { heading() },style=EtaTheme.type.headline)
        val next = month.plusMonths(1).format(monthFormat)
        EtaIconButton(onClick={offset++}) { Icon(EtaSymbols.ChevronRight,next) }
    }
    Row(Modifier.fillMaxWidth()) {
        repeat(7) { i -> Box(Modifier.weight(1f),contentAlignment=Alignment.Center) {
            Text(first.plus(i.toLong()).getDisplayName(TextStyle.NARROW_STANDALONE,locale),style=EtaTheme.type.caption)
        } }
    }
    repeat((month.lengthOfMonth()+prefix+6)/7) { week ->
        Row(Modifier.fillMaxWidth()) {
            repeat(7) { day ->
                val n=week*7+day-prefix+1
                if (n !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f))
                else { val choice=month.atDay(n)
                    val label=choice.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
                    Box(Modifier.weight(1f).heightIn(min=44.dp).selectable(choice==date,role=Role.RadioButton,onClick={onDate(choice)})
                        .semantics { contentDescription=label },contentAlignment=Alignment.Center) {
                        if (choice==date) Box(Modifier.size(38.dp).background(EtaTheme.colors.primaryButton,EtaTheme.shapes.radiusFull))
                        Text(n.toString(),style=if(choice==date) EtaTheme.type.headline else EtaTheme.type.body,
                            color=if(choice==date) EtaTheme.colors.onPrimaryButton else EtaTheme.colors.textPrimary)
                    }
                }
            }
        }
    }
}
