package io.github.mangi.eta.data.importer

import java.io.ByteArrayOutputStream
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ExternalChatReaderTest {
    private val chatgpt = """{"title":"Synthetic","id":"same-id","create_time":1000,"update_time":1001,"current_node":"b","mapping":{
       "root":{"parent":null,"message":null},
       "a":{"parent":"root","message":{"author":{"role":"user"},"content":{"content_type":"text","parts":["hello"]}}},
       "old":{"parent":"a","message":{"author":{"role":"assistant"},"content":{"content_type":"text","parts":["wrong branch"]}}},
       "b":{"parent":"a","message":{"author":{"role":"assistant"},"content":{"content_type":"text","parts":["code","line"]}}}
    }}"""
    private val claude = """{"uuid":"same-id","name":"Synthetic","created_at":"2024-01-01T00:00:00Z","chat_messages":[
       {"sender":"human","content":[{"type":"text","text":"text only"},{"type":"image","url":"https://example.invalid"}]},
       {"sender":"assistant","text":"response"},
       {"sender":"tool","text":"not imported"}]}"""

    private fun read(bytes: ByteArray, limits: ExternalChatReader.Limits = ExternalChatReader.Limits()) =
        buildList { ExternalChatReader.read(bytes.inputStream(), limits) { add(it) } }

    private fun zip(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { output ->
            for ((name, body) in entries) {
                output.putNextEntry(ZipEntry(name))
                output.write(body.toByteArray())
                output.closeEntry()
            }
        }
    }.toByteArray()

    private fun rejected(problem: ExternalChatReader.Problem, run: () -> Unit) {
        try { run(); fail("Expected rejection") }
        catch (failure: ExternalChatReader.Rejected) { assertEquals(problem, failure.problem) }
    }

    @Test fun currentBranchAndPlainTextOnly() {
        val results = read("[$chatgpt,$claude]".toByteArray())
        assertEquals(listOf("hello", "code\nline"), results[0].messages.map { it.text })
        assertEquals(1_000_000L, results[0].createdAt)
        assertEquals(listOf("text only", "response"), results[1].messages.map { it.text })
        assertEquals(listOf("user", "assistant"), results[1].messages.map { it.role })
    }

    @Test fun zipShardsDeduplicateBySourceAndIdNotTitle() {
        val results = read(zip("conversations.json" to "[$chatgpt]", "conversations-1.json" to "[$chatgpt,$claude]"))
        assertEquals(2, results.size)
        assertEquals(results[0].id, results[1].id)
        assertTrue(results[0].source != results[1].source)
    }

    @Test fun rejectsEmptyUnknownAndTruncated() {
        for (raw in listOf("", "[]", "[{}]")) rejected(ExternalChatReader.Problem.UNKNOWN_FORMAT) { read(raw.toByteArray()) }
        rejected(ExternalChatReader.Problem.INVALID) { read("[$chatgpt,".toByteArray()) }
        rejected(ExternalChatReader.Problem.INVALID) { read("[$chatgpt] trailing".toByteArray()) }
    }

    @Test fun rejectsCyclesAndBrokenBranches() {
        rejected(ExternalChatReader.Problem.INVALID) { read("[${chatgpt.replace("\"current_node\":\"b\"", "\"current_node\":\"missing\"")}]".toByteArray()) }
        rejected(ExternalChatReader.Problem.INVALID) { read("[${chatgpt.replace("\"root\":{\"parent\":null", "\"root\":{\"parent\":\"b\"")}]".toByteArray()) }
    }

    /** 一段坏的、一段太长的，不能连累整个文件。 */
    @Test fun skipsOnlyTheChatsThatCannotBeRead() {
        val broken = chatgpt.replace("\"current_node\":\"b\"", "\"current_node\":null").replace("same-id", "broken")
        val long = claude.replace("same-id", "long").replace("response", "x".repeat(4000))
        val seen = mutableListOf<String>()
        val skipped = ExternalChatReader.read("[$broken,$long,$claude,{\"other\":1}]".byteInputStream(),
            ExternalChatReader.Limits(recordChars = 2000)) { seen += "${it.source}:${it.id}" }
        assertEquals(listOf("CLAUDE:same-id"), seen)
        assertEquals(3, skipped)
    }

    @Test fun rejectsUnsafePathEvenWhenNotAConversation() {
        rejected(ExternalChatReader.Problem.UNSAFE_PATH) { read(zip("conversations.json" to "[$claude]", "../ignored" to "text")) }
    }

    @Test fun rejectsBoundsBeforeUnboundedMaterialization() {
        val base = ExternalChatReader.Limits()
        val input = "[$chatgpt]".toByteArray()
        rejected(ExternalChatReader.Problem.LIMIT) { read(input, base.copy(recordChars = 50)) }
        rejected(ExternalChatReader.Problem.LIMIT) { read(input, base.copy(depth = 3)) }
        rejected(ExternalChatReader.Problem.LIMIT) { read(input, base.copy(bytes = 50)) }
        rejected(ExternalChatReader.Problem.LIMIT) { read(input, base.copy(textChars = 3)) }
        rejected(ExternalChatReader.Problem.LIMIT) { read("[$chatgpt,$claude]".toByteArray(), base.copy(chats = 1)) }
        rejected(ExternalChatReader.Problem.LIMIT) { read(zip("ignored" to "x".repeat(8192), "conversations.json" to "[$claude]"), base.copy(bytes = 4096)) }
    }

    @Test fun failureCategoryDoesNotRetainPrivateInputException() {
        val input = object : java.io.InputStream() {
            override fun read(): Int = throw java.io.IOException("/fixture/private-text")
        }
        try {
            ExternalChatReader.read(input) { fail("No record expected") }
            fail("Expected rejection")
        } catch (failure: ExternalChatReader.Rejected) {
            assertEquals(ExternalChatReader.Problem.INVALID, failure.problem)
            assertEquals(ExternalChatReader.FailureKind.IO, failure.failureKind)
            assertEquals("INVALID", failure.message)
            assertEquals(null, failure.cause)
            assertTrue(!failure.stackTraceToString().contains("/fixture/private-text"))
        }
    }

    @Test fun honorsCancellationDuringScan() {
        var checks = 0
        try {
            ExternalChatReader.read("[$chatgpt]".byteInputStream(), check = {
                if (++checks == 50) throw CancellationException()
            }) { fail("No records should be emitted") }
            fail("Cancellation expected")
        } catch (_: CancellationException) { assertEquals(50, checks) }
    }
}
