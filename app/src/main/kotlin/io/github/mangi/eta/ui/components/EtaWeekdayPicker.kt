package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme
import java.time.DayOfWeek
import java.time.format.TextStyle
import top.yukonga.miuix.kmp.basic.Text

/**
 * 选星期几：一行七个圆，选中的是黑底白字（34 号第 5 节）。1 是周一，7 是周日。
 * 圆里只放一个字，读屏读完整的「星期一」。窄屏上圆跟着变小，点按的高度不变。
 */
@Composable
internal fun EtaWeekdayPicker(selected: Set<Int>, onToggle: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = EtaTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    val days = remember(locale) {
        DayOfWeek.entries.map { it.getDisplayName(TextStyle.NARROW_STANDALONE, locale) to it.getDisplayName(TextStyle.FULL_STANDALONE, locale) }
    }
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        days.forEachIndexed { index, (short, full) ->
            val day = index + 1
            val on = day in selected
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(EtaTheme.shapes.radiusMd)
                    .toggleable(on, role = Role.Checkbox) { onToggle(day) }.semantics { contentDescription = full },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.padding(horizontal = 2.dp).widthIn(max = 38.dp).fillMaxWidth().aspectRatio(1f).clip(EtaTheme.shapes.radiusFull)
                        .background(if (on) colors.primaryButton else colors.controlFill),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(short, Modifier.clearAndSetSemantics { }, style = EtaTheme.type.footnote, maxLines = 1,
                        color = if (on) colors.onPrimaryButton else colors.textPrimary)
                }
            }
        }
    }
}
