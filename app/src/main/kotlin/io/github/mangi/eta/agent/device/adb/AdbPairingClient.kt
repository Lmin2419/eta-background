package io.github.mangi.eta.agent.device.adb

import java.io.InputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLException

/**
 * 「使用配对码配对设备」的客户端一侧，对应 AOSP `adb/pairing_connection`（我们是 client / alice，手机 adbd 是 server / bob）：
 * TLS 1.3 握手 → 配对码 + 64 字节 TLS 导出密钥做 SPAKE2 → 用协商出的 AES-128-GCM 互换 PeerInfo（我们给公钥，手机给 GUID）。
 */
internal class AdbPairingClient(
    private val key: AdbKey,
    private val deviceName: String,
    private val exporter: KeyingMaterialExporter = KeyingMaterialExporter.Android,
    private val random: SecureRandom = SecureRandom(),
) {
    enum class Failure { WRONG_CODE, UNREACHABLE, PROTOCOL, PAIRING_UNAVAILABLE }

    sealed interface Outcome {
        data class Paired(val deviceGuid: String) : Outcome
        data class Failed(val failure: Failure, val detail: String) : Outcome
    }

    fun pair(host: String, port: Int, code: String, timeoutMs: Int = 15_000): Outcome {
        val raw = Socket()
        try {
            raw.connect(InetSocketAddress(host, port), timeoutMs)
        } catch (e: IOException) {
            raw.close()
            return Outcome.Failed(Failure.UNREACHABLE, e.javaClass.simpleName)
        }
        return try {
            raw.soTimeout = timeoutMs
            raw.tcpNoDelay = true
            AdbTls.clientSocket(AdbTls.context(key), raw, host, port).use { tls ->
                tls.startHandshake()
                val exported = exporter.export(tls, EXPORTED_KEY_LABEL, EXPORTED_KEY_SIZE)
                exchange(tls.inputStream, tls.outputStream, code.toByteArray(Charsets.UTF_8) + exported)
            }
        } catch (e: ConnectException) {
            Outcome.Failed(Failure.UNREACHABLE, e.javaClass.simpleName)
        } catch (e: SocketTimeoutException) {
            Outcome.Failed(Failure.UNREACHABLE, "timeout")
        } catch (e: SSLException) {
            Outcome.Failed(Failure.PROTOCOL, "tls: ${e.message}")
        } catch (e: IOException) {
            Outcome.Failed(Failure.PROTOCOL, e.javaClass.simpleName + ": " + e.message)
        } catch (_: PairingUnavailable) {
            Outcome.Failed(Failure.PAIRING_UNAVAILABLE, "TLS exporter unavailable")
        } catch (e: GeneralSecurityException) {
            Outcome.Failed(Failure.PROTOCOL, e.javaClass.simpleName)
        } finally {
            runCatching { raw.close() }
        }
    }

    private fun exchange(rawIn: InputStream, out: OutputStream, password: ByteArray): Outcome {
        val input = DataInputStream(rawIn)
        val spake = Spake2.client(random)
        writePacket(out, TYPE_SPAKE2_MSG, spake.generateMessage(password))
        val theirMsg = readPacket(input, TYPE_SPAKE2_MSG)
        val secret = spake.processMessage(theirMsg)
            ?: return Outcome.Failed(Failure.PROTOCOL, "peer spake2 point not on curve")
        val cipher = PairingCipher(secret)

        // 配对码不对时两边的 AES 密钥不一样：手机解不开我们的 PeerInfo 就断开，我们解不开它的。
        // 断开的样子取决于时机（对端关闭、连接被重置、断开的管道），这一步除超时外的 IO 错误都按配对码不对算。
        val theirs = try {
            writePacket(out, TYPE_PEER_INFO, cipher.encrypt(peerInfo(PEER_RSA_PUB_KEY, key.adbPublicKey(deviceName).toByteArray(Charsets.UTF_8))))
            cipher.decrypt(readPacket(input, TYPE_PEER_INFO))
        } catch (e: SocketTimeoutException) {
            throw e
        } catch (e: AEADBadTagException) {
            return Outcome.Failed(Failure.WRONG_CODE, "peer info did not decrypt")
        } catch (e: IOException) {
            return Outcome.Failed(Failure.WRONG_CODE, "closed during exchange: ${e.javaClass.simpleName}")
        }
        if (theirs.size != PEER_INFO_SIZE) return Outcome.Failed(Failure.PROTOCOL, "peer info size ${theirs.size}")
        val end = (1 until theirs.size).firstOrNull { theirs[it] == 0.toByte() } ?: theirs.size
        return Outcome.Paired(String(theirs, 1, end - 1, Charsets.UTF_8))
    }

    /** adbd 拿到的 AES-128-GCM：HKDF-SHA256 派生密钥，nonce 前 8 字节是小端序号，收发各自计数。 */
    internal class PairingCipher(spakeKey: ByteArray) {
        private val key = SecretKeySpec(hkdf(spakeKey, HKDF_INFO.toByteArray(Charsets.US_ASCII), 16), "AES")
        private var encSequence = 0L
        private var decSequence = 0L

        fun encrypt(plain: ByteArray): ByteArray = run(Cipher.ENCRYPT_MODE, encSequence++, plain)
        fun decrypt(sealed: ByteArray): ByteArray = run(Cipher.DECRYPT_MODE, decSequence++, sealed)

        private fun run(mode: Int, sequence: Long, data: ByteArray): ByteArray {
            val nonce = ByteArray(12)
            for (i in 0 until 8) nonce[i] = (sequence ushr (8 * i)).toByte()
            return Cipher.getInstance("AES/GCM/NoPadding").run {
                init(mode, key, GCMParameterSpec(128, nonce))
                doFinal(data)
            }
        }
    }

    companion object {
        /** AOSP 用 `sizeof("adb-label")`，带结尾的 \0。 */
        const val EXPORTED_KEY_LABEL = "adb-label\u0000"
        const val EXPORTED_KEY_SIZE = 64
        const val HKDF_INFO = "adb pairing_auth aes-128-gcm key"
        const val PACKET_VERSION = 1
        const val TYPE_SPAKE2_MSG = 0
        const val TYPE_PEER_INFO = 1
        const val PEER_INFO_SIZE = 8192
        const val PEER_RSA_PUB_KEY = 0
        const val PEER_DEVICE_GUID = 1
        const val MAX_PAYLOAD = PEER_INFO_SIZE * 2

        fun peerInfo(type: Int, data: ByteArray): ByteArray {
            require(data.size < PEER_INFO_SIZE) { "peer info too large" }
            return ByteArray(PEER_INFO_SIZE).also {
                it[0] = type.toByte()
                data.copyInto(it, 1)
            }
        }

        fun writePacket(out: OutputStream, type: Int, payload: ByteArray) {
            val header = byteArrayOf(
                PACKET_VERSION.toByte(),
                type.toByte(),
                (payload.size ushr 24).toByte(),
                (payload.size ushr 16).toByte(),
                (payload.size ushr 8).toByte(),
                payload.size.toByte(),
            )
            out.write(header + payload)
            out.flush()
        }

        fun readPacket(input: DataInputStream, expectedType: Int): ByteArray {
            val version = input.readUnsignedByte()
            val type = input.readUnsignedByte()
            val size = input.readInt()
            if (version != PACKET_VERSION) throw IOException("pairing packet version $version")
            if (type != expectedType) throw IOException("pairing packet type $type, expected $expectedType")
            if (size <= 0 || size > MAX_PAYLOAD) throw IOException("pairing payload size $size")
            return ByteArray(size).also(input::readFully)
        }

        /** RFC 5869，salt 为空时按规定用全零。 */
        fun hkdf(ikm: ByteArray, info: ByteArray, length: Int): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(ByteArray(32), "HmacSHA256"))
            val prk = mac.doFinal(ikm)
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            val out = ByteArray(length)
            var previous = ByteArray(0)
            var written = 0
            var counter = 1
            while (written < length) {
                mac.update(previous)
                mac.update(info)
                mac.update(counter.toByte())
                previous = mac.doFinal()
                val n = minOf(previous.size, length - written)
                previous.copyInto(out, written, 0, n)
                written += n
                counter++
            }
            return out
        }
    }
}
