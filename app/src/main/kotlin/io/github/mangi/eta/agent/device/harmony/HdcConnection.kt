package io.github.mangi.eta.agent.device.harmony

import io.github.mangi.eta.agent.device.harmony.HdcProtocol.Frame
import io.github.mangi.eta.agent.device.harmony.HdcProtocol.Handshake
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom

/** 一条命令的结果。[exitCode] 为 null：没拿到退出码（连接断了或对面没回），动作可能已经做了。 */
internal class HdcOutput(val exitCode: Int?, val bytes: ByteArray) {
    val text: String get() = bytes.decodeToString().trim()
}

/** 手机不让连。[message] 是手机自己说的原因。 */
internal class HdcDeniedException(message: String) : IOException(message)

/** 和本机 hdc 服务的一条连接：握手、等用户在手机上点「信任」、逐条跑命令。一次只跑一条。 */
internal class HdcConnection private constructor(private val socket: Socket) : Closeable {
    private val input = DataInputStream(BufferedInputStream(socket.getInputStream(), 64 * 1024))
    private val output = socket.getOutputStream()
    private var nextChannel = SecureRandom().nextInt(0x3fffffff) + 1

    /** 这条连接还能不能用；命令超时或断开以后就不能了，要重新连。 */
    @Volatile var usable = false
        private set

    private fun handshake(address: String, key: HdcKey, legacy: Boolean, trustTimeoutMs: Int, onTrustNeeded: () -> Unit) {
        val session = SecureRandom().nextInt(0x7ffffffe) + 1
        fun reply(authType: Int, body: ByteArray) = HdcProtocol.write(output, Frame(0, HdcProtocol.CMD_HANDSHAKE,
            Handshake(authType = authType, sessionId = session, connectKey = address, body = body).encode()))
        socket.soTimeout = HANDSHAKE_TIMEOUT_MS
        reply(HdcProtocol.AUTH_NONE, if (legacy) ByteArray(0) else HdcProtocol.tlv(HdcProtocol.TAG_AUTH_TYPE to HdcProtocol.AUTH_TYPE_PSS))
        var pss = false
        while (true) {
            val frame = HdcProtocol.read(input)
            if (frame.command == HdcProtocol.CMD_CHANNEL_CLOSE) { acknowledgeClose(frame); continue }
            if (frame.command != HdcProtocol.CMD_HANDSHAKE) continue
            val step = Handshake.decode(frame.payload)
            if (step.banner != HdcProtocol.BANNER) throw IOException("unexpected hdc banner")
            when (step.authType) {
                HdcProtocol.AUTH_PUBLIC_KEY -> {
                    pss = !legacy && HdcProtocol.parseTlv(step.body)?.get(HdcProtocol.TAG_AUTH_TYPE) == HdcProtocol.AUTH_TYPE_PSS
                    reply(HdcProtocol.AUTH_PUBLIC_KEY, (HOST_NAME + HdcProtocol.KEY_SEPARATOR + key.publicPem).toByteArray())
                    // 第一次连：手机弹出「是否信任」，要等人点。信任过的马上就回。
                    socket.soTimeout = TRUST_QUIET_MS
                    awaitTrust(trustTimeoutMs, onTrustNeeded)
                }
                HdcProtocol.AUTH_SIGNATURE -> {
                    socket.soTimeout = HANDSHAKE_TIMEOUT_MS
                    reply(HdcProtocol.AUTH_SIGNATURE, key.sign(step.body, pss))
                }
                HdcProtocol.AUTH_OK, HdcProtocol.AUTH_FAIL -> {
                    val said = HdcProtocol.parseTlv(step.body)?.values?.joinToString("\n") ?: step.body.decodeToString()
                    when {
                        // 「请在手机上确认」：还没完，接着等用户点。
                        WAITING_CODE in said -> { onTrustNeeded(); socket.soTimeout = trustTimeoutMs }
                        ERROR_CODE.containsMatchIn(said) || "UNAUTH" in said || step.authType == HdcProtocol.AUTH_FAIL ->
                            throw HdcDeniedException(said.lineSequence().firstOrNull { ERROR_CODE.containsMatchIn(it) } ?: said.take(200))
                        else -> { usable = true; return }
                    }
                }
                else -> throw HdcDeniedException("unsupported auth type ${step.authType}")
            }
        }
    }

