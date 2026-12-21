package io.github.mangi.eta.agent.device.adb

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * 和 BoringSSL `spake25519.cc` 一模一样的 SPAKE2（安卓无线调试配对用它，见 AOSP `adb/pairing_auth`）。
 * 客户端是 alice（名字 "adb pair client\0"），手机上的 adbd 是 bob（"adb pair server\0"）。
 * 每个对象只用一次：[generateMessage] 发出去，[processMessage] 收对方的，得到 64 字节共享密钥。
 */
internal class Spake2(
    private val alice: Boolean,
    private val myName: ByteArray,
    private val theirName: ByteArray,
    private val random: SecureRandom = SecureRandom(),
) {
    private var privateKey: BigInteger? = null
    private var passwordScalar: BigInteger? = null
    private var passwordHash: ByteArray? = null
    private var myMessage: ByteArray? = null

    fun generateMessage(password: ByteArray): ByteArray {
        check(myMessage == null) { "SPAKE2 message already generated" }
        val tmp = ByteArray(64).also(random::nextBytes)
        // x25519_sc_reduce 之后左移 3 位（乘余因子 8）。
        val private = Ed25519Point.fromLittleEndian(tmp).mod(Ed25519Point.L).shiftLeft(3)
        privateKey = private
        val p = Ed25519Point.BASE.times(private)

        val hash = MessageDigest.getInstance("SHA-512").digest(password)
        passwordHash = hash
        var scalar = Ed25519Point.fromLittleEndian(hash).mod(Ed25519Point.L)
        // BoringSSL 的「password scalar hack」：加上 l、2l、4l 把低 3 位清零，掩码点落回素数阶子群。
        if (scalar.testBit(0)) scalar += Ed25519Point.L
        if (scalar.testBit(1)) scalar += Ed25519Point.L.shiftLeft(1)
        if (scalar.testBit(2)) scalar += Ed25519Point.L.shiftLeft(2)
        passwordScalar = scalar

        val mask = (if (alice) M else N).times(scalar)
        return (p + mask).encode().also { myMessage = it }
    }

    /** 返回 64 字节密钥；对方的点不在曲线上返回 null。 */
    fun processMessage(theirMessage: ByteArray): ByteArray? {
        val mine = checkNotNull(myMessage) { "generateMessage first" }
        if (theirMessage.size != 32) return null
        val qStar = Ed25519Point.decode(theirMessage) ?: return null
        val peersMask = (if (alice) N else M).times(checkNotNull(passwordScalar))
        val shared = (qStar - peersMask).times(checkNotNull(privateKey)).encode()
        val sha = MessageDigest.getInstance("SHA-512")
        fun update(data: ByteArray) {
            val len = ByteArray(8)
            var l = data.size.toLong()
            for (i in 0 until 8) { len[i] = (l and 0xff).toByte(); l = l shr 8 }
            sha.update(len)
            sha.update(data)
        }
        if (alice) {
            update(myName); update(theirName); update(mine); update(theirMessage)
        } else {
            update(theirName); update(myName); update(theirMessage); update(mine)
        }
        update(shared)
        update(checkNotNull(passwordHash))
        return sha.digest()
    }

    companion object {
        /** 带结尾 \0，和 AOSP 里 `sizeof(kClientName)` 一致。 */
        val CLIENT_NAME: ByteArray = "adb pair client\u0000".toByteArray(Charsets.US_ASCII)
        val SERVER_NAME: ByteArray = "adb pair server\u0000".toByteArray(Charsets.US_ASCII)

        /** BoringSSL 源码注释里给出的 M、N 编码（由种子字符串哈希出来，见测试里的复算）。 */
        val M: Ed25519Point = requireNotNull(Ed25519Point.decode(hex("5ada7e4bf6ddd9adb6626d32131c6b5c51a1e347a3478f53cfcf441b88eed12e")))
        val N: Ed25519Point = requireNotNull(Ed25519Point.decode(hex("10e3df0ae37d8e7a99b5fe74b44672103dbddcbd06af680d71329a11693bc778")))

        fun client(random: SecureRandom = SecureRandom()) = Spake2(true, CLIENT_NAME, SERVER_NAME, random)
        fun server(random: SecureRandom = SecureRandom()) = Spake2(false, SERVER_NAME, CLIENT_NAME, random)

        fun hex(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
}
