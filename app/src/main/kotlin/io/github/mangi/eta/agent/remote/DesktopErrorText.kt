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
