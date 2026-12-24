package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopAgentPreset

internal enum class DesktopFailureHint(val label: Int, val chooseModel: Boolean = false) {
    Key(R.string.desk37_need_key, true),
    Model(R.string.desk37_model, true),
    Workspace(R.string.desk37_workspace),
    Preset(R.string.desk37_preset),
    Plugin(R.string.desktop_error_old_plugin),
}

// DSH can report a configuration failure on the first turn, after sessions.create succeeded.
// Do not treat account login as proof that every provider has a key.
internal fun desktopFailureHint(code: String, message: String?): DesktopFailureHint? {
    val text = message.orEmpty().lowercase()
    return when {
        code == "unknown-op" -> DesktopFailureHint.Plugin
        "no api key" in text || "missing api key" in text || "invalid api key" in text ||
            "api key is required" in text -> DesktopFailureHint.Key
        "model" in text && listOf("unavailable", "not found", "not available", "not supported",
            "unknown", "disabled", "no access", "does not exist").any(text::contains) -> DesktopFailureHint.Model
        "agent preset" in text || "agentpreset" in text -> DesktopFailureHint.Preset
        "enoent" in text || "no such file or directory" in text ||
            ("workspace" in text && ("not found" in text || "does not exist" in text)) -> DesktopFailureHint.Workspace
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
