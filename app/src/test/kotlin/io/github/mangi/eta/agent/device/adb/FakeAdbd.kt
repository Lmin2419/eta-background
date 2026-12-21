package io.github.mangi.eta.agent.device.adb

import java.io.Closeable
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.ExtendedSSLSession
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/**
 * JVM 测试用的导出密钥。同一个测试进程里跑过 Robolectric 后，Conscrypt（安卓上真用的 BoringSSL 实现）会排到安全提供者第一位，
 * 这时走 Conscrypt 的接口——正好和手机上一致；否则走 JDK 25 的 `exportKeyingMaterialData`（编译期看到的是安卓桩，只能反射调）。
 */
internal val JdkExporter = KeyingMaterialExporter { socket, label, length ->
    val conscrypt = runCatching { Class.forName("org.conscrypt.Conscrypt") }.getOrNull()
    if (conscrypt != null && conscrypt.getMethod("isConscrypt", javax.net.ssl.SSLSocket::class.java).invoke(null, socket) == true) {
        conscrypt.getMethod("exportKeyingMaterial", javax.net.ssl.SSLSocket::class.java, String::class.java, ByteArray::class.java, Int::class.javaPrimitiveType)
            .invoke(null, socket, label, null, length) as ByteArray
    } else {
        ExtendedSSLSession::class.java
            .getMethod("exportKeyingMaterialData", String::class.java, ByteArray::class.java, Int::class.javaPrimitiveType)
            .invoke(socket.session as ExtendedSSLSession, label, null, length) as ByteArray
    }
}

/** 扮演手机 adbd 的 TLS 服务端：自签证书，要求客户端出示证书，记下客户端公钥。 */
internal object FakeTls {
    fun serverContext(key: AdbKey, onClient: (X509Certificate?) -> Unit): SSLContext {
        val store = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry("adbd", key.keyPair.private, CharArray(0), arrayOf(key.certificate))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, CharArray(0)) }
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) { onClient(chain?.firstOrNull()) }
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw UnsupportedOperationException()
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, arrayOf(tm), null) }
    }

    fun wrapServer(context: SSLContext, raw: Socket): SSLSocket =
        (context.socketFactory.createSocket(raw, null, raw.port, true) as SSLSocket).apply {
            useClientMode = false
            needClientAuth = true
            enabledProtocols = arrayOf("TLSv1.3")
        }
}

/** adbd 的配对服务（server / bob）：只接一个连接。 */
internal class FakePairingServer(private val code: String, private val guid: String = "adb-FAKE0001-pang") : Closeable {
    private val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    val port: Int get() = server.localPort
    private val done = CountDownLatch(1)
    @Volatile var clientPeerInfo: String? = null
    @Volatile var clientCertificate: X509Certificate? = null
    @Volatile var error: Throwable? = null

    private val thread = Thread {
        try {
            server.accept().use { raw ->
                raw.soTimeout = 15_000
                val tls = FakeTls.wrapServer(FakeTls.serverContext(AdbKey.generate()) { clientCertificate = it }, raw)
                tls.startHandshake()
                val exported = JdkExporter.export(tls, AdbPairingClient.EXPORTED_KEY_LABEL, AdbPairingClient.EXPORTED_KEY_SIZE)
                val input = DataInputStream(tls.inputStream)
                val out = tls.outputStream
                val spake = Spake2.server()
                AdbPairingClient.writePacket(out, AdbPairingClient.TYPE_SPAKE2_MSG, spake.generateMessage(code.toByteArray() + exported))
                val secret = spake.processMessage(AdbPairingClient.readPacket(input, AdbPairingClient.TYPE_SPAKE2_MSG))!!
                val cipher = AdbPairingClient.PairingCipher(secret)
                AdbPairingClient.writePacket(
                    out,
                    AdbPairingClient.TYPE_PEER_INFO,
                    cipher.encrypt(AdbPairingClient.peerInfo(AdbPairingClient.PEER_DEVICE_GUID, guid.toByteArray())),
                )
                val theirs = cipher.decrypt(AdbPairingClient.readPacket(input, AdbPairingClient.TYPE_PEER_INFO))
                require(theirs[0].toInt() == AdbPairingClient.PEER_RSA_PUB_KEY)
                val end = (1 until theirs.size).first { theirs[it] == 0.toByte() }
                clientPeerInfo = String(theirs, 1, end - 1)
            }
        } catch (t: Throwable) {
            error = t
        } finally {
            done.countDown()
        }
    }.apply { isDaemon = true; start() }

