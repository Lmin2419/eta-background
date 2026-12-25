package io.github.mangi.eta.data.importer

import java.nio.file.Files
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ExternalChatPreviewTest {
    private fun row(id: String) = """{"uuid":"$id","name":"Synthetic $id","chat_messages":[{"sender":"human","text":"message $id"}]}"""
    private val fixture = "[${row("a")},${row("b")}]"

    @Test fun stagedPreviewUsesExactSelectionAndClearsFile() {
        val directory = Files.createTempDirectory("synthetic-preview").toFile()
        try {
            val bytes = fixture.toByteArray()
            val preview = ExternalChatPreview.stage(directory, bytes.inputStream())
            bytes.fill(0)
            assertEquals(2, preview.items.size)
            val written = mutableListOf<String>()
            preview.use {
                val receipt = preview.applySelection(setOf(preview.items.last().key)) { chat ->
                    written.add(chat.id)
                    true
                }
                assertEquals(ExternalChatPreview.Receipt(1, 0, false), receipt)
            }
            assertEquals(listOf("b"), written)
            assertTrue(directory.listFiles().orEmpty().isEmpty())
        } finally { directory.deleteRecursively() }
    }

    @Test fun malformedTailNeverExposesPreviewAndDeletesStaging() {
        val directory = Files.createTempDirectory("synthetic-preview").toFile()
        try {
            try {
                ExternalChatPreview.stage(directory, "[${row("a")},".byteInputStream())
                fail("Malformed document")
            } catch (_: ExternalChatReader.Rejected) { }
            assertTrue(directory.listFiles().orEmpty().isEmpty())
        } finally { directory.deleteRecursively() }
    }

    @Test fun truncatedZipCentralDirectoryCannotBecomePreview() {
        val output = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(output).use { zip ->
            zip.putNextEntry(java.util.zip.ZipEntry("conversations.json"))
            zip.write(fixture.toByteArray())
            zip.closeEntry()
        }
        val bytes = output.toByteArray()
        val directory = Files.createTempDirectory("synthetic-preview").toFile()
        try {
            try {
                ExternalChatPreview.stage(directory, bytes.copyOf(bytes.size - 22).inputStream())
                fail("Missing ZIP trailer")
            } catch (failure: ExternalChatReader.Rejected) {
                assertEquals(ExternalChatReader.Problem.INVALID, failure.problem)
            }
            assertTrue(directory.listFiles().orEmpty().isEmpty())
        } finally { directory.deleteRecursively() }
    }

    @Test fun cancellationReportsCompletedAndClearsStaging() {
        val directory = Files.createTempDirectory("synthetic-preview").toFile()
        try {
            ExternalChatPreview.stage(directory, fixture.byteInputStream()).use { preview ->
                var committed = 0
                val receipt = preview.applySelection(preview.items.map { it.key }.toSet(), check = {
                    if (committed == 1) throw CancellationException()
                }) { committed++; true }
                assertEquals(ExternalChatPreview.Receipt(1, 0, true), receipt)
            }
            assertTrue(directory.listFiles().orEmpty().isEmpty())
        } finally { directory.deleteRecursively() }
    }

    @Test fun skippedIdentityIsCountedWithoutClaimingInsertion() {
        val directory = Files.createTempDirectory("synthetic-preview").toFile()
        try {
            ExternalChatPreview.stage(directory, fixture.byteInputStream()).use { preview ->
                val receipt = preview.applySelection(preview.items.map { it.key }.toSet()) { false }
                assertEquals(ExternalChatPreview.Receipt(0, 2, false), receipt)
            }
        } finally { directory.deleteRecursively() }
    }
}
