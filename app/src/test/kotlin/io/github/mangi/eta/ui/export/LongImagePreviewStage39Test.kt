package io.github.mangi.eta.ui.export

import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LongImagePreviewStage39Test {
    @get:Rule val tmp = TemporaryFolder()
    private val labels = ConversationLongImage.Labels("You", "PANG") { "$it image(s) not included" }
    private val palette = ConversationLongImage.Palette(Color.WHITE, Color.BLACK, Color.DKGRAY, Color.LTGRAY)
    private val blocks = listOf(
        ConversationLongImage.Block(ConversationLongImage.Speaker.USER, "Synthetic question"),
        ConversationLongImage.Block(ConversationLongImage.Speaker.ASSISTANT, "Synthetic answer line\n".repeat(800)),
    )

    @Test fun allPagesMustBeGeneratedBeforePreviewAndCloseRemovesOnlyOwnFiles() {
        val cache = tmp.newFolder()
        val unrelated = File(cache, "other").apply { writeText("synthetic") }
        val result = LongImagePreviewStage.prepare(cache, blocks, labels, palette)
        assertTrue(result.files.size > 1)
        for ((i, file) in result.files.withIndex()) {
            assertEquals("page-${i + 1}.png", file.name)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, options)
            assertEquals(1080, options.outWidth)
            assertTrue(options.outHeight in 1..ConversationLongImage.MAX_PAGE_HEIGHT)
        }
        result.close()
        assertTrue(result.files.none { it.exists() })
        assertTrue(unrelated.isFile)
    }

    @Test fun budgetFailureRemovesPartialPages() {
        val cache = tmp.newFolder()
        assertThrows(IOException::class.java) {
            LongImagePreviewStage.prepare(cache, blocks, labels, palette, byteLimit = 1)
        }
        assertTrue(cache.walkTopDown().none { it.isFile })
    }

    @Test fun cancellationAfterPartialWriteRemovesEveryPage() {
        val cache = tmp.newFolder()
        var wrote = false
        assertThrows(IOException::class.java) {
            LongImagePreviewStage.prepare(cache, blocks, labels, palette, cancelled = {
                cache.walkTopDown().any { it.isFile && it.length() > 0 }.also { if (it) wrote = true }
            })
        }
        assertTrue(wrote)
        assertTrue(cache.walkTopDown().none { it.isFile })
    }
}
