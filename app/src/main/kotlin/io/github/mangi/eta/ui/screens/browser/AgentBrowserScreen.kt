package io.github.mangi.eta.ui.screens.browser

import android.content.ActivityNotFoundException
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.theme.EtaTheme
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.browser.BrowserViewportMode
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.net.toUri
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.browser.AgentBrowserSession
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.MiuixDialogActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 挂载会话原有的 WebView，页面自身持有地址栏及系统栏 Insets。 */
@Composable
internal fun AgentBrowserScreen(
    session: AgentBrowserSession,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val noExternalAppMessage = stringResource(R.string.browser_no_external_app)
    val snapshot by session.snapshots.collectAsState()
    var address by remember(session) { mutableStateOf(TextFieldValue("")) }
    var addressFocused by remember(session) { mutableStateOf(false) }
    var actionPending by remember(session) { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }

    // 编辑期间不覆盖用户输入；非编辑态仅显示域名，进入编辑时还原完整地址。
    LaunchedEffect(addressFocused) {
        if (addressFocused) {
            address = TextFieldValue(snapshot.displayUrl, TextRange(0, snapshot.displayUrl.length))
        }
    }
    LaunchedEffect(snapshot.displayUrl, snapshot.host, addressFocused) {
        if (!addressFocused) address = TextFieldValue(snapshot.host.ifBlank { snapshot.displayUrl })
    }
    LaunchedEffect(snapshot.error) {
        snapshot.error?.let { EtaToastCenter.show(context, it, Toast.LENGTH_SHORT) }
    }

    fun launchBrowserAction(action: () -> Unit) {
        if (actionPending) return
        actionPending = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AndroidAgentLogger.warn("Browser user action failed: type=${failure.safeLogType()}")
                EtaToastCenter.show(context, R.string.browser_user_action_failed, Toast.LENGTH_SHORT)
            } finally {
                actionPending = false
            }
        }
    }

    fun navigate() {
        val input = address.text.trim()
        val target = if (input.isNotBlank() && input == snapshot.displayUrl) {
            snapshot.url
        } else {
            resolveBrowserAddress(input) ?: return
        }
        if (target.isBlank() || actionPending) return
        focusManager.clearFocus()
        keyboard?.hide()
        launchBrowserAction { session.navigateFromUser(context.applicationContext, target) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .imePadding()
            .navigationBarsPadding(),
    ) {
        snapshot.pendingDialog?.let { dialog ->
            BrowserPendingDialogBanner(
                dialog = dialog,
                onConfirm = { launchBrowserAction { session.resolvePendingDialogFromUser(accept = true) } },
                onCancel = { launchBrowserAction { session.resolvePendingDialogFromUser(accept = false) } },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            BrowserWebViewHost(session = session, modifier = Modifier.fillMaxSize())
            if (!snapshot.hasCommittedPage && snapshot.url.isBlank() && !snapshot.isLoading &&
                snapshot.pendingDialog == null && snapshot.lastAgentRunId == null && !addressFocused) {
                BoxWithConstraints(Modifier.align(Alignment.Center)) {
                    val short = maxHeight < 136.dp * LocalDensity.current.fontScale
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(if (short) 8.dp else 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (short) 4.dp else 12.dp),
                    ) {
                        if (!short) EtaPreferenceIcon(EtaSymbols.Language)
                        top.yukonga.miuix.kmp.basic.Text(stringResource(R.string.browser_stage_companion_title),
                            style = EtaTheme.type.headline,
                            color = EtaTheme.colors.textPrimary)
                        top.yukonga.miuix.kmp.basic.Text(snapshot.error ?: stringResource(R.string.browser_search_or_address),
                            style = EtaTheme.type.body.copy(lineBreak = LineBreak.Heading),
                            textAlign = TextAlign.Center,
                            color = EtaTheme.colors.textSecondary)
                    }
                }
            }
            if (snapshot.lastAgentRunId != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BrowserStageActionPill(
                        label = stringResource(R.string.browser_stage_resume_ai),
                        highlighted = true,
                        onClick = onBack,
                    )
                }
            }
        }
        BrowserAddressBar(
            snapshot = snapshot,
            address = address,
            onAddressChange = { address = it },
            focused = addressFocused,
            onFocusChange = { addressFocused = it },
            actionPending = actionPending,
            onExit = onBack,
            onGo = ::navigate,
            onBack = { launchBrowserAction { session.goBackFromUser() } },
            onForward = { launchBrowserAction { session.goForwardFromUser() } },
            onRefreshOrStop = {
                if (snapshot.isLoading) {
                    session.stopFromUser()
                } else {
                    launchBrowserAction { session.reloadFromUser() }
                }
            },
            onToggleViewportMode = {
                val next = if (snapshot.viewportMode == BrowserViewportMode.DESKTOP) {
                    BrowserViewportMode.MOBILE
                } else {
                    BrowserViewportMode.DESKTOP
                }
                launchBrowserAction { session.setViewportModeFromUser(context.applicationContext, next) }
            },
            onOpenExternal = {
                if (snapshot.url.startsWith("http://") || snapshot.url.startsWith("https://")) {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, snapshot.url.toUri()))
                    } catch (_: ActivityNotFoundException) {
                        EtaToastCenter.show(context, noExternalAppMessage, Toast.LENGTH_SHORT)
                    }
                }
            },
            onClosePage = {
                focusManager.clearFocus()
                keyboard?.hide()
                launchBrowserAction { session.resetFromUser() }
            },
            onClearData = { showClearDataDialog = true },
        )
    }

    if (showClearDataDialog) {
        EtaWindowDialog(
            show = true,
            title = stringResource(R.string.browser_clear_shared_data),
            summary = stringResource(R.string.browser_clear_shared_data_message),
            onDismissRequest = { showClearDataDialog = false },
        ) {
            MiuixDialogActions(
                confirmText = stringResource(R.string.browser_clear_shared_data),
                confirmEnabled = !actionPending,
                destructive = true,
                onCancel = { showClearDataDialog = false },
                onConfirm = {
                    showClearDataDialog = false
                    launchBrowserAction { BrowserSessionRegistry.clearSharedBrowsingData(context.applicationContext) }
                },
            )
        }
    }
}
