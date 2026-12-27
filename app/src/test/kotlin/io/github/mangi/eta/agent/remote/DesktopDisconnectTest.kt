package io.github.mangi.eta.agent.remote

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

/** 本机的真 WebSocket。请求发出之后丢回执，重连只能取状态，不能再发一次。 */
class DesktopDisconnectTest {
    @Test fun lostReplyIsNeverReplayedAndOuterCancellationIsPreserved() = runBlocking {
        val server = File("../dsh-bridge/lib/server.js").canonicalFile.toURI()
        val script = """
            import { startServer } from '$server'
            let received = 0
            const bridge = { attach(conn) {
              conn.on('message', line => {
                const {op,id} = JSON.parse(line)
                if (op === 'no-reply') return
                if (op === 'single') { received++; conn.close(1001, 'offline'); return }
                const data = op === 'hello' ? {protocol:1,host:'local',version:'test'} : received
                conn.sendText(JSON.stringify({id,t:'res',ok:true,data}))
              })
            }}
            console.log((await startServer({bridge, token:'example-test-only', host:'127.0.0.1', port:0,
                logger:{info(){},warn(){},error(){}}})).port)
        """.trimIndent()
        val process = ProcessBuilder("node", "--input-type=module", "-e", script)
            .redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val client = DesktopBridgeClient(OkHttpClient(), scope)
        try {
            val port = process.inputStream.bufferedReader().readLine().trim().toInt()
            client.start(DesktopBridgeConfig("http://127.0.0.1:$port", "example-test-only"))
            assertTrue(client.awaitConnected(10_000))
            val failure = runCatching { client.call("single") }.exceptionOrNull()
            assertEquals("offline", (failure as? DesktopBridgeException)?.code)
            assertFalse("退避期间必须撤销在线状态", client.state.value is DesktopBridgeClient.State.Connected)
            client.reconnectNow(false)
            assertTrue(client.awaitConnected(10_000))
            assertEquals("1", client.call("received").jsonPrimitive.content)
            assertNull(withTimeoutOrNull(250L) { client.call("no-reply", timeoutMs = 5_000L) })
            assertEquals("timeout", (runCatching { client.call("no-reply", timeoutMs = 120L) }
                .exceptionOrNull() as? DesktopBridgeException)?.code)
            assertTrue(client.isConnected)
            client.stop()
            assertEquals(DesktopBridgeClient.State.Idle, client.state.value)
            assertFalse(client.isConnected)
        } finally {
            client.stop()
            scope.cancel()
            process.destroy()
        }
    }
}
