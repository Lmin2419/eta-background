package io.github.mangi.eta.agent.remote

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 真插件和 Android 客户端仍使用原来的协议。仅用假 DSH 验证建立会话、发消息和追加任务。 */
class DesktopBridgeCompatibilityTest {
    @Test fun realPluginStillCarriesThePhoneSession() = runBlocking {
        val lib = File("../dsh-bridge/lib").canonicalFile
        val script = """
            import { startServer } from '${lib.resolve("server.js").toURI()}'
            import { Bridge } from '${lib.resolve("bridge.js").toURI()}'
            const logger = { info() {}, warn() {}, error() {} }
            const controller = {
                async create() { return {sessionId:'sample'} },
                async prompt({ sessionId, content, requestId }) {
                    if (sessionId !== 'sample' || content[0].text !== '你好-' + requestId) throw Error('mismatch')
                },
            }
            const bridge = new Bridge({controller, logger, version: 'test'})
            const server = await startServer({bridge, token:'test-token-0123456789', host:'127.0.0.1', port:0, logger})
            console.log(server.port)
        """.trimIndent()
        val process = ProcessBuilder("node", "--input-type=module", "-e", script)
            .redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val client = DesktopBridgeClient(OkHttpClient(), scope)
        try {
            val port = process.inputStream.bufferedReader().readLine().trim().toInt()
            client.start(DesktopBridgeConfig("http://127.0.0.1:$port", "test-token-0123456789"))
            assertTrue(client.awaitConnected(10_000))
            val session = client.call("sessions.create").jsonObject.string("sessionId")
            assertEquals("sample", session)
            for (id in listOf("first", "next")) {
                val response = client.call("sessions.prompt", mapOf(
                    "requestId" to JsonPrimitive(id), "sessionId" to JsonPrimitive(session),
                    "text" to JsonPrimitive("你好-$id"),
                )).jsonObject
                assertEquals(true, response.bool("accepted"))
                assertEquals(id, response.string("requestId"))
            }
        } finally {
            client.stop()
            scope.cancel()
            process.destroy()
        }
    }
}
