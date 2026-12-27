package io.github.mangi.eta.ui.screens.permissions

import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import io.github.mangi.eta.agent.device.adb.WirelessAdb
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.DataHeadline
import io.github.mangi.eta.ui.components.PhoneSystemPicker
import kotlinx.coroutines.CancellationException
import io.github.mangi.eta.ui.app.HarmonySettings
import io.github.mangi.eta.ui.components.StrokeKind
import io.github.mangi.eta.ui.components.ActionGlyph
import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.EnginePreparation
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.model.*
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text
import kotlinx.coroutines.launch

@Composable
fun PermissionHealthScreen(state: PermissionHealthUiState, onAction: (PermissionHealthAction) -> Unit, modifier: Modifier = Modifier) {
    var refreshEngine by remember { mutableIntStateOf(0) }
    val system = rememberPhoneSystem()
    val harmony = system.harmony
    val available = HarmonySettings.permissions(state, harmony)
    val rootReady = available.items.firstOrNull { it.id == "root" }?.status == PermissionStatusUi.Available
    // 31.1d：免 Root 后台屏（实验）——开关打开且配对过时，没有 Root 也能启动引擎。
    val adb by WirelessAdb.state.collectAsState()
    var shellSwitch by remember { mutableStateOf(Prefs.shellEngineEnabled()) }
    val shellEngine = !rootReady && shellSwitch && adb.paired
    val preparing by EnginePreparation.preparing.collectAsState()
    val engineReady = when {
        harmony -> false
        preparing -> null
        else -> rememberEngineReadiness(state, refreshEngine, shellEngine)
    }
    // 引擎没就绪时按钮要真的做事：没有 Root 先去开 Root；有 Root 就直接用 Root 启动引擎，并告诉你结果。
    var startingEngine by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val starter = LocalEngineStarter.current
    val engine = PermissionHealthItemUi("engine", stringResource(R.string.eta_ready_engine),
        stringResource(when {
            preparing -> R.string.engine_preparation_summary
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
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { EngineStartResult.Failed to error.message }
            startingEngine = false
            refreshEngine++
            val message = when (result) {
                EngineStartResult.Ready -> resources.getString(R.string.eta_engine_started_toast)
                EngineStartResult.Starting -> resources.getString(R.string.eta_engine_still_starting_toast)
                EngineStartResult.Failed -> resources.getString(R.string.eta_engine_start_failed_toast, hint.orEmpty().take(200))
            }
            EtaToastCenter.show(context, message, Toast.LENGTH_LONG)
        }
    }
    fun onEngine() {
        when {
            engineReady == true -> refreshEngine++
            !rootReady && !shellEngine -> onAction(PermissionHealthAction.OpenItemAction("root"))
            else -> startEngine()
        }
    }
    // 引擎是 App 自己的后台程序，不是一项权限；没有 Root 时 Root 也只是可选项（引擎那一行就能去开），都不算进「还没开」的数。
    val (granted, missing) = available.items.filterNot {
        it.id == "engine" || it.id == "root" && !rootReady
    }.partition { it.status == PermissionStatusUi.Available }
    @Composable
    fun HealthRow(item: PermissionHealthItemUi) {
        val summary = if (harmony) stringResource(HarmonySettings.path(item.id)) else null
        PermissionRow(item, checking = false, manualPath = summary,
            onActionClick = { onAction(PermissionHealthAction.OpenItemAction(item.id)) })
    }
    var showGranted by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    MiuixScaffoldPage(title = stringResource(R.string.ui_permission_health_3048bb),
        // 和其他设置类二级页一样用分组浅灰底：白卡片放在白底上分不出边（以前用 canvas，各项像浮在页面上）。
        onBack = { onAction(PermissionHealthAction.NavigateBack) }, modifier = modifier) {
        item(key = "phone_system") { PhoneSystemPicker(system) }
        item(key = "coverage") {
            DataHeadline(
                if (missing.isEmpty() && granted.isEmpty()) stringResource(R.string.list_loading)
                else if (missing.isEmpty()) stringResource(R.string.eta_permissions_ready)
                else stringResource(R.string.permission_group_missing, missing.size),
                listOf(granted.size.toLong(), missing.size.toLong()),
                positive = true,
            )
        }
        // 原有授权流程保持不变。
        if (!harmony) item(key = "one_tap") {
            OneTapGrantCard(
                rootReady = rootReady,
                missing = missing.size,
                onGranted = { onAction(PermissionHealthAction.Refresh) },
                onOpenRoot = { onAction(PermissionHealthAction.OpenItemAction("root")) },
            )
        }
        if (!harmony) item(key = "vivo_settings") { VivoSettingsGroup() }
        if (missing.isNotEmpty()) {
            itemsIndexed(missing, key = { _, it -> it.id }) { index, item ->
                EtaPreferenceGroupItem(isFirst = index == 0, isLast = index == missing.lastIndex, hasLeading = true) {
                    HealthRow(item)
                }
            }
            item(key = "group-missing-space") { Spacer(Modifier.height(EtaPreferenceDefaults.GroupSpacing)) }
        }
        // 后台引擎要 Root 或安卓的无线调试，卓易通里都没有，不摆一个点不开的按钮。
        if (!harmony) item(key = "engine") {
            EtaListGroup(title = stringResource(R.string.permission_group_engine)) {
                PermissionRow(engine, checking = engineReady == null || startingEngine || preparing,
                    busyLabel = when {
                        preparing -> stringResource(R.string.engine_preparing)
                        startingEngine -> stringResource(R.string.eta_engine_starting)
                        else -> null
                    }, onActionClick = { onEngine() })
                if (!rootReady) {
                    EtaPreferenceDivider(hasLeading = false)
                    ShellEngineSection(paired = adb.paired, checked = shellSwitch, onChange = { next ->
                        if (Prefs.setShellEngineEnabled(next)) {
                            shellSwitch = next
                            // 打开就顺手启动一次，结果用提示告诉用户；关掉不停引擎（下次重启手机自然停）。
                            if (next) startEngine() else refreshEngine++
                        } else {
                            EtaToastCenter.show(context, R.string.settings_write_failed, Toast.LENGTH_SHORT)
                        }
                    })
                }
            }
        }
        // 开好的收成一行，点一下才展开。
        if (granted.isNotEmpty()) {
            item(key = "group-granted") {
                EtaPreferenceGroupItem(isFirst = true, isLast = !showGranted) {
                    EtaPreference(
                        title = stringResource(R.string.permission_group_granted, granted.size),
                        onClick = { showGranted = !showGranted },
                        endActions = {
                            ActionGlyph(StrokeKind.Expand, showGranted, EtaTheme.colors.textTertiary, Modifier.size(20.dp),
                                stringResource(if (showGranted) R.string.permission_granted_collapse else R.string.permission_granted_expand))
                        },
                    )
                }
            }
            if (showGranted) itemsIndexed(granted, key = { _, it -> it.id }) { index, item ->
                EtaPreferenceGroupItem(isFirst = false, isLast = index == granted.lastIndex, hasLeading = true) {
                    HealthRow(item)
                }
            }
            item(key = "group-granted-space") { Spacer(Modifier.height(EtaPreferenceDefaults.GroupSpacing)) }
        }
        if (!rootReady && !harmony) item(key = "shizuku-fallback") { ShizukuFallbackCard(onGranted = { onAction(PermissionHealthAction.Refresh) }) }
        item(key = "permission_bottom_space") { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun PermissionRow(item: PermissionHealthItemUi, checking: Boolean, busyLabel: String? = null, manualPath: String? = null, onActionClick: () -> Unit) {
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
    val summary = manualPath ?: when (item.id) {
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
    val stacked = LocalDensity.current.fontScale >= 1.3f ||
        with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.width.toDp() < 360.dp
        }
    // 名称随权限条目走。独立聚焦按钮时也知道授权对象，列表滚动不改变它的含义。
    val button: @Composable () -> Unit = {
        EtaButton(
            actionLabel, onActionClick,
            modifier = Modifier.semantics { contentDescription = "$title · $actionLabel" },
            minHeight = 48.dp, kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small,
        )
    }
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
