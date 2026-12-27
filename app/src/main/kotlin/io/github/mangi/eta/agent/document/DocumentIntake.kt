package io.github.mangi.eta.agent.document

import android.util.LruCache
import java.io.InterruptedIOException
import io.github.mangi.eta.core.catchUnlessCancelled
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.BoundedFileCopy
import io.github.mangi.eta.agent.model.AgentFileReference
import java.util.concurrent.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class AttachmentReadState(
    val bytes: Long = 0L, val size: Long = 0L,
    val unit: DocumentUnit? = null, val count: Int = 0, val error: Int? = null, val needsVision: Boolean = false,
    val attachmentOnly: Boolean = false,
)

/** One status per opaque handle. No payload in Compose state; the bounded cache holds the model preview. */
internal object DocumentIntake {
    private val status = MutableStateFlow<Map<String, AttachmentReadState>>(emptyMap())
    val states = status.asStateFlow()
    private val previews = LruCache<String, DocumentSlice>(6)

    private fun set(path: String, state: AttachmentReadState) {
        status.update { current ->
            val recent = if (current.size >= 128 && path !in current) current - current.keys.first() else current
            recent + (path to state)
        }
    }

    fun blockReason(refs: List<AgentFileReference>): Int? {
        for (ref in refs) {
            val state = status.value[ref.absolutePath] ?: continue
            if (state.error != null) return state.error
            if (state.unit == null && !state.attachmentOnly) return R.string.doc_reading
        }
        return null
    }

    // Archives and media are opaque attachments. No extraction, decoder or byte upload.
    fun attachmentOnly(path: String) =
        DocumentShelf.alias(path)?.let { !DocumentReader.supports(it.substringAfterLast('.')) } == true

    fun cached(path: String): DocumentSlice? = previews.get(path)

    fun preview(context: Context, path: String): DocumentSlice {
        previews.get(path)?.let { return it }
        val snapshot = DocumentShelf.snapshot(context, path)
        val result = DocumentReader.read(snapshot, budget = 1400)
        previews.put(path, result)
        set(path, AttachmentReadState(snapshot.length(), snapshot.length(), result.unit, result.count, needsVision = result.image != null))
        return result
    }

    fun remove(context: Context, ref: AgentFileReference) {
        val path = ref.absolutePath
        previews.remove(path)
        status.update { it - path }
        DocumentShelf.discardDraft(context, ref)
    }

    /** Run on IO; publish on the main thread only while the original draft still owns the request. */
    suspend fun select(
        context: Context, uri: Uri, original: AgentFileReference? = null,
        publish: suspend (AgentFileReference) -> Boolean,
    ): Int? {
        val resolver = context.contentResolver
        if (uri.scheme != "content") return R.string.capability_import_denied
        var label = uri.lastPathSegment.orEmpty().substringAfterLast('/')
        var size: Long? = null
        catchUnlessCancelled {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val length = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (name >= 0 && !cursor.isNull(name)) label = cursor.getString(name)
                    if (length >= 0 && !cursor.isNull(length)) size = cursor.getLong(length).takeIf { it >= 0 }
                }
            }
        }
        label = label.substringAfterLast('/').substringAfterLast('\\').trim()
        if (label.substringAfterLast('.', "").isEmpty()) {
            val type = catchUnlessCancelled { resolver.getType(uri) }.getOrNull()
            MimeTypeMap.getSingleton().getExtensionFromMimeType(type)?.let { label += ".$it" }
        }
        val ref = try { DocumentShelf.allocate(label) } catch (error: DocumentException) { return error.reason.messageRes }
        val path = ref.absolutePath
        if (original != null && (size ?: 0) > DocumentReader.MAX_BYTES) {
            // Large originals are path references only. Do not copy them into the reader.
            publish(original)
            return null
        }
        set(path, AttachmentReadState(size = size ?: 0))
        if (!publish(ref)) {
            status.update { it - path }
            return null
        }
        val failure = try {
            val input = resolver.openInputStream(uri) ?: reject(DocumentFailure.Unavailable)
            var reported = -1L
            input.use { stream ->
                DocumentShelf.copy(context, ref, stream, size) { done, total ->
                    if (path !in status.value) throw InterruptedIOException()
                    if (done - reported >= 256 * 1024 || done == total) {
                        set(path, AttachmentReadState(done, total))
                        reported = done
                    }
                }
            }
            if (path !in status.value) {
                DocumentShelf.discardDraft(context, ref)
                return null
            }
            original?.let { DocumentShelf.rememberSource(context, ref, it.absolutePath) }
            if (attachmentOnly(path)) {
                val length = DocumentShelf.snapshot(context, path).length()
                set(path, AttachmentReadState(length, length, attachmentOnly = true))
            } else {
                preview(context, path)
            }
            null
        } catch (e: CancellationException) {
            remove(context, ref)
            throw e
        } catch (e: DocumentException) {
            e.reason.messageRes
        } catch (_: BoundedFileCopy.InsufficientStorageException) {
            R.string.capability_import_insufficient_storage
        } catch (_: Exception) {
            R.string.doc_unavailable
        }
        if (failure != null && path in status.value) {
            DocumentShelf.discardDraft(context, ref)
            set(path, AttachmentReadState(error = failure))
        }
        return null
    }
}
