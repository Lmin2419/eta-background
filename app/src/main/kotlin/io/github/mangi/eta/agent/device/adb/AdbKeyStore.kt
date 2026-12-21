package io.github.mangi.eta.agent.device.adb

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import io.github.mangi.eta.core.AndroidAgentLogger
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * PANG 的 ADB 钥匙存在 `noBackupFilesDir/adb/adbkey.bin`：私钥（PKCS#8）用系统 KeyStore 里的 AES 密钥加密，
 * 不进备份、不出手机。读不出来（换机、清数据、KeyStore 丢了）就重新生成，届时要重新配对一次。
 */
internal object AdbKeyStore {
    private const val WRAP_ALIAS = "pang_adb_key_wrap_v1"
    private const val AAD = "pang-adb-key"
    private const val IV_SIZE = 12
    @Volatile private var cached: AdbKey? = null

    /** 第一次要生成 RSA 2048，几百毫秒，放后台线程调。返回值第二项为 true 表示这次是新生成的。 */
    @Synchronized
    fun loadOrCreate(context: Context): Pair<AdbKey, Boolean> {
        cached?.let { return it to false }
        val file = AtomicFile(File(File(context.applicationContext.noBackupFilesDir, "adb"), "adbkey.bin"))
        val existing = if (file.baseFile.exists()) {
            runCatching { AdbKey.fromPkcs8(decrypt(file.readFully())) }
                .onFailure { AndroidAgentLogger.warn("ADB key unreadable, generating a new one: ${it.javaClass.simpleName}") }
                .getOrNull()
        } else null
        if (existing != null) {
            cached = existing
            return existing to false
        }
        val key = AdbKey.generate()
        runCatching {
            file.baseFile.parentFile?.mkdirs()
            val stream = file.startWrite()
            try {
                stream.write(encrypt(key.privateKeyPkcs8()))
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            }
        }.onFailure { AndroidAgentLogger.warn("ADB key not saved: ${it.javaClass.simpleName}") }
        cached = key
        return key to true
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrapKey(create = true))
        cipher.updateAAD(AAD.toByteArray())
        return cipher.iv + cipher.doFinal(plain).also { plain.fill(0) }
    }

    private fun decrypt(payload: ByteArray): ByteArray {
        check(payload.size > IV_SIZE + 16)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, wrapKey(create = false), GCMParameterSpec(128, payload, 0, IV_SIZE))
        cipher.updateAAD(AAD.toByteArray())
        return cipher.doFinal(payload, IV_SIZE, payload.size - IV_SIZE)
    }

    private fun wrapKey(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(WRAP_ALIAS, null) as? SecretKey)?.let { return it }
        check(create) { "wrap key missing" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(WRAP_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            generateKey()
        }
    }
}
