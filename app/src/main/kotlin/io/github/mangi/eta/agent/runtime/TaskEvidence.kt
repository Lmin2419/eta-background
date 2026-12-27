package io.github.mangi.eta.agent.runtime

import java.lang.ref.WeakReference
import org.json.JSONArray
import android.content.Context
import io.github.mangi.eta.core.StorageUsage
import android.graphics.Bitmap
import android.os.Environment
import io.github.mangi.eta.agent.model.AgentModelClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.SimpleFileVisitor
import java.nio.file.Path
import java.nio.file.LinkOption
import java.nio.file.FileVisitResult
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal data class EvidenceDocument(val relativePath: String, val snapshot: File?) {
    val name get() = relativePath.substringAfterLast('/')
}
internal data class TaskAttachments(val screenshot: File?, val documents: List<EvidenceDocument>, val images: List<String>, val openedUrl: String?)

/** All readers and writers live in the app process. Only committed artifacts are exposed to the viewer. */
internal class TaskEvidenceStore(private val root: File, private val quota: Long = 200L * 1024 * 1024) {
    private val updates = MutableStateFlow(0L)
    val changes: StateFlow<Long> get() = updates
    private var generation = 0L
    @Synchronized fun generation() = generation

    @Synchronized fun list(runId: String): TaskAttachments {
        val dir = directory(runId)
        val docs = dir.listFiles().orEmpty().filter { it.isDirectory }.sortedBy { it.name }.mapNotNull { slot ->
            val source = File(slot, "document").takeIf { it.isFile && it.length() <= 4096 }?.readText() ?: return@mapNotNull null
            if (!validRelative(source) || slot.name != hash(source)) return@mapNotNull null
            EvidenceDocument(source, slot.listFiles().orEmpty().singleOrNull { it.isFile && it.name.matches(PAYLOAD) })
        }
        val outputs = readOutputs(dir)
        val images = outputs.optJSONArray("images")
        return TaskAttachments(File(dir, "screen.webp").takeIf { it.isFile }, docs,
            List(images?.length() ?: 0) { images!!.getString(it) }, outputs.optString("url").takeIf { it.isNotBlank() })
    }

    private fun readOutputs(dir: File): JSONObject {
        val file = File(dir, "outputs.json")
        return if (file.isFile && file.length() <= 8192) runCatching { JSONObject(file.readText()) }.getOrElse { JSONObject() }
            else JSONObject()
    }

