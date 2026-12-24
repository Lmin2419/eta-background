package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun EtaStepper(title: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = EtaTheme.type.rowTitle)
        EtaRollingNumber(value.toString(), Modifier.padding(horizontal = 8.dp), style = EtaTheme.type.body)
        val decrease = stringResource(R.string.eta_decrease_value, title)
        val increase = stringResource(R.string.eta_increase_value, title)
        Row(Modifier.width(100.dp)) {
            EtaButton("−", { onChange(value - 1) }, Modifier.weight(1f).semantics { contentDescription = decrease },
                enabled = value > range.first, minWidth = 0.dp, insideMargin = PaddingValues(0.dp))
            EtaButton("+", { onChange(value + 1) }, Modifier.weight(1f).semantics { contentDescription = increase },
                enabled = value < range.last, minWidth = 0.dp, insideMargin = PaddingValues(0.dp))
        }
    }
}
