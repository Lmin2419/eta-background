package io.github.mangi.eta.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

/**
 * 31.2 安全页：主进程连着几次刚打开就崩了，这次先停在这里——后台恢复（终端任务、电脑同步、
 * 定时任务补跑等）都还没跑。「照常打开」进主界面并接上后台恢复；也可以先看崩溃记录、导出诊断。
 */
@Composable
internal fun SafeModeScreen(crashes: Int, onContinue: () -> Unit, onLeave: () -> Unit) {
    var diagnostics by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = diagnostics) { diagnostics = false }
    if (diagnostics) {
        LocalDiagnosticsScreen(onBack = { diagnostics = false })
    } else {
        SafeModeContent(crashes, onContinue, onShowDiagnostics = { diagnostics = true }, onLeave = onLeave)
    }
}

@Composable
internal fun SafeModeContent(crashes: Int, onContinue: () -> Unit, onShowDiagnostics: () -> Unit, onLeave: () -> Unit) {
    MiuixScaffoldPage(title = stringResource(R.string.safe_mode_title), onBack = onLeave) {
        item(key = "explain") {
            EtaListGroup {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(pluralStringResource(R.plurals.safe_mode_summary, crashes, crashes),
                        style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
                    Text(stringResource(R.string.safe_mode_paused),
                        style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        EtaButton(stringResource(R.string.safe_mode_continue), onContinue, kind = EtaButtonKind.Primary)
                        EtaButton(stringResource(R.string.safe_mode_diagnostics), onShowDiagnostics, kind = EtaButtonKind.Tonal)
                    }
                }
            }
        }
        item(key = "privacy") {
            Text(stringResource(R.string.safe_mode_privacy),
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        }
    }
}
