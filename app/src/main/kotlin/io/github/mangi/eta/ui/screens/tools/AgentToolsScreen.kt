package io.github.mangi.eta.ui.screens.tools

import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.tool.AgentToolCapabilities
import io.github.mangi.eta.ui.app.rememberDeviceCapabilities
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaCard
import io.github.mangi.eta.ui.components.EtaPreferenceDefaults
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.model.AgentToolsAction
import io.github.mangi.eta.ui.model.AgentToolsUiState
import io.github.mangi.eta.ui.model.ToolItemUi
import io.github.mangi.eta.ui.model.projectToolGroups
import io.github.mangi.eta.ui.components.EtaSegmented

@Composable
fun AgentToolsScreen(
    state: AgentToolsUiState,
    onAction: (AgentToolsAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val capabilities = rememberDeviceCapabilities()
    var showAll by rememberSaveable { mutableStateOf(false) }
    val currentListState = rememberLazyListState()
    val allListState = rememberLazyListState()
    val harmony = capabilities.tools.harmonyContainer
    val groups = projectToolGroups(state.groups, showAll, capabilities.root.isGranted, capabilities.tools.colorOs, harmony)
    MiuixScaffoldPage(
        title = stringResource(R.string.ui_tool_ability_9f0f80),
        onBack = { onAction(AgentToolsAction.NavigateBack) },
        modifier = modifier,
        listState = if (showAll) allListState else currentListState,
    ) {
        if (harmony) item(key = "container") {
            Text(stringResource(R.string.harmony_no_control), Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        } else item(key = "capability-view") {
            EtaSegmented(
                items = listOf(stringResource(R.string.capability_current_device), stringResource(R.string.capability_all)),
                selectedIndex = if (showAll) 1 else 0,
                onSelectedIndexChange = { showAll = it == 1 },
                modifier = Modifier.padding(horizontal = EtaPreferenceDefaults.SidePadding, vertical = 12.dp),
            )
        }
        if (!harmony) item(key = "capability-discovery") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = EtaPreferenceDefaults.SidePadding).padding(bottom = 12.dp)) {
                EtaArrowPreference(
                    title = stringResource(R.string.capability_enhancements),
                    summary = stringResource(R.string.capability_enhancements_summary),
                    onClick = { onAction(AgentToolsAction.OpenEnhancements) },
                )
            }
        }
        // Keep each permission summary next to its tools, and preserve every individual switch.
        // General vs. advanced is a fixed catalog distinction, not a usage history.
        val general = setOf("screen", "text", "web", "app")
        val sections = groups.partition { it.id in general }
        (sections.first + sections.second).forEach { group ->
            val first = group === sections.first.firstOrNull()
            if (first || group === sections.second.firstOrNull()) {
                val section = if (first) sections.first else sections.second
                item(key = "tool-section-$first") {
                    val title = stringResource(if (first) R.string.settings_general else R.string.desktop_advanced)
                    Text("$title  ·  " + section.sumOf { it.tools.size },
                        modifier = Modifier.padding(horizontal = EtaPreferenceDefaults.SidePadding, vertical = 10.dp)
                            .semantics { heading() },
                        style = EtaTheme.type.title3, color = EtaTheme.colors.textPrimary)
                }
            }
            item(key = "${group.id}-title") {
                EtaPreferenceGroupTitle(group.title)
            }
            item(key = group.id) {
                EtaPreferenceGroup {
                    val shared = sharedRequirement(group.tools, capabilities.root.isGranted, capabilities.tools)
                    if (shared != null) ToolGroupNotice(shared, onAction)
                    group.tools.forEachIndexed { index, tool ->
                        if (index > 0 || shared != null) EtaPreferenceDivider()
                        ToolCard(tool, capabilities.root.isGranted, capabilities.tools, onAction, Modifier.fillMaxWidth(), shared?.text)
                    }
                }
            }
        }
    }
}
