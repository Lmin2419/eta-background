package io.github.mangi.eta.ui.screens.mcp

import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.StatusSuccess

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.mcp.McpHttpStatusException
import io.github.mangi.eta.agent.mcp.McpOAuthClient
import io.github.mangi.eta.agent.mcp.McpOAuthClientOverrides
import io.github.mangi.eta.agent.mcp.McpOAuthManager
import io.github.mangi.eta.agent.mcp.McpRunSnapshot
import io.github.mangi.eta.agent.runtime.AgentRunCancelledException
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.data.model.McpOAuthCredential
import androidx.compose.runtime.LaunchedEffect
import io.github.mangi.eta.agent.mcp.McpServerManager
import io.github.mangi.eta.agent.mcp.server.EtaMcpServerHost
import io.github.mangi.eta.agent.mcp.validateMcpEndpoint
import io.github.mangi.eta.data.model.McpAuthorizationType
import io.github.mangi.eta.data.model.McpDiscoveryTruncation
import io.github.mangi.eta.data.model.McpProtocolMode
import io.github.mangi.eta.data.model.McpServerSetting
import io.github.mangi.eta.data.model.McpToolDefinition
import io.github.mangi.eta.data.repository.McpServerRepository
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaCard
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDefaults
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupFooter
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.navigation.AppRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponentColors
import top.yukonga.miuix.kmp.basic.Icon
import io.github.mangi.eta.ui.components.EtaIconButton
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun McpServersScreen(
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val servers by remember { McpServerRepository.serversFlow() }.collectAsState(initial = emptyList())
    val activeRunTools = servers.filter { it.enabled }.sumOf { it.activeTools.size }
    var showAdd by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var addAuthMode by remember { mutableStateOf(McpAuthorizationType.NONE) }
    var oauthClientId by remember { mutableStateOf("") }
    var oauthClientSecret by remember { mutableStateOf("") }
    var oauthScope by remember { mutableStateOf("") }
    var showAddOAuthAdvanced by remember { mutableStateOf(false) }
    var pendingAuthUrl by remember { mutableStateOf<String?>(null) }
    var authController by remember { mutableStateOf<AgentRunController?>(null) }
    // 列表里标出还没完成 OAuth 授权的服务器（凭据在 Keystore，要在后台读）。
    var oauthAuthorizedByServerId by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    LaunchedEffect(servers) {
        val oauthServers = servers.filter { it.authorizationType == McpAuthorizationType.OAUTH }
        oauthAuthorizedByServerId = if (oauthServers.isEmpty()) {
            emptyMap()
        } else {
            withContext(Dispatchers.IO) {
                oauthServers.associate { server ->
                    server.id to (McpServerRepository.oauthCredential(server.id)?.isAuthorized == true)
                }
            }
        }
    }
    val cancelAddAuth: () -> Unit = {
        authController?.cancel()
        authController = null
        pendingAuthUrl = null
        working = false
    }
    val resetAddForm: () -> Unit = {
        name = ""
        url = ""
        token = ""
        oauthClientId = ""
        oauthClientSecret = ""
        oauthScope = ""
        addAuthMode = McpAuthorizationType.NONE
        showAddOAuthAdvanced = false
        pendingAuthUrl = null
        error = null
    }

    MiuixScaffoldPage(
        title = stringResource(R.string.route_mcp_servers),
        onBack = onBack,
        actions = {
            EtaIconButton(onClick = { showAdd = true }) {
                Icon(
                    imageVector = EtaSymbols.Add,
                    contentDescription = stringResource(R.string.mcp_add_server),
                )
            }
        },
    ) {
        item(key = "host") {
            val hostStatus by EtaMcpServerHost.status.collectAsStateWithLifecycle()
            EtaPreferenceGroupTitle(stringResource(R.string.mcp_group_local_service))
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = stringResource(R.string.mcp_host_title),
                    summary = stringResource(R.string.mcp_host_entry_summary),
                    startAction = { io.github.mangi.eta.ui.components.EtaPreferenceIcon(EtaSymbols.Hub) },
                    bottomAction = {
                        Text(
                            text = if (hostStatus.running) {
                                stringResource(R.string.mcp_host_status_running)
                            } else {
                                stringResource(R.string.status_disabled)
                            },
                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                            color = if (hostStatus.running) {
                                StatusSuccess
                            } else {
                                MiuixTheme.colorScheme.onSurfaceVariantActions
                            },
                        )
                    },
                    onClick = { onNavigate(AppRoute.McpServerHost) },
                )
            }
        }
        item(key = "servers") {
            EtaPreferenceGroupTitle(
                if (servers.isEmpty()) {
                    stringResource(R.string.mcp_group_external_servers)
                } else {
                    stringResource(R.string.mcp_configured_servers, servers.size)
                },
            )
            EtaPreferenceGroup {
                if (servers.isEmpty()) {
                    ListEmptyState(
                        title = stringResource(R.string.mcp_empty_title),
                        summary = stringResource(R.string.mcp_empty_summary),
                        icon = EtaSymbols.Hub,
                        action = {
                            EtaButton(
                                text = stringResource(R.string.mcp_add_server),
                                onClick = { showAdd = true },
                            )
                        },
                    )
                } else {
                    servers.forEachIndexed { index, server ->
                        if (index > 0) EtaPreferenceDivider(hasLeading = false)
                        EtaArrowPreference(
                            title = server.name,
                            summary = if (oauthAuthorizedByServerId[server.id] == false) {
                                stringResource(R.string.mcp_server_row_summary_reauth)
                            } else {
                                stringResource(
                                    R.string.mcp_server_row_summary,
                                    server.activeTools.size,
                                    server.tools.size,
                                )
                            },
                            onClick = { onNavigate(AppRoute.McpServerDetail(server.id)) },
                        )
                    }
                }
            }
            if (activeRunTools > McpRunSnapshot.DIRECT_TOOL_LIMIT) {
                EtaPreferenceGroupFooter(
                    text = stringResource(
                        R.string.mcp_catalog_mode_hint,
                        activeRunTools,
                        McpRunSnapshot.DIRECT_TOOL_LIMIT,
                    ),
                )
            }
        }
    }

    io.github.mangi.eta.ui.components.EtaFormPage(
        show = showAdd,
        title = stringResource(R.string.mcp_add_server),
        onDismissRequest = { if (!working) showAdd = false },
    ) {
        // 只有表单滚动，按钮固定在底部：输入法弹出或错误较长时确认操作仍然可达。
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                EtaTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.mcp_server_name),
                    singleLine = true,
                    enabled = !working,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                )
                EtaTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = stringResource(R.string.mcp_server_url),
                    singleLine = true,
                    enabled = !working,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                McpAuthModeSelector(
                    selectedMode = addAuthMode,
                    enabled = !working,
                    onSelect = { mode ->
                        addAuthMode = mode
                        error = null
                    },
                )
                when (addAuthMode) {
                    McpAuthorizationType.BEARER -> EtaTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = stringResource(R.string.mcp_bearer_token),
                        singleLine = true,
                        enabled = !working,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = io.github.mangi.eta.ui.components.secretKeyboardOptions(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    McpAuthorizationType.OAUTH -> {
                        Text(
                            text = stringResource(
                                when {
                                    working && pendingAuthUrl != null -> R.string.mcp_oauth_waiting_browser
                                    working -> R.string.mcp_oauth_discovering
                                    else -> R.string.mcp_oauth_add_hint
                                },
                            ),
                            style = io.github.mangi.eta.ui.theme.EtaTheme.type.footnote,
                            color = io.github.mangi.eta.ui.theme.EtaTheme.colors.textSecondary,
                        )
                        EtaArrowPreference(
                            title = stringResource(R.string.mcp_oauth_advanced_options),
                            summary = stringResource(R.string.mcp_oauth_advanced_summary),
                            enabled = !working,
                            onClick = { showAddOAuthAdvanced = !showAddOAuthAdvanced },
                        )
                        if (showAddOAuthAdvanced) {
                            McpOAuthOverrideInputs(
                                clientId = oauthClientId,
                                onClientIdChange = { oauthClientId = it },
                                clientSecret = oauthClientSecret,
                                onClientSecretChange = { oauthClientSecret = it },
                                scope = oauthScope,
                                onScopeChange = { oauthScope = it },
                                enabled = !working,
                            )
                        }
                    }
                }
                error?.let {
                    Text(
                        text = it,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.error,
                    )
                }
            }
            val activeAuthUrl = pendingAuthUrl
            MiuixDialogActions(
                modifier = Modifier.padding(top = 16.dp),
                confirmText = when {
                    working && activeAuthUrl != null -> stringResource(R.string.mcp_oauth_open_browser)
                    working -> stringResource(R.string.mcp_connecting)
                    addAuthMode == McpAuthorizationType.OAUTH -> stringResource(R.string.mcp_oauth_authorize_and_add)
                    else -> stringResource(R.string.mcp_add_server)
                },
                confirmEnabled = !working || activeAuthUrl != null,
                onCancel = { if (working) cancelAddAuth() else showAdd = false },
                onConfirm = onConfirm@{
                    if (working) {
                        if (activeAuthUrl != null) error = openMcpOAuthBrowser(context, activeAuthUrl)
                        return@onConfirm
                    }
                    val normalizedName = name.trim()
                    val normalizedUrl = url.trim()
                    val selectedAuthMode = addAuthMode
                    val bearer = token
                    val overrides = McpOAuthClientOverrides(
                        clientId = oauthClientId,
                        clientSecret = oauthClientSecret,
                        scope = oauthScope,
                    )
                    error = when {
                        normalizedName.isBlank() -> resources.getString(R.string.mcp_name_required)
                        else -> runCatching { validateMcpEndpoint(normalizedUrl) }
                            .exceptionOrNull()?.message
                    }
                    if (error == null) scope.launch {
                        working = true
                        pendingAuthUrl = null
                        val controller = AgentRunController()
                        authController = controller
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                if (selectedAuthMode == McpAuthorizationType.OAUTH) {
                                    val credential = McpOAuthManager.authorize(
                                        serverUrl = normalizedUrl,
                                        overrides = overrides,
                                        controller = controller,
                                    ) { authUrl ->
                                        scope.launch {
                                            if (!controller.isCancelled) {
                                                pendingAuthUrl = authUrl
                                                openMcpOAuthBrowser(context, authUrl)?.let { error = it }
                                            }
                                        }
                                    }
                                    controller.throwIfCancelled()
                                    val draft = McpServerSetting(
                                        id = "",
                                        name = normalizedName,
                                        url = normalizedUrl,
                                        protocolMode = McpProtocolMode.AUTO,
                                        authorizationType = McpAuthorizationType.OAUTH,
                                    )
                                    val discovered = McpServerManager.discover(draft, credential.accessToken)
                                    McpServerRepository.add(discovered, oauthCredential = credential)
                                } else {
                                    val effectiveMode = if (selectedAuthMode == McpAuthorizationType.BEARER && bearer.isNotBlank()) {
                                        McpAuthorizationType.BEARER
                                    } else {
                                        McpAuthorizationType.NONE
                                    }
                                    val draft = McpServerSetting(
                                        id = "",
                                        name = normalizedName,
                                        url = normalizedUrl,
                                        protocolMode = McpProtocolMode.AUTO,
                                        authorizationType = effectiveMode,
                                    )
                                    val effectiveToken = if (effectiveMode == McpAuthorizationType.BEARER) bearer else ""
                                    val discovered = McpServerManager.discover(draft, effectiveToken.ifEmpty { null })
                                    McpServerRepository.add(discovered, bearerToken = effectiveToken)
                                }
                            }
                        }
                        if (authController === controller) authController = null
                        working = false
                        pendingAuthUrl = null
                        result.onSuccess {
                            showAdd = false
                            resetAddForm()
                            io.github.mangi.eta.ui.components.EtaToastCenter.show(
                                context,
                                resources.getString(R.string.mcp_server_added, it.tools.size),
                                Toast.LENGTH_SHORT,
                            )
                        }.onFailure { failure ->
                            if (failure is AgentRunCancelledException) return@onFailure
                            // 上游：没选认证方式但服务器回 401 并带 OAuth 质询时，自动切到浏览器授权。
                            val requiresOAuth = selectedAuthMode == McpAuthorizationType.NONE &&
                                failure is McpHttpStatusException &&
                                failure.code == 401 &&
                                failure.wwwAuthenticate?.let { McpOAuthClient.parseBearerChallenge(it.lines()) } != null
                            if (requiresOAuth) {
                                addAuthMode = McpAuthorizationType.OAUTH
                                error = resources.getString(R.string.mcp_oauth_detected_hint)
                            } else {
                                error = failure.message ?: resources.getString(R.string.mcp_connection_failed)
                            }
                        }
                    }
                },
            )
        }
    }
}

