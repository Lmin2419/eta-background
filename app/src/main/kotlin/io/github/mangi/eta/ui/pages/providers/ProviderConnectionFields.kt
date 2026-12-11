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
import io.github.mangi.eta.data.model.AnthropicProviderSetting
import io.github.mangi.eta.data.model.GeminiEndpointMode
import io.github.mangi.eta.data.model.GeminiProviderSetting
import io.github.mangi.eta.data.model.OpenAiEndpointMode
import io.github.mangi.eta.data.model.ProviderAuthModes
import io.github.mangi.eta.data.model.ProviderSetting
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

    val isGeminiVertex = provider is GeminiProviderSetting &&
        GeminiEndpointMode.normalize(draft.endpointMode) == GeminiEndpointMode.VERTEX_AI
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
    if (provider is GeminiProviderSetting) {
        EtaPreferenceDivider(hasLeading = false)
        EtaDropdownPreference(
            title = stringResource(R.string.provider_i18n_gemini_platform),
            items = listOf(DropdownItem(text = "Google AI Studio"), DropdownItem(text = "Google Cloud Vertex AI")),
            selectedIndex = if (isGeminiVertex) 1 else 0,
            enabled = enabled,
            summary = if (isGeminiVertex) {
                stringResource(R.string.provider_i18n_gemini_vertex_summary)
            } else {
                stringResource(R.string.provider_i18n_gemini_ai_studio_summary)
            },
            onSelectedIndexChange = { index ->
                onDraftChange(
                    draft.withGeminiEndpointMode(
                        if (index == 1) GeminiEndpointMode.VERTEX_AI else GeminiEndpointMode.AI_STUDIO,
                    ),
                )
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
            if (provider is AnthropicProviderSetting) {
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
            if (isGeminiVertex) {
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
        if (provider !is AnthropicProviderSetting && provider !is GeminiProviderSetting) {
            EtaPreferenceDivider(hasLeading = false)
            EtaDropdownPreference(
                title = stringResource(R.string.ui_endpoint_mode_3c8546),
                // 值写短：副标题里已经写了「… API」，英文界面下值带上 API 会被截断。
                items = listOf(DropdownItem(text = "Chat Completions"), DropdownItem(text = "Responses")),
                selectedIndex = if (draft.endpointMode == OpenAiEndpointMode.RESPONSES) 1 else 0,
                enabled = enabled,
                summary = context.getString(
                    if (draft.endpointMode == OpenAiEndpointMode.RESPONSES) R.string.page_using_typed_items_with_semantic_streaming_events_f9c906
                    else R.string.page_use_standard_chat_completions_ee4b1a,
                ),
                onSelectedIndexChange = { index ->
                    onDraftChange(draft.copy(endpointMode = if (index == 1) OpenAiEndpointMode.RESPONSES else OpenAiEndpointMode.CHAT_COMPLETIONS))
                },
            )
        }
    }
    if ((provider is GeminiProviderSetting && !isGeminiVertex) || (draft.endpointMode == OpenAiEndpointMode.RESPONSES && provider !is AnthropicProviderSetting)) {
        EtaPreferenceDivider(hasLeading = false)
        EtaSwitchPreference(
            title = if (provider is GeminiProviderSetting) "Google Search" else stringResource(R.string.ui_server_side_web_search_ddb8e0),
            summary = if (provider is GeminiProviderSetting) null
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