    @Synchronized fun recordOutput(runId: String, epoch: Long, tool: String, result: AgentModelClient.ToolResult) {
        if (epoch != generation || result.sensitive || result.content.length > 65536) return
        val out = JSONObject(result.content)
        if (!out.optBoolean("ok")) return
        val run = directory(runId)
        val data = readOutputs(run)
        when (tool) {
            "generate_image" -> {
                val images = out.optJSONArray("images") ?: return
                val old = data.optJSONArray("images") ?: JSONArray()
                val ids = (List(old.length()) { old.optString(it) } + List(minOf(images.length(), 24)) {
                    images.optJSONObject(it)?.optString("id").orEmpty()
                }).filter { it.matches(Regex("img_[0-9]+_[a-zA-Z0-9-]{1,16}")) }.distinct().takeLast(24)
                if (ids.isEmpty()) return
                data.put("images", JSONArray(ids))
            }
            "browser_use" -> {
                if (out.optString("tool") != tool || out.optString("action") != "navigate") return
                val url = out.optString("url")
                if (url.length > 2048) return
                val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return
                if (uri.scheme !in setOf("https", "http") || uri.host.isNullOrBlank() ||
                    uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return
                data.put("url", url)
            }
            else -> return
        }
        check(run.isDirectory || run.mkdirs())
        write(File(run, "outputs.json")) { it.write(data.toString().toByteArray()) }
        trim(run)
    }

    fun recordFile(runId: String, epoch: Long, call: AgentModelClient.ToolCall, result: AgentModelClient.ToolResult) {
        if (result.sensitive || call.name !in setOf("write_file", "edit_file") || result.content.length > 16384) return
        val out = JSONObject(result.content)
        if (!out.optBoolean("ok") || out.optString("tool") != call.name || out.optString("environment") != "android") return
        val relative = publicDocument(out.optString("path")) ?: return
        // Only copy bytes supplied to a confirmed complete write. An append or edit points to the original.
        val snapshot = if (call.name == "write_file" && out.optString("mode") == "overwrite" &&
            out.optLong("size_bytes", -1) in 0..MAX_DOCUMENT_BYTES && call.argumentsJson.length <= MAX_DOCUMENT_BYTES * 2) {
            (JSONObject(call.argumentsJson).opt("content") as? String)?.toByteArray(Charsets.UTF_8)?.takeIf {
                it.size.toLong() == out.optLong("bytes_written", -1) && it.size.toLong() == out.optLong("size_bytes", -1)
            }
        } else null
        synchronized(this) {
            if (epoch != generation) return
            val run = directory(runId)
            val slot = File(run, hash(relative))
            check(slot.isDirectory || slot.mkdirs())
            // Invalidate an older copy first so a failed replacement never presents stale contents.
            slot.listFiles().orEmpty().filter { it.name.matches(PAYLOAD) }.forEach { Files.deleteIfExists(it.toPath()) }
            write(File(slot, "document")) { it.write(relative.toByteArray()) }
            if (snapshot != null) write(File(slot, "copy-" + hashBytes(snapshot))) { it.write(snapshot) }
            trim(run, slot)
        }
    }

    fun saveScreenshot(runId: String, epoch: Long, bitmap: Bitmap) {
        val edge = maxOf(bitmap.width, bitmap.height)
        if (edge < 1) return
        val scaled = if (edge <= 1280) bitmap else Bitmap.createScaledBitmap(bitmap,
            maxOf(1, bitmap.width * 1280 / edge), maxOf(1, bitmap.height * 1280 / edge), true)
        try {
            synchronized(this) {
                if (epoch != generation) return
                val run = directory(runId)
                check(run.isDirectory || run.mkdirs())
                write(File(run, "screen.webp"), maxBytes = 2L * 1024 * 1024) { stream ->
                    check(scaled.compress(Bitmap.CompressFormat.WEBP_LOSSY, 82, stream))
                }
                trim(run)
            }
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    @Synchronized fun usage(): StorageUsage {
        val files = root.walkTopDown().onEnter { !Files.isSymbolicLink(it.toPath()) }
            .filter { !Files.isSymbolicLink(it.toPath()) && it.isFile }.toList()
        val count = files.sumOf { file ->
            when (file.name) {
                "screen.webp", "document" -> 1L
                "outputs.json" -> readOutputs(file.parentFile!!).let {
                    (it.optJSONArray("images")?.length() ?: 0).toLong() + if (it.has("url")) 1 else 0
                }
                else -> 0L
            }
        }
        return StorageUsage(count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), files.sumOf { it.length() })
    }

    @Synchronized fun clear() {
        generation++
        try {
            val path = root.toPath()
            if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                // Walk without following links, including a link at the evidence root.
                Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
                    override fun visitFile(file: Path, attrs: BasicFileAttributes):
                        FileVisitResult {
                        Files.delete(file)
                        return FileVisitResult.CONTINUE
                    }
                    override fun postVisitDirectory(dir: Path, error: IOException?):
                        FileVisitResult {
                        if (error != null) throw error
                        Files.delete(dir)
                        return FileVisitResult.CONTINUE
                    }
                })
            }
        } finally { updates.value++ }
    }

    private fun trim(run: File, slot: File? = null) {
        val now = System.currentTimeMillis()
        run.setLastModified(now)
        if (slot != null) {
            slot.setLastModified(now)
            run.listFiles().orEmpty().filter { it.isDirectory && it != slot }.sortedByDescending { it.lastModified() }
                .drop(23).forEach { check(it.deleteRecursively()) }
        }
        val sizes = root.listFiles().orEmpty().filter { it.isDirectory }.associateWith { directory ->
            directory.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        var bytes = sizes.values.sum()
        for ((dir, size) in sizes.entries.sortedBy { it.key.lastModified() }) {
            if (bytes <= quota) break
            check(dir.deleteRecursively())
            bytes -= size
        }
        updates.value++
    }

    private fun directory(id: String): File {
        require(id.isNotBlank() && id.length <= 1024)
        return File(root, hash(id))
    }

    private fun write(target: File, maxBytes: Long = Long.MAX_VALUE, body: (OutputStream) -> Unit) {
        val tmp = File.createTempFile(".pending-", ".tmp", target.parentFile)
        try {
            tmp.outputStream().use { out -> body(out); out.fd.sync() }
            check(tmp.length() <= maxBytes)
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { tmp.delete() }
    }

    companion object {
        private const val MAX_DOCUMENT_BYTES = 2L * 1024 * 1024
        private val stores = mutableMapOf<File, WeakReference<TaskEvidenceStore>>()
        @Synchronized fun get(context: Context): TaskEvidenceStore {
            val dir = File(context.applicationContext.filesDir, "evidence").absoluteFile
            stores[dir]?.get()?.let { return it }
            stores.entries.removeAll { it.value.get() == null }
            return TaskEvidenceStore(dir).also { stores[dir] = WeakReference(it) }
        }
        private val PAYLOAD = Regex("copy-[a-f0-9]{64}")
        private fun hash(s: String) = hashBytes(s.toByteArray())
        private fun hashBytes(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

        internal fun publicDocument(path: String): String? {
            val prefixes = listOf(Environment.getExternalStorageDirectory().absolutePath + "/", "/storage/emulated/0/", "/sdcard/", "/storage/self/primary/")
            val prefix = prefixes.firstOrNull { path.startsWith(it) } ?: return null
            return path.removePrefix(prefix).takeIf(::validRelative)
        }
        internal fun validRelative(path: String): Boolean {
            val parts = path.split('/')
            return path.toByteArray().size <= 2048 && parts.size >= 2 && parts.first() in setOf("Documents", "Download") &&
                parts.all { it.isNotBlank() && !it.startsWith('.') && '\\' !in it && it.none(Char::isISOControl) }
        }
    }
}
