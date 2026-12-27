package io.github.mangi.eta.ui.screens.mcp

import io.github.mangi.eta.ui.app.HarmonySettings
import io.github.mangi.eta.ui.components.rememberPhoneSystem
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.LocalNetworkPermission
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.mcp.server.EtaMcpServerHost
import io.github.mangi.eta.agent.mcp.server.McpExposureTier
import io.github.mangi.eta.agent.mcp.server.McpServerConfirmation
import io.github.mangi.eta.agent.mcp.server.McpServerHostSettings
import io.github.mangi.eta.agent.mcp.server.McpServerHostSettingsRepository
import io.github.mangi.eta.agent.mcp.server.McpServerToolBridge
import io.github.mangi.eta.ui.app.rememberLocalNetworkPermissionRequest
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaContextMenu
import io.github.mangi.eta.ui.components.EtaFormField
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaMenuDivider
import io.github.mangi.eta.ui.components.EtaMenuItem
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDefaults
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** MCP 设置页显示期间，由 MainActivity 丢弃无障碍服务注入的触摸（数据敏感标记只隐藏节点，拦不住坐标手势）。 */
internal object McpHostTouchGuard {
    // MotionEvent.FLAG_IS_ACCESSIBILITY_EVENT（@hide）：InputDispatcher 给无障碍服务注入的事件打上此标记
    private const val FLAG_IS_ACCESSIBILITY_EVENT = 0x800

    /** 仅在主线程读写；用计数而非布尔，避免页面切换动画中新旧实例交替进出时误清除。 */
    var screens = 0

    fun blocks(event: MotionEvent): Boolean = screens > 0 && event.flags and FLAG_IS_ACCESSIBILITY_EVENT != 0
}

