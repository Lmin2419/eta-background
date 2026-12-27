package io.github.mangi.eta.ui

import androidx.core.content.edit
import android.content.Context
import android.content.res.Resources
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.launch
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.adb.WirelessAdb
import io.github.mangi.eta.agent.device.VendorSettings
import io.github.mangi.eta.agent.voice.AssistantRoleHelper
import io.github.mangi.eta.assistant.AssistantSetting
import io.github.mangi.eta.assistant.NativeAssistantSettings
import io.github.mangi.eta.assistant.powerPrefs
import io.github.mangi.eta.assistant.VolumeResult
import io.github.mangi.eta.assistant.VolumeShortcut
import io.github.mangi.eta.assistant.PowerComparison
import io.github.mangi.eta.assistant.PowerLearning
import io.github.mangi.eta.assistant.LearnedPowerSwitch
import io.github.mangi.eta.assistant.AUTO_REPAIR
import io.github.mangi.eta.assistant.NativeAssistantUiState
import io.github.mangi.eta.assistant.PowerKeyAdapter
import io.github.mangi.eta.ui.app.OverlayPermissionSettings
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaButtonSize
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.EtaSegmented
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.screens.permissions.wirelessAdbProblemText
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/**
 * 长按电源键唤起（2026-12-21 重做）：顶部一眼看清现在的状态和走哪条通道（Root / 内置无线调试），
 * 中间三步（适配 → 开启 → 实际长按一次），底部只放当下该做的那一个主按钮。
 */
