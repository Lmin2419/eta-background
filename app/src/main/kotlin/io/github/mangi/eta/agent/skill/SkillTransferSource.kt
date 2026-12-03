package io.github.mangi.eta.agent.skill

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import io.github.mangi.eta.agent.roleplay.CharacterQr
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

internal object SkillTransferSource {
    fun open(context: Context, uri: Uri): InputStream {
        if (uri.scheme == ContentResolver.SCHEME_CONTENT)
            return context.contentResolver.openInputStream(uri) ?: throw IOException()
        return SkillTransfer.decode(uri.toString())?.inputStream() ?: throw IOException()
    }

    /** An image is just a carrier. Confirm and install the exact link decoded during preview. */
    fun forPreview(context: Context, value: String): String {
        val uri = Uri.parse(value)
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) {
            require(SkillTransfer.decode(value) != null)
            return value
        }
        open(context, uri).buffered().use { input ->
            input.mark(8)
            val header = ByteArray(8)
            var length = 0
            while (length < header.size) {
                val n = input.read(header, length, header.size - length)
                if (n < 0) break
                length += n
            }
            val png = header.contentEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
            if (!png && !CharacterQr.isJpeg(header)) return value
            input.reset()
            val image = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (image.size() + n > 16 * 1024 * 1024) throw IOException()
                image.write(buffer, 0, n)
            }
            val link = CharacterQr.read(image.toByteArray()) ?: throw IOException()
            if (SkillTransfer.decode(link) == null) throw IOException()
            return link
        }
    }
}