/** 让外部 AI Agent 通过 MCP 调用 Eta 能力的设置页。 */
@Composable
internal fun McpServerHostScreen(
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 本页能放大外部 Agent 的权限：对非辅助工具类无障碍服务（含 Eta 自己的 GUI 工具）隐藏节点，并丢弃无障碍注入的触摸；TalkBack 等辅助工具不受影响
    val view = LocalView.current
    DisposableEffect(view) {
        // 隐藏节点要 Android 14；我们最低支持 13（上游是 14），13 上只靠丢弃无障碍注入的触摸这一道。
        val canHide = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        if (canHide) view.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
        McpHostTouchGuard.screens++
        onDispose {
            val last = --McpHostTouchGuard.screens == 0
            if (last && canHide) view.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_AUTO)
        }
    }
    val settings by McpServerHostSettingsRepository.settings.collectAsStateWithLifecycle()
    val status by EtaMcpServerHost.status.collectAsStateWithLifecycle()
    val calls by EtaMcpServerHost.recentCalls.collectAsStateWithLifecycle()
    var token by remember { mutableStateOf<String?>(null) }
    var localNetworkGranted by remember { mutableStateOf(localNetworkReady(context)) }
    var notificationsEnabled by remember { mutableStateOf(notificationsReady(context)) }
    var resumeCount by remember { mutableIntStateOf(0) }
    // 用户可能从系统设置或工具列表返回，恢复时重新读取权限与工具可用状态
    val harmony = rememberPhoneSystem().harmony
    LifecycleResumeEffect(harmony) {
        notificationsEnabled = notificationsReady(context)
        localNetworkGranted = localNetworkReady(context)
        if (!harmony) RootAccess.refresh(context)
        resumeCount += 1
        onPauseOrDispose { }
    }
    val rootGranted = !harmony && RootAccess.state.collectAsStateWithLifecycle().value.isGranted
    // null 表示尚未计算完成，期间按可用显示，避免开关闪烁成灰色
    var availableTiers by remember { mutableStateOf<Set<McpExposureTier>?>(null) }
    LaunchedEffect(resumeCount, rootGranted, settings.allowRoot, harmony) {
        availableTiers = withContext(Dispatchers.IO) {
            McpServerToolBridge.availableFunctions(context, settings.allowRoot).flatMapTo(mutableSetOf(), McpServerToolBridge::tiersOf)
        }
    }
    var confirmTier by remember { mutableStateOf(false) }
    var retainedTier by remember { mutableStateOf(McpExposureTier.SCREEN) }
    var confirmRoot by remember { mutableStateOf(false) }
    var confirmRegenerate by remember { mutableStateOf(false) }
    var editPort by remember { mutableStateOf(false) }
    var portError by remember { mutableStateOf(false) }
    var portText by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        token = withContext(Dispatchers.IO) { runCatching { McpServerHostSettingsRepository.token(context) }.getOrNull() }
    }
    val requestLocalNetwork = rememberLocalNetworkPermissionRequest { localNetworkGranted = localNetworkReady(context) }

    fun update(transform: (McpServerHostSettings) -> McpServerHostSettings) {
        scope.launch(Dispatchers.IO) {
            McpServerHostSettingsRepository.update(context, transform)
            EtaMcpServerHost.applySettings(context)
        }
    }

    val port = status.port ?: settings.port
    // 开启局域网时客户端多在另一台设备上，地址与复制的配置都优先使用局域网地址
    val urls = buildList {
        if (settings.lanEnabled) status.lanAddresses.forEach { add("http://$it:$port/mcp") }
        add("http://127.0.0.1:$port/mcp")
    }
    val primaryUrl = urls.first()
    val copied = stringResource(R.string.mcp_host_copied)
    fun copyToClipboard(text: String, sensitive: Boolean) {
        val clip = ClipData.newPlainText("Eta MCP", text)
        // 令牌标成敏感内容：系统剪贴板预览里打码，键盘的剪贴板记录不保存
        if (sensitive) {
            // Android recommends the same wire key for keyboards on pre-33 devices.
            val key = if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE
                else "android.content.extra.IS_SENSITIVE"
            clip.description.extras = PersistableBundle().apply { putBoolean(key, true) }
        }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        EtaToastCenter.show(context, copied)
    }

    MiuixScaffoldPage(
        title = stringResource(R.string.mcp_host_title),
        onBack = onBack,
        overlay = {
            EtaWindowDialog(
                show = confirmTier,
                title = stringResource(R.string.mcp_host_tier_enable_title, stringResource(McpServerConfirmation.tierTitle(retainedTier))),
                summary = stringResource(R.string.mcp_host_tier_enable_message, stringResource(tierSummary(retainedTier))),
                onDismissRequest = { confirmTier = false },
            ) {
                MiuixDialogActions(
                    confirmText = stringResource(R.string.mcp_host_enable_action),
                    destructive = true,
                    onCancel = { confirmTier = false },
                    onConfirm = {
                        val tier = retainedTier
                        confirmTier = false
                        update { it.copy(tiers = it.tiers + tier) }
                    },
                )
            }
            EtaWindowDialog(
                show = confirmRoot,
                title = stringResource(R.string.mcp_host_allow_root),
                summary = stringResource(R.string.mcp_host_allow_root_message),
                onDismissRequest = { confirmRoot = false },
            ) {
                MiuixDialogActions(
                    confirmText = stringResource(R.string.mcp_host_enable_action),
                    destructive = true,
                    onCancel = { confirmRoot = false },
                    onConfirm = {
                        confirmRoot = false
                        update { it.copy(allowRoot = true) }
                    },
                )
            }
            EtaWindowDialog(
                show = confirmRegenerate,
                title = stringResource(R.string.mcp_host_token_regenerate),
                summary = stringResource(R.string.mcp_host_token_regenerate_summary),
                onDismissRequest = { confirmRegenerate = false },
            ) {
                MiuixDialogActions(
                    confirmText = stringResource(R.string.mcp_host_token_regenerate),
                    destructive = true,
                    onCancel = { confirmRegenerate = false },
                    onConfirm = {
                        confirmRegenerate = false
                        scope.launch {
                            token = withContext(Dispatchers.IO) { EtaMcpServerHost.regenerateToken(context) }
                        }
                    },
                )
            }
            EtaWindowDialog(
                show = editPort,
                title = stringResource(R.string.mcp_host_port),
                onDismissRequest = { editPort = false },
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    EtaFormField(
                        value = portText,
                        onValueChange = { value ->
                            portText = value.filter(Char::isDigit).take(5)
                            portError = false
                        },
                        label = stringResource(R.string.mcp_host_port),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (portError) {
                        Text(
                            text = stringResource(R.string.mcp_host_port_invalid),
                            style = EtaTheme.type.footnote,
                            color = EtaTheme.colors.dangerText,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    MiuixDialogActions(
                        modifier = Modifier.padding(top = 16.dp),
                        confirmText = stringResource(android.R.string.ok),
                        onCancel = { editPort = false },
                        onConfirm = {
                            val value = portText.trim().toIntOrNull()
                            if (value == null || value !in 1024..65535) {
                                portError = true
                            } else {
                                editPort = false
                                update { it.copy(port = value) }
                            }
                        },
                    )
                }
            }
        },
    ) {
        item(key = "switch") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = EtaPreferenceDefaults.SidePadding).padding(top = 8.dp, bottom = EtaPreferenceDefaults.GroupSpacing)) {
                EtaSwitchPreference(
                    title = stringResource(R.string.mcp_host_enable),
                    summary = when {
                        status.error == EtaMcpServerHost.StatusError.FOREGROUND_REJECTED ->
                            stringResource(R.string.mcp_host_status_foreground_rejected)
                        status.error == EtaMcpServerHost.StatusError.BIND_FAILED ->
                            stringResource(R.string.mcp_host_status_bind_failed)
                        else -> stringResource(R.string.mcp_host_entry_summary)
                    },
                    checked = settings.enabled,
                    onCheckedChange = { enabled -> update { it.copy(enabled = enabled) } },
                )
            }
        }
        // 关闭时服务完全不监听（包括本机地址），其余设置一并隐藏
        if (!settings.enabled) return@MiuixScaffoldPage

        item(key = "connection") {
            EtaPreferenceGroupTitle(stringResource(R.string.mcp_host_group_connection))
            EtaPreferenceGroup {
                EtaPreference(
                    title = stringResource(R.string.mcp_host_url),
                    summary = urls.joinToString("\n"),
                    endActions = {
                        Icon(
                            imageVector = EtaSymbols.ContentCopy,
                            contentDescription = null,
                            tint = EtaTheme.colors.textTertiary,
                        )
                    },
                    onClick = { copyToClipboard(primaryUrl, sensitive = false) },
                )
                TokenRow(
                    token = token,
                    onCopy = { text -> copyToClipboard(text, sensitive = true) },
                    claudeCodeCommand = { "claude mcp add --transport http eta $primaryUrl --header \"Authorization: Bearer $it\"" },
                    jsonConfig = { jsonConfig(primaryUrl, it) },
                    onRegenerate = { confirmRegenerate = true },
                )
                EtaSwitchPreference(
                    title = stringResource(R.string.mcp_host_lan),
                    summary = stringResource(
                        if (settings.lanEnabled && !localNetworkGranted) R.string.mcp_host_lan_permission_missing else R.string.mcp_host_lan_summary,
                    ),
                    checked = settings.lanEnabled,
                    onCheckedChange = { enabled ->
                        update { it.copy(lanEnabled = enabled) }
                        if (enabled && !localNetworkGranted) requestLocalNetwork()
                    },
                )
                EtaArrowPreference(
                    title = stringResource(R.string.mcp_host_port),
                    endActions = {
                        Text(
                            text = settings.port.toString(),
                            style = EtaTheme.type.body,
                            color = EtaTheme.colors.textTertiary,
                        )
                    },
                    onClick = {
                        portText = settings.port.toString()
                        portError = false
                        editPort = true
                    },
                )
            }
        }

        item(key = "tiers") {
            EtaPreferenceGroupTitle(stringResource(R.string.mcp_host_group_tiers))
            EtaPreferenceGroup {
                McpExposureTier.entries.forEach { tier ->
                    // 该分级的工具在本机全部不可用（缺 Root/Xposed/权限，或已在工具列表关闭）时置灰并显示为关闭
                    val available = availableTiers?.contains(tier) ?: true
                    EtaSwitchPreference(
                        title = stringResource(McpServerConfirmation.tierTitle(tier)),
                        summary = stringResource(tierSummary(tier)),
                        checked = tier in settings.tiers && available,
                        enabled = available,
                        onCheckedChange = { enabled ->
                            when {
                                !enabled -> update { it.copy(tiers = it.tiers - tier) }
                                tier.defaultEnabled -> update { it.copy(tiers = it.tiers + tier) }
                                else -> {
                                    retainedTier = tier
                                    confirmTier = true
                                }
                            }
                        },
                    )
                }
            }
        }

        item(key = "security") {
            val since = System.currentTimeMillis() - MCP_CALLS_WINDOW_MS
            EtaPreferenceGroupTitle(stringResource(R.string.mcp_host_group_security))
            EtaPreferenceGroup {
                // 确认依赖通知：没有通知权限时这一行改成去系统设置开通知，敏感分级一律拦截
                if (notificationsEnabled) {
                    EtaSwitchPreference(
                        title = stringResource(R.string.mcp_host_confirm_sensitive),
                        summary = stringResource(R.string.mcp_host_confirm_sensitive_summary),
                        checked = settings.confirmSensitive,
                        onCheckedChange = { enabled -> update { it.copy(confirmSensitive = enabled) } },
                    )
                } else {
                    EtaArrowPreference(
                        title = stringResource(R.string.mcp_host_confirm_sensitive),
                        summary = stringResource(if (harmony) R.string.harmony_notifications else R.string.mcp_host_notification_missing),
                        onClick = {
                            HarmonySettings.explain(context, "notifications")
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                                )
                            }
                        },
                    )
                }
                if (!harmony) EtaSwitchPreference(
                    title = stringResource(R.string.mcp_host_allow_root),
                    summary = stringResource(R.string.mcp_host_allow_root_summary),
                    checked = settings.allowRoot && rootGranted,
                    enabled = rootGranted,
                    onCheckedChange = { enabled ->
                        if (enabled) confirmRoot = true else update { it.copy(allowRoot = false) }
                    },
                )
                EtaArrowPreference(
                    title = stringResource(R.string.mcp_host_calls),
                    summary = stringResource(R.string.mcp_host_calls_summary, calls.count { it.atEpochMs >= since }),
                    onClick = { onNavigate(AppRoute.McpServerCalls) },
                )
            }
        }
    }
}

