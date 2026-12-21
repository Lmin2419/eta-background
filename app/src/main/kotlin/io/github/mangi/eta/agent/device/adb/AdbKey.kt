package io.github.mangi.eta.agent.device.adb

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPrivateCrtKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAPublicKeySpec
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * PANG 自己的 ADB 密钥（RSA 2048），配对后写进手机的「已配对设备」。
 * 包括：adb 格式的公钥字符串（`android_pubkey_encode` + 名字）和 TLS 用的自签名证书（手写 DER，不引第三方库）。
 */
internal class AdbKey(val keyPair: KeyPair) {
    val publicKey: RSAPublicKey get() = keyPair.public as RSAPublicKey

    /** 配对时发给 adbd 的公钥，形如 `QAAAA…= PANG@Galaxy Z Fold7`；后半截出现在「已配对的设备」列表里。 */
    fun adbPublicKey(name: String): String =
        Base64.getEncoder().encodeToString(encodeAndroidPublicKey(publicKey)) + " " + name

    val certificate: X509Certificate by lazy { selfSignedCertificate(keyPair) }

    fun privateKeyPkcs8(): ByteArray = keyPair.private.encoded

    companion object {
        private const val MODULUS_BYTES = 256

        fun generate(): AdbKey = AdbKey(KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair())

        fun fromPkcs8(bytes: ByteArray): AdbKey {
            val private = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(bytes)) as RSAPrivateCrtKey
            val public = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(private.modulus, private.publicExponent))
            return AdbKey(KeyPair(public, private))
        }

        /** AOSP `libcrypto_utils/android_pubkey.cpp` 的 `android_pubkey_encode`：524 字节，全部小端。 */
        fun encodeAndroidPublicKey(key: RSAPublicKey): ByteArray {
            val n = key.modulus
            require(n.bitLength() <= MODULUS_BYTES * 8) { "RSA key larger than 2048 bits" }
            val r32 = BigInteger.ONE.shiftLeft(32)
            val n0inv = r32 - n.mod(r32).modInverse(r32)
            val rr = BigInteger.ONE.shiftLeft(MODULUS_BYTES * 8).pow(2).mod(n)
            val out = ByteArrayOutputStream(524)
            fun u32(v: Long) { for (i in 0 until 4) out.write(((v shr (8 * i)) and 0xff).toInt()) }
            u32((MODULUS_BYTES / 4).toLong())
            u32(n0inv.toLong())
            out.write(Ed25519Point.littleEndian(n, MODULUS_BYTES))
            out.write(Ed25519Point.littleEndian(rr, MODULUS_BYTES))
            u32(key.publicExponent.toLong())
            return out.toByteArray()
        }

        /** 最小的 X.509 v3 自签名证书：CN=PANG，SHA256withRSA，有效 30 年。adbd 只看里面的公钥。 */
        fun selfSignedCertificate(keyPair: KeyPair, now: Date = Date()): X509Certificate {
            val sha256WithRsa = Der.seq(Der.oid("1.2.840.113549.1.1.11"), Der.nul())
            val name = Der.seq(Der.set(Der.seq(Der.oid("2.5.4.3"), Der.utf8("PANG"))))
            val notAfter = Date(now.time + 30L * 365 * 24 * 3600 * 1000)
            val tbs = Der.seq(
                Der.explicit(0, Der.int(BigInteger.valueOf(2))),
                Der.int(BigInteger.valueOf(now.time).abs().add(BigInteger.ONE)),
                sha256WithRsa,
                name,
                Der.seq(Der.utcTime(Date(now.time - 24L * 3600 * 1000)), Der.generalizedTime(notAfter)),
                name,
                keyPair.public.encoded,
            )
            val signature = Signature.getInstance("SHA256withRSA").run {
                initSign(keyPair.private)
                update(tbs)
                sign()
            }
            val der = Der.seq(tbs, sha256WithRsa, Der.bitString(signature))
            return CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream()) as X509Certificate
        }
    }

    /** 够用的 DER 编码。 */
    private object Der {
        fun tlv(tag: Int, body: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(tag)
            when {
                body.size < 0x80 -> out.write(body.size)
                body.size < 0x100 -> { out.write(0x81); out.write(body.size) }
                body.size < 0x10000 -> { out.write(0x82); out.write(body.size shr 8); out.write(body.size and 0xff) }
                else -> { out.write(0x83); out.write(body.size shr 16); out.write((body.size shr 8) and 0xff); out.write(body.size and 0xff) }
            }
            out.write(body)
            return out.toByteArray()
        }

        fun seq(vararg parts: ByteArray) = tlv(0x30, parts.fold(ByteArray(0)) { a, b -> a + b })
        fun set(vararg parts: ByteArray) = tlv(0x31, parts.fold(ByteArray(0)) { a, b -> a + b })
        fun int(v: BigInteger) = tlv(0x02, v.toByteArray())
        fun nul() = byteArrayOf(0x05, 0x00)
        fun utf8(s: String) = tlv(0x0c, s.toByteArray(Charsets.UTF_8))
        fun bitString(bytes: ByteArray) = tlv(0x03, byteArrayOf(0) + bytes)
        fun explicit(n: Int, body: ByteArray) = tlv(0xa0 or n, body)
        fun utcTime(d: Date) = tlv(0x17, format("yyMMddHHmmss'Z'", d))
        fun generalizedTime(d: Date) = tlv(0x18, format("yyyyMMddHHmmss'Z'", d))

        private fun format(pattern: String, d: Date) =
            SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(d).toByteArray(Charsets.US_ASCII)

        fun oid(dotted: String): ByteArray {
            val parts = dotted.split('.').map(String::toLong)
            val out = ByteArrayOutputStream()
            out.write((parts[0] * 40 + parts[1]).toInt())
            for (p in parts.drop(2)) {
                val stack = ArrayList<Int>()
                var v = p
                stack.add((v and 0x7f).toInt()); v = v shr 7
                while (v > 0) { stack.add(((v and 0x7f) or 0x80).toInt()); v = v shr 7 }
                stack.asReversed().forEach(out::write)
            }
            return tlv(0x06, out.toByteArray())
        }
    }
}
