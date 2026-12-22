package io.github.mangi.eta.ui.screens.permissions

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.ShellGrants
import io.github.mangi.eta.agent.device.ShizukuAccess
import io.github.mangi.eta.agent.device.ShizukuStatus
import io.github.mangi.eta.agent.device.adb.WirelessAdb
import io.github.mangi.eta.agent.device.adb.WirelessAdbService
import io.github.mangi.eta.ui.app.rememberLocalNetworkPermissionRequest
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaButtonSize
import io.github.mangi.eta.ui.components.EtaCard
import io.github.mangi.eta.ui.components.EtaFormField
import io.github.mangi.eta.ui.components.EtaHueTile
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
 * 权限页的「免 Root 一键授权」（31.1c）：主路是 PANG 内置的无线调试（配对一次，之后一键补齐），
 * 下面是「免 Root 后台屏（实验，31.1d）」开关和备选的 Shizuku 开关。只在没有 Root 时出现。
 */
@Composable
internal fun NoRootGrantCard(
    onGranted: () -> Unit,
    modifier: Modifier = Modifier,
    shellEngine: Boolean = false,
    onShellEngineChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val adb by WirelessAdb.state.collectAsState()
    var precheck by remember { mutableStateOf(WirelessAdb.precheck(context)) }
    var canAutoToggle by remember { mutableStateOf(canWriteSecureSettings(context)) }
    var notificationsOn by remember { mutableStateOf(notificationsAllowed(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                WirelessAdb.refresh(context)
                ShizukuAccess.refresh(context)
                precheck = WirelessAdb.precheck(context)
                canAutoToggle = canWriteSecureSettings(context)
                notificationsOn = notificationsAllowed(context)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // 补齐结束后刷新权限列表一次。
    var lastPhase by remember { mutableStateOf(adb.phase) }
    if (adb.phase != lastPhase) {
        if (adb.phase == WirelessAdb.Phase.DONE) onGranted()
        lastPhase = adb.phase
    }
    val requestLocalNetwork = rememberLocalNetworkPermissionRequest { precheck = WirelessAdb.precheck(context) }
    val title = stringResource(R.string.wireless_adb_title)
    Column(modifier) {
    EtaCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp), insideMargin = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EtaHueTile(EtaSymbols.AdminPanelSettings, io.github.mangi.eta.ui.theme.EtaHue.Coral)
                Text(title, Modifier.weight(1f), style = EtaTheme.type.headline)
                val working = adb.phase in WORKING_PHASES
                StatusChip(
                    stringResource(when {
                        working -> R.string.wireless_adb_status_working
                        adb.paired -> R.string.wireless_adb_status_paired
                        else -> R.string.wireless_adb_status_unpaired
                    }),
                    good = adb.paired && !working,
                )
            }
            // 配对好以后不再重复「这是什么」，下面直接说现在能做什么。
            if (!adb.paired) Text(stringResource(R.string.wireless_adb_summary), style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)

            val problem = precheck ?: adb.problem.takeIf { adb.phase == WirelessAdb.Phase.FAILED }
            when {
                adb.phase == WirelessAdb.Phase.SEARCHING -> Note(stringResource(R.string.wireless_adb_searching))
                adb.phase == WirelessAdb.Phase.CODE_NEEDED -> CodeEntry()
                adb.phase in WORKING_PHASES -> Note(stringResource(R.string.wireless_adb_working))
                // 还有前提没满足（开发者选项、Wi-Fi、本地网络）时先只说那一件事，步骤等满足了再给。
                !adb.paired && precheck != null -> Unit
                !adb.paired -> Note(stringResource(R.string.wireless_adb_steps))
                else -> Note(stringResource(if (canAutoToggle) R.string.wireless_adb_paired_auto else R.string.wireless_adb_paired_manual))
            }
            // 配对码要在通知里输（离开设置页，有的系统会关掉配对弹窗）；通知被关时提醒，分屏时卡片里也能输。
            if (!adb.paired && precheck == null && !notificationsOn && adb.phase !in WORKING_PHASES) {
                Note(stringResource(R.string.wireless_adb_notifications_hint), color = EtaTheme.colors.attentionText)
            }
            if (adb.phase == WirelessAdb.Phase.DONE && adb.results.isNotEmpty()) {
                Note(grantSummary(resources, adb.results), color = EtaTheme.colors.successText)
            }
            if (problem != null && adb.phase !in WORKING_PHASES) {
                Note(wirelessAdbProblemText(resources, problem), color = EtaTheme.colors.attentionText)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val busy = adb.phase in WORKING_PHASES
                when (precheck) {
                    WirelessAdb.Problem.DEVELOPER_OPTIONS_OFF ->
                        EtaButton(stringResource(R.string.wireless_adb_action_fix_dev), { openAboutPhone(context) },
                            kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
                    WirelessAdb.Problem.LOCAL_NETWORK_DENIED ->
                        EtaButton(stringResource(R.string.wireless_adb_action_allow_network), requestLocalNetwork,
                            kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
                    else -> if (adb.paired) {
                        EtaButton(stringResource(R.string.shizuku_action_grant), {
                            if (!busy && WirelessAdbService.start(context, WirelessAdbService.ACTION_GRANT).not()) {
                                EtaToastCenter.show(context, R.string.wireless_adb_problem_failed, android.widget.Toast.LENGTH_SHORT)
                            }
                        }, enabled = !busy && precheck == null, kind = EtaButtonKind.Primary, size = EtaButtonSize.Small)
                        if (adb.problem == WirelessAdb.Problem.WIRELESS_DEBUGGING_OFF) {
                            EtaButton(stringResource(R.string.wireless_adb_action_open_debugging), { openWirelessDebugging(context) },
                                enabled = !busy, kind = EtaButtonKind.Ghost, size = EtaButtonSize.Small)
                        } else {
                            EtaButton(stringResource(R.string.wireless_adb_action_repair), { startPairing(context) },
                                enabled = !busy && precheck == null, kind = EtaButtonKind.Ghost, size = EtaButtonSize.Small)
                        }
                    } else {
                        val searching = adb.phase == WirelessAdb.Phase.SEARCHING || adb.phase == WirelessAdb.Phase.CODE_NEEDED
                        EtaButton(stringResource(if (searching) R.string.wireless_adb_action_open_debugging else R.string.wireless_adb_action_pair), {
                            if (searching) openWirelessDebugging(context) else startPairing(context)
                        }, enabled = !busy && precheck == null, kind = EtaButtonKind.Primary, size = EtaButtonSize.Small)
                    }
                }
            }

        }
    }
    // 两个可选项另放一张卡：主卡只讲一件事。
    EtaCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp), insideMargin = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ShellEngineSection(paired = adb.paired, checked = shellEngine, onChange = onShellEngineChange)
            ShizukuFallback(onGranted)
        }
    }
    }
}

