package io.github.mangi.eta.ui.screens.safety

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.safety.ActionSafetySettings
import io.github.mangi.eta.agent.safety.CriticalActionKind
import io.github.mangi.eta.agent.safety.ProtectedApp
import io.github.mangi.eta.agent.safety.ProtectedAppDefaults
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.EtaSearchField
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.coui.EtaCouiDialog
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text

/** 手机上装着的、有桌面图标的应用（名字和包名），按名字排序。 */
internal fun installedLauncherApps(context: Context): List<ProtectedApp> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
        .map { ProtectedApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .filter { it.packageName != context.packageName }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}

/**
 * 17.2「放心交给 AI」：付款、发送、删除前先问你（三个开关，默认开）；「AI 不碰的应用」名单
 * （出厂预填常见银行、支付、证券应用，可以加、可以删）。
 */
@Composable
internal fun ActionSafetyScreen(onBack: () -> Unit, installedApps: (Context) -> List<ProtectedApp> = ::installedLauncherApps,
    onOpenTimeline: () -> Unit = {}) {
    val context = LocalContext.current
    val version by ActionSafetySettings.changes.collectAsState()
    val protected = remember(version) { ActionSafetySettings.protectedApps() }
    val installed by produceState(emptyList<ProtectedApp>()) { value = withContext(Dispatchers.IO) { installedApps(context) } }
    val installedPackages = remember(installed) { installed.mapTo(mutableSetOf()) { it.packageName } }
    val shown = protected.filter { it.packageName in installedPackages || it !in ProtectedAppDefaults.apps }
    val hiddenDefaults = protected.count { it.packageName !in installedPackages && it in ProtectedAppDefaults.apps }
    var removing by remember { mutableStateOf<ProtectedApp?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }

    MiuixScaffoldPage(title = stringResource(R.string.safety_title), onBack = onBack) {
        item(key = "confirm") {
            EtaListGroup(title = stringResource(R.string.safety_confirm_group)) {
                ConfirmSwitch(CriticalActionKind.PAY, version, R.string.safety_confirm_pay, R.string.safety_confirm_pay_summary,
                    Icons.Outlined.Payments, EtaPreferenceColors.Orange)
                ConfirmSwitch(CriticalActionKind.SEND, version, R.string.safety_confirm_send, R.string.safety_confirm_send_summary,
                    Icons.AutoMirrored.Outlined.Send, EtaPreferenceColors.Blue)
                ConfirmSwitch(CriticalActionKind.DELETE, version, R.string.safety_confirm_delete, R.string.safety_confirm_delete_summary,
                    Icons.Outlined.DeleteOutline, EtaPreferenceColors.Pink)
            }
        }
        item(key = "confirm_note") {
            Text(stringResource(R.string.safety_confirm_note), Modifier.padding(horizontal = 28.dp).padding(bottom = 16.dp),
                style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
        }
        item(key = "apps") {
            EtaListGroup(title = stringResource(R.string.safety_apps_group)) {
                shown.forEach { app ->
                    EtaArrowPreference(title = app.label, summary = app.packageName,
                        startAction = { EtaPreferenceIcon(Icons.Outlined.Shield, tint = EtaPreferenceColors.Green) },
                        onClick = { removing = app })
                }
                EtaArrowPreference(title = stringResource(R.string.safety_apps_add),
                    startAction = { EtaPreferenceIcon(Icons.Outlined.Add, tint = EtaPreferenceColors.Indigo) },
                    onClick = { adding = true })
                EtaArrowPreference(title = stringResource(R.string.safety_apps_reset),
                    startAction = { EtaPreferenceIcon(Icons.Outlined.RestartAlt, tint = EtaPreferenceColors.Indigo) },
                    onClick = { ActionSafetySettings.setProtectedApps(ProtectedAppDefaults.apps) })
            }
        }
        item(key = "apps_note") {
            Text(
                listOfNotNull(stringResource(R.string.safety_apps_note),
                    hiddenDefaults.takeIf { it > 0 }?.let { stringResource(R.string.safety_apps_hidden_defaults, it) }).joinToString("\n"),
                Modifier.padding(horizontal = 28.dp).padding(bottom = 24.dp),
                style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary,
            )
        }
        item(key = "log") {
            EtaListGroup(title = stringResource(R.string.safety_log_group)) {
                EtaArrowPreference(title = stringResource(R.string.timeline_title), summary = stringResource(R.string.timeline_summary),
                    startAction = { EtaPreferenceIcon(Icons.Outlined.History, tint = EtaPreferenceColors.Blue) },
                    onClick = onOpenTimeline)
            }
        }
    }

    EtaCouiDialog(show = removing != null, title = stringResource(R.string.safety_apps_remove_title, removing?.label.orEmpty()),
        message = stringResource(R.string.safety_apps_remove_message), onDismissRequest = { removing = null },
        closeText = stringResource(R.string.action_cancel)) {
        MiuixDialogActions(confirmText = stringResource(R.string.safety_apps_remove), destructive = true,
            onCancel = { removing = null },
            onConfirm = {
                val target = removing
                removing = null
                if (target != null) ActionSafetySettings.setProtectedApps(protected.filterNot { it.packageName == target.packageName })
            })
    }

    if (adding) AppPickerDialog(stringResource(R.string.safety_apps_add), installed.filterNot { it.packageName in protected.mapTo(mutableSetOf()) { p -> p.packageName } },
        onPick = { app -> adding = false; ActionSafetySettings.setProtectedApps(protected + app) },
        onDismiss = { adding = false })
}

@Composable
private fun ConfirmSwitch(kind: CriticalActionKind, version: Int, title: Int, summary: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color) {
    val checked = remember(version) { ActionSafetySettings.confirmEnabled(kind) }
    EtaSwitchPreference(title = stringResource(title), summary = stringResource(summary), checked = checked,
        startAction = { EtaPreferenceIcon(icon, tint = tint) },
        onCheckedChange = { ActionSafetySettings.setConfirm(kind, it) })
}

/** 从装着的应用里选一个（「AI 不碰的应用」、定时任务的「收到通知」共用）。 */
@Composable
internal fun AppPickerDialog(title: String, candidates: List<ProtectedApp>, onPick: (ProtectedApp) -> Unit, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(query, candidates) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) candidates else candidates.filter { q in it.label.lowercase() || q in it.packageName.lowercase() }
    }
    EtaCouiDialog(show = true, title = title, message = null, onDismissRequest = onDismiss,
        closeText = stringResource(R.string.action_cancel)) {
        Column(Modifier.fillMaxWidth()) {
            EtaSearchField(query, { query = it }, stringResource(R.string.safety_apps_search), Modifier.fillMaxWidth())
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp).padding(top = 8.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(app) }.padding(vertical = 10.dp, horizontal = 4.dp)) {
                        Text(app.label, style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text(app.packageName, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
