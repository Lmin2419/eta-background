package io.github.mangi.eta.ui.screens.usage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.SavingsMode
import io.github.mangi.eta.agent.runtime.SavingsRates
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.model.AgentModelOptionUi
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.theme.EtaTheme
import java.text.NumberFormat
import java.util.Currency
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField

@Composable
internal fun SavingsPreferences(models: AgentModelPickerUiState, runs: Int, priced: Int, estimate: Double) {
    val context = LocalContext.current
    val normal = models.selectedModel
    val options = models.providerGroups.flatMap { it.models }.filter { it.id != normal?.id }
    var enabled by remember { mutableStateOf(SavingsMode.enabled(context)) }
    var modelId by remember { mutableStateOf(SavingsMode.modelId(context)) }
    var choosing by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    val economy = options.firstOrNull { it.id == modelId }
    val amount = NumberFormat.getCurrencyInstance().apply {
        currency = Currency.getInstance("CNY")
        minimumFractionDigits = 2
        maximumFractionDigits = 6
    }
    EtaListGroup {
        EtaSwitchPreference(stringResource(R.string.savings_title), checked = enabled, onCheckedChange = {
            SavingsMode.setEnabled(context, it)
            enabled = it
        }, summary = stringResource(R.string.savings_help))
        if (enabled) {
            EtaArrowPreference(title = stringResource(R.string.savings_model), enabled = options.isNotEmpty(),
                summary = economy?.label() ?: stringResource(if (options.isEmpty()) R.string.savings_unavailable else R.string.savings_choose),
                onClick = { choosing = true })
            if (normal != null && economy != null) {
                EtaArrowPreference(title = stringResource(R.string.savings_price_default), summary = normal.label(),
                    onClick = { editingId = normal.id })
                EtaArrowPreference(title = stringResource(R.string.savings_price_economy), summary = economy.label(),
                    onClick = { editingId = economy.id })
            }
        }
        if (enabled || runs > 0) {
            Text(if (priced == 0) stringResource(R.string.savings_unknown, runs)
                else stringResource(R.string.savings_estimate, runs, priced, amount.format(estimate)),
                Modifier.padding(16.dp), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        }
    }
    if (choosing) EtaSheet(show = true, title = stringResource(R.string.savings_choose), onDismissRequest = { choosing = false }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            options.forEach { model ->
                EtaMenuItem(model.label(), selected = model.id == modelId, onClick = {
                    SavingsMode.setModelId(context, model.id)
                    modelId = model.id
                    choosing = false
                })
            }
        }
    }
    listOfNotNull(normal, economy).firstOrNull { it.id == editingId }?.let { model ->
        key(model.id) {
            val current = remember { SavingsMode.rates(context, model.id) }
            fun display(rate: Double?) = rate?.let { java.math.BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() }.orEmpty()
            var input by remember { mutableStateOf(display(current?.input)) }
            var output by remember { mutableStateOf(display(current?.output)) }
            val parsed = SavingsRates.parse(input, output)
            EtaSheet(show = true, title = model.label(), onDismissRequest = { editingId = null }) {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.savings_price_help), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                    TextField(value = input, onValueChange = { input = it }, label = stringResource(R.string.savings_input),
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    TextField(value = output, onValueChange = { output = it }, label = stringResource(R.string.savings_output),
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    EtaButton(stringResource(R.string.savings_save), enabled = parsed != null, onClick = {
                        if (parsed != null) { SavingsMode.setRates(context, model.id, parsed); editingId = null }
                    })
                    if (current != null) EtaMenuItem(stringResource(R.string.savings_clear), onClick = {
                        SavingsMode.setRates(context, model.id, null)
                        editingId = null
                    })
                }
            }
        }
    }
}

private fun AgentModelOptionUi.label(): String = "$providerName · $displayName"
