package io.github.mangi.eta.agent.operate

import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewArchiveCleanup38Test {
    @Test fun abandonedFilesAreRemovedOnlyWhenTheArchiveLockIsFree() {
        val dir = Files.createTempDirectory("review-cleanup").toFile()
        val old = ReviewArchive.directory
        try {
            ReviewArchive.directory = dir
            ReviewArchive.save(JSONObject().put("n", 1))
            val saved = ReviewArchive.recent().single()
            val other = File(dir, "notes.tmp").apply { writeText("other") }
            val similar = File(dir, "run-notes.tmp").apply { writeText("other") }
            val folder = File(dir, "run19.tmp").apply { mkdir() }
            val pending = File.createTempFile("run", ".tmp", dir).apply { writeText("sample labels") }
            RandomAccessFile(File(dir, ".archive.lock"), "rw").use { file ->
                file.channel.lock().use {
                    assertEquals(listOf(saved), ReviewArchive.recent())
                    assertTrue(pending.isFile)
                }
            }
            assertEquals(listOf(saved), ReviewArchive.recent())
            assertFalse(pending.exists())
            val partial = File(dir, "run4201.tmp").apply { writeText("{") }
            ReviewArchive.save(JSONObject().put("n", 2))
            assertFalse(partial.exists())
            assertEquals(2, ReviewArchive.recent().size)
            ReviewArchive.clear()
            assertTrue(ReviewArchive.recent().isEmpty())
            assertTrue(other.isFile && similar.isFile && folder.isDirectory)
        } finally {
            ReviewArchive.directory = old
            dir.deleteRecursively()
        }
    }
}
