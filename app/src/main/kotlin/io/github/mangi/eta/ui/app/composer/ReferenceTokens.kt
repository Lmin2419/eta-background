package io.github.mangi.eta.ui.app.composer

import io.github.mangi.eta.agent.model.AgentComposerDirectivesCodec
import io.github.mangi.eta.agent.model.AgentFileReference
import io.github.mangi.eta.agent.model.AgentFileReferenceKind
import io.github.mangi.eta.ui.model.ComposerInlineToken
import io.github.mangi.eta.ui.model.ComposerItemPayload
import io.github.mangi.eta.ui.model.ComposerTriggerKind
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import org.json.JSONArray
import org.json.JSONObject

/** 引用元数据与普通文字分开。粘贴只插入普通文字，不解释任何伪造的标签或 JSON。 */
internal object ReferenceTokens {
    fun encode(tokens: List<ComposerInlineToken>): String {
        if (tokens.isEmpty()) return ""
        return JSONArray().apply {
            for (token in tokens) {
                val item = JSONObject().put("start", token.start).put("text", token.displayText)
                when (val value = token.payload) {
                    is ComposerItemPayload.ConversationRef -> item.put("chat", value.conversationId).put("name", value.title)
                    is ComposerItemPayload.FileRef -> item.put("file", value.absolutePath).put("name", value.displayName)
                    is ComposerItemPayload.MindVaultRef -> item.put("memory", value.slug).put("name", value.displayLabel)
                    is ComposerItemPayload.McpRef -> item.put("mcp", value.serverId).put("name", value.serverName).put("tool", value.toolName)
                    else -> continue
                }
                put(item)
            }
        }.toString()
    }

    fun decode(raw: String?): List<ComposerInlineToken> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                var end = 0
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    val name = item.getString("name")
                    val start = item.getInt("start")
                    val text = item.getString("text")
                    require(start >= end && text.isNotBlank() && start <= Int.MAX_VALUE - text.length)
                    end = start + text.length
                    val payload = when {
                        item.has("chat") -> ComposerItemPayload.ConversationRef(item.getString("chat"), name)
                        item.has("file") -> ComposerItemPayload.FileRef(name, item.getString("file"), false)
                        item.has("memory") -> ComposerItemPayload.MindVaultRef("brief", item.getString("memory"), name)
                        item.has("mcp") -> ComposerItemPayload.McpRef(item.getString("mcp"), name, item.optString("tool").ifEmpty { null })
                        else -> continue
                    }
                    add(ComposerInlineToken("ref-$i", start, end, text, ComposerTriggerKind.AT, payload = payload))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun files(tokens: List<ComposerInlineToken>) = tokens.mapNotNull { token ->
        (token.payload as? ComposerItemPayload.FileRef)?.let {
            AgentFileReference(it.displayName, it.absolutePath, AgentFileReferenceKind.File)
        }
    }

    fun withinLimit(tokens: List<ComposerInlineToken>): Boolean =
        tokens.size <= AgentComposerDirectivesCodec.MAX_CONTEXT_REFERENCES &&
            tokens.count { it.payload is ComposerItemPayload.ConversationRef } <= AgentComposerDirectivesCodec.MAX_CONVERSATION_REFERENCES

    fun withTypedIds(
        text: String, tokens: List<ComposerInlineToken>, summaries: List<ConversationSummaryUi>, self: String?,
    ): List<ComposerInlineToken> {
        val result = ComposerInlineTokenTracker.reconcile(tokens, text).toMutableList()
        if ('@' !in text && '＠' !in text) return result
        ComposerSubmissionResolver.extractDirectSessionReferences(text, summaries.associateBy { it.id }, self) { start, end, ref ->
            if (result.none { start < it.end && it.start < end }) {
                val label = text.substring(start, end)
                val payload = ComposerItemPayload.ConversationRef(ref.conversationId, ref.title.ifBlank { ref.conversationId })
                result += ComposerInlineToken("id-$start", start, end, label, ComposerTriggerKind.AT, payload = payload)
            }
        }
        return result.sortedBy { it.start }
    }

    fun shift(tokens: List<ComposerInlineToken>, delta: Int) =
        if (delta == 0) tokens else tokens.map { it.copy(start = it.start + delta, end = it.end + delta) }
}