/** 31.1d：没有 Root 时经内置无线调试以 shell 身份跑后台引擎（实验）。要先配对。 */
@Composable
private fun ShellEngineSection(paired: Boolean, checked: Boolean, onChange: (Boolean) -> Unit) {
    val title = stringResource(R.string.shell_engine_title)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, Modifier.weight(1f, fill = false), style = EtaTheme.type.body)
                StatusChip(stringResource(R.string.shell_engine_badge), good = false)
            }
            Text(stringResource(R.string.shell_engine_summary), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        }
        EtaSwitch(checked = checked && paired, label = title, enabled = paired, onCheckedChange = onChange)
    }
    when {
        !paired -> Note(stringResource(R.string.shell_engine_need_pair))
        !checked -> Note(stringResource(R.string.shell_engine_fallback))
    }
}

private val WORKING_PHASES = setOf(WirelessAdb.Phase.PAIRING, WirelessAdb.Phase.CONNECTING)

@Composable
private fun CodeEntry() {
    val context = LocalContext.current
    var code by rememberSaveable { mutableStateOf("") }
    Note(stringResource(R.string.wireless_adb_notif_code_needed_text))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EtaFormField(
            value = code,
            onValueChange = { next -> code = next.filter(Char::isDigit).take(6) },
            label = stringResource(R.string.wireless_adb_code_label),
            modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            placeholder = "000000",
        )
        EtaButton(stringResource(R.string.wireless_adb_action_submit), {
            WirelessAdbService.start(context, WirelessAdbService.ACTION_CODE, code)
            code = ""
        }, enabled = code.length == 6, kind = EtaButtonKind.Primary, size = EtaButtonSize.Small)
    }
}

