package io.github.mangi.eta.ui.screens.permissions

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.harmony.HarmonyLink
import io.github.mangi.eta.agent.device.harmony.HdcEndpoint
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaButtonSize
import io.github.mangi.eta.ui.components.EtaCard
import io.github.mangi.eta.ui.components.EtaFormField
import io.github.mangi.eta.ui.components.EtaHueTile
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.theme.EtaHue
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/**
 * 纯血鸿蒙上权限页最上面的卡片，代替安卓的「一键全部开启」：安卓那几条路（Root、无线调试、Shizuku）在卓易通里都没有，
 * 能用的是手机自己的调试通道。连上以后把每样能力试一遍，能用、不能用都直接列出来。
 */
@Composable
internal fun HarmonyLinkCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val link by HarmonyLink.state.collectAsState()
    var address by rememberSaveable { mutableStateOf("") }
    val ready = link.phase == HarmonyLink.Phase.READY
    val failed = link.phase == HarmonyLink.Phase.FAILED
    val addressOk = address.isBlank() || HdcEndpoint.parse(address) != null

    EtaCard(modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 12.dp), insideMargin = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EtaHueTile(EtaSymbols.AdminPanelSettings, EtaHue.Coral)
                Text(stringResource(R.string.harmony_link_title), Modifier.weight(1f), style = EtaTheme.type.headline)
                StatusChip(stringResource(when {
                    link.busy -> R.string.harmony_link_status_busy
                    ready -> R.string.harmony_link_status_ready
                    else -> R.string.harmony_link_status_off
                }), good = ready)
            }
            Text(stringResource(R.string.harmony_link_summary), style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)
            when {
                link.phase == HarmonyLink.Phase.TRUST -> Note(stringResource(R.string.harmony_link_trust), color = EtaTheme.colors.attentionText)
                link.busy -> Note(stringResource(if (link.viaDesktop) R.string.harmony_link_working_desktop else R.string.harmony_link_working))
                ready && link.viaDesktop -> Note(stringResource(R.string.harmony_link_via_desktop))
                !ready -> Note(stringResource(R.string.harmony_link_steps))
            }
            if (failed) link.problem?.let { Note(harmonyProblemText(resources, it, link.detail), color = EtaTheme.colors.attentionText) }
            if (link.checks.isNotEmpty() && !link.busy) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { link.checks.forEach { CheckRow(it) } }
            if (!ready && !link.busy) EtaFormField(
                value = address,
                onValueChange = { address = it.take(24) },
                label = stringResource(R.string.harmony_link_port_label),
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                placeholder = "192.168.1.5:43210",
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EtaButton(stringResource(if (ready) R.string.harmony_link_action_check else R.string.harmony_link_action_connect),
                    { HarmonyLink.connect(context, address.ifBlank { link.endpoint.takeIf { ready }.orEmpty() }) },
                    enabled = !link.busy && addressOk, kind = if (ready) EtaButtonKind.Tonal else EtaButtonKind.Primary, size = EtaButtonSize.Small)
                if (ready) EtaButton(stringResource(R.string.harmony_link_action_forget), HarmonyLink::forget,
                    kind = EtaButtonKind.Ghost, size = EtaButtonSize.Small)
            }
        }
    }
}

@Composable
private fun CheckRow(check: HarmonyLink.Check) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(if (check.ok) EtaSymbols.CheckCircle else EtaSymbols.Error, contentDescription = stringResource(
            if (check.ok) R.string.harmony_check_ok else R.string.harmony_check_failed),
            modifier = Modifier.size(16.dp), tint = if (check.ok) EtaTheme.colors.successText else EtaTheme.colors.attentionText)
        Text(stringResource(harmonyCheckLabel(check.id)), style = EtaTheme.type.footnote)
        Text(check.detail, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End, style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
    }
}

internal fun harmonyCheckLabel(id: String): Int = when (id) {
    "system" -> R.string.harmony_check_system
    "screenshot" -> R.string.harmony_check_screenshot
    "layout" -> R.string.harmony_check_layout
    "input" -> R.string.harmony_check_input
    else -> R.string.harmony_check_apps
}

/** 出错时把手机自己说的话也带上：第一次在真机上跑，原话最有用。 */
internal fun harmonyProblemText(resources: Resources, problem: HarmonyLink.Problem, detail: String): String {
    val text = resources.getString(when (problem) {
        HarmonyLink.Problem.PORT_NOT_FOUND -> R.string.harmony_link_problem_port
        HarmonyLink.Problem.REFUSED -> R.string.harmony_link_problem_refused
        HarmonyLink.Problem.DENIED -> R.string.harmony_link_problem_denied
        HarmonyLink.Problem.TIMEOUT -> R.string.harmony_link_problem_timeout
        HarmonyLink.Problem.FAILED -> R.string.harmony_link_problem_failed
        HarmonyLink.Problem.ISOLATED -> R.string.harmony_link_problem_isolated
        HarmonyLink.Problem.DESKTOP_OFFLINE -> R.string.harmony_link_problem_desktop_offline
        HarmonyLink.Problem.DESKTOP_OLD -> R.string.harmony_link_problem_desktop_old
        HarmonyLink.Problem.DESKTOP_ELSEWHERE -> R.string.harmony_link_problem_desktop_elsewhere
    })
    if (problem in setOf(HarmonyLink.Problem.ISOLATED, HarmonyLink.Problem.REFUSED) && detail.isNotBlank()) return "$text\n${resources.getString(R.string.harmony_link_tried, detail)}"
    // 这两种原因已经说全了，后面再跟一句英文只会添乱。
    return if (detail.isBlank() || problem == HarmonyLink.Problem.PORT_NOT_FOUND || problem == HarmonyLink.Problem.DESKTOP_OLD) text else "$text\n$detail"
}
