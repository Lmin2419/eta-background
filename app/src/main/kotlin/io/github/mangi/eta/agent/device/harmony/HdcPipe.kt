package io.github.mangi.eta.agent.device.harmony

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

/** 到手机调试服务的一条字节流：直接连，或者请电脑转接。 */
internal interface HdcPipe : Closeable {
    val input: InputStream
    val output: OutputStream

    /** 读多久没动静就抛 [SocketTimeoutException]；0 是一直等。 */
    var readTimeoutMs: Int
}

/** 直接连。 */
internal class DirectPipe(host: String, port: Int, connectTimeoutMs: Int) : HdcPipe {
    private val socket = Socket()

    init {
        try {
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
        } catch (error: Exception) {
            runCatching { socket.close() }
            throw error
        }
    }

    override val input: InputStream = socket.getInputStream()
    override val output: OutputStream = socket.getOutputStream()
    override var readTimeoutMs: Int by socket::soTimeout
    override fun close() = runCatching { socket.close() }.let { }
}

/** 电脑没转接成。[status] 是电脑（或中转服务器）给的状态码，0 是根本没连上电脑。 */
internal class RelayException(val status: Int, message: String) : IOException(message)

/**
 * 请电脑转接：卓易通把应用关在单独的网络里，连不到手机自己的调试端口；同一个 Wi-Fi 下的电脑连得到。
 * 走的是电脑插件（dsh-bridge 1.1.3 起）的 `/v1/hdc`，只搬字节：登录用的钥匙和手机上的「是否信任」仍在 PANG 和手机之间。
 *
 * [target] 是「IP」或「IP:端口」；没写端口时由电脑去问手机，问到的在 [port] 里。
 */
internal class RelayPipe(http: OkHttpClient, url: String, token: String, target: String) : HdcPipe {
    private val received = LinkedBlockingQueue<ByteArray>()
    private val opened = CountDownLatch(1)
    @Volatile private var failure: IOException? = null
    @Volatile private var ended = false

    /** 电脑实际连上的端口。 */
    @Volatile var port: Int? = null
        private set
    override var readTimeoutMs = 0

    private val socket: WebSocket = http.newBuilder().readTimeout(0, TimeUnit.MILLISECONDS).build().newWebSocket(
        Request.Builder().url(url + "?to=" + URLEncoder.encode(target, "UTF-8")).header("Authorization", "Bearer $token").build(),
        object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                port = response.header("X-Hdc-Port")?.toIntOrNull()
                opened.countDown()
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) { received.put(bytes.toByteArray()) }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                end(null)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
                end(RelayException(response?.code ?: 0, response?.message?.ifBlank { null } ?: t.message ?: t.javaClass.simpleName))
        })

    init {
        if (!opened.await(OPEN_TIMEOUT_MS, TimeUnit.MILLISECONDS)) { socket.cancel(); throw RelayException(0, "timed out") }
        failure?.let { throw it }
    }

    private fun end(error: IOException?) {
        if (failure == null) failure = error
        ended = true
        received.put(END)
        opened.countDown()
    }

    override val input: InputStream = object : InputStream() {
        private var chunk = END
        private var at = 0

        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xff }

        override fun read(target: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            while (at >= chunk.size) {
                if (ended && received.isEmpty()) return -1
                chunk = (if (readTimeoutMs > 0) received.poll(readTimeoutMs.toLong(), TimeUnit.MILLISECONDS) else received.take())
                    ?: run { chunk = END; at = 0; throw SocketTimeoutException("hdc relay read timed out") }
                at = 0
                if (chunk.isEmpty() && ended) { received.put(END); return -1 }
            }
            val size = minOf(length, chunk.size - at)
            chunk.copyInto(target, offset, at, at + size)
            at += size
            return size
        }

        override fun available(): Int = chunk.size - at
    }

    override val output: OutputStream = object : OutputStream() {
        override fun write(value: Int) = write(byteArrayOf(value.toByte()), 0, 1)
        override fun write(source: ByteArray, offset: Int, length: Int) {
            if (ended || !socket.send(source.toByteString(offset, length))) throw failure ?: IOException("hdc relay closed")
        }
    }

    override fun close() { if (!socket.close(1000, null)) socket.cancel() }

    private companion object {
        val END = ByteArray(0)
        const val OPEN_TIMEOUT_MS = 15_000L
    }
}