@Composable
internal fun NativeAssistantPreference(context: Context, onOpenPermissions: () -> Unit = {}) {
    var show by remember { mutableStateOf(false) }
    val state by NativeAssistantSettings.state.collectAsState()
    val legacy = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
    val title = stringResource(if (legacy) R.string.device_wake_methods else R.string.native_assistant_title)
    val canConfigure = remember(context, show) { powerPressAvailable(context) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, show) {
        val observer = LifecycleEventObserver { _, event ->
            if (show && canConfigure && event == Lifecycle.Event.ON_RESUME) NativeAssistantSettings.refresh(context)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    EtaArrowPreference(
        title = title,
        modifier = Modifier.testTag("native_assistant_wake"),
        summary = stringResource(if (legacy) R.string.device_wake_methods_summary else R.string.native_assistant_entry_summary),
        startAction = { EtaPreferenceIcon(EtaSymbols.PowerSettingsNew, tint = EtaPreferenceColors.Yellow) },
        onClick = {
            show = true
            if (canConfigure) NativeAssistantSettings.refresh(context)
        },
    )
    EtaSheet(show = show, title = title,
        onDismissRequest = { show = false }, scrollContent = true) {
        NativeAssistantSheetContent(
            state = state,
            samsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true),
            actions = NativeAssistantActions(
                onPick = { NativeAssistantSettings.setAdapter(context, it) },
                onEnable = { NativeAssistantSettings.enable(context) },
                onConfirm = { NativeAssistantSettings.confirmWake(context) },
                onReapply = { NativeAssistantSettings.reapply(context) },
                onRestore = { NativeAssistantSettings.restore(context) },
                onCheck = { NativeAssistantSettings.check(context) },
                onOpenPairing = { show = false; onOpenPermissions() },
                onOpenOverlay = { OverlayPermissionSettings.open(context) },
            ),
        )
    }
}

internal class NativeAssistantActions(
    val onPick: (PowerKeyAdapter) -> Unit = {},
    val onEnable: () -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onReapply: () -> Unit = {},
    val onRestore: () -> Unit = {},
    val onCheck: () -> Unit = {},
    val onOpenPairing: () -> Unit = {},
    val onOpenOverlay: () -> Unit = {},
)

private enum class WakeTone { Neutral, Progress, Good, Attention }

private val NEEDS_CHANNEL = setOf("ROOT_REQUIRED", "ROOT_UNAVAILABLE", "ROOT_OR_ADB_REQUIRED")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NativeAssistantSheetContent(state: NativeAssistantUiState, samsung: Boolean, actions: NativeAssistantActions) {
    val legacy = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
    if (legacy) {
        val context = LocalContext.current
        val available = remember(context) { powerPressAvailable(context) }
        var expanded by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LegacyWakeMethods(actions)
            if (available || state.backupExists) {
                EtaArrowPreference(title = stringResource(R.string.native_assistant_title),
                    onClick = { expanded = !expanded })
            }
            if (!expanded) PowerComparisonPanel(state.configured)
        }
        if (!expanded) return
    }
    val resources = LocalResources.current
    val colors = EtaTheme.colors
    val ctx = LocalContext.current
    val vivo = !legacy && state.adapter == PowerKeyAdapter.GENERIC && remember { VendorSettings.isVivo() }
    val owner = LocalLifecycleOwner.current
    var checks by remember { mutableStateOf<io.github.mangi.eta.assistant.GuideChecks?>(null) }
    var switchOff by androidx.compose.runtime.saveable.rememberSaveable(state.backupExists) { mutableStateOf(false) }
    val openVivo = { io.github.mangi.eta.assistant.openVivoPowerSettings(ctx) }
    if (vivo) androidx.compose.runtime.LaunchedEffect(owner, state.configured, state.busy) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            checks = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                io.github.mangi.eta.assistant.GuideChecks.read(ctx)
            }
        }
    }
    val probe by io.github.mangi.eta.assistant.PowerProbe.state.collectAsState()
    val busy = state.busy || probe.running
    val status = state.status
    val confirmed = status == "CONFIRMED_BY_USER"
    val awaiting = status == "AWAITING_KEY_TEST"
    val tone = when {
        state.busy -> WakeTone.Neutral
        confirmed -> WakeTone.Good
        awaiting -> WakeTone.Progress
        status == "OFF" && state.error == null -> WakeTone.Neutral
        else -> WakeTone.Attention
    }
    val headline = stringResource(when {
        state.busy -> R.string.power_wake_headline_busy
        confirmed -> R.string.power_wake_headline_done
        awaiting -> R.string.power_set_untested
        tone == WakeTone.Neutral -> R.string.power_wake_headline_off
        else -> R.string.power_wake_headline_attention
    })
    val subtitle = when {
        state.busy -> stringResource(R.string.native_assistant_busy)
        confirmed -> stringResource(R.string.native_assistant_confirmed)
        vivo && awaiting && !switchOff -> stringResource(R.string.power_vivo_next)
        awaiting -> stringResource(R.string.native_assistant_pending)
        status == "OFF" -> stringResource(R.string.native_assistant_off)
        else -> wakeMessage(resources, status)
    }
    // 状态之外的这次报错（状态本身的说明已经在副标题里了）。
    val problem = state.error?.takeIf { !state.busy }?.let { code -> code to wakeMessage(resources, code) }
        ?.takeIf { it.second != subtitle }

    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // 状态头
        Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val (ring, glyph) = when (tone) {
                WakeTone.Good -> colors.successSoft to colors.successText
                WakeTone.Progress -> colors.accentSoft to colors.accent
                WakeTone.Attention -> colors.attentionSoft to colors.attentionText
                WakeTone.Neutral -> colors.surfaceSunken to colors.textSecondary
            }
            Box(Modifier.size(64.dp).background(ring, CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (confirmed) EtaSymbols.CheckCircle else EtaSymbols.PowerSettingsNew, null,
                    Modifier.size(30.dp), tint = glyph)
            }
            Text(headline, Modifier.semantics { heading() }, style = EtaTheme.type.title3, color = colors.textPrimary,
                textAlign = TextAlign.Center)
            Text(subtitle, style = EtaTheme.type.subhead, color = colors.textSecondary, textAlign = TextAlign.Center)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(stringResource(when (state.route) {
                    "root" -> R.string.power_wake_route_root
                    "adb" -> R.string.power_wake_route_adb
                    else -> R.string.power_wake_route_none
                }), good = state.route != "none")
                Chip(adapterName(state.adapter), good = null)
            }
        }

        if (state.adapter == PowerKeyAdapter.COLOROS) ColorKeyGuide(state)
        if (samsung) SystemKeyGuide(actions, R.string.power_assistant_side)
        if (vivo) Text(stringResource(R.string.power_system_switch), style = EtaTheme.type.headline, color = colors.textPrimary)
        if (state.detected == PowerKeyAdapter.HYPEROS) {
            val prefs = androidx.compose.ui.platform.LocalContext.current.powerPrefs()
            var enabled by remember { mutableStateOf(prefs.getBoolean(AUTO_REPAIR, true)) }
            val label = stringResource(R.string.power_assistant_repair)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = EtaTheme.type.headline, color = colors.textPrimary)
                io.github.mangi.eta.ui.components.EtaSwitch(enabled, {
                    enabled = it
                    prefs.edit { putBoolean(AUTO_REPAIR, it) }
                }, label = label)
            }
            Footnote(stringResource(R.string.power_assistant_scope))
        }
        // 三步
        Column(Modifier.fillMaxWidth().background(colors.surfaceSunken, EtaTheme.shapes.radiusLg).padding(vertical = 4.dp)) {
            val enabled = state.configured || awaiting || confirmed
            if (vivo) {
                val verified = checks?.let { it.mapped && it.overlay } == true
                StepRow(1, stringResource(R.string.power_wake_step_enable), verified, !verified,
                    if (enabled && !verified) stringResource(R.string.power_vivo_check_missing)
                    else stringResource(R.string.power_wake_step_enable_summary))
                StepDivider()
                StepRow(2, stringResource(R.string.power_vivo_title), switchOff, verified && !switchOff,
                    stringResource(R.string.vivo_assistant_guide)) {
                    if (enabled && !switchOff) Footnote(stringResource(R.string.power_vivo_verify))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        // 等着试按时「去关」就是下面的主按钮，这里不再重复一个。
                        if (!awaiting) EtaButton(stringResource(R.string.power_vivo_go), openVivo,
                            kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
                        if (enabled) EtaButton(stringResource(if (switchOff) R.string.power_vivo_reset else R.string.power_vivo_off), {
                            if (switchOff) openVivo()
                            switchOff = !switchOff
                        }, kind = EtaButtonKind.Ghost, size = EtaButtonSize.Small)
                    }
                }
            } else {
                StepRow(1, stringResource(R.string.native_assistant_adapter_title), done = state.backupExists, active = !state.backupExists) {
                    AdapterPicker(state, actions.onPick)
                }
                StepDivider()
                StepRow(2, stringResource(R.string.power_wake_step_enable), done = enabled, active = !enabled,
                    summary = stringResource(R.string.power_wake_step_enable_summary))
            }
            StepDivider()
            StepRow(3, stringResource(R.string.power_wake_step_test), done = confirmed, active = awaiting && (!vivo || switchOff),
                summary = stringResource(R.string.native_assistant_test_instruction))
        }

        if (state.foreignCleared) Notice(stringResource(R.string.native_assistant_foreign_cleared), null, attention = false)
        problem?.let { (code, text) -> Notice(text, code, attention = true) }
        if (state.estimated && !state.busy) Notice(stringResource(R.string.power_wake_estimated), null, attention = false)

        // 当下该做的那一个主按钮
        val error = state.error
        val primary: Pair<Int, () -> Unit>? = when {
            state.route == "none" && (status == "OFF" || error in NEEDS_CHANNEL || status == "UNVERIFIED") ->
                R.string.power_wake_action_pair to actions.onOpenPairing
            error == "OVERLAY_REQUIRED" -> R.string.native_assistant_overlay to actions.onOpenOverlay
            vivo && checks?.overlay == false -> R.string.native_assistant_overlay to actions.onOpenOverlay
            vivo && awaiting && !switchOff -> R.string.power_vivo_go to openVivo
            awaiting -> R.string.native_assistant_confirm to actions.onConfirm
            state.canEnable && (status == "OFF" || status == "COLOROS_ADAPTER_REQUIRED") -> R.string.native_assistant_enable to actions.onEnable
            state.canReapply -> R.string.native_assistant_reapply to actions.onReapply
            status == "UNVERIFIED" || status == "CHECK_UNAVAILABLE" -> R.string.native_assistant_refresh to actions.onCheck
            else -> null
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (probe.running) Notice(stringResource(R.string.power_pending_result), null, false)
            primary?.let { (label, onClick) ->
                EtaButton(stringResource(label), onClick, Modifier.fillMaxWidth(), enabled = !busy,
                    kind = EtaButtonKind.Primary, loading = state.busy)
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                if (primary?.second !== actions.onCheck) {
                    EtaButton(stringResource(R.string.native_assistant_refresh), actions.onCheck, enabled = !busy,
                        kind = EtaButtonKind.Ghost, size = EtaButtonSize.Small)
                }
                if (state.backupExists) {
                    EtaButton(stringResource(R.string.native_assistant_restore), actions.onRestore, enabled = !busy,
                        kind = EtaButtonKind.Destructive, size = EtaButtonSize.Small)
                }
            }
        }

        if (!legacy) PowerProbePanel(state.busy)
        var learned by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        PowerComparisonPanel(state.configured) { learned = true }
        if (!legacy) {
            PowerWatchPanel(available = state.configured && !confirmed,
                show = learned || probe.finding == io.github.mangi.eta.assistant.PowerFinding.MENU,
                disabled = state.busy || probe.running)
        }
        if (!legacy) OtherWakeMethods()
        // 说明
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (state.backupExists) Footnote(stringResource(R.string.native_assistant_restore_summary))
            Footnote(stringResource(R.string.native_assistant_explanation))
            if (samsung) Footnote(stringResource(R.string.power_wake_samsung_hint))
        }
    }
}

