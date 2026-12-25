package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopAgentPreset

internal enum class DesktopFailureHint(val label: Int, val chooseModel: Boolean = false) {
    Key(R.string.desk37_need_key, true),
    Model(R.string.desk37_model, true),
    Workspace(R.string.desk37_workspace),
    Preset(R.string.desk37_preset),
    Search(R.string.desk37_search),
    Plugin(R.string.desktop_error_old_plugin),
    Login(R.string.desk39_login),
    HostReady(R.string.desk39_host_ready),
    DuplicateHost(R.string.desk39_duplicate_host),
    SessionIdentity(R.string.desk39_missing_session),
    WorkspaceMovedUnconfirmed(R.string.desk39_workspace_moved_unconfirmed),
    RateLimit(R.string.desk39_rate_limit),
}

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
        code in setOf("preset/not-found", "preset/invalid") -> DesktopFailureHint.Preset
        code in setOf("login/required", "auth/login-required") || "not logged in" in text ||
            "sign in required" in text -> DesktopFailureHint.Login
        code == "model/not-found" -> DesktopFailureHint.Model
        "eaddrinuse" in text || "address already in use" in text -> DesktopFailureHint.DuplicateHost
        code == "service/unavailable" || "service not ready" in text ||
            "plugin not loaded" in text -> DesktopFailureHint.HostReady
        "no api key" in text || "missing api key" in text || "invalid api key" in text ||
            "api key is required" in text -> DesktopFailureHint.Key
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

@androidx.compose.runtime.Composable
internal fun DesktopFailureDetails(error: io.github.mangi.eta.agent.remote.DesktopBridgeException) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val detail = error.diagnosticDetail
    val title = error.display(androidx.compose.ui.platform.LocalResources.current)
    val label = androidx.compose.ui.res.stringResource(R.string.desk37_copy)
    androidx.compose.foundation.layout.Column {
        top.yukonga.miuix.kmp.basic.Text(title, style = io.github.mangi.eta.ui.theme.EtaTheme.type.body)
        if (detail.isNotBlank() && detail !in title) {
            top.yukonga.miuix.kmp.basic.Text(detail, style = io.github.mangi.eta.ui.theme.EtaTheme.type.caption)
        }
        if (detail.isNotBlank()) {
            io.github.mangi.eta.ui.components.EtaButton(label, onClick = {
                val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText(label, detail))
            })
        }
    }
}

// File browsing, ledger and schedules shipped in plugin 1.0. Missing features on newer plugins
// can be due to the host profile itself, so do not ask users to update an already current plugin.
internal fun desktopNeedsDeskUpgrade(version: String?): Boolean =
    version?.removePrefix("v")?.substringBefore('.')?.toIntOrNull() == 0
