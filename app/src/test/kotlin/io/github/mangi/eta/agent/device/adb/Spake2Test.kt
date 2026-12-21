package io.github.mangi.eta.agent.device.adb

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 内置无线调试：配对用的 edwards25519 + SPAKE2 必须和 BoringSSL 逐字节一致，否则手机上的 adbd 不认。 */
class Spake2Test {
    @Test
    fun baseAndGroupOrderAreTheStandardOnes() {
        assertEquals(
            "5866666666666666666666666666666666666666666666666666666666666666",
            hex(Ed25519Point.BASE.encode()),
        )
        assertEquals(Ed25519Point.IDENTITY, Ed25519Point.BASE.times(Ed25519Point.L))
        assertEquals(Ed25519Point.BASE + Ed25519Point.BASE, Ed25519Point.BASE.times(BigInteger.TWO))
        // RFC 8032 测试向量 1 的公钥 = 私钥哈希截断后的标量 × B。
        val seed = Spake2.hex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")
        val h = MessageDigest.getInstance("SHA-512").digest(seed).copyOf(32)
        h[0] = (h[0].toInt() and 248).toByte()
        h[31] = ((h[31].toInt() and 127) or 64).toByte()
        assertEquals(
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a",
            hex(Ed25519Point.BASE.times(Ed25519Point.fromLittleEndian(h)).encode()),
        )
    }

    /** BoringSSL 源码里用 Python 从种子串哈希出 M、N；这里复算一遍，常量抄错会在这里暴露。 */
    @Test
    fun maskPointsComeFromTheBoringSslSeeds() {
        assertEquals(hex(Spake2.M.encode()), hex(genpoint("edwards25519 point generation seed (M)")))
        assertEquals(hex(Spake2.N.encode()), hex(genpoint("edwards25519 point generation seed (N)")))
        assertEquals("5ada7e4bf6ddd9adb6626d32131c6b5c51a1e347a3478f53cfcf441b88eed12e", hex(Spake2.M.encode()))
        assertEquals("10e3df0ae37d8e7a99b5fe74b44672103dbddcbd06af680d71329a11693bc778", hex(Spake2.N.encode()))
    }

    @Test
    fun clientAndServerAgreeOnlyWithTheSameCode() {
        repeat(3) {
            val pw = "123456".toByteArray() + ByteArray(64) { i -> (i * 7 + it).toByte() }
            val client = Spake2.client()
            val server = Spake2.server()
            val c = client.generateMessage(pw)
            val s = server.generateMessage(pw)
            val k1 = assertNotNullAnd(client.processMessage(s))
            val k2 = assertNotNullAnd(server.processMessage(c))
            assertEquals(64, k1.size)
            assertArrayEquals(k1, k2)
        }
        val client = Spake2.client()
        val server = Spake2.server()
        val c = client.generateMessage("123456".toByteArray())
        val s = server.generateMessage("654321".toByteArray())
        assertFalse(client.processMessage(s)!!.contentEquals(server.processMessage(c)!!))
    }

    @Test
    fun badPeerMessagesAreRejected() {
        val client = Spake2.client()
        client.generateMessage("000000".toByteArray())
        assertNull(client.processMessage(ByteArray(31)))
        // y = 2 不在曲线上（x² 不是平方剩余）。
        val notOnCurve = ByteArray(32).also { it[0] = 2 }
        assertNull(Ed25519Point.decode(notOnCurve))
        assertNull(client.processMessage(notOnCurve))
    }

    @Test
    fun passwordScalarHackKeepsMaskInThePrimeOrderSubgroup() {
        // 固定随机数，两次结果一样；消息落在素数阶子群上（乘 l 为单位元）。
        val a = Spake2.client(fixedRandom()).generateMessage("1".toByteArray())
        val b = Spake2.client(fixedRandom()).generateMessage("1".toByteArray())
        assertArrayEquals(a, b)
        val point = assertNotNullAnd(Ed25519Point.decode(a))
        assertTrue(point.times(Ed25519Point.L) == Ed25519Point.IDENTITY)
    }

    /** 固定序列的「随机数」：不依赖哪个安全提供者排在前面。 */
    private fun fixedRandom() = object : SecureRandom() {
        private var next = 0
        override fun nextBytes(bytes: ByteArray) {
            for (i in bytes.indices) bytes[i] = (next++ * 37 + 11).toByte()
        }
    }

    private fun <T : Any> assertNotNullAnd(value: T?): T {
        assertNotNull(value)
        return value!!
    }

    private fun genpoint(seed: String): ByteArray {
        val sha = MessageDigest.getInstance("SHA-256")
        var v = sha.digest(seed.toByteArray(Charsets.US_ASCII))
        while (true) {
            val p = Ed25519Point.decode(v)
            if (p != null) return p.encode()
            v = sha.digest(v)
        }
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
}