@Composable
private fun StepRow(
    number: Int,
    title: String,
    done: Boolean,
    active: Boolean,
    summary: String? = null,
    extra: (@Composable () -> Unit)? = null,
) {
    val colors = EtaTheme.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // 大字号时圆跟着字变大，而且始终是正圆。
        val side = with(LocalDensity.current) { maxOf(24.dp, EtaTheme.type.caption.lineHeight.toDp() + 6.dp) }
        val badge = Modifier.size(side)
        when {
            done -> Box(badge.background(colors.success, CircleShape), contentAlignment = Alignment.Center) {
                Icon(EtaSymbols.Check, null, Modifier.size(side - 8.dp), tint = colors.statusGlyph)
            }
            active -> Box(badge.background(colors.primaryButton, CircleShape), contentAlignment = Alignment.Center) {
                Text("$number", style = EtaTheme.type.caption, color = colors.onPrimaryButton)
            }
            else -> Box(badge.border(1.dp, colors.outlineStrong, CircleShape), contentAlignment = Alignment.Center) {
                Text("$number", style = EtaTheme.type.caption, color = colors.textTertiary)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = EtaTheme.type.headline, color = if (done || active) colors.textPrimary else colors.textSecondary)
            summary?.let { Text(it, style = EtaTheme.type.footnote, color = colors.textSecondary) }
            extra?.let {
                Spacer(Modifier.height(6.dp))
                it()
            }
        }
    }
}