    /** 等第一个字节：两秒还没动静就是手机在等人点「信任」，叫一声界面，再接着等到 [timeoutMs]。 */
    private fun awaitTrust(timeoutMs: Int, onTrustNeeded: () -> Unit) {
        input.mark(1)
        try {
            if (input.read() < 0) throw IOException("closed while waiting for trust")
            input.reset()
        } catch (_: SocketTimeoutException) {
            onTrustNeeded()
            socket.soTimeout = timeoutMs
        }
    }

    /** 跑一条命令，等它结束。标准错误并进输出里。 */
    @Synchronized
    fun run(command: String, timeoutMs: Int): HdcOutput {
        if (!usable) throw IOException("hdc connection is closed")
        val channel = nextChannel.also { nextChannel = if (it >= 0x7ffffff0) 1 else it + 1 }
        val collected = ByteArrayOutputStream()
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        try {
            // 手机不把退出码发回来，自己在最后印一行。
            HdcProtocol.write(output, Frame(channel, HdcProtocol.CMD_EXECUTE, "( $command ) 2>&1; echo \"$EXIT_MARK$?\"".toByteArray()))
            while (true) {
                val left = (deadline - System.nanoTime()) / 1_000_000L
                if (left <= 0) throw SocketTimeoutException("hdc command timed out")
                socket.soTimeout = left.toInt().coerceAtLeast(1)
                val frame = HdcProtocol.read(input)
                if (frame.command == HdcProtocol.CMD_CHANNEL_CLOSE) acknowledgeClose(frame)
                if (frame.channel != channel) continue
                when (frame.command) {
                    HdcProtocol.CMD_ECHO_RAW -> collected.write(frame.payload)
                    // 第一个字节是级别，后面是文字：手机拒绝执行时用它说原因。
                    HdcProtocol.CMD_ECHO -> if (frame.payload.size > 1) collected.write(frame.payload, 1, frame.payload.size - 1)
                    HdcProtocol.CMD_CHANNEL_CLOSE -> return result(collected.toByteArray())
                }
                if (collected.size() > MAX_OUTPUT) throw IOException("hdc output too large")
            }
        } catch (error: IOException) {
            close()
            if (error is SocketTimeoutException) return HdcOutput(null, collected.toByteArray())
            throw error
        }
    }

    /** 手机关掉一条通道时带一个计数，减一还给它，减到零为止。 */
    private fun acknowledgeClose(frame: Frame) {
        val count = frame.payload.firstOrNull()?.toInt() ?: 0
        if (count > 0) HdcProtocol.write(output, Frame(frame.channel, HdcProtocol.CMD_CHANNEL_CLOSE, byteArrayOf((count - 1).toByte())))
    }

    override fun close() {
        usable = false
        runCatching { socket.close() }
    }

    companion object {
        /** 手机弹「是否信任此设备」时显示的名字。 */
        private const val HOST_NAME = "PANG"
        private const val EXIT_MARK = "PANG_EXIT:"
        private const val WAITING_CODE = "E000002"
        private val ERROR_CODE = Regex("\\[E\\d{6}]")
        private const val CONNECT_TIMEOUT_MS = 2_500
        private const val HANDSHAKE_TIMEOUT_MS = 8_000
        private const val TRUST_QUIET_MS = 2_000
        private const val MAX_OUTPUT = 48 * 1024 * 1024

        internal fun result(raw: ByteArray): HdcOutput {
            val mark = EXIT_MARK.toByteArray()
            for (start in raw.size - mark.size downTo 0) {
                if (mark.indices.all { raw[start + it] == mark[it] }) return HdcOutput(
                    raw.decodeToString(start + mark.size, raw.size).trim().toIntOrNull(), raw.copyOf(start))
            }
            return HdcOutput(null, raw)
        }

        /**
         * 连上并完成授权。[trustTimeoutMs] 是等人在手机上点「信任」的时间。
         * 先用新的签名办法；手机说签名不对时换老办法再来一次。
         */
        fun open(host: String, port: Int, key: HdcKey, trustTimeoutMs: Int, onTrustNeeded: () -> Unit = {}): HdcConnection {
            fun attempt(legacy: Boolean): HdcConnection {
                val socket = Socket()
                try {
                    socket.tcpNoDelay = true
                    socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
                    return HdcConnection(socket).apply { handshake("$host:$port", key, legacy, trustTimeoutMs, onTrustNeeded) }
                } catch (error: Exception) {
                    runCatching { socket.close() }
                    throw error
                }
            }
            return try { attempt(legacy = false) } catch (denied: HdcDeniedException) {
                if ("E000010" !in denied.message.orEmpty()) throw denied
                attempt(legacy = true)
            }
        }
    }
}
