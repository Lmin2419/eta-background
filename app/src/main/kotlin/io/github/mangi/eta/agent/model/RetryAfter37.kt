package io.github.mangi.eta.agent.model

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal object RetryAfter37 {
    const val LIMIT_MS = 60_000L
    fun millis(header: String?, now: Long = System.currentTimeMillis()): Long? {
        val value = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (value.all { it in '0'..'9' }) {
            return value.toLongOrNull()?.coerceAtMost(Long.MAX_VALUE / 1000)?.times(1000) ?: Long.MAX_VALUE
        }
        val date = runCatching { ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
            .getOrNull() ?: return null
        return (date - now).coerceAtLeast(0)
    }
}