@Composable
private fun StepDivider() {
    Box(Modifier.fillMaxWidth().padding(start = 52.dp).height(0.5.dp).background(EtaTheme.colors.outline))
}

/** 适配方式：自动（按机型识别）或手动指定 ColorOS / HyperOS / 通用。配置过的要先恢复原配置才能换。 */
@Composable
private fun AdapterPicker(state: NativeAssistantUiState, onPick: (PowerKeyAdapter) -> Unit) {
    val locked = state.backupExists || state.busy
    val adapters = listOf(
        PowerKeyAdapter.AUTO to R.string.native_assistant_adapter_auto,
        PowerKeyAdapter.COLOROS to R.string.native_assistant_adapter_coloros,
        PowerKeyAdapter.HYPEROS to R.string.native_assistant_adapter_hyperos,
        PowerKeyAdapter.GENERIC to R.string.native_assistant_adapter_generic,
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(when {
            state.backupExists -> stringResource(R.string.native_assistant_adapter_locked)
            state.choice == PowerKeyAdapter.AUTO ->
                stringResource(R.string.native_assistant_adapter_auto_summary, adapterName(state.detected))
            else -> stringResource(R.string.native_assistant_adapter_manual_summary, adapterName(state.adapter), adapterName(state.detected))
        }, style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        // 配置过就锁定，不再摆一排灰掉的按钮。
        if (!state.backupExists) {
            EtaSegmented(adapters.map { stringResource(it.second) }, adapters.indexOfFirst { it.first == state.choice },
                { index -> val adapter = adapters[index].first; if (state.choice != adapter) onPick(adapter) }, enabled = !locked)
        }
    }
}

@Composable
private fun Chip(text: String, good: Boolean?) {
    val colors = EtaTheme.colors
    val (background, foreground) = when (good) {
        true -> colors.successSoft to colors.successText
        false -> colors.attentionSoft to colors.attentionText
        null -> colors.surfaceSunken to colors.textSecondary
    }
    Text(text, Modifier.background(background, EtaTheme.shapes.radiusFull).padding(horizontal = 10.dp, vertical = 4.dp),
        style = EtaTheme.type.caption, color = foreground)
}

@Composable
private fun Notice(text: String, code: String?, attention: Boolean) {
    val colors = EtaTheme.colors
    val (background, foreground) = if (attention) colors.attentionSoft to colors.attentionText else colors.surfaceSunken to colors.textSecondary
    Row(Modifier.fillMaxWidth().background(background, EtaTheme.shapes.radiusMd).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(if (attention) EtaSymbols.Warning else EtaSymbols.Info, null, Modifier.size(18.dp), tint = foreground)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text, style = EtaTheme.type.footnote, color = if (attention) colors.textPrimary else colors.textSecondary)
            code?.let { Text(stringResource(R.string.power_wake_code, it), style = EtaTheme.type.caption, color = colors.textTertiary) }
        }
    }
}

