package io.github.mangi.eta.agent.remote

/** Sanitize at ingress, before projecting a notification, saving a turn or offering a copy action. */
private val secretField = Regex("""(?i)(["']?(?:(?:[a-z]+[_-])*(?:api[_-]?key|token|password|secret|authorization|cookie))["']?\s*[:=]\s*)(?:"[^"\r\n]*"|'[^'\r\n]*'|[^\r\n,}]+)""")
private val tokenValue = Regex("""(?i)\b(?:bearer\s+[^\s,;]+|sk-[a-z\d_-]+|eyJ[\w-]+\.[\w-]+\.[\w-]+)""")
// Paths may contain spaces; redact the rest of that diagnostic line rather than
// guessing where a private directory ends. Keep earlier diagnostic wording.
private val absolutePath = Regex("""(?im)(?<![\w:/\\])(?:[a-z]:[\\/]|\\\\|/)[^\r\n]+""")
private val urlAddress = Regex("""(?i)(?:https?|file)://[^\s"']+""")

internal fun safeDesktopError(raw: String): String {
    val line = raw.take(4096)
    val safe = secretField.replace(line) { it.groupValues[1] + "•••" }
    val redacted = urlAddress.replace(tokenValue.replace(safe, "•••"), "•••")
    return absolutePath.replace(redacted, "•••")
}


internal const val DESKTOP_WORKSPACE_ATTACH_FAILED = "session/workspace-attach-failed"

// Keep the diagnostic drive and directory names for this confirmed relocation error.
// Home directory account names, URL credentials and known token formats still get redacted.
private val homeAccount = Regex("""(?i)([\\/](?:home|users|documents and settings)[\\/])[^\\/\r\n"']+""")

internal fun safeDesktopWorkspaceError(raw: String): String {
    val line = raw.take(4096)
    val safe = secretField.replace(line) { it.groupValues[1] + "•••" }
    val redacted = urlAddress.replace(tokenValue.replace(safe, "•••"), "•••")
    return homeAccount.replace(redacted) { it.groupValues[1] + "•••" }
}

internal fun desktopErrorDetail(code: String, raw: String): String =
    if (code == DESKTOP_WORKSPACE_ATTACH_FAILED) safeDesktopWorkspaceError(raw) else safeDesktopError(raw)
