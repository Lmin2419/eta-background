package io.github.mangi.eta.ui.screens.permissions

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.ShizukuAccess
import io.github.mangi.eta.agent.device.ShizukuGrants
import io.github.mangi.eta.agent.device.ShizukuStatus
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaButtonSize
import io.github.mangi.eta.ui.components.EtaCard
import io.github.mangi.eta.ui.components.EtaIconTile
import io.github.mangi.eta.ui.components.EtaSwitch
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text

/** Shizuku 的下载页（官方站点）。 */
internal const val SHIZUKU_DOWNLOAD_URL = "https://shizuku.rikka.app/download/"

/**
 * 权限页上的 Shizuku 降级通道（31 号方案 31.1）：一个开关，打开后按 Shizuku 的状态给一个下一步按钮，
 * 可以用了就「一键补齐权限」。说明里讲清它不是 Root、不能启动后台引擎、重启后要重新启动 Shizuku。
 */
@Composable
internal fun ShizukuChannelCard(onGranted: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val status by ShizukuAccess.status.collectAsState()
    var enabled by remember { mutableStateOf(ShizukuAccess.enabled()) }
    var granting by remember { mutableStateOf(false) }
    // 从 Shizuku 回来（启动了服务、点了允许）时重新看一次。
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) ShizukuAccess.refresh(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val title = stringResource(R.string.shizuku_channel_title)
    EtaCard(modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp), insideMargin = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EtaIconTile(EtaSymbols.AdminPanelSettings, tint = EtaTheme.colors.tileBlue)
                Text(title, Modifier.weight(1f), style = EtaTheme.type.headline)
                EtaSwitch(checked = enabled, label = title, onCheckedChange = { next ->
                    if (ShizukuAccess.setEnabled(context, next)) enabled = next
                    else EtaToastCenter.show(context.applicationContext, R.string.settings_write_failed, android.widget.Toast.LENGTH_SHORT)
                })
            }
            Text(stringResource(R.string.shizuku_channel_summary), style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)
            if (enabled) {
                val ready = status == ShizukuStatus.READY
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(status.labelRes()),
                        Modifier.background(if (ready) EtaTheme.colors.successSoft else EtaTheme.colors.attentionSoft, EtaTheme.shapes.radiusFull)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        style = EtaTheme.type.caption, color = if (ready) EtaTheme.colors.successText else EtaTheme.colors.attentionText)
                }
                status.hintRes()?.let { Text(stringResource(it), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary) }
                val action: (() -> Unit)? = when (status) {
                    ShizukuStatus.NOT_INSTALLED, ShizukuStatus.UNSUPPORTED -> {
                        { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_DOWNLOAD_URL))) } }
                    }
                    ShizukuStatus.NOT_RUNNING -> {
                        {
                            val launch = context.packageManager.getLaunchIntentForPackage(ShizukuAccess.MANAGER_PACKAGE)
                            if (launch != null) context.startActivity(launch) else ShizukuAccess.refresh(context)
                        }
                    }
                    ShizukuStatus.NO_PERMISSION -> { { ShizukuAccess.requestPermission(context) } }
                    ShizukuStatus.READY -> {
                        {
                            if (!granting) {
                                granting = true
                                scope.launch {
                                    val results = withContext(Dispatchers.IO) { ShizukuAccess.grantAll(context.applicationContext) }
                                    granting = false
                                    onGranted()
                                    EtaToastCenter.show(context, grantSummary(resources, results), android.widget.Toast.LENGTH_LONG)
                                }
                            }
                        }
                    }
                    ShizukuStatus.OFF -> null
                }
                if (action != null) {
                    EtaButton(stringResource(if (granting) R.string.shizuku_granting else status.actionRes()), action,
                        enabled = !granting, kind = if (ready) EtaButtonKind.Primary else EtaButtonKind.Tonal, size = EtaButtonSize.Small)
                }
            }
        }
    }
}

/** 「补齐了 8 项；没成功：通知读取、勿扰」。 */
internal fun grantSummary(resources: android.content.res.Resources, results: List<ShizukuGrants.Result>): String {
    if (results.isEmpty()) return resources.getString(R.string.shizuku_grant_not_ready)
    val failed = results.filterNot { it.ok }
    val done = resources.getString(R.string.shizuku_grant_done, results.size - failed.size)
    if (failed.isEmpty()) return done
    val names = failed.joinToString(resources.getString(R.string.shizuku_grant_separator)) { resources.getString(grantStepLabel(it.id)) }
    return done + resources.getString(R.string.shizuku_grant_failed, names)
}

internal fun grantStepLabel(id: String): Int = when (id) {
    "restricted_settings" -> R.string.shizuku_step_restricted_settings
    "secure_settings" -> R.string.shizuku_step_secure_settings
    "accessibility" -> R.string.shizuku_step_accessibility
    "overlay" -> R.string.shizuku_step_overlay
    "notifications" -> R.string.shizuku_step_notifications
    "background" -> R.string.shizuku_step_background
    "usage_access" -> R.string.shizuku_step_usage_access
    "all_files" -> R.string.shizuku_step_all_files
    "notification_history" -> R.string.shizuku_step_notification_history
    "notification_policy" -> R.string.shizuku_step_notification_policy
    "exact_alarm" -> R.string.shizuku_step_exact_alarm
    else -> R.string.shizuku_step_keep_permissions
}

private fun ShizukuStatus.labelRes(): Int = when (this) {
    ShizukuStatus.OFF -> R.string.status_disabled
    ShizukuStatus.NOT_INSTALLED -> R.string.shizuku_status_not_installed
    ShizukuStatus.NOT_RUNNING -> R.string.shizuku_status_not_running
    ShizukuStatus.UNSUPPORTED -> R.string.shizuku_status_unsupported
    ShizukuStatus.NO_PERMISSION -> R.string.shizuku_status_no_permission
    ShizukuStatus.READY -> R.string.shizuku_status_ready
}

private fun ShizukuStatus.hintRes(): Int? = when (this) {
    ShizukuStatus.NOT_INSTALLED -> R.string.shizuku_hint_install
    ShizukuStatus.NOT_RUNNING -> R.string.shizuku_hint_start
    ShizukuStatus.UNSUPPORTED -> R.string.shizuku_hint_update
    ShizukuStatus.NO_PERMISSION -> R.string.shizuku_hint_allow
    ShizukuStatus.READY -> R.string.shizuku_hint_ready
    ShizukuStatus.OFF -> null
}

private fun ShizukuStatus.actionRes(): Int = when (this) {
    ShizukuStatus.NOT_INSTALLED -> R.string.shizuku_action_download
    ShizukuStatus.NOT_RUNNING -> R.string.shizuku_action_open
    ShizukuStatus.UNSUPPORTED -> R.string.shizuku_action_update
    ShizukuStatus.NO_PERMISSION -> R.string.shizuku_action_allow
    ShizukuStatus.READY, ShizukuStatus.OFF -> R.string.shizuku_action_grant
}
