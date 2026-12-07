package io.github.mangi.eta.agent.fastlane

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import io.github.mangi.eta.agent.model.AgentHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * 22 号方案第 0b 期：本地模型文件。模型不进 APK，用到时从魔搭下载（断点续传、只在不计流量的网络、
 * 下完校验 SHA-256），或从文件导入。存在 `files/fastlane/models/`。
 */
internal object LocalModels {
    data class Entry(val id: String, val title: String, val file: String, val url: String, val bytes: Long, val sha256: String)

    val catalog = listOf(
        Entry(
            id = "qwen35-0.8b-q4_0",
            title = "Qwen3.5 0.8B",
            file = "Qwen3.5-0.8B-Q4_0.gguf",
            url = "https://modelscope.cn/models/unsloth/Qwen3.5-0.8B-GGUF/resolve/master/Qwen3.5-0.8B-Q4_0.gguf",
            bytes = 507_154_688L,
            sha256 = "444406ddd926550c724ec18d5120a9d40ded44908a063b0e66e9a7e5464c652c",
        ),
        Entry(
            id = "qwen35-2b-q4_0",
            title = "Qwen3.5 2B",
            file = "Qwen3.5-2B-Q4_0.gguf",
            url = "https://modelscope.cn/models/unsloth/Qwen3.5-2B-GGUF/resolve/master/Qwen3.5-2B-Q4_0.gguf",
            bytes = 1_214_873_856L,
            sha256 = "cd70221bebaee0503e0f6717e174250cd7825aa88438b3aabec9ad55731d9bb1",
        ),
    )
    const val IMPORTED_ID = "imported"
    private const val IMPORTED_FILE = "imported.gguf"
    private const val DONE_SUFFIX = ".ok"
    private const val PART_SUFFIX = ".part"
    private const val SPARE_BYTES = 200L * 1024 * 1024

    sealed interface State {
        data object Missing : State
        data class Downloading(val done: Long, val total: Long) : State
        data class WaitingWifi(val done: Long, val total: Long) : State
        data class Paused(val done: Long, val total: Long) : State
        data object Verifying : State
        data class Ready(val bytes: Long) : State
        /** code：NETWORK、CHECKSUM、NO_SPACE、NOT_GGUF、IO */
        data class Failed(val code: String, val done: Long, val total: Long) : State
    }

    @Volatile private var directory: File? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = mutableMapOf<String, Job>()
    private val mutableStates = MutableStateFlow<Map<String, State>>(emptyMap())
    val states: StateFlow<Map<String, State>> get() = mutableStates

    fun init(context: Context) {
        if (directory != null) return
        useDirectory(File(File(context.applicationContext.filesDir, "fastlane"), "models"))
    }

    internal fun useDirectoryForTest(target: File?) {
        jobs.values.forEach(Job::cancel)
        jobs.clear()
        directory = null
        mutableStates.value = emptyMap()
        if (target != null) useDirectory(target)
    }

    private fun useDirectory(target: File) {
        directory = target
        mutableStates.value = (catalog.map { it.id } + IMPORTED_ID).associateWith(::diskState)
    }

    private fun entry(id: String) = catalog.firstOrNull { it.id == id }
    private fun fileName(id: String) = entry(id)?.file ?: IMPORTED_FILE.takeIf { id == IMPORTED_ID }

    /** 已就绪的模型文件；没有就是 null。 */
    fun file(id: String): File? {
        val dir = directory ?: return null
        val name = fileName(id) ?: return null
        val target = File(dir, name)
        return target.takeIf { it.isFile && File(dir, name + DONE_SUFFIX).isFile }
    }

    private fun diskState(id: String): State {
        val dir = directory ?: return State.Missing
        val name = fileName(id) ?: return State.Missing
        file(id)?.let { return State.Ready(it.length()) }
        val total = entry(id)?.bytes ?: 0L
        val part = File(dir, name + PART_SUFFIX)
        return if (part.isFile && part.length() > 0) State.Paused(part.length(), total) else State.Missing
    }

    private fun publish(id: String, state: State) = mutableStates.update { it + (id to state) }

    fun isRunning(id: String): Boolean = jobs[id]?.isActive == true

    /** 开始或继续下载；已在下载就什么也不做。 */
    @Synchronized
    fun download(context: Context, id: String) {
        val model = entry(id) ?: return
        val dir = directory ?: return
        if (isRunning(id)) return
        val app = context.applicationContext
        jobs[id] = scope.launch { fetch(app, model, dir) }
    }

