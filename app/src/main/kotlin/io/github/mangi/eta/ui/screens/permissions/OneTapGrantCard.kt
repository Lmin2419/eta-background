package io.github.mangi.eta.ui.screens.permissions

import android.app.NotificationManager
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.ui.graphics.Color
import io.github.mangi.eta.ui.theme.EtaHue
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import io.github.mangi.eta.agent.device.OneTapGrants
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
 * 权限页最上面的「一键全部开启」（33 号方案第 5 节）：有 Root 直接用 Root；没有就用配对过的无线调试；
 * 都没有时在这里带你配对一次。[missing] 是还没开的项数，全开好以后有 Root 的手机不再出现这张卡。
 */
@Composable
internal fun OneTapGrantCard(
    rootReady: Boolean,
    missing: Int,
    onGranted: () -> Unit,
    onOpenRoot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val adb by WirelessAdb.state.collectAsState()
    val shizuku by ShizukuAccess.status.collectAsState()
    val run by OneTapGrants.state.collectAsState()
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
    // 从下拉栏开关 Wi-Fi 不会让页面重新 resume：跟着网络变化重看一遍前提，不然按钮一直灰着。
    WifiChanges { precheck = WirelessAdb.precheck(context) }
    val channel = OneTapGrants.channel(rootReady, adb.paired, shizuku == ShizukuStatus.READY)
    // 只有真要走无线调试（或还在配对）时，才管它的前提和进度。
    val wireless = channel == null || channel == OneTapGrants.Channel.WIRELESS_ADB
    val working = run.running || wireless && adb.phase in WORKING_PHASES
    val results = if (wireless) adb.results.takeIf { adb.phase == WirelessAdb.Phase.DONE }.orEmpty() else run.results
    // 每跑完一次重新读一遍各项状态。
    var wasWorking by remember { mutableStateOf(working) }
    LaunchedEffect(working) {
        if (wasWorking && !working) onGranted()
        wasWorking = working
    }
    if (rootReady && missing == 0 && !working && results.isEmpty()) return
    val requestLocalNetwork = rememberLocalNetworkPermissionRequest { precheck = WirelessAdb.precheck(context) }

    EtaCard(modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 12.dp), insideMargin = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EtaHueTile(EtaSymbols.AdminPanelSettings, EtaHue.Coral)
                Text(stringResource(R.string.one_tap_title), Modifier.weight(1f), style = EtaTheme.type.headline)
                StatusChip(stringResource(when {
                    working -> R.string.wireless_adb_status_working
                    channel == OneTapGrants.Channel.ROOT -> R.string.one_tap_channel_root
                    channel == OneTapGrants.Channel.WIRELESS_ADB -> R.string.one_tap_channel_adb
                    channel == OneTapGrants.Channel.SHIZUKU -> R.string.one_tap_channel_shizuku
                    else -> R.string.wireless_adb_status_unpaired
                }), good = channel != null && !working)
            }
            val summary = when {
                channel == null && precheck == WirelessAdb.Problem.DEVELOPER_OPTIONS_OFF &&
                    Build.VERSION.SDK_INT in Build.VERSION_CODES.R..Build.VERSION_CODES.S_V2 ->
                    stringResource(R.string.device_pairing_return_legacy, stringResource(R.string.wireless_adb_action_pair))
                channel == null -> stringResource(R.string.layout_one_tap_summary_pair)
                missing == 0 && wireless -> stringResource(R.string.layout_one_tap_summary_all_on_adb)
                missing == 0 -> stringResource(R.string.one_tap_summary_all_on)
                else -> stringResource(R.string.one_tap_summary)
            }
            Text(summary, style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)

            if (wireless) PairingNotes(adb, precheck, canAutoToggle, notificationsOn, missing)
            if (!working && results.isNotEmpty()) {
                val allDone = results.none { !it.ok && !it.optional }
                Note(grantSummary(resources, results), color = if (allDone) EtaTheme.colors.successText else EtaTheme.colors.attentionText)
                if (channel != OneTapGrants.Channel.ROOT && ShellGrants.refusedBySystem(results)) {
                    systemRefusalHint(Build.MANUFACTURER)?.let { Note(stringResource(it), color = EtaTheme.colors.attentionText) }
                }
            }
            // 跑过却一项结果都没有：通道半路断了。
            if (!working && channel != null && !wireless && results.isEmpty() && run.attempted) {
                Note(stringResource(R.string.one_tap_failed), color = EtaTheme.colors.attentionText)
            }

            if (channel == null) PairingButtons(adb, precheck, onOpenRoot) { precheck = WirelessAdb.precheck(context) }
            else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val blocked = wireless && precheck != null
                if (missing > 0) EtaButton(stringResource(if (working) R.string.one_tap_running else R.string.one_tap_action), {
                    if (!OneTapGrants.start(context, channel)) EtaToastCenter.show(context, R.string.one_tap_failed, Toast.LENGTH_SHORT)
                }, enabled = !working && !blocked, kind = EtaButtonKind.Primary, size = EtaButtonSize.Small)
                if (wireless) {
                    if (precheck == WirelessAdb.Problem.DEVELOPER_OPTIONS_OFF) {
                        EtaButton(stringResource(R.string.wireless_adb_action_fix_dev), { openAboutPhone(context) },
                            kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
                    } else if (precheck == WirelessAdb.Problem.LOCAL_NETWORK_DENIED) {
                        EtaButton(stringResource(R.string.wireless_adb_action_allow_network), requestLocalNetwork,
                            kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
                    } else if (adb.problem == WirelessAdb.Problem.WIRELESS_DEBUGGING_OFF) {
                        EtaButton(stringResource(R.string.wireless_adb_action_open_debugging), { openWirelessDebugging(context) },
                            enabled = !working, kind = EtaButtonKind.Ghost, size = EtaButtonSize.Small)
                    } else {
                        EtaButton(stringResource(R.string.wireless_adb_action_repair), { startPairing(context) },
                            enabled = !working && !blocked, kind = EtaButtonKind.Ghost, size = EtaButtonSize.Small)
                    }
                }
            }
        }
    }
}

