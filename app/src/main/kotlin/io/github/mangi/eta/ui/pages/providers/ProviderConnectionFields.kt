@file:android.annotation.SuppressLint("LocalContextGetResourceValueCall")

package io.github.mangi.eta.ui.pages.providers

import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import io.github.mangi.eta.ui.theme.EtaTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import androidx.compose.ui.text.font.FontFamily
import io.github.mangi.eta.agent.model.ProviderUrls
import io.github.mangi.eta.data.model.ApiProtocol
import io.github.mangi.eta.data.model.ProviderAuthModes
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.provider.allowedProtocols
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.EtaDropdownPreference
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaFormField

@Composable
internal fun ProviderConnectionFields(
    provider: ProviderSetting,
    isNew: Boolean,
    draft: ProviderConfigDraft,
    onDraftChange: (ProviderConfigDraft) -> Unit,
    loginState: ProviderLoginState,
    enabled: Boolean,
    browserError: String?,
    onOpenBrowser: () -> Unit,
    onManageUsage: () -> Unit,
    onLogin: () -> Unit,
    onDisconnect: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    var apiKeyVisible by remember { mutableStateOf(false) }
    val oauth = ProviderAuthModes.isOAuth(draft.authMode)
    val accountMode = providerAccountAuthMode(provider)
    // 28.6（跟上游 2fdbc05c）：协议和品牌分开。内置服务商只能在通用三种协议里换，Gemini 只在它自己的两种里换。
    val protocolOptions = remember(provider.id, provider.isBuiltIn, isNew) { provider.allowedProtocols(isNew) }
    val endpointPreview = remember(draft.protocol, draft.baseUrl, draft.vertexProject, draft.vertexLocation) {
        ProviderUrls.previewInferenceUrl(
            protocol = draft.protocol,
            baseUrl = draft.baseUrl,
            vertexProject = draft.vertexProject,
            vertexLocation = draft.vertexLocation,
        )
    }
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
        EtaFormField(
            value = draft.name,
            onValueChange = { onDraftChange(draft.copy(name = it)) },
            label = stringResource(R.string.ui_name_1be7ae),
            placeholder = stringResource(R.string.form_required),
            singleLine = true,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
        )
    }
    if (!oauth && protocolOptions.size > 1) {
        EtaPreferenceDivider(hasLeading = false)
        EtaDropdownPreference(
            title = stringResource(R.string.provider_i18n_api_protocol),
            items = remember(protocolOptions) { protocolOptions.map { DropdownItem(text = it.displayName) } },
            selectedIndex = protocolOptions.indexOf(draft.protocol).coerceAtLeast(0),
            enabled = enabled,
            summary = protocolSummaryText(draft.protocol),
            onSelectedIndexChange = { index ->
                protocolOptions.getOrNull(index)?.let { onDraftChange(draft.withProtocol(it)) }
            },
        )
    }
    if (accountMode != null) {
        EtaPreferenceDivider(hasLeading = false)
        EtaDropdownPreference(
            title = stringResource(R.string.provider_i18n_auth_method),
            items = listOf(DropdownItem(text = "API Key"), DropdownItem(text = stringResource(R.string.provider_i18n_auth_account_login))),
            selectedIndex = if (oauth) 1 else 0,
            enabled = enabled,
            onSelectedIndexChange = { index ->
                onDraftChange(draft.withAuthMode(if (index == 0) ProviderAuthModes.API_KEY else accountMode, provider))
            },
        )
    }
    if (oauth) {
        EtaPreferenceDivider(hasLeading = false)
        ProviderAccountControls(
            state = loginState,
            authMode = draft.authMode,
            enabled = enabled,
            browserError = browserError,
            onOpenBrowser = onOpenBrowser,
            onManageUsage = onManageUsage,
            onLogin = onLogin,
            onDisconnect = onDisconnect,
            onCancel = onCancel,
        )
    } else {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
            EtaFormField(
                value = draft.baseUrl,
                onValueChange = { onDraftChange(draft.copy(baseUrl = it)) },
                label = "Base URL",
                placeholder = "https://",
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
            )
            // 填好地址后直接给出最终请求的完整地址，填错路径（比如多一层 /v1）一眼能看出来。
            val endpointHint = when {
                endpointPreview != null -> "POST $endpointPreview"
                draft.baseUrl.isBlank() -> stringResource(R.string.provider_i18n_base_url_example, draft.protocol.placeholderBaseUrl)
                else -> null
            }
            if (endpointHint != null) {
                Text(
                    text = endpointHint,
                    style = MiuixTheme.textStyles.footnote2.let {
                        if (endpointPreview != null) it.copy(fontFamily = FontFamily.Monospace) else it
                    },
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    softWrap = true,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            ProviderFieldDivider()
            EtaFormField(
                value = draft.apiKey,
                onValueChange = { onDraftChange(draft.copy(apiKey = it)) },
                label = "API Key",
                singleLine = true,
                enabled = enabled,
                visualTransformation = if (apiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    EtaIconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                        Icon(
                            imageVector = if (apiKeyVisible) EtaSymbols.Visibility else EtaSymbols.VisibilityOff,
                            contentDescription = context.getString(if (apiKeyVisible) R.string.page_hide_bb0e7e else R.string.page_show_71b677),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
            )
            if (draft.protocol.isAnthropic) {
                ProviderFieldDivider()
                EtaFormField(
                    value = draft.anthropicVersion,
                    onValueChange = { onDraftChange(draft.copy(anthropicVersion = it)) },
                    label = "anthropic-version",
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                )
            }
            if (draft.protocol.isVertexAi) {
                ProviderFieldDivider()
                EtaFormField(
                    value = draft.vertexProject,
                    onValueChange = { onDraftChange(draft.copy(vertexProject = it)) },
                    label = stringResource(R.string.provider_vertex_project_label),
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                )
                ProviderFieldDivider()
                EtaFormField(
                    value = draft.vertexLocation,
                    onValueChange = { onDraftChange(draft.copy(vertexLocation = it)) },
                    label = "Location",
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                )
            }
        }
    }
    if (draft.protocol.supportsHostedWebSearch) {
        EtaPreferenceDivider(hasLeading = false)
        EtaSwitchPreference(
            title = if (draft.protocol.isGemini) "Google Search" else stringResource(R.string.ui_server_side_web_search_ddb8e0),
            summary = if (draft.protocol.isGemini) null
                else stringResource(R.string.ui_allows_the_model_to_call_web_searches_provided_by_th_2f752f),
            checked = draft.hostedWebSearchEnabled,
            enabled = enabled,
            onCheckedChange = { onDraftChange(draft.copy(hostedWebSearchEnabled = it)) },
        )
    }
}

/** 同一张卡里两条输入行之间的细线：和行文字左右对齐（外层已缩进 16）。 */
@Composable
private fun ProviderFieldDivider() {
    Box(Modifier.fillMaxWidth().height(0.33.dp).background(EtaTheme.colors.outline))
}

@Composable
private fun protocolSummaryText(protocol: ApiProtocol): String = stringResource(
    when (protocol) {
        ApiProtocol.OPENAI_RESPONSES -> R.string.provider_i18n_protocol_responses_summary
        ApiProtocol.ANTHROPIC_MESSAGES -> R.string.provider_i18n_protocol_messages_summary
        ApiProtocol.OPENAI_CHAT_COMPLETIONS -> R.string.provider_i18n_protocol_chat_summary
        ApiProtocol.GEMINI_INTERACTIONS -> R.string.provider_i18n_protocol_gemini_summary
        ApiProtocol.GEMINI_VERTEX_AI -> R.string.provider_i18n_protocol_vertex_summary
    },
)
