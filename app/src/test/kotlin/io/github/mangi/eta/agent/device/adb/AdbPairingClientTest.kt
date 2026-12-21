package io.github.mangi.eta.agent.device.adb

import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 内置无线调试配对：和扮演手机的服务端走完整流程；配对码不对、端口已关都要给出能讲给用户听的原因。 */
class AdbPairingClientTest {
    private val key = AdbKey.generate()

    @Test
    fun pairsAndHandsOverOurPublicKey() {
        FakePairingServer("482915").use { server ->
            val outcome = AdbPairingClient(key, "PANG@Fold7", JdkExporter).pair("127.0.0.1", server.port, "482915")
            server.await()
            assertEquals(AdbPairingClient.Outcome.Paired("adb-FAKE0001-pang"), outcome)
            assertEquals(key.adbPublicKey("PANG@Fold7"), server.clientPeerInfo)
            // TLS 里出示的就是这把钥匙的证书：之后连接时手机按它认人。
            assertArrayEquals(key.publicKey.encoded, server.clientCertificate!!.publicKey.encoded)
        }
    }

    @Test
    fun wrongCodeIsReportedAsSuch() {
        FakePairingServer("482915").use { server ->
            val outcome = AdbPairingClient(key, "PANG@Fold7", JdkExporter).pair("127.0.0.1", server.port, "000000")
            server.await()
            assertEquals(AdbPairingClient.Failure.WRONG_CODE, (outcome as AdbPairingClient.Outcome.Failed).failure)
            assertNotNull(server.error)
        }
    }

    @Test
    fun closedPortIsUnreachable() {
        val port = java.net.ServerSocket(0).use { it.localPort }
        val outcome = AdbPairingClient(key, "PANG", JdkExporter).pair("127.0.0.1", port, "123456", timeoutMs = 2_000)
        assertEquals(AdbPairingClient.Failure.UNREACHABLE, (outcome as AdbPairingClient.Outcome.Failed).failure)
    }

    @Test
    fun hkdfMatchesRfc5869() {
        // RFC 5869 A.3：salt 为空、info 为空。
        val okm = AdbPairingClient.hkdf(ByteArray(22) { 0x0b }, ByteArray(0), 42)
        assertEquals(
            "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8",
            okm.joinToString("") { "%02x".format(it) },
        )
    }

    @Test
    fun publicKeyHasTheAdbLayout() {
        val raw = Base64.getDecoder().decode(key.adbPublicKey("x").substringBefore(' '))
        assertEquals(524, raw.size)
        fun u32(at: Int) = (0 until 4).fold(0L) { acc, i -> acc or ((raw[at + i].toLong() and 0xff) shl (8 * i)) }
        assertEquals(64L, u32(0))
        val n = Ed25519Point.fromLittleEndian(raw.copyOfRange(8, 264))
        assertEquals(key.publicKey.modulus, n)
        val n0inv = u32(4)
        // n0inv * n[0] ≡ -1 (mod 2^32)
        assertEquals(0xffffffffL, (n0inv * (n.toLong() and 0xffffffffL)) and 0xffffffffL)
        val rr = Ed25519Point.fromLittleEndian(raw.copyOfRange(264, 520))
        assertEquals(java.math.BigInteger.ONE.shiftLeft(4096).mod(n), rr)
        assertEquals(65537L, u32(520))
        assertTrue(key.adbPublicKey("PANG@Fold7").endsWith(" PANG@Fold7"))
    }

    @Test
    fun keySurvivesPkcs8RoundTrip() {
        val again = AdbKey.fromPkcs8(key.privateKeyPkcs8())
        assertEquals(key.adbPublicKey("a"), again.adbPublicKey("a"))
        again.certificate.verify(again.publicKey)
    }
}
