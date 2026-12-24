package io.github.mangi.eta.agent.remote

/** Sanitize at ingress, before projecting a notification, saving a turn or offering a copy action. */
private val secretField = Regex("""(?i)(["']?(?:(?:[a-z]+[_-])*(?:api[_-]?key|token|password|secret|authorization|cookie))["']?\s*[:=]\s*)(?:"[^"\r\n]*"|'[^'\r\n]*'|[^\r\n,}]+)""")
private val tokenValue = Regex("""(?i)\b(?:bearer\s+[^\s,;]+|sk-[a-z\d_-]+|eyJ[\w-]+\.[\w-]+\.[\w-]+)""")
private val homePath = Regex("""(?i)(?:[a-z]:[\\/]+users|/users|/home|/root(?=/))[\\/]+[^\\/\r\n"']+""")
private val urlCredentials = Regex("""(?i)(https?://)[^/\s@]+@""")

internal fun safeDesktopError(raw: String): String {
    val line = raw.take(4096)
    val safe = secretField.replace(line) { it.groupValues[1] + "•••" }
    return urlCredentials.replace(homePath.replace(tokenValue.replace(safe, "•••"), "~")) { it.groupValues[1] }
}
