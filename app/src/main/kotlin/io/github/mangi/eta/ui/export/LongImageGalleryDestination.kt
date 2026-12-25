package io.github.mangi.eta.ui.export

import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID

/** Same scoped-storage collection and relative directory as GeneratedImageStore. No permission. */
internal object LongImageGalleryDestination {
    fun save(
        context: Context,
        pages: List<File>,
        cancelled: () -> Boolean = { false },
    ): LongImageGallerySave.Outcome {
        val app = context.applicationContext
        val resolver = app.contentResolver
        val batchId = UUID.randomUUID().toString()
        val destination = object : LongImageGallerySave.Destination<Uri> {
            override fun insertPending(page: Int): Uri {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "Eta_long_${batchId}_${page}.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Eta")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                return resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Gallery insert failed")
            }

            override fun open(target: Uri): OutputStream =
                resolver.openOutputStream(target, "w") ?: throw IOException("Gallery stream unavailable")

            override fun publish(targets: List<Uri>) {
                val operations = ArrayList<ContentProviderOperation>(targets.size)
                targets.forEach { uri ->
                    operations.add(ContentProviderOperation.newUpdate(uri)
                        .withValue(MediaStore.Images.Media.IS_PENDING, 0)
                        .withExpectedCount(1)
                        .build())
                }
                val results = resolver.applyBatch(MediaStore.AUTHORITY, operations)
                if (results.size != targets.size || results.any { it.count != 1 }) {
                    throw IOException("Gallery publication failed")
                }
            }

            override fun remove(target: Uri): Boolean = resolver.delete(target, null, null) == 1
        }
        return LongImageGallerySave.save(app.cacheDir, pages, destination, cancelled)
    }
}
