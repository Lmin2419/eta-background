package io.github.mangi.eta.ui.screens.permissions

import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.model.*
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text
import kotlinx.coroutines.launch

@Composable
fun PermissionHealthScreen(state: PermissionHealthUiState, onAction: (PermissionHealthAction) -> Unit, modifier: Modifier = Modifier) {
    var refreshEngine by remember { mutableIntStateOf(0) }
    val rootReady = state.items.firstOrNull { it.id == "root" }?.status == PermissionStatusUi.Available
    // 31.1d：免 Root 后台屏（实验）——开关打开且配对过时，没有 Root 也能启动引擎。
    val adb by io.github.mangi.eta.agent.device.adb.WirelessAdb.state.collectAsState()
    var shellSwitch by remember { mutableStateOf(io.github.mangi.eta.config.Prefs.shellEngineEnabled()) }
    val shellEngine = !rootReady && shellSwitch && adb.paired
    val engineReady = rememberEngineReadiness(state, refreshEngine, shellEngine)
    // 引擎没就绪时按钮要真的做事：没有 Root 先去开 Root；有 Root 就直接用 Root 启动引擎，并告诉你结果。
    var startingEngine by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val starter = LocalEngineStarter.current
    val engine = PermissionHealthItemUi("engine", stringResource(R.string.eta_ready_engine),
        stringResource(when {
            engineReady == true -> R.string.eta_engine_ready_summary
            shellEngine -> R.string.eta_engine_shell_stopped_summary
            !rootReady -> R.string.eta_engine_need_root_summary
            else -> R.string.eta_engine_stopped_summary
        }),
        if (engineReady == true) PermissionStatusUi.Available else PermissionStatusUi.Missing,
        stringResource(if (!rootReady && !shellEngine) R.string.eta_engine_open_root else R.string.eta_engine_start))
    fun startEngine() {
        if (startingEngine) return
        startingEngine = true
        scope.launch {
            val (result, hint) = try { starter.start(context) }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (error: Exception) { EngineStartResult.Failed to error.message }
            startingEngine = false
            refreshEngine++
            val message = when (result) {
                EngineStartResult.Ready -> resources.getString(R.string.eta_engine_started_toast)
                EngineStartResult.Starting -> resources.getString(R.string.eta_engine_still_starting_toast)
                EngineStartResult.Failed -> resources.getString(R.string.eta_engine_start_failed_toast, hint.orEmpty().take(200))
            }
            EtaToastCenter.show(context, message, android.widget.Toast.LENGTH_LONG)
        }
    }
    fun onEngine() {
        when {
            engineReady == true -> refreshEngine++
            !rootReady && !shellEngine -> onAction(PermissionHealthAction.OpenItemAction("root"))
            else -> startEngine()
        }
    }
    // Stable priority sorting retains all original permission IDs and action routing.
    val (granted, missing) = state.items.filterNot { it.id == "engine" }.partition { it.status == PermissionStatusUi.Available }
    MiuixScaffoldPage(title = stringResource(R.string.ui_permission_health_3048bb),
        // 和其他设置类二级页一样用分组浅灰底：白卡片放在白底上分不出边（以前用 canvas，各项像浮在页面上）。
        onBack = { onAction(PermissionHealthAction.NavigateBack) }, modifier = modifier) {
        item(key = "readiness") { PermissionHealthCard(state, null, engineReady = engineReady) }
        // 31.1c：没有 Root 时的「免 Root 一键授权」（内置无线调试，Shizuku 备选），补齐权限后重新读一遍各项状态。
        if (!rootReady) item(key = "no_root_grant") {
            NoRootGrantCard(
                onGranted = { onAction(PermissionHealthAction.Refresh) },
                shellEngine = shellSwitch,
                onShellEngineChange = { next ->
                    if (io.github.mangi.eta.config.Prefs.setShellEngineEnabled(next)) {
                        shellSwitch = next
                        // 打开就顺手启动一次，结果用提示告诉用户；关掉不停引擎（下次重启手机自然停）。
                        if (next) startEngine() else refreshEngine++
                    } else {
                        EtaToastCenter.show(context, R.string.settings_write_failed, android.widget.Toast.LENGTH_SHORT)
                    }
                },
            )
        }
        // 32 号方案：没开的排前面、带说明和按钮；开好的收成一行一项。
        // 引擎是 App 自己的后台程序，不是一项权限，单独一组，不算进「还没开」的数。
        item(key = "engine") {
            EtaListGroup(title = stringResource(R.string.permission_group_engine)) {
                PermissionRow(engine, checking = engineReady == null || startingEngine,
                    busyLabel = if (startingEngine) stringResource(R.string.eta_engine_starting) else null, onActionClick = { onEngine() })
            }
        }
        for ((title, rows) in listOf(R.string.permission_group_missing to missing, R.string.permission_group_granted to granted)) {
            if (rows.isEmpty()) continue
            item(key = "group-$title") { EtaPreferenceGroupTitle(stringResource(title, rows.size)) }
            itemsIndexed(rows, key = { _, it -> it.id }) { index, item ->
                EtaPreferenceGroupItem(isFirst = index == 0, isLast = index == rows.lastIndex, hasLeading = true) {
                    PermissionRow(item, checking = false, onActionClick = { onAction(PermissionHealthAction.OpenItemAction(item.id)) })
                }
            }
            item(key = "group-$title-space") { Spacer(Modifier.height(EtaPreferenceDefaults.GroupSpacing)) }
        }
        item(key = "engine_smoke_report") { EngineSmokeReportPreference() }
        item(key = "permission_bottom_space") { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun PermissionRow(item: PermissionHealthItemUi, checking: Boolean, busyLabel: String? = null, onActionClick: () -> Unit) {
    val icon = when (item.id) {
        "accessibility" -> EtaSymbols.AccessibilityNew
        "overlay" -> EtaSymbols.Layers
        "root" -> EtaSymbols.Key
        "engine", "model" -> EtaSymbols.Memory
        "terminal" -> EtaSymbols.Terminal
        "notification", "notifications" -> EtaSymbols.Notifications
        "background" -> EtaSymbols.History
        "app_list" -> EtaSymbols.Dashboard
        LOCAL_NETWORK_PERMISSION_ITEM_ID -> EtaSymbols.Wifi
        "location" -> EtaSymbols.LocationOn
        "notification_history" -> EtaSymbols.NotificationsActive
        "usage_access" -> EtaSymbols.QueryStats
        "calendar" -> EtaSymbols.CalendarMonth
        "notification_policy" -> EtaSymbols.DoNotDisturbOn
        "exact_alarm" -> EtaSymbols.Alarm
        "all_files" -> EtaSymbols.Folder
        "microphone" -> EtaSymbols.Mic
        else -> EtaSymbols.Shield
    }
    val title = when (item.id) {
        "calendar" -> stringResource(R.string.eta_permission_calendar)
        "notification_policy" -> stringResource(R.string.eta_permission_dnd)
        else -> item.title
    }
    val summary = when (item.id) {
        "calendar" -> stringResource(R.string.eta_permission_calendar_summary)
        "notification_policy" -> stringResource(R.string.eta_permission_dnd_summary)
        else -> item.summary.ifBlank { stringResource(when (item.id) {
            "background" -> R.string.eta_permission_background_summary
            "overlay" -> R.string.eta_permission_overlay_summary
            "accessibility" -> R.string.eta_permission_accessibility_summary
            "app_list" -> R.string.eta_permission_apps_summary
            else -> R.string.eta_permission_open_summary
        }) }
    }
    val available = item.status == PermissionStatusUi.Available
    val busy = busyLabel ?: stringResource(R.string.eta_ready_checking).takeIf { checking }
    val actionLabel = when (item.id) {
        "calendar" -> stringResource(R.string.state_ui_to_authorize_762ec4)
        "notification_policy" -> stringResource(R.string.state_ui_go_to_settings_1f2998)
        else -> item.primaryActionLabel ?: stringResource(R.string.state_ui_to_open_13ec17)
    }
    val enabledLabel = stringResource(R.string.status_enabled)
    // 字调大以后、或在折叠屏外屏上，按钮放到说明下面，不和文字抢一行。
    val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f ||
        androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 320
    val button: @Composable () -> Unit = { EtaButton(actionLabel, onActionClick, kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small) }
    EtaPreference(
        title = title,
        // 开好的不再解释为什么要开；点一下仍去系统设置里改。
        summary = summary.takeUnless { available },
        startAction = { EtaPreferenceIcon(icon) },
        onClick = onActionClick.takeUnless { checking },
        endActions = {
            when {
                busy != null -> Text(busy, style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                available -> top.yukonga.miuix.kmp.basic.Icon(EtaSymbols.CheckCircleFilled, enabledLabel, Modifier.size(22.dp), tint = EtaTheme.colors.success)
                !stacked -> button()
            }
        },
        bottomAction = button.takeIf { stacked && busy == null && !available },
    )
}
