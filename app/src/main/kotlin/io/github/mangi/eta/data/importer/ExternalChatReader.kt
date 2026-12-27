package io.github.mangi.eta.data.importer

import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.util.concurrent.CancellationException
import java.util.zip.ZipException
import kotlinx.serialization.SerializationException
import io.github.mangi.eta.core.compat.readAtMost
import java.io.FilterInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.io.Reader
import java.nio.charset.CodingErrorAction
import java.time.Instant
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Text-only local decoding. No path extraction, external URL loading, or tool execution. */
internal object ExternalChatReader {
    enum class Source { CHATGPT, CLAUDE }
    data class Message(val role: String, val text: String)
    data class Chat(val source: Source, val id: String, val title: String, val createdAt: Long?, val updatedAt: Long?, val messages: List<Message>)
    enum class Problem { UNKNOWN_FORMAT, INVALID, LIMIT, UNSAFE_PATH, DUPLICATE_ENTRY }
    enum class FailureKind { ZIP, ENCODING, JSON, IO, OTHER }
    class Rejected(val problem: Problem, val failureKind: FailureKind? = null) : IllegalArgumentException(problem.name)

    /** Keep only a bounded category: never attach an exception that may contain file paths or text. */
    fun invalid(failure: Exception): Rejected = Rejected(Problem.INVALID, when (failure) {
        is ZipException -> FailureKind.ZIP
        is CharacterCodingException -> FailureKind.ENCODING
        is SerializationException -> FailureKind.JSON
        is IOException -> FailureKind.IO
        else -> FailureKind.OTHER
    })

    internal data class Limits(
        val bytes: Long = 512L * 1024 * 1024,
        val recordChars: Int = 4 * 1024 * 1024,
        val depth: Int = 48,
        val chats: Int = 20_000,
        val messages: Int = 10_000,
        val textChars: Int = 512 * 1024,
        val entries: Int = 20_000,
    )

    private fun reject(problem: Problem): Nothing = throw Rejected(problem)

    /** 一段对话太长或结构不对只跳过它自己；一段都读不出来才算整个文件失败。返回跳过了几段。 */
    fun read(input: InputStream, limits: Limits = Limits(), check: () -> Unit = {}, emit: (Chat) -> Unit): Int {
        var skipped = 0
        var firstProblem: Problem? = null
        fun skip(problem: Problem) {
            skipped++
            if (firstProblem == null) firstProblem = problem
        }
        try {
            val source = PushbackInputStream(Bounded(input, limits.bytes, check), 4)
            val signature = source.readAtMost(4)
            source.unread(signature)
            var count = 0
            var recognized = false
            val seen = HashSet<Pair<Source, String>>()
            fun consume(stream: InputStream) {
                val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                val reader = InputStreamReader(stream, decoder).buffered()
                records(reader, limits, check) { record ->
                    check()
                    if (++count > limits.chats) reject(Problem.LIMIT)
                    if (record == null) {
                        skip(Problem.LIMIT)
                        return@records
                    }
                    val chat = try {
                        decode(record, limits, check)
                    } catch (failure: Rejected) {
                        skip(failure.problem)
                        return@records
                    }
                    recognized = true
                    if (seen.add(chat.source to chat.id)) emit(chat)
                }
            }
            if (signature.size == 4 && signature[0] == 80.toByte() && signature[1] == 75.toByte()) {
                ZipInputStream(source).use { zip ->
                    val names = HashSet<String>()
                    // Shared budget counts all inflated bytes, including ignored entries.
                    val inflated = Bounded(zip, limits.bytes, check)
                    val buffer = ByteArray(8192)
                    var matched = false
                    while (true) {
                        check()
                        val entry = zip.nextEntry ?: break
                        val name = entry.name
                        if (name.length > 1024 || name.startsWith('/') || name.contains('\\') ||
                            name.contains(':') || name.any { it.code < 32 } ||
                            name.trimEnd('/').split('/').any { it.isEmpty() || it == "." || it == ".." })
                            reject(Problem.UNSAFE_PATH)
                        if (!names.add(name)) reject(Problem.DUPLICATE_ENTRY)
                        if (names.size > limits.entries) reject(Problem.LIMIT)
                        if (!entry.isDirectory && Regex("conversations(?:[-_][0-9]+)?\\.json").matches(name.substringAfterLast('/'))) {
                            matched = true
                            consume(inflated)
                        }
                        while (inflated.read(buffer) >= 0) check()
                        zip.closeEntry()
                    }
                    if (!matched) reject(Problem.UNKNOWN_FORMAT)
                }
            } else {
                consume(source)
            }
            if (!recognized) reject(firstProblem ?: Problem.UNKNOWN_FORMAT)
        } catch (failure: Rejected) {
            throw failure
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            // Do not expose file content, member names, or parser excerpts in logs/errors.
            throw invalid(failure)
        }
        return skipped
    }