    @Synchronized
    fun pause(id: String) {
        jobs.remove(id)?.cancel()
        publish(id, diskState(id))
    }

    @Synchronized
    fun delete(id: String) {
        jobs.remove(id)?.cancel()
        val dir = directory ?: return
        val name = fileName(id) ?: return
        listOf(name, name + PART_SUFFIX, name + DONE_SUFFIX).forEach { File(dir, it).delete() }
        publish(id, State.Missing)
    }

    /** 不计流量的网络（一般是 Wi-Fi）才下载。 */
    fun unmetered(context: Context): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private suspend fun fetch(context: Context, model: Entry, dir: File) {
        dir.mkdirs()
        val part = File(dir, model.file + PART_SUFFIX)
        val client = AgentHttpClient.client.newBuilder()
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .build()
        var failures = 0
        while (part.length() < model.bytes) {
            coroutineContext.ensureActive()
            val have = part.length()
            if (dir.usableSpace < model.bytes - have + SPARE_BYTES) {
                publish(model.id, State.Failed("NO_SPACE", have, model.bytes)); return
            }
            if (!unmetered(context)) {
                publish(model.id, State.WaitingWifi(have, model.bytes))
                delay(5_000)
                continue
            }
            publish(model.id, State.Downloading(have, model.bytes))
            try {
                val request = Request.Builder().url(model.url).header("Range", "bytes=$have-").build()
                client.newCall(request).execute().use { response ->
                    val append = when (response.code) {
                        206 -> true
                        200 -> false
                        // 服务器不认这个起点：从头再来。
                        416 -> { part.delete(); throw IOException("range") }
                        else -> throw IOException("http ${response.code}")
                    }
                    val body = response.body
                    FileOutputStream(part, append).use { out ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(256 * 1024)
                            var written = if (append) have else 0L
                            var sinceCheck = 0L
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                out.write(buffer, 0, read)
                                written += read
                                sinceCheck += read
                                if (sinceCheck >= 4L * 1024 * 1024) {
                                    sinceCheck = 0
                                    publish(model.id, State.Downloading(written, model.bytes))
                                    // 中途切到流量就停，等回到 Wi-Fi 再从这里接着下。
                                    if (!unmetered(context)) break
                                }
                                if (written > model.bytes) throw IOException("oversize")
                            }
                        }
                    }
                }
                failures = 0
            } catch (error: IOException) {
                coroutineContext.ensureActive()
                if (part.length() > model.bytes) part.delete()
                if (++failures > 5) { publish(model.id, State.Failed("NETWORK", part.length(), model.bytes)); return }
                delay(3_000L * failures)
            }
        }
        publish(model.id, State.Verifying)
        val digest = runCatching { sha256(part) }.getOrNull()
        if (digest != model.sha256) {
            part.delete()
            publish(model.id, State.Failed("CHECKSUM", 0, model.bytes))
            return
        }
        val target = File(dir, model.file)
        if (!part.renameTo(target)) { publish(model.id, State.Failed("IO", 0, model.bytes)); return }
        File(dir, model.file + DONE_SUFFIX).writeText(digest)
        publish(model.id, State.Ready(target.length()))
    }

    /** 从文件导入：只认 GGUF 开头，复制进私有目录。返回错误码，成功为 null。 */
    suspend fun import(context: Context, uri: Uri): String? {
        val dir = directory ?: return "IO"
        dir.mkdirs()
        val part = File(dir, IMPORTED_FILE + PART_SUFFIX)
        publish(IMPORTED_ID, State.Verifying)
        val code = runCatching {
            val resolver = context.contentResolver
            val input = resolver.openInputStream(uri) ?: return@runCatching "IO"
            input.use { stream ->
                val head = ByteArray(4)
                var got = 0
                while (got < 4) { val read = stream.read(head, got, 4 - got); if (read < 0) break; got += read }
                if (got != 4 || String(head, Charsets.US_ASCII) != "GGUF") return@runCatching "NOT_GGUF"
                FileOutputStream(part).use { out ->
                    out.write(head)
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = stream.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                    }
                }
            }
            null
        }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else "IO" }
        if (code != null) {
            part.delete()
            publish(IMPORTED_ID, diskState(IMPORTED_ID))
            return code
        }
        val target = File(dir, IMPORTED_FILE)
        target.delete()
        if (!part.renameTo(target)) { part.delete(); publish(IMPORTED_ID, diskState(IMPORTED_ID)); return "IO" }
        File(dir, IMPORTED_FILE + DONE_SUFFIX).writeText("imported")
        publish(IMPORTED_ID, State.Ready(target.length()))
        return null
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