    fun await() = check(done.await(30, TimeUnit.SECONDS)) { "pairing server stuck" }

    override fun close() {
        server.close()
        thread.join(2_000)
    }
}

/**
 * adbd 的无线调试连接端口（server）：明文 CNXN → STLS → TLS（按配对过的公钥认人）→ CNXN → 处理 `shell,v2,…:` 流。
 * [paired] 为 null 时谁都认（给官方 adb 对拍用）。
 */
internal class FakeConnectServer(
    private val paired: AdbKey?,
    /** 这些命令先收完标准输入（直到「关标准输入」）再跑，像真的 adbd 那样把输入交给命令。 */
    private val readsStdin: (String) -> Boolean = { false },
    private val stdinHandler: (String, ByteArray) -> AdbConnection.ShellResult = { _, _ -> AdbConnection.ShellResult(0, "", "") },
    private val handler: (String) -> AdbConnection.ShellResult,
) : Closeable {
    private val server = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
    val port: Int get() = server.localPort
    val commands = java.util.concurrent.CopyOnWriteArrayList<String>()
    @Volatile var hostBanner: String? = null
    @Volatile var error: Throwable? = null

    private val thread = Thread {
        while (!server.isClosed) {
            val raw = try { server.accept() } catch (_: Throwable) { break }
            try { serve(raw) } catch (t: Throwable) { error = t } finally { raw.close() }
        }
    }.apply { isDaemon = true; start() }

    private fun serve(raw: Socket) {
        raw.soTimeout = 20_000
        val plainIn = DataInputStream(raw.getInputStream())
        val cnxn = AdbConnection.read(plainIn)
        require(cnxn.command == AdbConnection.A_CNXN)
        hostBanner = String(cnxn.payload).trimEnd('\u0000')
        AdbConnection.write(raw.getOutputStream(), AdbConnection.Message(AdbConnection.A_STLS, AdbConnection.A_STLS_VERSION, 0, ByteArray(0)))
        require(AdbConnection.read(plainIn).command == AdbConnection.A_STLS)
        val context = FakeTls.serverContext(AdbKey.generate()) { cert ->
            if (paired != null && !cert!!.publicKey.encoded.contentEquals(paired.publicKey.encoded)) {
                throw java.security.cert.CertificateException("unknown key")
            }
        }
        val tls = FakeTls.wrapServer(context, raw)
        tls.startHandshake()
        val input = DataInputStream(tls.inputStream)
        val out = tls.outputStream
        AdbConnection.write(
            out,
            AdbConnection.Message(
                AdbConnection.A_CNXN, AdbConnection.A_VERSION, AdbConnection.MAX_PAYLOAD,
                "device::ro.product.name=fake;ro.product.model=Fake;ro.product.device=fake;features=shell_v2,cmd\u0000".toByteArray(),
            ),
        )
        var nextId = 100
        // 每个流待发的东西：先 WRTE 输出，再 WRTE 退出码，最后 CLSE；每发一个等主机 OKAY。
        val pending = HashMap<Int, ArrayDeque<AdbConnection.Message>>()
        // 还在收标准输入的流：设备流 id → (命令, 主机流 id, 已收的输入, 拆包器)。
        class StdinStream(val command: String, val hostId: Int) {
            val data = java.io.ByteArrayOutputStream()
            val reader = AdbConnection.ShellV2Reader()
        }
        val receiving = HashMap<Int, StdinStream>()
        fun respond(deviceId: Int, hostId: Int, r: AdbConnection.ShellResult) {
            val queue = ArrayDeque<AdbConnection.Message>()
            val body = AdbConnection.shellPacket(AdbConnection.SHELL_STDOUT, r.stdout.toByteArray()) +
                AdbConnection.shellPacket(AdbConnection.SHELL_STDERR, r.stderr.toByteArray())
            queue += AdbConnection.Message(AdbConnection.A_WRTE, deviceId, hostId, body)
            queue += AdbConnection.Message(AdbConnection.A_WRTE, deviceId, hostId, AdbConnection.shellPacket(AdbConnection.SHELL_EXIT, byteArrayOf(r.exitCode.toByte())))
            queue += AdbConnection.Message(AdbConnection.A_CLSE, deviceId, hostId, ByteArray(0))
            pending[deviceId] = queue
            AdbConnection.write(out, queue.removeFirst())
        }
        while (true) {
            val m = try { AdbConnection.read(input) } catch (_: java.io.EOFException) { return } catch (_: java.net.SocketException) { return }
            when (m.command) {
                AdbConnection.A_OPEN -> {
                    val service = String(m.payload).trimEnd('\u0000')
                    val deviceId = nextId++
                    val hostId = m.arg0
                    if (!service.startsWith("shell")) {
                        AdbConnection.write(out, AdbConnection.Message(AdbConnection.A_CLSE, 0, hostId, ByteArray(0)))
                        continue
                    }
                    val command = service.substringAfter(':')
                    commands += command
                    if (readsStdin(command)) {
                        receiving[deviceId] = StdinStream(command, hostId)
                        AdbConnection.write(out, AdbConnection.Message(AdbConnection.A_OKAY, deviceId, hostId, ByteArray(0)))
                        continue
                    }
                    val r = handler(command)
                    val queue = ArrayDeque<AdbConnection.Message>()
                    val body = AdbConnection.shellPacket(AdbConnection.SHELL_STDOUT, r.stdout.toByteArray()) +
                        AdbConnection.shellPacket(AdbConnection.SHELL_STDERR, r.stderr.toByteArray())
                    // 故意把输出切成两半发，测试拼包。
                    queue += AdbConnection.Message(AdbConnection.A_WRTE, deviceId, hostId, body.copyOfRange(0, body.size / 2))
                    queue += AdbConnection.Message(AdbConnection.A_WRTE, deviceId, hostId, body.copyOfRange(body.size / 2, body.size))
                    queue += AdbConnection.Message(AdbConnection.A_WRTE, deviceId, hostId, AdbConnection.shellPacket(AdbConnection.SHELL_EXIT, byteArrayOf(r.exitCode.toByte())))
                    queue += AdbConnection.Message(AdbConnection.A_CLSE, deviceId, hostId, ByteArray(0))
                    pending[deviceId] = queue
                    AdbConnection.write(out, AdbConnection.Message(AdbConnection.A_OKAY, deviceId, hostId, ByteArray(0)))
                    AdbConnection.write(out, queue.removeFirst())
                }
                AdbConnection.A_OKAY -> pending[m.arg1]?.removeFirstOrNull()?.let { AdbConnection.write(out, it) }
                AdbConnection.A_WRTE -> {
                    AdbConnection.write(out, AdbConnection.Message(AdbConnection.A_OKAY, m.arg1, m.arg0, ByteArray(0)))
                    val stream = receiving[m.arg1] ?: continue
                    var closed = false
                    stream.reader.feed(m.payload) { id, data ->
                        when (id) {
                            AdbConnection.SHELL_STDIN -> stream.data.write(data)
                            AdbConnection.SHELL_CLOSE_STDIN -> closed = true
                        }
                    }
                    if (closed) {
                        receiving.remove(m.arg1)
                        respond(m.arg1, stream.hostId, stdinHandler(stream.command, stream.data.toByteArray()))
                    }
                }
                AdbConnection.A_CLSE -> pending.remove(m.arg1)
            }
        }
    }

    override fun close() {
        server.close()
        thread.join(2_000)
    }
}