@Composable
internal fun McpServerDetailScreen(
    serverId: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val servers by remember { McpServerRepository.serversFlow() }.collectAsState(initial = emptyList())
    val server = servers.firstOrNull { it.id == serverId }
    var working by remember { mutableStateOf(false) }
    var pendingRiskyTool by remember { mutableStateOf<McpToolDefinition?>(null) }
    var showDelete by remember { mutableStateOf(false) }
    var showToken by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }
    // 上游 4.0.2：远程 MCP 的 OAuth 授权状态。
    var authorizing by remember { mutableStateOf(false) }
    var pendingAuthUrl by remember { mutableStateOf<String?>(null) }
    var oauthStatusError by remember { mutableStateOf<String?>(null) }
    var oauthCredential by remember(serverId) { mutableStateOf<McpOAuthCredential?>(null) }
    var oauthRefreshTick by remember { mutableStateOf(0) }
    var authController by remember { mutableStateOf<AgentRunController?>(null) }
    var showOAuthOptions by remember { mutableStateOf(false) }
    var oauthClientId by remember { mutableStateOf("") }
    var oauthClientSecret by remember { mutableStateOf("") }
    var oauthScope by remember { mutableStateOf("") }
    LaunchedEffect(server?.id, server?.authorizationType, oauthRefreshTick) {
        val current = server
        oauthCredential = if (current != null && current.authorizationType == McpAuthorizationType.OAUTH) {
            withContext(Dispatchers.IO) { McpServerRepository.oauthCredential(current.id) }
        } else {
            null
        }
    }

    val cancelOAuth: () -> Unit = {
        authController?.cancel()
        authController = null
        pendingAuthUrl = null
        authorizing = false
    }

    val onAuthorizeOAuth: () -> Unit = {
        val current = server
        if (current != null && !working && !authorizing) {
            scope.launch {
                authorizing = true
                pendingAuthUrl = null
                oauthStatusError = null
                val controller = AgentRunController()
                authController = controller
                val overrides = McpOAuthClientOverrides(
                    clientId = oauthCredential?.customClientId.orEmpty(),
                    clientSecret = oauthCredential?.customClientSecret.orEmpty(),
                    scope = oauthCredential?.customScope.orEmpty(),
                )
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val credential = McpOAuthManager.authorize(
                            serverUrl = current.url,
                            overrides = overrides,
                            controller = controller,
                        ) { authUrl ->
                            scope.launch {
                                if (!controller.isCancelled) {
                                    pendingAuthUrl = authUrl
                                    openMcpOAuthBrowser(context, authUrl)?.let { oauthStatusError = it }
                                }
                            }
                        }
                        controller.throwIfCancelled()
                        val discovered = McpServerManager.discover(
                            current.copy(authorizationType = McpAuthorizationType.OAUTH),
                            credential.accessToken,
                        )
                        McpServerRepository.update(discovered, oauthCredential = credential)
                        discovered to credential
                    }
                }
                if (authController === controller) authController = null
                authorizing = false
                pendingAuthUrl = null
                result.onSuccess { (discovered, credential) ->
                    oauthCredential = credential
                    oauthStatusError = null
                    io.github.mangi.eta.ui.components.EtaToastCenter.show(
                        context,
                        resources.getString(R.string.mcp_oauth_authorized_toast, discovered.tools.size),
                        Toast.LENGTH_SHORT,
                    )
                }.onFailure { failure ->
                    if (failure !is AgentRunCancelledException) {
                        oauthStatusError = failure.message ?: resources.getString(R.string.mcp_connection_failed)
                    }
                }
            }
        }
    }

    val onClearOAuth: () -> Unit = {
        val current = server
        if (current != null && !working && !authorizing) {
            scope.launch {
                working = true
                val existing = oauthCredential
                // 清除只丢令牌，手填的 Client ID / Scope 留着，下次授权还能用。
                val kept = existing?.withoutTokens(needsReauth = false)
                    ?.takeIf { it.customClientId.isNotBlank() || it.customScope.isNotBlank() }
                withContext(Dispatchers.IO) {
                    if (kept != null) {
                        McpServerRepository.saveOAuthCredential(current.id, kept)
                    } else {
                        McpServerRepository.clearOAuthCredential(current.id)
                    }
                    McpOAuthManager.revokeBestEffort(existing)
                }
                oauthCredential = kept
                oauthStatusError = null
                working = false
                io.github.mangi.eta.ui.components.EtaToastCenter.show(
                    context,
                    resources.getString(R.string.mcp_oauth_cleared_toast),
                    Toast.LENGTH_SHORT,
                )
            }
        }
    }

    val onSwitchAuthMode: (String) -> Unit = { targetMode ->
        val current = server
        if (current != null && targetMode != current.authorizationType && !working && !authorizing) {
            when (targetMode) {
                McpAuthorizationType.BEARER -> {
                    token = ""
                    showToken = true
                }
                McpAuthorizationType.NONE -> scope.launch {
                    val oldOAuth = oauthCredential
                    withContext(Dispatchers.IO) {
                        McpServerRepository.update(current.copy(authorizationType = McpAuthorizationType.NONE))
                        McpOAuthManager.revokeBestEffort(oldOAuth)
                    }
                    oauthCredential = null
                    oauthStatusError = null
                }
                McpAuthorizationType.OAUTH -> scope.launch {
                    withContext(Dispatchers.IO) {
                        McpServerRepository.update(current.copy(authorizationType = McpAuthorizationType.OAUTH))
                    }
                    oauthStatusError = null
                    oauthRefreshTick++
                }
            }
        }
    }

    val openOAuthOptions: () -> Unit = {
        val current = oauthCredential
        oauthClientId = current?.customClientId.orEmpty()
        oauthClientSecret = current?.customClientSecret.orEmpty()
        oauthScope = current?.customScope.orEmpty()
        showOAuthOptions = true
    }

    val refreshTools: () -> Unit = {
                    scope.launch {
                        working = true
                        val result = withContext(Dispatchers.IO) {
                            runCatching { McpServerManager.refresh(serverId) }
                        }
                        working = false
                        oauthRefreshTick++
                        io.github.mangi.eta.ui.components.EtaToastCenter.show(
                            context,
                            result.fold(
                                onSuccess = { resources.getString(R.string.mcp_refreshed, it.tools.size) },
                                onFailure = { it.message ?: resources.getString(R.string.mcp_refresh_failed) },
                            ),
                            Toast.LENGTH_SHORT,
                        )
                    }
                }
    MiuixScaffoldPage(
        title = server?.name ?: stringResource(R.string.route_mcp_server_detail),
        compactTitle = true,
        onBack = onBack,
        actions = {
            EtaIconButton(
                enabled = server != null && !working,
                onClick = refreshTools,
            ) {
                Icon(
                    imageVector = EtaSymbols.Refresh,
                    contentDescription = stringResource(R.string.mcp_refresh_tools),
                )
            }
        },
    ) {
        if (server == null) {
            item(key = "missing") {
                ListEmptyState(title = stringResource(R.string.mcp_server_missing), action = { EtaButton(stringResource(R.string.action_back), onBack) })
            }
            return@MiuixScaffoldPage
        }
        item(key = "server") {
            EtaPreferenceGroupTitle(stringResource(R.string.mcp_server_settings))
            EtaPreferenceGroup {
                EtaSwitchPreference(
                    title = stringResource(R.string.mcp_enable_server),
                    summary = server.url,
                    checked = server.enabled,
                    onCheckedChange = { enabled ->
                        scope.launch(Dispatchers.IO) {
                            McpServerRepository.update(server.copy(enabled = enabled))
                        }
                    },
                )

                EtaPreferenceDivider(hasLeading = false)
                io.github.mangi.eta.ui.components.EtaOverlayDropdownPreference(
                    title = stringResource(R.string.mcp_auth_method),
                    items = mcpAuthModeLabels(),
                    selectedIndex = McpAuthModes.indexOf(server.authorizationType).coerceAtLeast(0),
                    enabled = !working && !authorizing,
                    onSelectedIndexChange = { index -> McpAuthModes.getOrNull(index)?.let(onSwitchAuthMode) },
                )
                when (server.authorizationType) {
                    McpAuthorizationType.BEARER -> {
                        EtaPreferenceDivider(hasLeading = false)
                        EtaArrowPreference(
                            title = stringResource(R.string.mcp_bearer_token),
                            summary = stringResource(R.string.mcp_token_configured),
                            onClick = {
                                token = ""
                                showToken = true
                            },
                        )
                    }
                    McpAuthorizationType.OAUTH -> {
                        EtaPreferenceDivider(hasLeading = false)
                        McpOAuthAccountRows(
                            credential = oauthCredential,
                            authorizing = authorizing,
                            pendingAuthUrl = pendingAuthUrl,
                            statusError = oauthStatusError,
                            enabled = !working,
                            onAuthorize = onAuthorizeOAuth,
                            onClear = onClearOAuth,
                            onOpenBrowser = {
                                pendingAuthUrl?.let { oauthStatusError = openMcpOAuthBrowser(context, it) }
                            },
                            onCancel = cancelOAuth,
                        )
                        EtaPreferenceDivider(hasLeading = false)
                        EtaArrowPreference(
                            title = stringResource(R.string.mcp_oauth_advanced_options),
                            summary = oauthCredential?.customClientId?.takeIf(String::isNotBlank)
                                ?: stringResource(R.string.mcp_oauth_advanced_summary),
                            enabled = !working && !authorizing,
                            onClick = openOAuthOptions,
                        )
                    }
                }
            }
        }
        // 上游：工具目录超过上限被截断时明说原因（以前静默只导入前 128 个）。
        server.toolsTruncationReason?.let { reason ->
            item(key = "tools-truncated") {
                EtaPreferenceGroup {
                    EtaPreference(
                        title = stringResource(R.string.mcp_tools_truncated_title, server.tools.size),
                        summary = stringResource(when (reason) {
                            io.github.mangi.eta.data.model.McpDiscoveryTruncation.TOOL_LIMIT -> R.string.mcp_tools_truncated_tool_limit
                            io.github.mangi.eta.data.model.McpDiscoveryTruncation.PAGE_LIMIT -> R.string.mcp_tools_truncated_page_limit
                            io.github.mangi.eta.data.model.McpDiscoveryTruncation.SIZE_LIMIT -> R.string.mcp_tools_truncated_size_limit
                            io.github.mangi.eta.data.model.McpDiscoveryTruncation.CURSOR_LOOP -> R.string.mcp_tools_truncated_cursor_loop
                        }),
                    )
                }
            }
        }
        item(key = "tools") {
            EtaPreferenceGroupTitle(stringResource(R.string.mcp_tools_count, server.tools.size))
            EtaPreferenceGroup {
                if (server.tools.isEmpty()) {
                    ListEmptyState(
                        title = stringResource(R.string.mcp_no_tools),
                        summary = stringResource(R.string.mcp_refresh_tools_hint),
                        action = { EtaButton(stringResource(R.string.mcp_refresh_tools), refreshTools, enabled = !working) },
                        icon = EtaSymbols.Refresh,
                    )
                } else {
                    server.tools.forEachIndexed { index, tool ->
                        if (index > 0) EtaPreferenceDivider(hasLeading = false)
                        val checked = tool.name in server.enabledToolNames
                        EtaSwitchPreference(
                            title = tool.title.ifBlank { tool.name },
                            summary = toolSummary(tool),
                            checked = checked,
                            onCheckedChange = { enabled ->
                                if (enabled && tool.readOnlyHint != true) {
                                    pendingRiskyTool = tool
                                } else {
                                    scope.launch(Dispatchers.IO) {
                                        McpServerRepository.setToolEnabled(serverId, tool.name, enabled)
                                    }
                                }
                            },
                        )
                    }
                }
            }
            // 上游 4.0.2：所有已启用服务的工具加起来超过 64 个时，模型改用目录检索。
            val activeRunTools = servers.filter { it.enabled }.sumOf { it.activeTools.size }
            if (activeRunTools > McpRunSnapshot.DIRECT_TOOL_LIMIT) {
                EtaPreferenceGroupFooter(
                    stringResource(R.string.mcp_catalog_mode_hint, activeRunTools, McpRunSnapshot.DIRECT_TOOL_LIMIT),
                )
            }
        }
        item(key = "delete") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = EtaPreferenceDefaults.SidePadding).padding(top = 8.dp, bottom = EtaPreferenceDefaults.GroupSpacing)) {
                EtaPreference(
                    title = stringResource(R.string.mcp_delete_server),
                    titleColor = BasicComponentColors(
                        color = MiuixTheme.colorScheme.error,
                        disabledColor = MiuixTheme.colorScheme.disabledOnSurface,
                    ),
                    summary = stringResource(R.string.mcp_delete_server_summary),
                    onClick = { showDelete = true },
                )
            }
        }
    }

    pendingRiskyTool?.let { tool ->
        EtaWindowDialog(
            show = true,
            title = stringResource(R.string.mcp_enable_risky_tool),
            summary = stringResource(R.string.mcp_enable_risky_tool_summary, tool.name, server?.name.orEmpty()),
            onDismissRequest = { pendingRiskyTool = null },
        ) {
            MiuixDialogActions(
                confirmText = stringResource(R.string.mcp_enable_tool),
                destructive = true,
                onCancel = { pendingRiskyTool = null },
                onConfirm = {
                    scope.launch(Dispatchers.IO) {
                        McpServerRepository.setToolEnabled(serverId, tool.name, true)
                    }
                    pendingRiskyTool = null
                },
            )
        }
    }

    io.github.mangi.eta.ui.components.EtaSheet(
        show = showToken,
        title = stringResource(R.string.mcp_update_token),
        summary = stringResource(R.string.mcp_update_token_summary),
        onDismissRequest = { showToken = false }, scrollContent = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            EtaTextField(
                value = token,
                onValueChange = { token = it },
                label = stringResource(R.string.mcp_bearer_token),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = io.github.mangi.eta.ui.components.secretKeyboardOptions(),
                modifier = Modifier.fillMaxWidth(),
            )
            MiuixDialogActions(
                confirmText = stringResource(R.string.action_save),
                onCancel = { showToken = false },
                onConfirm = {
                    server?.let { current ->
                        val newToken = token
                        val oldOAuth = oauthCredential
                        scope.launch(Dispatchers.IO) {
                            McpServerRepository.update(
                                current.copy(
                                    authorizationType = if (newToken.isBlank()) {
                                        McpAuthorizationType.NONE
                                    } else {
                                        McpAuthorizationType.BEARER
                                    },
                                ),
                                bearerToken = newToken,
                            )
                            McpOAuthManager.revokeBestEffort(oldOAuth)
                        }
                        token = ""
                        showToken = false
                    }
                },
            )
        }
    }

    EtaWindowDialog(
        show = showDelete,
        title = stringResource(R.string.mcp_delete_server),
        summary = stringResource(R.string.mcp_delete_confirm, server?.name.orEmpty()),
        onDismissRequest = { showDelete = false },
    ) {
        MiuixDialogActions(
            confirmText = stringResource(R.string.ui_delete_3755f5),
            destructive = true,
            onCancel = { showDelete = false },
            onConfirm = {
                val oldOAuth = oauthCredential
                cancelOAuth()
                scope.launch {
                    withContext(Dispatchers.IO) {
                        McpServerRepository.delete(serverId)
                        McpOAuthManager.revokeBestEffort(oldOAuth)
                    }
                    onBack()
                }
            },
        )
    }

    io.github.mangi.eta.ui.components.EtaSheet(
        show = showOAuthOptions,
        title = stringResource(R.string.mcp_oauth_advanced_options),
        summary = stringResource(R.string.mcp_oauth_advanced_summary),
        onDismissRequest = { showOAuthOptions = false }, scrollContent = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            McpOAuthOverrideInputs(
                clientId = oauthClientId,
                onClientIdChange = { oauthClientId = it },
                clientSecret = oauthClientSecret,
                onClientSecretChange = { oauthClientSecret = it },
                scope = oauthScope,
                onScopeChange = { oauthScope = it },
                enabled = true,
            )
            MiuixDialogActions(
                confirmText = stringResource(R.string.action_save),
                onCancel = { showOAuthOptions = false },
                onConfirm = {
                    server?.let { current ->
                        val updated = (oauthCredential ?: McpOAuthCredential()).copy(
                            customClientId = oauthClientId.trim(),
                            customClientSecret = oauthClientSecret.trim(),
                            customScope = oauthScope.trim(),
                        )
                        scope.launch {
                            withContext(Dispatchers.IO) { McpServerRepository.saveOAuthCredential(current.id, updated) }
                            oauthCredential = updated
                            showOAuthOptions = false
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun toolSummary(tool: McpToolDefinition): String = when {
    tool.readOnlyHint == true -> tool.description.ifBlank { stringResource(R.string.mcp_read_only_tool) }
    else -> tool.description.ifBlank { stringResource(R.string.mcp_may_modify_data) }
}
