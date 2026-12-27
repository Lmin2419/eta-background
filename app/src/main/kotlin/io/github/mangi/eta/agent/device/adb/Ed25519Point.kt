package io.github.mangi.eta.agent.device.adb

import java.math.BigInteger

/**
 * edwards25519 上的点（扩展齐次坐标 X:Y:Z:T），只够无线调试配对用的 SPAKE2：加、减、整数倍、编码、解码。
 * 和 BoringSSL `curve25519.c` 的 `x25519_ge_*` 结果逐字节一致（编码按 RFC 8032：小端 y，最高位放 x 的奇偶）。
 * 不追求常数时间：私钥每次配对随机生成、用完即弃，配对码本身只有 6 位。
 */
internal class Ed25519Point private constructor(
    private val x: BigInteger,
    private val y: BigInteger,
    private val z: BigInteger,
    private val t: BigInteger,
) {
    operator fun plus(other: Ed25519Point): Ed25519Point {
        val a = (y - x) * (other.y - other.x) % P
        val b = (y + x) * (other.y + other.x) % P
        val c = t * D2 % P * other.t % P
        val d = z * TWO * other.z % P
        val e = b - a
        val f = d - c
        val g = d + c
        val h = b + a
        return Ed25519Point(e * f % P, g * h % P, f * g % P, e * h % P)
    }

    operator fun unaryMinus(): Ed25519Point = Ed25519Point(P - x, y, z, P - t)

    operator fun minus(other: Ed25519Point): Ed25519Point = this + (-other)

    /** 整数倍（不先对群阶取模：带小阶分量的点也算得对）。 */
    fun times(scalar: BigInteger): Ed25519Point {
        require(scalar.signum() >= 0)
        var result = IDENTITY
        var addend = this
        for (i in 0 until scalar.bitLength()) {
            if (scalar.testBit(i)) result += addend
            addend += addend
        }
        return result
    }

    fun affine(): Pair<BigInteger, BigInteger> {
        val inv = z.mod(P).modInverse(P)
        return (x * inv).mod(P) to (y * inv).mod(P)
    }

    fun encode(): ByteArray {
        val (ax, ay) = affine()
        val out = littleEndian(ay, 32)
        if (ax.testBit(0)) out[31] = (out[31].toInt() or 0x80).toByte()
        return out
    }

    override fun equals(other: Any?): Boolean = other is Ed25519Point && encode().contentEquals(other.encode())
    override fun hashCode(): Int = encode().contentHashCode()

    companion object {
        val P: BigInteger = BigInteger.valueOf(2L).pow(255) - BigInteger.valueOf(19)
        /** 素数阶子群的阶 l。 */
        val L: BigInteger = BigInteger.valueOf(2L).pow(252) + BigInteger("27742317777372353535851937790883648493")
        private val TWO = BigInteger.valueOf(2L)
        private val D: BigInteger = (BigInteger.valueOf(-121665) * BigInteger.valueOf(121666).modInverse(P)).mod(P)
        private val D2: BigInteger = D * TWO % P
        private val SQRT_M1: BigInteger = TWO.modPow((P - BigInteger.ONE) / BigInteger.valueOf(4), P)

        val IDENTITY = Ed25519Point(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)

        val BASE: Ed25519Point = run {
            val by = BigInteger.valueOf(4) * BigInteger.valueOf(5).modInverse(P) % P
            requireNotNull(fromY(by, sign = false))
        }

        private fun of(ax: BigInteger, ay: BigInteger) = Ed25519Point(ax, ay, BigInteger.ONE, ax * ay % P)

        private fun fromY(ay: BigInteger, sign: Boolean): Ed25519Point? {
            val yy = ay * ay % P
            val u = (yy - BigInteger.ONE).mod(P)
            val v = (D * yy + BigInteger.ONE) % P
            val xx = u * v.modInverse(P) % P
            var ax = xx.modPow((P + BigInteger.valueOf(3)) / BigInteger.valueOf(8), P)
            if ((ax * ax - xx).mod(P).signum() != 0) ax = ax * SQRT_M1 % P
            if ((ax * ax - xx).mod(P).signum() != 0) return null
            if (ax.testBit(0) != sign) ax = (P - ax).mod(P)
            return of(ax, ay)
        }

        /** RFC 8032 解码；不在曲线上返回 null（即 BoringSSL `x25519_ge_frombytes_vartime` 返回 0 的情形）。 */
        fun decode(bytes: ByteArray): Ed25519Point? {
            if (bytes.size != 32) return null
            val copy = bytes.copyOf()
            val sign = copy[31].toInt() and 0x80 != 0
            copy[31] = (copy[31].toInt() and 0x7f).toByte()
            // 和 BoringSSL 的 fe_frombytes 一样：大于等于 p 的 y 按模 p 处理，不报错。
            return fromY(fromLittleEndian(copy).mod(P), sign)
        }

        fun fromLittleEndian(bytes: ByteArray): BigInteger = BigInteger(1, bytes.reversedArray())

        fun littleEndian(value: BigInteger, size: Int): ByteArray {
            val big = value.toByteArray()
            val out = ByteArray(size)
            for (i in big.indices) {
                val target = big.size - 1 - i
                if (target < size) out[target] = big[i]
            }
            return out
        }
    }
}
