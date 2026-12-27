package io.github.mangi.eta.ui.screens.tools

import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaSwitch
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.tool.AgentToolCapabilities
import io.github.mangi.eta.agent.tool.RootRequirement
import io.github.mangi.eta.ui.components.EtaFeatureCard
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.iconForTool
import io.github.mangi.eta.ui.model.AgentToolsAction
import io.github.mangi.eta.ui.model.ToolItemUi
import io.github.mangi.eta.ui.model.actualToolName
import io.github.mangi.eta.ui.model.toolCardAction
import io.github.mangi.eta.ui.model.toolCardRequirement
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ToolCard(
    tool: ToolItemUi,
    rootGranted: Boolean,
    capabilities: AgentToolCapabilities,
    onAction: (AgentToolsAction) -> Unit,
    modifier: Modifier = Modifier,
    /** 这一组已经在组上统一说过缺什么权限（[ToolGroupNotice]），行里就不再重复。 */
    coveredRequirement: String? = null,
) {
    // 上游 3.4.1：每个本机工具可单独关闭；关闭后不再提供给模型，误调用也会被拒绝。
    var toolEnabled by remember(tool.id) { mutableStateOf(Prefs.isToolEnabled(tool.id)) }
    val description = if (!rootGranted && tool.id == "terminal") {
        stringResource(R.string.capability_terminal_ordinary_summary)
    } else {
        tool.summary
    }
    val requirementText = toolRequirementText(tool.id, rootGranted, capabilities)
    val action = toolCardAction(tool.id, capabilities)
    val actionText = when (action) {
        AgentToolsAction.OpenWebToolsSettings -> stringResource(R.string.web_tools_configure_action)
        AgentToolsAction.OpenImageGenSettings -> stringResource(R.string.image_gen_configure_action)
        AgentToolsAction.OpenBrowser -> stringResource(R.string.action_open_browser)
        AgentToolsAction.OpenPermissions -> stringResource(R.string.tools_manage_permissions)
        AgentToolsAction.OpenEnhancements -> stringResource(R.string.tools_view_enhancements)
        else -> null
    }
    EtaPreference(
        title = tool.title,
        summary = listOfNotNull(description, requirementText.takeIf { it != coveredRequirement }).joinToString("\n"),
        modifier = modifier,
        startAction = { EtaPreferenceIcon(icon = iconForTool(tool.id), enabled = requirementText == null || requirementText != coveredRequirement) },
        onClick = action?.let { { onAction(it) } },
        endActions = {
            EtaSwitch(
                checked = toolEnabled,
                onCheckedChange = { enabled ->
                    if (Prefs.setToolEnabled(tool.id, enabled, EtaApp.serviceInstance)) toolEnabled = enabled
                }, label = tool.title)
        },
        bottomAction = if (actionText == null || requirementText != null && requirementText == coveredRequirement) null else ({ Text(actionText, style = EtaTheme.type.footnote) }),
    )
}

/** 一组里至少三个工具缺同一个权限时，返回那条说明和要去的页面；行里不再逐条重复。 */
@Composable
internal fun sharedRequirement(tools: List<ToolItemUi>, rootGranted: Boolean, capabilities: AgentToolCapabilities): SharedRequirement? {
    val texts = tools.map { it to toolRequirementText(it.id, rootGranted, capabilities) }
    val (text, count) = texts.mapNotNull { it.second }.groupingBy { it }.eachCount().maxByOrNull { it.value } ?: return null
    if (count < 3) return null
    val action = toolCardAction(texts.first { it.second == text }.first.id, capabilities) ?: return null
    return SharedRequirement(text, count, action)
}

internal class SharedRequirement(val text: String, val count: Int, val action: AgentToolsAction)

@Composable
internal fun ToolGroupNotice(notice: SharedRequirement, onAction: (AgentToolsAction) -> Unit) {
    EtaArrowPreference(
        title = notice.text,
        summary = stringResource(R.string.tools_shared_requirement, notice.count),
        titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(color = EtaTheme.colors.attentionText),
        startAction = { Icon(EtaSymbols.Info, null, Modifier.size(22.dp), tint = EtaTheme.colors.attentionText) },
        onClick = { onAction(notice.action) },
    )
}

@Composable
private fun toolRequirementText(id: String, rootGranted: Boolean, capabilities: AgentToolCapabilities): String? {
    val requirement = toolCardRequirement(id)
    val unavailableCode = capabilities.unavailableCode(actualToolName(id))
    return when {
        !rootGranted && requirement.rootRequirement == RootRequirement.REQUIRED -> stringResource(R.string.capability_root_required)
        !capabilities.accessibilityAvailable && requirement.accessibility -> stringResource(R.string.capability_accessibility_required)
        unavailableCode == "NOTIFICATION_ACCESS_REQUIRED" -> stringResource(R.string.capability_notification_access_required)
        unavailableCode == "APP_USAGE_ACCESS_REQUIRED" -> stringResource(R.string.capability_usage_access_required)
        unavailableCode == "LOCATION_PERMISSION_REQUIRED" -> stringResource(R.string.capability_location_access_required)
        requirement.colorOs -> stringResource(R.string.capability_coloros_required)
        !capabilities.harmonyContainer && !rootGranted && requirement.rootRequirement == RootRequirement.PARTIAL -> stringResource(R.string.capability_root_partial)
        else -> null
    }
}
