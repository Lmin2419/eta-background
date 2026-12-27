package io.github.mangi.eta.ui.screens.desktop

import androidx.compose.foundation.layout.size
import io.github.mangi.eta.ui.components.StrokeKind
import io.github.mangi.eta.ui.components.ActionGlyph
import io.github.mangi.eta.ui.components.EtaSymbols

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.theme.EtaTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.agent.remote.DesktopBridgeConfig
import io.github.mangi.eta.agent.remote.DesktopBridgeDefaults
import io.github.mangi.eta.agent.remote.DesktopLinkSettings
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaPreferenceDefaults
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.StatusError
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun DesktopBridgeSettingsScreen(onBack: () -> Unit, onOpenIndicators: () -> Unit = {}) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        DesktopBridge.acquire(context)
        onDispose { DesktopBridge.release() }
    }
    val linkPrefs by remember { DesktopLinkSettings.init(context) }.collectAsState()
    val saved by DesktopBridge.config.collectAsState()
    val connection by DesktopBridge.client.state.collectAsState()
    var pairing by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf(saved?.address ?: DesktopBridgeDefaults.SERVER_ADDRESS) }
    var token by rememberSaveable { mutableStateOf("") }
    var tokenVisible by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var saveFailure by remember { mutableStateOf<String?>(null) }
    val saveFailed = stringResource(R.string.failure_computer_save)
    val invalidAddress = stringResource(R.string.desktop_address_invalid)
    val tokenRequired = stringResource(R.string.desktop_token_required)
    val invalidPairing = stringResource(R.string.desktop_pairing_invalid)
    val hasSavedToken = saved?.token?.isNotBlank() == true
    val paired = saved?.isComplete == true
    // 已配对后，配对码、手动设置、诊断都收进「高级」；未配对时配对是唯一主操作。
    var advanced by rememberSaveable { mutableStateOf(false) }

    fun apply(config: DesktopBridgeConfig) {
        saveFailure = null
        runCatching { DesktopBridge.configure(context, config) }
            .onSuccess {
                address = config.address
                token = ""
                pairing = ""
                error = null
            }
            .onFailure { failure ->
                error = saveFailed
                saveFailure = failure.message?.trim()?.takeUnless { it.isEmpty() || it.equals("null", true) }
                    ?.let { io.github.mangi.eta.agent.remote.safeDesktopError(it) }
            }
    }

    fun pair(code: String) {
        val config = DesktopBridgeConfig.fromPairingCode(code)
        if (config == null) error = invalidPairing else apply(config)
    }

    MiuixScaffoldPage(
        title = stringResource(R.string.desktop_settings_title),
        onBack = onBack,
        modifier = Modifier.imePadding(),
    ) {
        if (paired) {
            item(key = "status") { DesktopConnectionBanner(connection, configured = true, onRetry = DesktopBridge::retry) }
            desktopLinkSections(linkPrefs, onOpenIndicators)
            item(key = "advanced-toggle") {
                EtaPreferenceGroup(modifier = Modifier.padding(top = 8.dp)) {
                    EtaArrowPreference(
                        title = stringResource(R.string.desktop_advanced),
                        summary = stringResource(R.string.desktop_advanced_summary),
                        endActions = {
                            ActionGlyph(StrokeKind.Expand, advanced, EtaTheme.colors.textTertiary, Modifier.size(20.dp))
                        },
                        onClick = { advanced = !advanced },
                    )
                }
            }
            if (advanced) item(key = "diagnostics") {
                DesktopDiagnostics()
                saved?.pin?.let { pin ->
                    Text(
                        text = stringResource(R.string.desktop_cert_pin, pin.take(16) + "…"),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 32.dp).padding(bottom = 8.dp),
                    )
                }
            }
        }
        if (!paired || advanced) item(key = "pairing") {
            EtaPreferenceGroupTitle(stringResource(R.string.desktop_pairing_code))
            EtaPreferenceGroup {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    EtaTextField(
                        value = pairing,
                        onValueChange = { pairing = it; error = null },
                        label = "pxp://…",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        EtaButton(
                            text = stringResource(R.string.desktop_pair),
                            modifier = Modifier.weight(1f),
                            kind = EtaButtonKind.Tonal,
                            enabled = pairing.isNotBlank(),
                            onClick = { pair(pairing) },
                        )
                        EtaButton(
                            text = stringResource(R.string.desktop_paste_pair),
                            modifier = Modifier.weight(1f),
                            kind = EtaButtonKind.Primary,
                            onClick = { pair(context.clipboardText().orEmpty()) },
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.desktop_pairing_hint),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
            )
            if (error == saveFailed) saveFailure?.let { detail ->
                DesktopErrorLink(io.github.mangi.eta.agent.remote.DesktopBridgeException("settings", detail),
                    Modifier.padding(horizontal = 32.dp), detailTitle = saveFailed)
            }
            error?.let {
                Text(
                    text = it,
                    style = MiuixTheme.textStyles.footnote1,
                    color = StatusError,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 4.dp),
                )
            }
        }
        if (!paired && !advanced) item(key = "manual-toggle") {
            EtaButton(
                text = stringResource(R.string.desktop_manual_title),
                kind = EtaButtonKind.Ghost,
                onClick = { advanced = true },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
        if (advanced) item(key = "manual") {
            EtaPreferenceGroupTitle(stringResource(R.string.desktop_manual_title))
            EtaPreferenceGroup {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    EtaTextField(
                        value = address,
                        onValueChange = { address = it; error = null },
                        label = stringResource(R.string.desktop_address),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                    )
                    EtaTextField(
                        value = token,
                        onValueChange = { token = it; error = null },
                        label = stringResource(if (hasSavedToken) R.string.desktop_token_saved_hint else R.string.desktop_token),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (tokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            EtaIconButton(onClick = { tokenVisible = !tokenVisible }) {
                                Icon(
                                    imageVector = if (tokenVisible) EtaSymbols.Visibility else EtaSymbols.VisibilityOff,
                                    contentDescription = null,
                                )
                            }
                        },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                    )
                }
            }
            Text(
                text = stringResource(R.string.desktop_token_hint) + "\n" + stringResource(R.string.desktop_setup_note) + "\n" +
                    stringResource(R.string.desktop_builtin_server, DesktopBridgeDefaults.SERVER_ADDRESS.removePrefix("https://")),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
            )
        }
        if (advanced) item(key = "actions") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = EtaPreferenceDefaults.SidePadding)
                    .padding(top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EtaButton(
                    text = stringResource(R.string.desktop_save_connect),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        // 地址里直接粘了配对码也认。
                        DesktopBridgeConfig.fromPairingCode(address)?.let { apply(it); return@EtaButton }
                        val effectiveToken = token.trim().ifEmpty { saved?.token.orEmpty() }
                        // 只改 token 时保留已配对的证书指纹；换了地址则需要重新配对或使用公网证书。
                        val keepPin = saved?.pin?.takeIf { saved?.address?.trim() == address.trim() }
                        val config = DesktopBridgeConfig(address.trim(), effectiveToken, keepPin)
                        when {
                            config.webSocketUrl == null -> error = invalidAddress
                            effectiveToken.isBlank() -> error = tokenRequired
                            else -> apply(config)
                        }
                    },
                )
                if (saved != null) {
                    EtaButton(
                        text = stringResource(R.string.desktop_forget),
                        modifier = Modifier.fillMaxWidth(),
                        kind = EtaButtonKind.Destructive,
                        onClick = {
                            runCatching { DesktopBridge.clearConfig(context) }
                            address = DesktopBridgeDefaults.SERVER_ADDRESS
                            token = ""
                            pairing = ""
                        },
                    )
                }
            }
        }
    }
}

private fun Context.clipboardText(): String? {
    val clipboard = getSystemService(ClipboardManager::class.java) ?: return null
    val clip = clipboard.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(this)?.toString()
}
