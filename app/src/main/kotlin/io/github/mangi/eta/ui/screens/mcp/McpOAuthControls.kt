package io.github.mangi.eta.ui.screens.mcp

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.McpAuthorizationType
import io.github.mangi.eta.data.model.McpOAuthCredential
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaSegmented
import io.github.mangi.eta.ui.components.secretKeyboardOptions
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.BasicComponentColors
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 认证方式的顺序：下拉和分段控件都用它，下标即选项。 */
internal val McpAuthModes = listOf(
    McpAuthorizationType.NONE,
    McpAuthorizationType.BEARER,
    McpAuthorizationType.OAUTH,
)

@Composable
internal fun mcpAuthModeLabels(): List<String> = listOf(
    stringResource(R.string.mcp_auth_mode_none),
    stringResource(R.string.mcp_auth_mode_bearer),
    stringResource(R.string.mcp_auth_mode_oauth),
)

/** 添加服务器表单里的认证方式：三段分段控件。 */
@Composable
internal fun McpAuthModeSelector(
    selectedMode: String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.mcp_auth_method),
            style = EtaTheme.type.footnote,
            color = EtaTheme.colors.textSecondary,
        )
        EtaSegmented(
            items = mcpAuthModeLabels(),
            selectedIndex = McpAuthModes.indexOf(selectedMode).coerceAtLeast(0),
            onSelectedIndexChange = { index -> McpAuthModes.getOrNull(index)?.let(onSelect) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 预注册 Client ID、Client Secret、Scope 三个输入框。添加表单和详情页的高级选项共用。 */
@Composable
internal fun McpOAuthOverrideInputs(
    clientId: String,
    onClientIdChange: (String) -> Unit,
    clientSecret: String,
    onClientSecretChange: (String) -> Unit,
    scope: String,
    onScopeChange: (String) -> Unit,
    enabled: Boolean,
) {
    EtaTextField(
        value = clientId,
        onValueChange = onClientIdChange,
        label = stringResource(R.string.mcp_oauth_client_id_optional),
        singleLine = true,
        enabled = enabled,
        keyboardOptions = secretKeyboardOptions(ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    EtaTextField(
        value = clientSecret,
        onValueChange = onClientSecretChange,
        label = stringResource(R.string.mcp_oauth_client_secret_optional),
        singleLine = true,
        enabled = enabled,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = secretKeyboardOptions(ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    EtaTextField(
        value = scope,
        onValueChange = onScopeChange,
        label = stringResource(R.string.mcp_oauth_scope_optional),
        singleLine = true,
        enabled = enabled,
        keyboardOptions = secretKeyboardOptions(),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * 详情页「服务器」分组里的 OAuth 几行：状态一行，下面是可点的操作行（苹果分组列表的写法，
 * 操作行用强调色文字，清除用红色）。
 */
@Composable
internal fun McpOAuthAccountRows(
    credential: McpOAuthCredential?,
    authorizing: Boolean,
    pendingAuthUrl: String?,
    statusError: String?,
    enabled: Boolean,
    onAuthorize: () -> Unit,
    onClear: () -> Unit,
    onOpenBrowser: () -> Unit,
    onCancel: () -> Unit,
) {
    val authorized = credential?.isAuthorized == true
    val needsReauth = credential?.needsReauthorization == true
    val summary = statusError ?: when {
        authorizing -> stringResource(
            if (pendingAuthUrl != null) R.string.mcp_oauth_waiting_browser else R.string.mcp_oauth_discovering,
        )
        authorized -> credential.scope.orEmpty().trim().takeIf(String::isNotEmpty)
            ?.let { stringResource(R.string.mcp_oauth_status_authorized_scope, it) }
            ?: stringResource(R.string.mcp_oauth_status_authorized)
        needsReauth -> stringResource(R.string.mcp_oauth_status_reauth)
        else -> stringResource(R.string.mcp_oauth_status_unauthorized)
    }
    val accent = BasicComponentColors(
        color = EtaTheme.colors.accent,
        disabledColor = MiuixTheme.colorScheme.disabledOnSurface,
    )
    EtaPreference(
        title = stringResource(R.string.mcp_oauth_status_title),
        summary = summary,
        summaryColor = if (statusError != null) {
            BasicComponentColors(color = MiuixTheme.colorScheme.error, disabledColor = MiuixTheme.colorScheme.error)
        } else {
            top.yukonga.miuix.kmp.basic.BasicComponentDefaults.summaryColor()
        },
    )
    if (authorizing) {
        if (pendingAuthUrl != null) {
            EtaPreferenceDivider(hasLeading = false)
            EtaPreference(title = stringResource(R.string.mcp_oauth_open_browser), titleColor = accent, onClick = onOpenBrowser)
        }
        EtaPreferenceDivider(hasLeading = false)
        EtaPreference(title = stringResource(R.string.action_cancel), onClick = onCancel)
    } else {
        EtaPreferenceDivider(hasLeading = false)
        EtaPreference(
            title = stringResource(
                if (authorized || needsReauth) R.string.mcp_oauth_action_reauthorize else R.string.mcp_oauth_action_authorize,
            ),
            titleColor = accent,
            enabled = enabled,
            onClick = onAuthorize,
        )
        if (authorized) {
            EtaPreferenceDivider(hasLeading = false)
            EtaPreference(
                title = stringResource(R.string.mcp_oauth_action_clear),
                titleColor = BasicComponentColors(
                    color = MiuixTheme.colorScheme.error,
                    disabledColor = MiuixTheme.colorScheme.disabledOnSurface,
                ),
                enabled = enabled,
                onClick = onClear,
            )
        }
    }
}

internal fun openMcpOAuthBrowser(context: Context, url: String): String? = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    null
} catch (_: ActivityNotFoundException) {
    context.getString(R.string.provider_i18n_no_browser)
} catch (_: SecurityException) {
    context.getString(R.string.provider_i18n_cannot_open_browser)
}