@Composable
private fun Footnote(text: String, color: Color = EtaTheme.colors.textTertiary) {
    Text(text, style = EtaTheme.type.footnote, color = color)
}

@Composable
private fun adapterName(adapter: PowerKeyAdapter): String = stringResource(when (adapter) {
    PowerKeyAdapter.COLOROS -> R.string.native_assistant_adapter_name_coloros
    PowerKeyAdapter.HYPEROS -> R.string.native_assistant_adapter_name_hyperos
    else -> R.string.native_assistant_adapter_name_generic
})

internal fun wakeMessage(resources: Resources, code: String): String {
    if (code.startsWith("ADB_")) {
        val problem = WirelessAdb.Problem.entries.firstOrNull { it.name == code.removePrefix("ADB_") } ?: WirelessAdb.Problem.FAILED
        return resources.getString(R.string.power_wake_adb_failed, wirelessAdbProblemText(resources, problem))
    }
    return resources.getString(when (code) {
        "HYPEROS_REVERTED" -> R.string.native_assistant_hyperos_reverted
        "OFF" -> R.string.native_assistant_off
        "BUSY" -> R.string.native_assistant_busy
        "AWAITING_KEY_TEST" -> R.string.native_assistant_pending
        "CONFIRMED_BY_USER" -> R.string.native_assistant_confirmed
        "ROOT_REQUIRED", "ROOT_UNAVAILABLE", "ROOT_OR_ADB_REQUIRED" -> R.string.native_assistant_root_required
        "COLOROS_ROOT_REQUIRED" -> R.string.power_wake_coloros_root
        "UNVERIFIED" -> R.string.power_wake_unverified
        "FRAMEWORK_CONNECTED" -> R.string.native_assistant_framework
        "OVERLAY_REQUIRED" -> R.string.native_assistant_overlay_required
        "CONFIGURATION_CHANGED" -> R.string.native_assistant_changed
        "RESTORE_FIRST", "RESTORE_INCOMPLETE" -> R.string.native_assistant_restore_first
        "BACKUP_UNAVAILABLE" -> R.string.native_assistant_backup_failed
        "USER_CHANGED" -> R.string.native_assistant_user_changed
        "WAKE_NOT_SEEN" -> R.string.native_assistant_wake_not_seen
        "COMMAND_TIMEOUT", "COMMAND_RESULT_UNKNOWN" -> R.string.native_assistant_uncertain
        "COLOROS_ADAPTER_REQUIRED" -> R.string.native_assistant_coloros_required
        "COLOROS_FIRMWARE_UNSUPPORTED" -> R.string.native_assistant_coloros_unsupported
        "COLOROS_POLICY_OWNED" -> R.string.native_assistant_coloros_owned
        "COLOROS_POLICY_UNAVAILABLE" -> R.string.native_assistant_coloros_policy_unavailable
        "ASSISTANT_SERVICE_NOT_READY" -> R.string.native_assistant_service_not_ready
        else -> R.string.native_assistant_unavailable
    })
}

