package io.github.mangi.eta.ui.screens.desktop

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.remote.DesktopBridgeException
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopAgentPreset

internal enum class DesktopFailureHint(val label: Int, val chooseModel: Boolean = false) {
    Key(R.string.desktop_failure_need_key, true),
    Model(R.string.desktop_failure_model, true),
    ImageInput(R.string.desktop_model_no_images, true),
    Effort(R.string.desktop_model_no_effort, true),
    Workspace(R.string.desktop_failure_workspace),
    Preset(R.string.desktop_failure_preset),
    Search(R.string.desktop_failure_search),
    Plugin(R.string.desktop_error_old_plugin),
    Login(R.string.desktop_connection_login),
    HostReady(R.string.desktop_connection_host_ready),
    DuplicateHost(R.string.desktop_connection_duplicate_host),
    SessionIdentity(R.string.desktop_connection_missing_session),
    WorkspaceMovedUnconfirmed(R.string.desktop_connection_workspace_moved_unconfirmed),
    RateLimit(R.string.desktop_connection_rate_limit);

    // 只有服务商明说没配置才这样写。临时不可用、没权限也能换模型，但原因不同。
    fun labelFor(message: String?): Int =
        if (this == Model && message?.contains(MISSING_MODEL, ignoreCase = true) == true)
            R.string.desktop_model_not_configured else label
}

private const val MISSING_MODEL = "no configured model"

// DSH can report a configuration failure on the first turn, after sessions.create succeeded.
// Do not treat account login as proof that every provider has a key.
internal fun desktopFailureHint(code: String, message: String?): DesktopFailureHint? {
    val text = message.orEmpty().lowercase()
    return when {
        code == io.github.mangi.eta.agent.remote.DESKTOP_WORKSPACE_ATTACH_FAILED -> DesktopFailureHint.WorkspaceMovedUnconfirmed
        "session search is unavailable" in text || "session search is disabled" in text -> DesktopFailureHint.Search
        code == "unknown-op" -> DesktopFailureHint.Plugin
        code in setOf("session-create/no-id", "bad-response") -> DesktopFailureHint.SessionIdentity
        code in setOf("workspace/not-found", "workspace/archived", "workspace/invalid") ||
            ("workspace" in text && "archived" in text) -> DesktopFailureHint.Workspace
        code in setOf("preset/not-found", "preset/invalid", "agent-preset/conflict") -> DesktopFailureHint.Preset
        code in setOf("login/required", "auth/login-required") || "not logged in" in text ||
            "sign in required" in text -> DesktopFailureHint.Login
        MISSING_MODEL in text -> DesktopFailureHint.Model
        "model" in text && "does not support image input" in text -> DesktopFailureHint.ImageInput
        code == "UNSUPPORTED_REASONING_EFFORT" || "does not support reasoning effort" in text -> DesktopFailureHint.Effort
        "eaddrinuse" in text || "address already in use" in text -> DesktopFailureHint.DuplicateHost
        code == "service/unavailable" || "service not ready" in text ||
            "plugin not loaded" in text -> DesktopFailureHint.HostReady
        "no api key" in text || "missing api key" in text || "invalid api key" in text ||
            "api key is required" in text || "no credential for provider route" in text ||
            "provider credentials are unavailable" in text || "the api key resolved from" in text ||
            code in setOf("MISSING_CREDENTIAL", "INVALID_CREDENTIAL") -> DesktopFailureHint.Key
        code in setOf("model/not-found", "UNKNOWN_MODEL", "NO_ADAPTER", "session/model-unavailable",
            "session/provider-models-unavailable", "models/provider-models-unavailable") ||
            "select an available model before sending a message" in text ||
            "no adapter registered for provider" in text || "pi-ai adapter does not own provider" in text ||
            ("provider" in text && "has no available models" in text) -> DesktopFailureHint.Model
        "model" in text && listOf("unavailable", "not found", "not available", "not supported",
            "unknown", "disabled", "no access", "does not exist").any(text::contains) -> DesktopFailureHint.Model
        "agent preset" in text || "agentpreset" in text -> DesktopFailureHint.Preset
        "enoent" in text || "no such file or directory" in text ||
            ("workspace" in text && ("not found" in text || "does not exist" in text)) -> DesktopFailureHint.Workspace
        // The desktop protocol's turn_end carries error.message, not a provider error code.
        // Accept the known complete diagnostic (or explicit HTTP status), never a substring
        // from prose; a specific existing error code keeps its own old classification.
        code.lowercase() in setOf("429", "http_429", "rate_limit_exceeded", "rate_limit_error") ||
            (code in setOf("", "error", "internal", "gateway/internal") && text.trim() in setOf(
                "rate limited: try again later", "http 429", "429 too many requests",
                "http 429 too many requests", "http 429: too many requests",
            )) -> DesktopFailureHint.RateLimit
        else -> null
    }
}

internal enum class DesktopPresetAction { Ask, Repair, Default }

internal fun desktopPresetAction(presets: List<DesktopAgentPreset>): DesktopPresetAction {
    val usable = presets.filter { it.broken == null }
    return when {
        presets.isEmpty() -> DesktopPresetAction.Default // legacy host or no custom presets
        usable.isEmpty() -> DesktopPresetAction.Repair
        usable.size > 1 || presets.any { it.isDefault && it.broken != null } -> DesktopPresetAction.Ask
        else -> DesktopPresetAction.Default
    }
}

@Composable
internal fun DesktopFailureDetails(error: DesktopBridgeException, detailTitle: String? = null) {
    val context = LocalContext.current
    val detail = error.diagnosticDetail
    val title = detailTitle ?: error.display(LocalResources.current)
    val label = androidx.compose.ui.res.stringResource(R.string.desktop_failure_copy)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        top.yukonga.miuix.kmp.basic.Text(title, style = EtaTheme.type.body)
        if (detail.isNotBlank() && detail !in title) {
            top.yukonga.miuix.kmp.basic.Text(detail, style = EtaTheme.type.caption)
        }
        if (detail.isNotBlank()) {
            EtaButton(label, onClick = {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText(label, detail))
            })
        }
    }
}

// File browsing, ledger and schedules shipped in plugin 1.0. Missing features on newer plugins
// can be due to the host profile itself, so do not ask users to update an already current plugin.
internal fun desktopNeedsDeskUpgrade(version: String?): Boolean =
    version?.removePrefix("v")?.substringBefore('.')?.toIntOrNull() == 0
