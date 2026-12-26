package io.github.mangi.eta.agent.device.harmony

import android.content.Context
import android.util.AtomicFile
import io.github.mangi.eta.agent.device.adb.AdbKeyStore
import io.github.mangi.eta.core.AndroidAgentLogger
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.RSAPrivateCrtKey
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.PSSParameterSpec
import java.security.spec.RSAPublicKeySpec
import java.util.Base64

/** PANG 在鸿蒙调试服务那边的身份：一对 RSA 3072 钥匙。手机上点过「信任」以后，认的就是这把公钥。 */
internal class HdcKey private constructor(private val privateKey: PrivateKey, private val publicKey: PublicKey) {
    val publicPem: String by lazy {
        "-----BEGIN PUBLIC KEY-----\n" + Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(publicKey.encoded) +
            "\n-----END PUBLIC KEY-----\n"
    }

    /** [pss]：新版本用 SHA-512 的 PSS；老版本直接用私钥加密那串随机数。结果都是 Base64。 */
    fun sign(token: ByteArray, pss: Boolean): ByteArray {
        val signature = if (pss) pssSignature() else Signature.getInstance("NONEwithRSA")
        signature.initSign(privateKey)
        if (pss) signature.setParameter(PSSParameterSpec("SHA-512", "MGF1", MGF1ParameterSpec.SHA512, 64, 1))
        signature.update(token)
        return Base64.getEncoder().encode(signature.sign())
    }

    internal fun encoded(): ByteArray = privateKey.encoded

    companion object {
        fun generate(): HdcKey = KeyPairGenerator.getInstance("RSA").run { initialize(3072); generateKeyPair() }
            .let { HdcKey(it.private, it.public) }

        fun fromPkcs8(raw: ByteArray): HdcKey {
            val factory = KeyFactory.getInstance("RSA")
            val key = factory.generatePrivate(PKCS8EncodedKeySpec(raw)) as RSAPrivateCrtKey
            return HdcKey(key, factory.generatePublic(RSAPublicKeySpec(key.modulus, key.publicExponent)))
        }

        /** 安卓叫「SHA512withRSA/PSS」，电脑上的 Java 叫「RSASSA-PSS」。 */
        internal fun pssSignature(): Signature = runCatching { Signature.getInstance("SHA512withRSA/PSS") }
            .getOrElse { Signature.getInstance("RSASSA-PSS") }

        @Volatile private var cached: HdcKey? = null

        /** 第一次要生成，可能要一两秒，放后台线程调。和 ADB 的钥匙一样加密存在本机，不进备份。 */
        @Synchronized
        fun loadOrCreate(context: Context): HdcKey {
            cached?.let { return it }
            val file = AtomicFile(File(File(context.applicationContext.noBackupFilesDir, "hdc"), "hdckey.bin"))
            val existing = if (file.baseFile.exists()) runCatching { fromPkcs8(AdbKeyStore.open(file.readFully(), AAD)) }
                .onFailure { AndroidAgentLogger.warn("hdc key unreadable, generating a new one: ${it.javaClass.simpleName}") }.getOrNull()
            else null
            val key = existing ?: generate().also { fresh ->
                runCatching {
                    file.baseFile.parentFile?.mkdirs()
                    val stream = file.startWrite()
                    try { stream.write(AdbKeyStore.seal(fresh.encoded(), AAD)); file.finishWrite(stream) }
                    catch (e: Exception) { file.failWrite(stream); throw e }
                }.onFailure { AndroidAgentLogger.warn("hdc key not saved: ${it.javaClass.simpleName}") }
            }
            cached = key
            return key
        }

        private const val AAD = "pang-hdc-key"
    }
}
