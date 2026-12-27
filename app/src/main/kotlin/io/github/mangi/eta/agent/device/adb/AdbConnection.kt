package io.github.mangi.eta.agent.device.adb

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import javax.net.ssl.SSLSocket

/** 无线调试连接失败的原因，界面按它给提示。 */
internal class AdbException(val kind: Kind, message: String, cause: Throwable? = null) : IOException(message, cause) {
    enum class Kind {
        /** 端口没开：无线调试关了或端口变了。 */
        UNREACHABLE,
        /** 手机不认这把钥匙：还没配对或被撤销了。 */
        NOT_PAIRED,
        PROTOCOL,
        TIMEOUT,
    }
}

/**
 * 配对之后的 ADB 连接（`_adb-tls-connect._tcp`），只实现跑 shell 命令要用的那一小块：
 * CNXN → 手机回 STLS → 我们回 STLS → TLS 1.3（手机按证书公钥认人）→ 手机回 CNXN → OPEN `shell,v2,raw:` 收输出和退出码。
 * 命令以 shell 身份（uid 2000）运行，和 Shizuku 不带 Root 时一样。
 */
internal class AdbConnection private constructor(
    private val raw: Socket,
    private val tls: SSLSocket,
    val deviceBanner: String,
) : Closeable {
    private val input = DataInputStream(tls.inputStream.buffered())
    private val output: OutputStream = tls.outputStream
    private var nextLocalId = 1

    data class ShellResult(val exitCode: Int, val stdout: String, val stderr: String)

    /**
     * 跑一条 shell 命令。[stdin] 不为空时把它当标准输入写给命令，写完关掉标准输入
     * （31.1d：引擎文件和令牌走这里，不进命令行、不落在别的 App 能读的地方）。
     */
    fun shell(command: String, timeoutMs: Int = 15_000, stdin: ByteArray? = null): ShellResult =
        runShell(command, timeoutMs, stdin, null)

    fun screencap(): ByteArray? {
        val png = ByteArrayOutputStream()
        val result = runShell("screencap -p", 8_000, null, png)
        return if (result.exitCode == 0 && png.size() > 0) png.toByteArray() else null
    }

    @Synchronized
    private fun runShell(command: String, timeoutMs: Int, stdin: ByteArray?, binary: ByteArrayOutputStream?): ShellResult {
        tls.soTimeout = timeoutMs
        val localId = nextLocalId++
        write(output, Message(A_OPEN, localId, 0, "shell,v2,raw:$command\u0000".toByteArray(Charsets.UTF_8)))
        val stdout = binary ?: ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()
        val packets = ShellV2Reader()
        var remoteId = 0
        var exit: Int? = null
        // ADB 一个流同时只能有一个没回 OKAY 的 WRTE：收到 OKAY 才发下一块，最后发「关标准输入」。
        val chunks = stdin?.let { data -> (data.indices step STDIN_CHUNK).map { data.copyOfRange(it, minOf(data.size, it + STDIN_CHUNK)) } }
        var nextChunk = 0
        var stdinClosed = stdin == null
        fun sendStdin() {
            if (stdinClosed || remoteId == 0) return
            val list = chunks.orEmpty()
            if (nextChunk < list.size) {
                write(output, Message(A_WRTE, localId, remoteId, shellPacket(SHELL_STDIN, list[nextChunk++])))
            } else {
                write(output, Message(A_WRTE, localId, remoteId, shellPacket(SHELL_CLOSE_STDIN, ByteArray(0))))
                stdinClosed = true
            }
        }
        try {
            while (true) {
                val m = read(input)
                if (m.arg1 != localId) continue
                when (m.command) {
                    A_OKAY -> {
                        if (remoteId == 0) remoteId = m.arg0
                        sendStdin()
                    }
                    A_WRTE -> {
                        if (remoteId == 0) remoteId = m.arg0
                        packets.feed(m.payload) { id, data ->
                            when (id) {
                                SHELL_STDOUT -> {
                                    if (binary != null && stdout.size() + data.size > 32 * 1024 * 1024) {
                                        throw AdbException(AdbException.Kind.PROTOCOL, "oversized screen")
                                    }
                                    stdout.write(data)
                                }
                                SHELL_STDERR -> stderr.write(data)
                                SHELL_EXIT -> exit = if (data.isEmpty()) null else data[0].toInt() and 0xff
                            }
                        }
                        write(output, Message(A_OKAY, localId, remoteId, ByteArray(0)))
                    }
                    A_CLSE -> {
                        if (remoteId == 0) throw AdbException(AdbException.Kind.PROTOCOL, "shell service refused")
                        write(output, Message(A_CLSE, localId, remoteId, ByteArray(0)))
                        break
                    }
                }
            }
        } catch (e: SocketTimeoutException) {
            throw AdbException(AdbException.Kind.TIMEOUT, "shell timed out", e)
        }
        return ShellResult(
            exitCode = exit ?: -1,
            stdout = if (binary != null) "" else stdout.toString(Charsets.UTF_8.name()),
            stderr = stderr.toString(Charsets.UTF_8.name()),
        )
    }

    override fun close() {
        runCatching { tls.close() }
        runCatching { raw.close() }
    }

    internal data class Message(val command: Int, val arg0: Int, val arg1: Int, val payload: ByteArray) {
        override fun equals(other: Any?) = other is Message && command == other.command && arg0 == other.arg0 &&
            arg1 == other.arg1 && payload.contentEquals(other.payload)
        override fun hashCode() = ((command * 31 + arg0) * 31 + arg1) * 31 + payload.contentHashCode()
    }

    /** shell v2 的包：1 字节类型 + 4 字节小端长度 + 数据；一个 WRTE 可能装半个包，也可能装好几个。 */
    internal class ShellV2Reader {
        private var buffer = ByteArray(0)

        fun feed(chunk: ByteArray, onPacket: (Int, ByteArray) -> Unit) {
            buffer += chunk
            var offset = 0
            while (buffer.size - offset >= 5) {
                val len = le32(buffer, offset + 1)
                if (len < 0 || len > MAX_PAYLOAD) throw AdbException(AdbException.Kind.PROTOCOL, "shell packet $len")
                if (buffer.size - offset - 5 < len) break
                onPacket(buffer[offset].toInt() and 0xff, buffer.copyOfRange(offset + 5, offset + 5 + len))
                offset += 5 + len
            }
            buffer = buffer.copyOfRange(offset, buffer.size)
        }
    }

    companion object {
        const val A_CNXN = 0x4e584e43
        const val A_OPEN = 0x4e45504f
        const val A_OKAY = 0x59414b4f
        const val A_CLSE = 0x45534c43
        const val A_WRTE = 0x45545257
        const val A_AUTH = 0x48545541
        const val A_STLS = 0x534c5453
        const val A_VERSION = 0x01000001
        const val A_STLS_VERSION = 0x01000000
        const val MAX_PAYLOAD = 1024 * 1024
        const val SHELL_STDIN = 0
        const val SHELL_STDOUT = 1
        const val SHELL_STDERR = 2
        const val SHELL_EXIT = 3
        const val SHELL_CLOSE_STDIN = 4

        /** 一块标准输入的大小：远小于 adbd 的 MAX_PAYLOAD，留出 shell v2 包头。 */
        const val STDIN_CHUNK = 64 * 1024
        /** 我们只要 shell v2（分开 stdout / stderr、拿退出码）。 */
        const val HOST_BANNER = "host::features=shell_v2,cmd"

        fun connect(
            host: String,
            port: Int,
            key: AdbKey,
            timeoutMs: Int = 10_000,
        ): AdbConnection {
            val raw = Socket()
            try {
                raw.connect(InetSocketAddress(host, port), timeoutMs)
            } catch (e: IOException) {
                raw.close()
                throw AdbException(AdbException.Kind.UNREACHABLE, "connect $port: ${e.javaClass.simpleName}", e)
            }
            try {
                raw.soTimeout = timeoutMs
                raw.tcpNoDelay = true
                val plainIn = DataInputStream(raw.getInputStream())
                val plainOut = raw.getOutputStream()
                write(plainOut, Message(A_CNXN, A_VERSION, MAX_PAYLOAD, "$HOST_BANNER\u0000".toByteArray(Charsets.UTF_8)))
                val first = read(plainIn)
                when (first.command) {
                    A_STLS -> Unit
                    A_AUTH -> throw AdbException(AdbException.Kind.PROTOCOL, "device asked for legacy RSA auth")
                    else -> throw AdbException(AdbException.Kind.PROTOCOL, "unexpected ${name(first.command)} before TLS")
                }
                write(plainOut, Message(A_STLS, A_STLS_VERSION, 0, ByteArray(0)))
                val tls = AdbTls.clientSocket(AdbTls.context(key), raw, host, port)
                // 手机不认这把钥匙时会发警报并断开：按时机不同，我们看到的是 TLS 警报、对端关闭或「断开的管道」，
                // 握手和第一个 CNXN 之间出的任何 IO 错误（超时除外）都算没配对。TLS 1.3 的拒绝要到第一次读才冒出来。
                val cnxn = try {
                    tls.startHandshake()
                    read(DataInputStream(tls.inputStream))
                } catch (e: SocketTimeoutException) {
                    throw e
                } catch (e: AdbException) {
                    throw e
                } catch (e: IOException) {
                    throw AdbException(AdbException.Kind.NOT_PAIRED, "tls: ${e.javaClass.simpleName}: ${e.message}", e)
                }
                if (cnxn.command != A_CNXN) throw AdbException(AdbException.Kind.PROTOCOL, "expected CNXN, got ${name(cnxn.command)}")
                return AdbConnection(raw, tls, String(cnxn.payload, Charsets.UTF_8).trimEnd('\u0000'))
            } catch (e: AdbException) {
                runCatching { raw.close() }
                throw e
            } catch (e: SocketTimeoutException) {
                runCatching { raw.close() }
                throw AdbException(AdbException.Kind.TIMEOUT, "handshake timed out", e)
            } catch (e: IOException) {
                runCatching { raw.close() }
                throw AdbException(AdbException.Kind.PROTOCOL, e.javaClass.simpleName + ": " + e.message, e)
            }
        }

        fun write(out: OutputStream, m: Message) {
            val header = ByteArray(24)
            putLe32(header, 0, m.command)
            putLe32(header, 4, m.arg0)
            putLe32(header, 8, m.arg1)
            putLe32(header, 12, m.payload.size)
            putLe32(header, 16, m.payload.fold(0) { acc, b -> acc + (b.toInt() and 0xff) })
            putLe32(header, 20, m.command xor -1)
            out.write(header + m.payload)
            out.flush()
        }

        fun read(input: InputStream): Message {
            val data = input as? DataInputStream ?: DataInputStream(input)
            val header = ByteArray(24).also(data::readFully)
            val command = le32(header, 0)
            val length = le32(header, 12)
            if (le32(header, 20) != command xor -1) throw AdbException(AdbException.Kind.PROTOCOL, "bad magic")
            if (length < 0 || length > MAX_PAYLOAD) throw AdbException(AdbException.Kind.PROTOCOL, "payload $length")
            return Message(command, le32(header, 4), le32(header, 8), ByteArray(length).also(data::readFully))
        }

        fun le32(b: ByteArray, at: Int): Int =
            (b[at].toInt() and 0xff) or ((b[at + 1].toInt() and 0xff) shl 8) or
                ((b[at + 2].toInt() and 0xff) shl 16) or ((b[at + 3].toInt() and 0xff) shl 24)

        fun putLe32(b: ByteArray, at: Int, v: Int) {
            for (i in 0 until 4) b[at + i] = (v ushr (8 * i)).toByte()
        }

        fun shellPacket(id: Int, data: ByteArray): ByteArray =
            ByteArray(5 + data.size).also {
                it[0] = id.toByte()
                putLe32(it, 1, data.size)
                data.copyInto(it, 5)
            }

        private fun name(command: Int) = String(ByteArray(4) { (command ushr (8 * it)).toByte() }, Charsets.US_ASCII)
    }
}
