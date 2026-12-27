package io.github.mangi.eta.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.assistant.PowerFinding
import io.github.mangi.eta.assistant.PowerProbe
import io.github.mangi.eta.assistant.PowerReport
import io.github.mangi.eta.assistant.VoiceCheck
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

internal fun Context.copyPowerText(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("PANG", text))
}

internal fun Context.powerLines(report: PowerReport, share: Boolean): List<String> = buildList {
    if (share) add("${Build.MODEL} · Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})")
    fun mark(value: Boolean) = if (value) "✓" else "×"
    report.settings?.let {
        add(getString(R.string.power_settings_line, mark(it.assistant), mark(it.voice), it.longPress, mark(it.overlay)))
    } ?: if (report.running) add(getString(R.string.power_probe_check)) else Unit
    report.direct?.let {
        val result = when (it) {
            VoiceCheck.READY -> R.string.power_probe_ready
            VoiceCheck.NOT_DEFAULT -> R.string.power_probe_not_default
            VoiceCheck.DENIED -> R.string.power_probe_denied
            VoiceCheck.TIMEOUT -> R.string.power_probe_timeout
            VoiceCheck.COMMAND -> R.string.power_probe_command
            VoiceCheck.NO_SESSION -> R.string.power_probe_session
            VoiceCheck.NO_SERVICE -> R.string.power_probe_service
            VoiceCheck.NO_OVERLAY -> R.string.native_assistant_overlay_required
            VoiceCheck.NO_FRAME -> R.string.power_probe_no_frame
            VoiceCheck.BLOCKED -> R.string.power_probe_blocked
        }
        add(getString(R.string.power_probe_show) + " · " + getString(result))
        if (report.running) add(getString(R.string.power_probe_prompt))
    }
    report.finding?.let {
        val text = when (it) {
            PowerFinding.APP -> R.string.power_probe_app
            PowerFinding.OTHER -> R.string.power_probe_other
            PowerFinding.MENU -> R.string.power_probe_menu
            PowerFinding.NOTHING -> R.string.power_probe_nothing
            PowerFinding.OK -> R.string.power_probe_ok
            PowerFinding.LOST -> R.string.power_probe_lost
            PowerFinding.UNREADABLE -> R.string.power_probe_unreadable
            PowerFinding.NO_PRESS -> R.string.power_probe_no_press
            PowerFinding.MULTIPLE -> R.string.power_probe_multiple
            PowerFinding.SHORT -> R.string.power_probe_short
            PowerFinding.CALL -> R.string.power_probe_call
        }
        val duration = report.held?.let { " · $it ms" }.orEmpty()
        add((if (report.direct != null) getString(R.string.power_probe_press) + duration + " · " else "") + getString(text))
        if (share) addAll(report.components)
        else if (it == PowerFinding.OTHER) report.components.map { it.substringBefore('/') }.distinct().forEach { pkg ->
            add(runCatching { packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString() }.getOrDefault(pkg))
        }
    }
}

@Composable
internal fun PowerProbePanel(busy: Boolean) {
    val ctx = LocalContext.current
    val report by PowerProbe.state.collectAsState()
    Text(stringResource(R.string.power_probe), style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
    EtaButton(stringResource(R.string.power_probe_go), { PowerProbe.start(ctx) }, Modifier.fillMaxWidth(),
        enabled = !busy && !report.running, kind = EtaButtonKind.Tonal)
    if (report == PowerReport()) {
        Text(stringResource(R.string.power_probe_note), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
    } else {
        ctx.powerLines(report, false).forEach {
            Text(it, style = EtaTheme.type.subhead, color = EtaTheme.colors.textPrimary)
        }
        if (report.finding != null) {
            EtaButton(stringResource(R.string.power_probe_copy), {
                ctx.copyPowerText(ctx.powerLines(report, true).joinToString("\n"))
            }, kind = EtaButtonKind.Ghost)
        }
    }
}
