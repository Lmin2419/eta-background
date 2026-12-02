package io.github.mangi.eta.data.repository

import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import io.github.mangi.eta.R
import io.github.mangi.eta.core.AppStrings
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** V1 binds the complete fixed header to a Tink AES256-GCM-HKDF stream. */
internal object EtaBackupEncryption {
    private val magic = "ETABACK!".toByteArray(Charsets.US_ASCII)
    private const val VERSION = 1
    private const val SALT_BYTES = 16
    private const val ITERATIONS = 600_000

    fun isEncrypted(input: BufferedInputStream): Boolean {
        input.mark(magic.size)
        try {
            return magic.all { input.read() == it.toInt() }
        } finally {
            input.reset()
        }
    }

    fun encrypt(output: OutputStream, password: CharArray): OutputStream {
        require(password.isNotEmpty())
        val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
        val header = magic + VERSION.toByte() + salt
        val cipher = primitive(password, salt)
        output.write(header)
        // Finalizing the encrypted stream must not close the caller's document.
        val target = object : FilterOutputStream(output) {
            override fun write(bytes: ByteArray, offset: Int, length: Int) = out.write(bytes, offset, length)
            override fun close() = flush()
        }
        return cipher.newEncryptingStream(target, header)
    }

    fun open(input: InputStream, password: CharArray?): InputStream {
        val source = input.buffered()
        if (!isEncrypted(source)) {
            if (password != null) throw unreadable()
            return source
        }
        val header = ByteArray(magic.size + 1 + SALT_BYTES)
        try {
            DataInputStream(source).readFully(header)
        } catch (failure: EOFException) {
            throw unreadable(failure)
        }
        if (header[magic.size].toInt() != VERSION) {
            throw EtaBackupException(AppStrings.get(R.string.backup_encryption_version, "此版本无法读取该加密备份"))
        }
        if (password == null || password.isEmpty()) throw unreadable()
        val salt = header.copyOfRange(magic.size + 1, header.size)
        val decrypted = primitive(password, salt).newDecryptingStream(source, header)
        // The JSON stager reads through END_DOCUMENT before any restore callback or write.
        return object : FilterInputStream(decrypted) {
            override fun read(): Int = checked { super.read() }
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
                checked { super.read(bytes, offset, length) }
        }
    }

    private inline fun checked(read: () -> Int): Int = try {
        read()
    } catch (failure: IOException) {
        throw unreadable(failure)
    }

    private fun unreadable(cause: Throwable? = null) = EtaBackupException(
        AppStrings.get(R.string.backup_encryption_unreadable, "密码错误或备份文件已损坏"), cause,
    )

    private fun primitive(password: CharArray, salt: ByteArray): AesGcmHkdfStreaming {
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        try {
            val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            try {
                return AesGcmHkdfStreaming(key, "HmacSha256", 32, 1024 * 1024, 0)
            } finally {
                key.fill(0)
            }
        } finally {
            spec.clearPassword()
        }
    }
}