/** 访问令牌：点整行或行尾「更多」弹出菜单，复制配置或令牌、重新生成。 */
@Composable
private fun TokenRow(
    token: String?,
    onCopy: (String) -> Unit,
    claudeCodeCommand: (String) -> String,
    jsonConfig: (String) -> String,
    onRegenerate: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    val anchor = rememberEtaMenuAnchor()
    val title = stringResource(R.string.mcp_host_token)

    EtaPreference(
        title = title,
        summary = stringResource(R.string.mcp_host_token_summary),
        onClick = { anchor.open { showMenu = true } },
        endActions = {
            EtaIconButton(
                modifier = Modifier.etaMenuAnchor(anchor),
                onClick = { anchor.open { showMenu = true } },
            ) {
                Icon(
                    imageVector = EtaSymbols.MoreHoriz,
                    contentDescription = title,
                    tint = EtaTheme.colors.textTertiary,
                )
            }
        },
    )
    EtaContextMenu(show = showMenu, onDismiss = { showMenu = false }, couiAnchor = anchor) {
        if (token != null) {
            EtaMenuItem(
                text = stringResource(R.string.mcp_host_copy_claude_code),
                icon = EtaSymbols.Terminal,
                onClick = {
                    showMenu = false
                    onCopy(claudeCodeCommand(token))
                },
            )
            EtaMenuItem(
                text = stringResource(R.string.mcp_host_copy_json),
                icon = EtaSymbols.Code,
                onClick = {
                    showMenu = false
                    onCopy(jsonConfig(token))
                },
            )
            EtaMenuItem(
                text = stringResource(R.string.mcp_host_copy_token),
                icon = EtaSymbols.Key,
                onClick = {
                    showMenu = false
                    onCopy(token)
                },
            )
            EtaMenuDivider()
        }
        EtaMenuItem(
            text = stringResource(R.string.mcp_host_token_regenerate),
            icon = EtaSymbols.Refresh,
            destructive = true,
            onClick = {
                showMenu = false
                onRegenerate()
            },
        )
    }
}