@Composable
private fun SystemKeyGuide(actions: NativeAssistantActions, sideLabel: Int) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val owner = LocalLifecycleOwner.current
    var checks by remember { mutableStateOf(io.github.mangi.eta.assistant.GuideChecks(false, false, null)) }
    androidx.compose.runtime.LaunchedEffect(context, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            checks = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                io.github.mangi.eta.assistant.GuideChecks.read(context)
            }
        }
    }
    val steps = listOf(
        Triple(R.string.power_assistant_assistant, checks.assistant, {
            io.github.mangi.eta.agent.voice.AssistantRoleHelper.openSystemSettings(context)
            Unit
        }),
        Triple(R.string.power_assistant_overlay, checks.overlay, actions.onOpenOverlay),
        Triple(sideLabel, checks.mapped, { io.github.mangi.eta.assistant.openSideKey(context) }),
    )
    Column(Modifier.fillMaxWidth().background(EtaTheme.colors.surfaceSunken, EtaTheme.shapes.radiusLg)) {
        steps.forEachIndexed { i, (title, checked, launch) ->
            if (i > 0) StepDivider()
            StepRow(i + 1, stringResource(title), done = checked, active = !checked) {
                EtaButton(stringResource(R.string.power_assistant_settings), launch, kind = EtaButtonKind.Tonal)
            }
        }
    }
    Footnote(stringResource(R.string.power_assistant_unverified))
}

@Composable
private fun ColorKeyGuide(state: NativeAssistantUiState) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val canSelect = remember(context) {
        io.github.mangi.eta.agent.voice.SystemAssistantRoleGateway.isRoleAvailable(context) &&
            io.github.mangi.eta.agent.voice.AssistantRoleHelper.buildSystemSettingsIntents().any {
                it.resolveActivity(context.packageManager) != null
            }
    }
    if (state.route != "root") {
        Notice(stringResource(if (canSelect) R.string.power_assistant_select else R.string.power_assistant_need_root), null, false)
        if (canSelect) EtaButton(stringResource(R.string.power_assistant_settings), {
            io.github.mangi.eta.agent.voice.AssistantRoleHelper.openSystemSettings(context)
        }, kind = EtaButtonKind.Tonal)
    }
    if (io.github.mangi.eta.assistant.OplusPowerContract.isTrial(Build.MODEL, Build.VERSION.SDK_INT)) {
        Notice(stringResource(R.string.power_assistant_trial), null, true)
    }
}

