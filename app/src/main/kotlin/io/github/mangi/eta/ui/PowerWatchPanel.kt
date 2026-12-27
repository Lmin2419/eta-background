package io.github.mangi.eta.ui

import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.assistant.PowerWatch
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun PowerWatchPanel(available: Boolean, show: Boolean, disabled: Boolean) {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var explicit by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var active by remember(disabled) { mutableStateOf(PowerWatch.enabled(app)) }
    var stopping by remember(disabled) { mutableStateOf(PowerWatch.pendingStop(app)) }
    if (!active && !available) return
    if (!active && !show && !explicit) {
        EtaButton(stringResource(R.string.power_watch_more), { explicit = true }, kind = EtaButtonKind.Ghost)
        return
    }
    fun change(enable: Boolean) {
        busy = true
        scope.launch {
            try {
                failed = !PowerWatch.setEnabled(app, enable)
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { failed = true }
            finally {
                active = PowerWatch.enabled(app)
                stopping = PowerWatch.pendingStop(app)
                busy = false
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.power_watch), style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
        Text(stringResource(R.string.power_watch_terms), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        if (stopping || failed) Text(stringResource(if (stopping) R.string.power_watch_retry else R.string.power_watch_failed),
            style = EtaTheme.type.footnote, color = EtaTheme.colors.attentionText)
        if (!stopping) EtaButton(stringResource(if (active) R.string.power_watch_resume else R.string.power_watch_enable),
            { change(true) }, enabled = !busy && !disabled, kind = EtaButtonKind.Tonal)
        if (active) EtaButton(stringResource(R.string.power_watch_stop), { change(false) },
            enabled = !busy && !disabled, kind = EtaButtonKind.Destructive)
    }
}
