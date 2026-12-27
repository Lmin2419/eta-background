package io.github.mangi.eta.ui.notifications

import androidx.core.content.edit
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.ui.components.EtaSwitchPreference

private const val SHOW = "show_on_lock_screen"

private fun Context.taskVisibility() = getSharedPreferences("task_visibility", Context.MODE_PRIVATE)

internal fun allowTaskLockDetails(context: Context) = context.taskVisibility().getBoolean(SHOW, false)

internal fun setTaskLockDetails(context: Context, show: Boolean) {
    context.taskVisibility().edit { putBoolean(SHOW, show) }
    AgentExecutionService.onProgressSurfaceChanged(context.applicationContext)
}

@Composable
internal fun TaskLockScreenPreference() {
    val context = LocalContext.current
    var allowed by remember(context) { mutableStateOf(allowTaskLockDetails(context)) }
    EtaSwitchPreference(
        title = stringResource(R.string.task_privacy_show_locked),
        summary = stringResource(R.string.task_privacy_locked_summary),
        checked = allowed,
        onCheckedChange = {
            setTaskLockDetails(context, it)
            allowed = it
        },
    )
}
