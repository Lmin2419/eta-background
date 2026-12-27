package io.github.mangi.eta.ui.screens.enhance

import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.description
import io.github.mangi.eta.ui.app.rememberDeviceCapabilities
import io.github.mangi.eta.ui.components.EtaCard
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceDefaults
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.model.AgentSystemEnhanceAction

@Composable
fun SystemEnhanceScreen(
    onAction: (AgentSystemEnhanceAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val capabilities = rememberDeviceCapabilities()
    val canRequestRoot = capabilities.root.suPresent && !capabilities.root.isGranted
    MiuixScaffoldPage(
        title = stringResource(R.string.capability_enhancements),
        onBack = { onAction(AgentSystemEnhanceAction.NavigateBack) },
        modifier = modifier,
    ) {
        if (capabilities.tools.harmonyContainer) {
            item(key = "container") {
                EtaPreference(title = stringResource(R.string.harmony_system_enhancements))
            }
            return@MiuixScaffoldPage
        }
        item(key = "access") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = EtaPreferenceDefaults.SidePadding).padding(top = 8.dp, bottom = EtaPreferenceDefaults.GroupSpacing)) {
                EtaPreference(
                    title = "Root",
                    summary = capabilities.root.description(context),
                    startAction = { EtaPreferenceIcon(EtaSymbols.Key, tint = EtaPreferenceColors.Yellow) },
                    bottomAction = {
                        EtaButton(
                            text = stringResource(
                                if (canRequestRoot) R.string.capability_root_request
                                else R.string.capability_root_refresh,
                            ),
                            enabled = !capabilities.root.isChecking,
                            minHeight = 48.dp,
                            onClick = {
                                onAction(
                                    if (canRequestRoot) AgentSystemEnhanceAction.RequestRoot
                                    else AgentSystemEnhanceAction.RefreshRoot,
                                )
                            },
                        )
                    },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaPreference(
                    title = stringResource(R.string.capability_xposed_service),
                    summary = stringResource(
                        if (capabilities.xposedConnected) R.string.capability_xposed_connected
                        else R.string.capability_xposed_disconnected,
                    ),
                    startAction = { EtaPreferenceIcon(EtaSymbols.AccountTree, tint = EtaPreferenceColors.Teal) },
                )
            }
        }
        item(key = "framework-help") {
            EtaPreferenceGroup {
                EtaPreference(
                    title = stringResource(R.string.capability_xposed_help),
                    summary = stringResource(R.string.capability_xposed_help_summary),
                    startAction = { EtaPreferenceIcon(EtaSymbols.Info, tint = EtaPreferenceColors.Slate) },
                )
            }
        }
        item(key = "root-title") { EtaPreferenceGroupTitle(stringResource(R.string.capability_root_features)) }
        item(key = "root-features") {
            EtaPreferenceGroup {
                EtaPreference(
                    title = stringResource(R.string.capability_root_device),
                    summary = stringResource(R.string.capability_root_device_summary),
                    startAction = { EtaPreferenceIcon(EtaSymbols.AdminPanelSettings, tint = EtaPreferenceColors.Blue) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaPreference(
                    title = stringResource(R.string.capability_root_data),
                    summary = stringResource(R.string.capability_root_data_summary),
                    startAction = { EtaPreferenceIcon(EtaSymbols.Lock, tint = EtaPreferenceColors.Blue) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaPreference(
                    title = stringResource(R.string.capability_root_linux),
                    summary = stringResource(R.string.capability_root_linux_summary),
                    startAction = { EtaPreferenceIcon(EtaSymbols.Terminal, tint = EtaPreferenceColors.Slate) },
                )
            }
        }
        item(key = "hook-title") { EtaPreferenceGroupTitle(stringResource(R.string.capability_system_features)) }
        item(key = "hook-features") {
            EtaPreferenceGroup {
                EtaPreference(
                    title = stringResource(R.string.capability_hook_assistants),
                    summary = stringResource(R.string.capability_hook_assistants_summary),
                    startAction = { EtaPreferenceIcon(EtaSymbols.AutoAwesome, tint = EtaPreferenceColors.Green) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaPreference(
                    title = stringResource(R.string.capability_hook_google),
                    summary = stringResource(R.string.capability_hook_google_summary),
                    startAction = { EtaPreferenceIcon(EtaSymbols.ManageSearch, tint = EtaPreferenceColors.Blue) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaPreference(
                    title = stringResource(R.string.capability_hook_accessibility),
                    summary = stringResource(R.string.capability_hook_accessibility_summary),
                    startAction = { EtaPreferenceIcon(EtaSymbols.VerifiedUser, tint = EtaPreferenceColors.Green) },
                )
            }
        }
    }
}
