package io.github.mangi.eta.ui.screens.tasks

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import io.github.mangi.eta.ui.components.EtaSheet
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.repository.CommonTask
import io.github.mangi.eta.data.repository.CommonTaskRepository
import io.github.mangi.eta.data.repository.TaskParameters
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.MiuixDialogActions
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaTextField

@Composable
internal fun TaskParameterDialog(task: CommonTask, onDismiss: () -> Unit, onRun: (String) -> Unit) {
    val names = remember(task.instruction) { TaskParameters.names(task.instruction) }
    var values by rememberSaveable { mutableStateOf(Array(names.size) { "" }) }
    val prompt = TaskParameters.render(task.instruction, names.zip(values.asList()).toMap())
    EtaSheet(show = true, title = task.name, onDismissRequest = onDismiss) {
        Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
            names.forEachIndexed { index, name ->
                EtaTextField(value = values[index], onValueChange = { value ->
                    if (value.length + values.sumOf(String::length) - values[index].length <= CommonTaskRepository.MAX_INSTRUCTION_LENGTH) {
                        values = values.copyOf().also { it[index] = value }
                    }
                }, label = name, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Default))
            }
            if (prompt == null && values.all(String::isNotBlank)) Text(stringResource(R.string.task_parameters_too_long))
        }
        MiuixDialogActions(confirmText = stringResource(R.string.common_tasks_run), confirmEnabled = prompt != null,
            onCancel = onDismiss, onConfirm = { prompt?.let(onRun) })
    }
}