    /** Frame one object at a time before the JSON parser allocates it; an oversized one is walked past and emitted as null. */
    private fun records(reader: Reader, limits: Limits, check: () -> Unit, emit: (JsonObject?) -> Unit) {
        fun nextNonSpace(): Int {
            while (true) {
                check()
                val c = reader.read()
                if (c < 0 || c.toChar() !in " \t\r\n") return c
            }
        }
        if (nextNonSpace() != '['.code) reject(Problem.UNKNOWN_FORMAT)
        var next = nextNonSpace()
        if (next != ']'.code) {
            while (true) {
                if (next != '{'.code) reject(Problem.INVALID)
                val record = StringBuilder("{")
                val stack = ArrayDeque<Char>()
                stack.addLast('}')
                var quoted = false
                var escaped = false
                var oversized = false
                while (stack.isNotEmpty()) {
                    check()
                    val value = reader.read()
                    if (value < 0) reject(Problem.INVALID)
                    if (!oversized && record.length >= limits.recordChars) {
                        oversized = true
                        record.setLength(0)
                        record.trimToSize()
                    }
                    val c = value.toChar()
                    if (!oversized) record.append(c)
                    if (quoted) {
                        if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') quoted = false
                    } else when(c) {
                        '"' -> quoted = true
                        '{' -> stack.addLast('}')
                        '[' -> stack.addLast(']')
                        '}', ']' -> if (stack.removeLast() != c) reject(Problem.INVALID)
                    }
                    if (stack.size > limits.depth) oversized = true
                    if (stack.size > 4096) reject(Problem.LIMIT)
                }
                if (oversized) emit(null) else emit(Json.parseToJsonElement(record.toString()) as? JsonObject ?: reject(Problem.INVALID))
                when (nextNonSpace()) {
                    ']'.code -> break
                    ','.code -> next = nextNonSpace()
                    else -> reject(Problem.INVALID)
                }
            }
        }
        if (nextNonSpace() != -1) reject(Problem.INVALID)
    }

    private fun decode(obj: JsonObject, limits: Limits, check: () -> Unit): Chat {
        fun JsonObject.obj(key: String) = this[key] as? JsonObject
        fun JsonObject.array(key: String) = this[key] as? JsonArray
        fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        fun JsonObject.seconds(key: String): Long? = (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it in 0.0..253402300799.0 }?.times(1000)?.toLong()
        fun JsonObject.date(key: String): Long? = str(key)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
        fun checkedText(text: String): String = text.also { if (it.length > limits.textChars) reject(Problem.LIMIT) }
        val messages = ArrayList<Message>()
        fun add(role: String?, text: String?) {
            if (role !in setOf("user", "assistant") || text.isNullOrBlank()) return
            if (messages.size >= limits.messages) reject(Problem.LIMIT)
            messages.add(Message(requireNotNull(role), checkedText(text)))
        }
        val mapping = obj.obj("mapping")
        val claude = obj.array("chat_messages")
        val chat = when {
            mapping != null && claude == null -> {
                val chain = ArrayList<JsonObject>()
                val traversed = HashSet<String>()
                var nodeId: String? = obj.str("current_node") ?: reject(Problem.INVALID)
                while (nodeId != null) {
                    check()
                    if (!traversed.add(nodeId)) reject(Problem.INVALID)
                    if (traversed.size > limits.messages) reject(Problem.LIMIT)
                    val node = mapping[nodeId] as? JsonObject ?: reject(Problem.INVALID)
                    node.obj("message")?.let(chain::add)
                    nodeId = node.str("parent")
                }
                for (message in chain.asReversed()) {
                    check()
                    val content = message.obj("content") ?: continue
                    if (content.str("content_type") !in setOf("text", "multimodal_text")) continue
                    val parts = content.array("parts") ?: continue
                    val text = parts.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }.joinToString("\n")
                    add(message.obj("author")?.str("role"), text)
                }
                Chat(Source.CHATGPT, obj.str("id") ?: obj.str("conversation_id") ?: reject(Problem.INVALID),
                    obj.str("title").orEmpty(), obj.seconds("create_time"), obj.seconds("update_time"), messages)
            }
            claude != null && mapping == null -> {
                if (claude.size > limits.messages) reject(Problem.LIMIT)
                for (value in claude) {
                    check()
                    val message = value as? JsonObject ?: reject(Problem.INVALID)
                    val blocks = message.array("content")?.mapNotNull {
                        (it as? JsonObject)?.takeIf { block -> block.str("type") == "text" }?.str("text")
                    }.orEmpty()
                    val text = if (blocks.isEmpty()) message.str("text") else blocks.joinToString("\n")
                    val role = when(message.str("sender")) { "human" -> "user"; "assistant" -> "assistant"; else -> null }
                    add(role, text)
                }
                Chat(Source.CLAUDE, obj.str("uuid") ?: reject(Problem.INVALID),
                    obj.str("name").orEmpty(), obj.date("created_at"), obj.date("updated_at"), messages)
            }
            else -> reject(Problem.UNKNOWN_FORMAT)
        }
        if (chat.id.isBlank() || chat.id.length > 256 || chat.title.length > 1024) reject(Problem.LIMIT)
        return chat
    }

    private class Bounded(input: InputStream, private val limit: Long, private val check: () -> Unit) : FilterInputStream(input) {
        private var size = 0L
        private fun account(count: Int): Int {
            if (count > 0) {
                size += count
                if (size > limit) reject(Problem.LIMIT)
            }
            return count
        }
        override fun read(): Int {
            check()
            return super.read().also { if (it >= 0) account(1) }
        }
        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            check()
            return account(super.read(bytes, offset, length))
        }
    }
}
