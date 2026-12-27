package io.github.mangi.eta.agent.model

import io.github.mangi.eta.R
import io.github.mangi.eta.core.AppStrings

/** Only classified model failures enter this catalogue. Never copy a response body into history. */
internal enum class ModelIssue37(val textId: Int, private val fallback: String, val configure: Boolean = false) {
    Network(R.string.conversation_recovery_network, "连接中断，请检查网络后重试。"),
    Key(R.string.conversation_recovery_key, "认证失败，请更新服务商密钥或登录。", true),
    Balance(R.string.conversation_recovery_balance, "服务商额度不足，请检查余额或换模型。", true),
    Permission(R.string.conversation_recovery_permission, "服务商拒绝访问，请检查模型权限。", true),
    Busy(R.string.conversation_recovery_busy, "请求太频繁，请稍后重试。"),
    Missing(R.string.conversation_recovery_missing, "找不到模型或接口，请检查配置。", true),
    Payload(R.string.conversation_recovery_payload, "请求过大，请缩小图片或减少附件。"),
    Context(R.string.conversation_recovery_context, "对话过长，请压缩上下文或新建对话。"),
    Outage(R.string.conversation_recovery_outage, "服务商暂时不可用，请稍后重试。"),
    Frame(R.string.conversation_recovery_bad_frame, "服务返回的数据不完整，请检查模型接口再重试。");

    fun title() = AppStrings.get(textId, fallback)

    companion object {
        fun classify(failure: AgentModelFailure): ModelIssue37? = when (failure.code) {
            "MODEL_CONNECTION_FAILED", "MODEL_TIMEOUT" -> Network
            "HTTP_401", "OAUTH_UNAUTHORIZED", "PROVIDER_AUTH_FAILED" -> Key
            "HTTP_402" -> Balance
            "HTTP_403" -> Permission
            "HTTP_404" -> Missing
            "HTTP_413" -> Payload
            "CONTEXT_OVERFLOW" -> Context
            "HTTP_429" -> Busy
            "STREAM_INCOMPLETE", "INVALID_PROVIDER_FRAME" -> Frame
            "HTTP_408" -> Outage
            else -> if (failure.code.startsWith("HTTP_5")) Outage else null
        }

        private val secret = Regex("""(?i)\b(?:bearer\s+[^\s,;]+|(?:authorization|(?:x-)?api[-_]?key|token|password|cookie)["']?\s*[:=].*|sk-[\w-]+|AIza[\w-]+|eyJ[\w.-]+)""")
        fun safe(text: String) = secret.replace(text, "•••").take(1024)

        fun diagnostic(text: String): String? = text.trim()
            .takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }
            ?.let { safe(io.github.mangi.eta.agent.remote.safeDesktopError(it)) }

        fun describe(failure: AgentModelFailure): String {
            val cause = failure.cause as? AgentModelFailure
            val issue = if (failure.billing || cause?.billing == true) Balance else classify(failure)
            val message = safe(failure.message.orEmpty())
            if (issue == null) return message
            return listOf(issue.title(), message).distinct().joinToString("\n")
        }

        fun fromNotice(text: String) = entries.firstOrNull { text.lineSequence().first() == it.title() }
    }
}