/** Wi-Fi 连上、断开时在主线程叫一次 [onChange]；页面不在了就不再听。 */
@Composable
private fun WifiChanges(onChange: () -> Unit) {
    val context = LocalContext.current
    val current by rememberUpdatedState(onChange)
    DisposableEffect(context) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val main = Handler(Looper.getMainLooper())
        val callback = object : ConnectivityManager.NetworkCallback() {
            // 刚连上时会先来一次；onAvailable 那一刻还读不到网络类型，所以不用它。
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = current()
            override fun onLost(network: Network) = current()
        }
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        val registered = runCatching { manager.registerNetworkCallback(request, callback, main) }.isSuccess
        onDispose { if (registered) runCatching { manager.unregisterNetworkCallback(callback) } }
    }
}

/** 无线调试这条路现在走到哪一步、差什么。 */
@Composable
private fun PairingNotes(
    adb: WirelessAdb.State,
    precheck: WirelessAdb.Problem?,
    canAutoToggle: Boolean,
    notificationsOn: Boolean,
    missing: Int,
) {
    val resources = LocalResources.current
    when {
        adb.phase == WirelessAdb.Phase.SEARCHING -> Note(stringResource(R.string.wireless_adb_searching))
        adb.phase == WirelessAdb.Phase.CODE_NEEDED -> CodeEntry()
        adb.phase in WORKING_PHASES -> Note(stringResource(R.string.wireless_adb_working))
        // 还有前提没满足（开发者选项、Wi-Fi、本地网络）时先只说那一件事，步骤等满足了再给。
        !adb.paired && precheck != null -> Unit
        !adb.paired -> Note(stringResource(R.string.wireless_adb_steps))
        missing > 0 -> Note(stringResource(if (canAutoToggle) R.string.wireless_adb_paired_auto else R.string.wireless_adb_paired_manual))
    }
    // 配对码要在通知里输（离开设置页，有的系统会关掉配对弹窗）；通知被关时提醒，分屏时卡片里也能输。
    if (!adb.paired && precheck == null && !notificationsOn && adb.phase !in WORKING_PHASES) {
        Note(stringResource(R.string.wireless_adb_notifications_hint), color = EtaTheme.colors.attentionText)
    }
    val problem = precheck ?: adb.problem.takeIf { adb.phase == WirelessAdb.Phase.FAILED }
    if (problem != null && adb.phase !in WORKING_PHASES) {
        Note(wirelessAdbProblemText(resources, problem), color = EtaTheme.colors.attentionText)
    }
}