@Composable
private fun PowerComparisonPanel(configured: Boolean, onFinished: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val legacy = Build.VERSION.SDK_INT < 31
    var open by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var samples by remember { mutableStateOf(emptyList<PowerComparison>()) }
    var failed by remember { mutableStateOf(false) }
    var applied by remember { mutableStateOf(PowerLearning.exists(ctx)) }
    EtaArrowPreference(title = stringResource(if (legacy) R.string.power_assistant_compare else R.string.power_learn_title),
        onClick = { open = !open })
    if (!open) return
    if (applied) {
        Footnote(stringResource(R.string.power_learn_done))
        return
    }
    Footnote(stringResource(if (legacy && remember { VendorSettings.isVivo() }) R.string.vivo_compare_privacy
        else R.string.power_learn_body))
    val index = samples.size
    val partial = samples.any { it.unavailable.isNotEmpty() }
    fun perform(operation: suspend () -> Unit) {
        busy = true
        failed = false
        scope.launch {
            try { operation() }
            catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    if (index < 3) {
        if (index > 0) EtaButton(stringResource(R.string.power_assistant_change), {
            if (VendorSettings.isVivo()) io.github.mangi.eta.assistant.openVivoPowerSettings(ctx)
            else io.github.mangi.eta.assistant.openSideKey(ctx)
        }, enabled = !busy, kind = EtaButtonKind.Tonal)
        val title = when (index) {
            0 -> if (legacy) R.string.power_assistant_before else R.string.power_learn_one
            1 -> R.string.power_learn_two
            else -> R.string.power_learn_three
        }
        EtaButton(stringResource(title), {
            perform {
                samples += kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { PowerLearning.read(ctx) }
                if (samples.size == 3) onFinished()
            }
        }, enabled = !busy, loading = busy, kind = EtaButtonKind.Tonal)
    } else {
        val matches = LearnedPowerSwitch.candidates(samples[0], samples[1], samples[2])
        if (matches.isEmpty()) Footnote(stringResource(R.string.power_assistant_none))
        else {
            val description = matches.joinToString("\n") { it.display() }
            Text(description, style = EtaTheme.type.footnote, color = EtaTheme.colors.textPrimary)
            if (!partial && matches.singleOrNull()?.writable == true &&
                io.github.mangi.eta.config.Prefs.builtinAdbPaired() && configured) {
                Footnote(stringResource(R.string.power_learn_question))
                EtaButton(stringResource(R.string.power_learn_apply), {
                    perform {
                        applied = PowerLearning.apply(ctx.applicationContext, matches)
                        failed = !applied
                    }
                }, enabled = !busy, loading = busy, kind = EtaButtonKind.Tonal)
            } else Footnote(stringResource(R.string.power_learn_many))
            EtaButton(stringResource(R.string.power_probe_copy), { ctx.copyPowerText(description) }, kind = EtaButtonKind.Ghost)
        }
    }
    if (failed) Notice(stringResource(R.string.power_learn_failed), null, true)
    if (partial) Footnote(stringResource(R.string.power_assistant_limited))
    if (!busy && index > 0) EtaButton(stringResource(R.string.power_assistant_clear), {
        samples = emptyList()
        failed = false
    }, kind = EtaButtonKind.Ghost)
}

@Composable
private fun OtherWakeMethods() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var fallback by remember { mutableStateOf(false) }
    val title = stringResource(R.string.quick_tile_voice_label)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.power_assistant_other), style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
        if (android.os.Build.VERSION.SDK_INT < 33) Footnote(stringResource(R.string.device_tile_add_manually))
        else EtaButton(stringResource(R.string.power_assistant_tile), {
            fallback = runCatching {
                val manager = checkNotNull(context.getSystemService(android.app.StatusBarManager::class.java))
                val tile = android.content.ComponentName(context, io.github.mangi.eta.agent.voice.VoiceAssistantTileService::class.java)
                manager.requestAddTileService(tile, title,
                    android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_assistant_voice),
                    context.mainExecutor) { result ->
                    fallback = result != android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED &&
                        result != android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                }
            }.isFailure
        }, kind = EtaButtonKind.Tonal)
        EtaButton(stringResource(R.string.power_assistant_widget), {
            fallback = !pinWidget(context)
        }, kind = EtaButtonKind.Tonal)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.power_vol_title), style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
        Footnote(stringResource(R.string.power_vol_hint))
        EtaButton(stringResource(R.string.power_assistant_key), {
            fallback = runCatching {
                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }.isFailure
        }, kind = EtaButtonKind.Tonal)
        if (io.github.mangi.eta.config.Prefs.builtinAdbPaired()) {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            var busy by remember { mutableStateOf(false) }
            var result by remember { mutableStateOf<VolumeResult?>(null) }
            val asking = result == VolumeResult.ASK
            if (asking) Footnote(stringResource(R.string.power_vol_replace))
            if (result == VolumeResult.SET) Footnote(stringResource(R.string.power_vol_done))
            else EtaButton(stringResource(if (asking) R.string.power_vol_yes else R.string.power_vol_set), {
                busy = true
                scope.launch {
                    try { result = VolumeShortcut.add(context.applicationContext, asking) }
                    catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                    catch (_: Exception) { result = VolumeResult.FAILED }
                    finally { busy = false }
                }
            }, kind = EtaButtonKind.Tonal, enabled = !busy, loading = busy)
            if (asking) EtaButton(stringResource(android.R.string.cancel), { result = null },
                kind = EtaButtonKind.Ghost, enabled = !busy)
            if (result == VolumeResult.FAILED) Footnote(stringResource(R.string.power_learn_failed))
        }
        if (fallback) Footnote(stringResource(R.string.power_assistant_other_path))
    }
}

