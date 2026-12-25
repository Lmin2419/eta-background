package io.github.mangi.eta.ui.export

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LongImageGallerySave39Test {
    private val png = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aS5cAAAAASUVORK5CYII=",
    )

    private class Destination : LongImageGallerySave.Destination<Int> {
        val created = linkedSetOf<Int>()
        val bytes = linkedMapOf<Int, ByteArrayOutputStream>()
        val removed = mutableListOf<Int>()
        var committed = listOf<Int>()
        var failOpen: Int? = null
        var failPublish = false
        var failCleanup: Int? = null
        var onPublish: () -> Unit = {}
        override fun insertPending(page: Int): Int = page.also { check(created.add(it)) }
        override fun open(target: Int): OutputStream {
            if (target == failOpen) throw IOException()
            return ByteArrayOutputStream().also { bytes[target] = it }
        }

        override fun publish(targets: List<Int>) {
            check(created.toList() == targets)
            check(bytes.keys.toList() == targets)
            if (failPublish) throw IOException()
            committed = targets
            onPublish()
        }

        override fun remove(target: Int): Boolean {
            removed.add(target)
            if (target == failCleanup) return false
            created.remove(target)
            bytes.remove(target)
            return true
        }
    }

    private fun fixture(run: (File, List<File>) -> Unit) {
        val cache = Files.createTempDirectory("long-image-gallery39").toFile()
        try {
            val directory = File(cache, "conversation-long-image-preview/preview39-fixture").apply { mkdirs() }
            val pages = (1..2).map { index ->
                File(directory, "page-$index.png").apply { writeBytes(png) }
            }
            run(cache, pages)
        } finally {
            cache.deleteRecursively()
        }
    }

    @Test fun allPagesCopiedBeforePublication() = fixture { cache, pages ->
        val sink = Destination()
        assertEquals(LongImageGallerySave.Outcome.Saved(2), LongImageGallerySave.save(cache, pages, sink))
        assertEquals(listOf(1, 2), sink.committed)
        sink.bytes.values.forEach { assertArrayEquals(png, it.toByteArray()) }
        assertTrue(sink.removed.isEmpty())
        assertTrue(pages.all { it.exists() })
    }

    @Test fun streamFailureNoPublishAndRollbackOnlyOwnPendingRows() = fixture { cache, pages ->
        val sink = Destination().apply { failOpen = 2 }
        assertEquals(LongImageGallerySave.Outcome.Failed(true), LongImageGallerySave.save(cache, pages, sink))
        assertEquals(emptyList<Int>(), sink.committed)
        assertEquals(listOf(2, 1), sink.removed)
        assertTrue(sink.created.isEmpty())
    }

    @Test fun publicationFailureCleanupStatusIsExplicit() = fixture { cache, pages ->
        val sink = Destination().apply { failPublish = true; failCleanup = 1 }
        assertEquals(LongImageGallerySave.Outcome.Failed(false), LongImageGallerySave.save(cache, pages, sink))
        assertEquals(listOf(2, 1), sink.removed)
        assertEquals(setOf(1), sink.created)
    }

    @Test fun cancellationBeforePublicationRollsBack() = fixture { cache, pages ->
        val sink = Destination()
        val result = LongImageGallerySave.save(cache, pages, sink) { sink.created.isNotEmpty() }
        assertEquals(LongImageGallerySave.Outcome.Cancelled(true), result)
        assertTrue(sink.committed.isEmpty())
        assertEquals(listOf(1), sink.removed)
    }

    @Test fun cancellationRacingWithSuccessfulPublicationDoesNotReportFailure() = fixture { cache, pages ->
        var cancelled = false
        val sink = Destination().apply { onPublish = { cancelled = true } }
        assertEquals(LongImageGallerySave.Outcome.Saved(2), LongImageGallerySave.save(cache, pages, sink) { cancelled })
        assertEquals(listOf(1, 2), sink.committed)
    }

    @Test fun rejectsOutsideOrReorderedPagesWithoutDestinationRows() = fixture { cache, pages ->
        val outside = File(cache, "page-1.png").apply { writeBytes(png) }
        for (input in listOf(listOf(outside), pages.asReversed())) {
            val sink = Destination()
            assertEquals(LongImageGallerySave.Outcome.Failed(true), LongImageGallerySave.save(cache, input, sink))
            assertTrue(sink.created.isEmpty())
        }
    }

    @Test fun damagedSecondPageRollsBackFirst() = fixture { cache, pages ->
        pages[1].writeBytes(ByteArray(12))
        val sink = Destination()
        assertEquals(LongImageGallerySave.Outcome.Failed(true), LongImageGallerySave.save(cache, pages, sink))
        assertTrue(sink.committed.isEmpty())
        assertEquals(listOf(1), sink.removed)
    }

    @Test fun oversizedPreviewRejectedBeforeWriting() = fixture { cache, pages ->
        java.io.RandomAccessFile(pages[0], "rw").use { it.setLength(LongImageGallerySave.MAX_BYTES + 1) }
        val sink = Destination()
        assertEquals(LongImageGallerySave.Outcome.Failed(true), LongImageGallerySave.save(cache, pages, sink))
        assertTrue(sink.created.isEmpty())
    }
}