/** 还没有任何通道：主按钮是配对，旁边留一个「我有 Root」。 */
@Composable
private fun PairingButtons(adb: WirelessAdb.State, precheck: WirelessAdb.Problem?, onOpenRoot: () -> Unit, onNetworkAnswered: () -> Unit) {
    val context = LocalContext.current
    val busy = adb.phase in WORKING_PHASES
    val searching = adb.phase == WirelessAdb.Phase.SEARCHING || adb.phase == WirelessAdb.Phase.CODE_NEEDED
    val requestLocalNetwork = rememberLocalNetworkPermissionRequest(onNetworkAnswered)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (precheck) {
            WirelessAdb.Problem.DEVELOPER_OPTIONS_OFF ->
                EtaButton(stringResource(R.string.wireless_adb_action_fix_dev), { openAboutPhone(context) },
                    kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
            WirelessAdb.Problem.LOCAL_NETWORK_DENIED ->
                EtaButton(stringResource(R.string.wireless_adb_action_allow_network), requestLocalNetwork,
                    kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
            else -> EtaButton(stringResource(if (searching) R.string.wireless_adb_action_open_debugging else R.string.wireless_adb_action_pair), {
                if (searching) openWirelessDebugging(context) else startPairing(context)
            }, enabled = !busy && precheck == null, kind = EtaButtonKind.Primary, size = EtaButtonSize.Small)
        }
        EtaButton(stringResource(R.string.one_tap_have_root), onOpenRoot, enabled = !busy, kind = EtaButtonKind.Ghost, size = EtaButtonSize.Small)
    }
}

/** 没有 Root 时放在页面最下面的备选：已经在用 Shizuku 的人可以打开它。 */
@Composable
internal fun ShizukuFallbackCard(onGranted: () -> Unit) {
    EtaCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp), insideMargin = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { ShizukuFallback(onGranted) }
    }
}

/** 31.1d：没有 Root 时经内置无线调试以 shell 身份跑后台引擎（实验）。要先配对。 */
@Composable
internal fun ShellEngineSection(paired: Boolean, checked: Boolean, onChange: (Boolean) -> Unit) {
    val title = stringResource(R.string.shell_engine_title)
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // 放得下就跟在标题后面，放不下整个换到下一行，不夹在两行标题旁边。
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = EtaTheme.type.body)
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
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = EtaTheme.type.body)
            Text(stringResource(R.string.wireless_adb_fallback_summary), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        }
        EtaSwitch(checked = enabled, label = title, onCheckedChange = { next ->
            if (ShizukuAccess.setEnabled(context, next)) enabled = next
            else EtaToastCenter.show(context.applicationContext, R.string.settings_write_failed, Toast.LENGTH_SHORT)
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
                        EtaToastCenter.show(context, grantSummary(resources, results), Toast.LENGTH_LONG)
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
internal fun StatusChip(text: String, good: Boolean) {
    Text(text,
        Modifier.background(if (good) EtaTheme.colors.successSoft else EtaTheme.colors.surfaceSunken, EtaTheme.shapes.radiusFull)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        style = EtaTheme.type.caption, color = if (good) EtaTheme.colors.successText else EtaTheme.colors.textSecondary)
}

@Composable
internal fun Note(text: String, color: Color = EtaTheme.colors.textSecondary) {
    Text(text, style = EtaTheme.type.footnote, color = color)
}

private fun startPairing(context: Context) {
    if (WirelessAdbService.start(context, WirelessAdbService.ACTION_PAIR)) openWirelessDebugging(context)
    else EtaToastCenter.show(context, R.string.wireless_adb_problem_failed, Toast.LENGTH_SHORT)
}

private fun notificationsAllowed(context: Context): Boolean = runCatching {
    context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
}.getOrDefault(true)

private fun canWriteSecureSettings(context: Context): Boolean =
    context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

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
        WirelessAdb.Problem.PAIRING_UNAVAILABLE -> R.string.wireless_adb_problem_pairing_unavailable
        WirelessAdb.Problem.WIRELESS_DEBUGGING_OFF -> R.string.wireless_adb_problem_debugging_off
        WirelessAdb.Problem.PORT_NOT_FOUND -> R.string.wireless_adb_problem_port
        WirelessAdb.Problem.NOT_PAIRED -> R.string.wireless_adb_problem_not_paired
        WirelessAdb.Problem.TIMEOUT -> R.string.wireless_adb_problem_timeout
        WirelessAdb.Problem.FAILED -> R.string.wireless_adb_problem_failed
    },
)

/** 系统不让无线调试授权时，按牌子说在哪儿放开。 */
internal fun systemRefusalHint(manufacturer: String?): Int? = when {
    ShellGrants.isXiaomi(manufacturer) -> R.string.one_tap_refused_xiaomi
    ShellGrants.isOplus(manufacturer) -> R.string.one_tap_refused_oplus
    else -> null
}

/** 「开好了 8 项；没成功：通知读取、勿扰」。锦上添花的几项没成功不提。 */
internal fun grantSummary(resources: Resources, results: List<ShellGrants.Result>): String {
    if (results.isEmpty()) return resources.getString(R.string.shizuku_grant_not_ready)
    val failed = results.filter { !it.ok && !it.optional }
    val done = resources.getString(R.string.shizuku_grant_done, results.count { it.ok })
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
    "microphone" -> R.string.one_tap_step_microphone
    "location" -> R.string.one_tap_step_location
    "calendar" -> R.string.one_tap_step_calendar
    "local_network" -> R.string.one_tap_step_local_network
    "xiaomi" -> R.string.one_tap_step_xiaomi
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