/** API 30 的 AOSP 也定义了 5。缺键时厂商可能不用这个设置，不靠写入试探。 */
internal fun powerPressAvailable(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ||
        runCatching {
            android.provider.Settings.Global.getString(context.contentResolver, AssistantSetting.LONG_PRESS.key)
                ?.toIntOrNull() in 0..5
        }.getOrDefault(false) ||
        java.io.File(context.filesDir, "native_assistant_backup.json").exists()

private fun pinWidget(context: Context) = runCatching {
    val manager = android.appwidget.AppWidgetManager.getInstance(context)
    val receiver = android.content.ComponentName(context, io.github.mangi.eta.ui.widget.ChatWidgetReceiver::class.java)
    manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(receiver, null, null)
}.getOrDefault(false)

@Composable
private fun LegacyWakeMethods(actions: NativeAssistantActions) {
    val context = LocalContext.current
    var assistantPath by remember { mutableStateOf(false) }
    var widgetPath by remember { mutableStateOf(false) }
    if (remember { VendorSettings.isVivo() }) Notice(stringResource(R.string.vivo_assistant_guide), null, false)
    Column(Modifier.fillMaxWidth().background(EtaTheme.colors.surfaceSunken, EtaTheme.shapes.radiusLg)) {
        StepRow(1, stringResource(R.string.ui_eta_system_assistant_003e9b), false, true,
            stringResource(R.string.device_wake_assistant)) {
            EtaButton(stringResource(R.string.power_assistant_settings), {
                assistantPath = !AssistantRoleHelper.openSystemSettings(context)
            }, kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
            if (assistantPath) Footnote(stringResource(R.string.power_assistant_assistant))
        }
        StepDivider()
        StepRow(2, stringResource(R.string.device_wake_tile), false, true, stringResource(R.string.device_tile_add_manually))
        StepDivider()
        StepRow(3, stringResource(R.string.device_wake_icon), false, true,
            stringResource(R.string.device_wake_long_press, stringResource(R.string.quick_tile_voice_label)))
        StepDivider()
        StepRow(4, stringResource(R.string.ui_floating_window_permissions_076b77), false, true,
            stringResource(R.string.device_wake_overlay)) {
            EtaButton(stringResource(R.string.power_assistant_settings), actions.onOpenOverlay,
                kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
        }
        StepDivider()
        StepRow(5, stringResource(R.string.device_wake_widget), false, true) {
            EtaButton(stringResource(R.string.power_assistant_widget), { widgetPath = !pinWidget(context) },
                kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
            if (widgetPath) Footnote(stringResource(R.string.device_wake_widget_manual))
        }
    }
}
