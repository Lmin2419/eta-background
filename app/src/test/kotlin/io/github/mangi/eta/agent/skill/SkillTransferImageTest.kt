package io.github.mangi.eta.agent.skill

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import io.github.mangi.eta.agent.roleplay.CharacterQr
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SkillTransferImageTest {
    @Test fun selectedQrPinsItsLinkAndRejectsOtherPayloads() {
        val context = RuntimeEnvironment.getApplication()
        val uri = Uri.parse("content://example/skill.png")
        fun registerQr(text: String) {
            val image = requireNotNull(CharacterQr.render(text))
            val png = ByteArrayOutputStream()
            check(image.compress(Bitmap.CompressFormat.PNG, 100, png))
            image.recycle()
            shadowOf(context.contentResolver).registerInputStream(uri, png.toByteArray().inputStream())
        }
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("SKILL.md"))
            zip.write("---\nname: timer\ndescription: Keep time\n---\n".toByteArray())
            zip.closeEntry()
        }
        val link = requireNotNull(SkillTransfer.encode(bytes.toByteArray()))
        registerQr(link)
        val reviewed = SkillTransferSource.forPreview(context, uri.toString())
        assertEquals(link, reviewed)
        registerQr("https://example.org/")
        assertThrows(IOException::class.java) { SkillTransferSource.forPreview(context, uri.toString()) }
        val actual = SkillTransferSource.open(context, Uri.parse(reviewed)).use { it.readBytes() }
        org.junit.Assert.assertArrayEquals(bytes.toByteArray(), actual)
    }
}