private fun notificationsReady(context: Context): Boolean =
    context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

private fun localNetworkReady(context: Context): Boolean =
    LocalNetworkPermission.accessState(context) != LocalNetworkPermission.AccessState.DENIED

private fun jsonConfig(url: String, token: String): String = JSONObject()
    .put(
        "mcpServers",
        JSONObject().put(
            "eta",
            JSONObject()
                .put("type", "http")
                .put("url", url)
                .put("headers", JSONObject().put("Authorization", "Bearer $token")),
        ),
    )
    .toString(2)

internal fun tierSummary(tier: McpExposureTier): Int = when (tier) {
    McpExposureTier.BASIC -> R.string.mcp_tier_basic_summary
    McpExposureTier.DEVICE_CONTROL -> R.string.mcp_tier_device_control_summary
    McpExposureTier.SCREEN -> R.string.mcp_tier_screen_summary
    McpExposureTier.PERSONAL -> R.string.mcp_tier_personal_summary
    McpExposureTier.CREDENTIALS -> R.string.mcp_tier_credentials_summary
    McpExposureTier.SYSTEM_MODIFY -> R.string.mcp_tier_system_modify_summary
    McpExposureTier.TERMINAL -> R.string.mcp_tier_terminal_summary
    McpExposureTier.WEB -> R.string.mcp_tier_web_summary
}