/** 备选：已经在用 Shizuku 的人，开关打开后照旧按 Shizuku 的状态走。 */
@Composable
private fun ShizukuFallback(onGranted: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val status by ShizukuAccess.status.collectAsState()
    var enabled by remember { mutableStateOf(ShizukuAccess.enabled()) }
    var granting by remember { mutableStateOf(false) }
    val title = stringResource(R.string.wireless_adb_fallback_title)
    top.yukonga.miuix.kmp.basic.HorizontalDivider(thickness = 0.33.dp, color = EtaTheme.colors.outline)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = EtaTheme.type.body)
            Text(stringResource(R.string.wireless_adb_fallback_summary), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        }
        EtaSwitch(checked = enabled, label = title, onCheckedChange = { next ->
            if (ShizukuAccess.setEnabled(context, next)) enabled = next
            else EtaToastCenter.show(context.applicationContext, R.string.settings_write_failed, android.widget.Toast.LENGTH_SHORT)
        })
    }
    if (!enabled) return
    val ready = status == ShizukuStatus.READY
    StatusChip(stringResource(status.labelRes()), good = ready)
    status.hintRes()?.let { Note(stringResource(it)) }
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

@Composable
private fun StatusChip(text: String, good: Boolean) {
    Text(text,
        Modifier.background(if (good) EtaTheme.colors.successSoft else EtaTheme.colors.surfaceSunken, EtaTheme.shapes.radiusFull)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        style = EtaTheme.type.caption, color = if (good) EtaTheme.colors.successText else EtaTheme.colors.textSecondary)
}

@Composable
private fun Note(text: String, color: androidx.compose.ui.graphics.Color = EtaTheme.colors.textSecondary) {
    Text(text, style = EtaTheme.type.footnote, color = color)
}

private fun startPairing(context: Context) {
    if (WirelessAdbService.start(context, WirelessAdbService.ACTION_PAIR)) openWirelessDebugging(context)
    else EtaToastCenter.show(context, R.string.wireless_adb_problem_failed, android.widget.Toast.LENGTH_SHORT)
}

private fun notificationsAllowed(context: Context): Boolean = runCatching {
    context.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()
}.getOrDefault(true)

private fun canWriteSecureSettings(context: Context): Boolean =
    context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == android.content.pm.PackageManager.PERMISSION_GRANTED

/** 打开开发者选项并高亮「无线调试」（AOSP 设置认 `:settings:fragment_args_key`；不认的系统停在开发者选项）。 */
internal fun openWirelessDebugging(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        .putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
        .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

private fun openAboutPhone(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

internal fun wirelessAdbProblemText(resources: Resources, problem: WirelessAdb.Problem): String = resources.getString(
    when (problem) {
        WirelessAdb.Problem.DEVELOPER_OPTIONS_OFF -> R.string.wireless_adb_problem_developer_options
        WirelessAdb.Problem.NO_WIFI -> R.string.wireless_adb_problem_wifi
        WirelessAdb.Problem.LOCAL_NETWORK_DENIED -> R.string.wireless_adb_problem_local_network
        WirelessAdb.Problem.WRONG_CODE -> R.string.wireless_adb_problem_wrong_code
        WirelessAdb.Problem.PAIRING_TIMEOUT -> R.string.wireless_adb_problem_pairing_timeout
        WirelessAdb.Problem.WIRELESS_DEBUGGING_OFF -> R.string.wireless_adb_problem_debugging_off
        WirelessAdb.Problem.PORT_NOT_FOUND -> R.string.wireless_adb_problem_port
        WirelessAdb.Problem.NOT_PAIRED -> R.string.wireless_adb_problem_not_paired
        WirelessAdb.Problem.TIMEOUT -> R.string.wireless_adb_problem_timeout
        WirelessAdb.Problem.FAILED -> R.string.wireless_adb_problem_failed
    },
)

/** 「补齐了 8 项；没成功：通知读取、勿扰」。 */
internal fun grantSummary(resources: Resources, results: List<ShellGrants.Result>): String {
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
