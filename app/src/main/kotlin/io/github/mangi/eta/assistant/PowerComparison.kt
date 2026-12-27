package io.github.mangi.eta.assistant

import android.content.Context
import android.provider.Settings

internal data class PowerComparison(
    val entries: Map<String, String>,
    val unavailable: Set<String> = emptySet(),
) {
    fun changes(other: PowerComparison): List<String> = (entries.keys + other.entries.keys).sorted().mapNotNull { name ->
        if (name.substringBefore('.') in unavailable + other.unavailable) return@mapNotNull null
        val before = entries[name]
        val after = other.entries[name]
        if (!isRelevant(name.substringAfter('.')) || before == after) return@mapNotNull null
        // Sharing never includes component names, private values, account names or identifiers.
        fun display(value: String?) = when (value) {
            null -> "∅"
            "0", "1", "5", "true", "false" -> value
            else -> "…"
        }
        if (display(before) == display(after)) name else "$name   ${display(before)} → ${display(after)}"
    }

    companion object {
        private val words = listOf("power", "assist", "voice", "key", "jovi")
        private val plainName = Regex("[a-zA-Z_][a-zA-Z0-9_]{0,95}")
        private val sensitive = Regex("token|password|secret|account|private|credential|api_key|ssid|android_id|\\d{6}", RegexOption.IGNORE_CASE)
        fun isRelevant(key: String): Boolean = plainName.matches(key) && !sensitive.containsMatchIn(key) &&
            words.any { key.contains(it, ignoreCase = true) }

        /** Read-only SettingsProvider query. Never escalate if the provider restricts listing. */
        fun read(context: Context): PowerComparison {
            val unavailable = mutableSetOf<String>()
            val snapshot = mutableMapOf<String, String>()
            val sources = mapOf("global" to Settings.Global.CONTENT_URI, "system" to Settings.System.CONTENT_URI,
                "secure" to Settings.Secure.CONTENT_URI)
            for ((source, uri) in sources) {
                val success = runCatching {
                    val resolver = context.contentResolver
                    resolver.query(uri, arrayOf("name"), null, null, null)?.use { rows ->
                        while (rows.moveToNext()) {
                            val name = rows.getString(0)?.takeIf(::isRelevant) ?: continue
                            val value = runCatching {
                                when (source) {
                                    "global" -> Settings.Global.getString(resolver, name)
                                    "secure" -> Settings.Secure.getString(resolver, name)
                                    else -> Settings.System.getString(resolver, name)
                                }
                            }.getOrNull() ?: continue
                            snapshot["$source.$name"] = value
                        }
                    } != null
                }.getOrDefault(false)
                if (!success || snapshot.none { it.key.startsWith("$source.") }) unavailable.add(source)
            }
            return PowerComparison(snapshot, unavailable)
        }
    }
}
