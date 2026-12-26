package io.github.mangi.eta.agent.device.harmony

import io.github.mangi.eta.agent.device.harmony.HdcProtocol.Frame
import io.github.mangi.eta.agent.device.harmony.HdcProtocol.Handshake
import java.io.Closeable
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PSSParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** 扮演手机的 hdc 服务端：按 daemon.cpp 的顺序握手、验签、跑命令。 */
internal class FakeHdcd(
    /** 老版本不认 PSS，收到什么 buf 原样还回来。 */
    private val pss: Boolean = true,
    /** 用户在弹窗上怎么选：等多久、同不同意。信任过的公钥不再问。 */
    private val trustDelayMs: Long = 0,
    private val allow: Boolean = true,
    /** 每条命令的输出和退出码。 */
    private val execute: (String) -> Pair<ByteArray, Int>? = { ByteArray(0) to 0 },
) : Closeable {
    private val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
    val port: Int get() = server.localPort
    val commands = CopyOnWriteArrayList<String>()
    val prompts = AtomicInteger()
    val hostNames = CopyOnWriteArrayList<String>()
    val signatureModes = CopyOnWriteArrayList<Boolean>()
    private val trusted = CopyOnWriteArrayList<String>()
    private val sockets = CopyOnWriteArrayList<Socket>()

    init {
        thread(isDaemon = true) {
            while (true) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                sockets += socket
                thread(isDaemon = true) { runCatching { serve(socket) }; runCatching { socket.close() } }
            }
        }
    }

    /** 手机关掉无线调试：现有连接都断。 */
    fun dropConnections() = sockets.forEach { runCatching { it.close() } }

    private fun serve(socket: Socket) {
        val input = DataInputStream(socket.getInputStream())
        val output = socket.getOutputStream()
        fun handshake() = HdcProtocol.read(input).also { check(it.channel == 0 && it.command == 1) }.let { Handshake.decode(it.payload) }
        fun reply(session: Int, auth: Int, body: ByteArray) = HdcProtocol.write(output, Frame(0, 1, Handshake(authType = auth, sessionId = session, body = body).encode()))
        val hello = handshake()
        check(hello.banner == "OHOS HDC" && hello.authType == HdcProtocol.AUTH_NONE && hello.version >= "Ver: 3.0.0b")
        val usePss = pss && HdcProtocol.parseTlv(hello.body)?.get("authtype") == "1"
        reply(hello.sessionId, HdcProtocol.AUTH_PUBLIC_KEY, if (usePss) hello.body else ByteArray(0))
        val offered = handshake().body.decodeToString()
        val (host, pem) = offered.split('\u000c', limit = 2)
        hostNames += host
        if (pem !in trusted) {
            prompts.incrementAndGet()
            Thread.sleep(trustDelayMs)
            if (!allow) return reply(hello.sessionId, HdcProtocol.AUTH_OK,
                HdcProtocol.tlv("emgmsg" to "[E000003]:The device unauthorized.", "daemonauthstatus" to "DAEMON_UNAUTH"))
            trusted += pem
        }
        val token = "0123456789abcdef0123456789abcdef".toByteArray()
        reply(hello.sessionId, HdcProtocol.AUTH_SIGNATURE, token)
        signatureModes += usePss
        if (!verify(pem, token, Base64.getDecoder().decode(handshake().body), usePss)) return reply(hello.sessionId, HdcProtocol.AUTH_OK,
            HdcProtocol.tlv("emgmsg" to "[E000010]:Auth failed, cannt login the device."))
        reply(hello.sessionId, HdcProtocol.AUTH_OK, HdcProtocol.tlv("devname" to "localhost", "daemonauthstatus" to "SUCCESS"))
        HdcProtocol.write(output, Frame(0, HdcProtocol.CMD_CHANNEL_CLOSE, byteArrayOf(1)))
        while (true) {
            val frame = HdcProtocol.read(input)
            if (frame.command != HdcProtocol.CMD_EXECUTE) continue
            val line = frame.payload.decodeToString().trimEnd('\u0000')
            val command = Regex("""^\( (.*) \) 2>&1; echo "PANG_EXIT:\$\?"$""", RegexOption.DOT_MATCHES_ALL).find(line)!!.groupValues[1]
            commands += command
            val (bytes, exit) = execute(command) ?: continue
            // 心跳之类 PANG 不认识的命令会夹在中间。
            HdcProtocol.write(output, Frame(0, 5000, byteArrayOf(1)))
            (bytes + "PANG_EXIT:$exit\n".toByteArray()).toList().chunked(1_000).forEach {
                HdcProtocol.write(output, Frame(frame.channel, HdcProtocol.CMD_ECHO_RAW, it.toByteArray()))
            }
            HdcProtocol.write(output, Frame(frame.channel, HdcProtocol.CMD_CHANNEL_CLOSE, byteArrayOf(1)))
        }
    }

    private fun verify(pem: String, token: ByteArray, signed: ByteArray, usePss: Boolean): Boolean {
        val der = Base64.getMimeDecoder().decode(pem.lines().filterNot { it.startsWith("-----") }.joinToString(""))
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der))
        val signature = if (usePss) HdcKey.pssSignature() else Signature.getInstance("NONEwithRSA")
        signature.initVerify(key)
        if (usePss) signature.setParameter(PSSParameterSpec("SHA-512", "MGF1", MGF1ParameterSpec.SHA512, 64, 1))
        signature.update(token)
        return signature.verify(signed)
    }

    override fun close() { runCatching { server.close() }; dropConnections() }
}
