package io.github.mangi.eta.agent.operate

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.safety.ActionSafetySettings
import io.github.mangi.eta.agent.safety.ActionTimeline
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile

/** One ScreenLoop invocation. No package, model text, input, conversation or persistent identifiers. */
internal class ScreenReview(nanoTime: () -> Long = System::nanoTime) {
    private val timing = ScreenPhaseTiming(nanoTime)
    fun <T> measure(phase: ScreenPhase, block: () -> T): T = timing.measure(phase, block)
    private val steps = JSONArray()
    private val frames = JSONObject()
    fun rememberFrame(value: JSONObject?) {
        if (value != null && steps.length() < 48) frames.put(steps.length().toString(), value)
    }

    private val words = mutableMapOf<String, Int>()
    private var choice = JSONObject()
    private var pending = "observe"
    private var target = -1
    private var x = -1
    private var y = -1
    private var nodes = JSONArray()
    private var rationale = "inspect"
    private val calls = mutableListOf<String>()

    fun decide(act: ScreenAct, index: Int?, snapshot: JSONArray?) {
        nodes = snapshot ?: JSONArray()
        choice = JSONObject().apply {
            if (act is ScreenAct.Point && HandBackLabels.matches(act.name)) put("confirmation", true)
            if (act is ScreenAct.Turn) put("on", act.on)
            if (act is ScreenAct.Scroll) put("direction", act.direction)
        }
        target = index ?: -1
        x = (act as? ScreenAct.Point)?.x ?: -1
        y = (act as? ScreenAct.Point)?.y ?: -1
        pending = when (act) {
            is ScreenAct.Type -> "type"
            is ScreenAct.Point -> if (act.text != null) "type" else if (act.long) "hold" else "tap"
            is ScreenAct.Tap -> "tap"
            is ScreenAct.LongPress -> "hold"
            is ScreenAct.Open -> "open"
            is ScreenAct.Scroll -> "scroll"
            is ScreenAct.Turn -> "switch"
            ScreenAct.Back -> "back"
            ScreenAct.Wait -> "wait"
            else -> "observe"
        }
        rationale = when {
            act is ScreenAct.Scroll -> "seek"
            act is ScreenAct.LongPress -> "menu"
            act is ScreenAct.Type || act is ScreenAct.Point && act.text != null -> "fill"
            act is ScreenAct.Back -> "back"
            act is ScreenAct.Turn -> "toggle"
            act is ScreenAct.Wait -> "settle"
            index != null -> "matched"
            x >= 0 -> "visual"
            else -> "navigate"
        }
        calls.clear()
    }

    fun called(tool: String) {
        if (tool in tools && calls.size < 12) calls += tool
    }

    private fun project(source: JSONArray): JSONArray {
        val view = JSONArray()
        repeat(minOf(source.length(), 100)) { i ->
            val n = source.optJSONObject(i) ?: return@repeat
            if (n.optBoolean("password")) return@repeat
            val text = n.optString("text").ifBlank { n.optString("desc") }.take(256)
            val kind = when {
                n.optBoolean("editable") -> "edit"
                n.optBoolean("scrollable") -> "list"
                n.optBoolean("clickable") -> "button"
                else -> "label"
            }
            val category = when {
                text.isEmpty() -> "empty"
                text.all(Char::isDigit) -> "digits"
                text.all(Char::isLetter) -> "letters"
                else -> "mixed"
            }
            val bounds = numbers.findAll(n.optString("bounds").take(96)).take(4)
                .map { it.value.toIntOrNull()?.coerceIn(0, 16384) ?: 0 }.toList()
            val token = when {
                text.isEmpty() || n.optBoolean("editable") -> ""
                text in common -> text
                else -> "T" + words.getOrPut(text) { words.size + 1 }
            }
            view.put(JSONObject().put("i", n.optInt("index", i)).put("kind", kind)
                .put("box", JSONArray(bounds)).put("click", n.optBoolean("clickable") && n.optBoolean("enabled", true))
                .put("text", token).put("class", category).put("length", text.length).apply {
                    if (n.optBoolean("long_clickable")) put("long_click", true)
                    if (n.has("checked")) put("checked", n.optBoolean("checked"))
                    if (!n.optBoolean("editable") && HandBackLabels.matches(text)) put("confirmation", true)
                })
        }
        return view
    }

    fun result(code: String, ms: Long) {
        val phaseTimes = timing.takeStep()
        if (steps.length() >= 48) return
        steps.put(choice.put("decision", pending).put("why", rationale).put("target", target)
            .put("x", x).put("y", y).put("calls", JSONArray(calls)).put("ms", ms.coerceAtLeast(0))
            .put("result", code).put("nodes", project(nodes)).apply {
                phaseTimes?.let { put("phase_ms", it) }
            })
        nodes = JSONArray()
        choice = JSONObject()
        calls.clear()
    }

    fun needsTerminalStep(code: String) = steps.length() == 0 ||
        steps.getJSONObject(steps.length() - 1).optString("result") != code && code != "DONE"

    fun finish(code: String, last: JSONArray?, ms: Long): JSONObject {
        if (needsTerminalStep(code)) {
            pending = "observe"
            target = -1
            x = -1
            y = -1
            rationale = "inspect"
            nodes = last ?: JSONArray()
            result(code, 0)
        }
        return JSONObject().put("format", 1).put("elapsed", ms.coerceAtLeast(0))
            .put("stop", code).put("steps", steps).apply {
                timing.total()?.let { put("phase_ms", it) }
                if (code != "DONE" && frames.length() > 0 && ReviewArchive.enhanced) {
                    put("detail", JSONObject().put("labels", JSONArray()).put("frames", frames))
                }
            }
    }

    companion object {
        private val numbers = Regex("-?[0-9]+")
        private val common = setOf("设置", "搜索", "返回", "确定")
        private val tools = setOf("launch_app", "tap", "tap_element", "long_press", "long_press_element",
            "type_text", "press_key", "scroll", "scroll_element", "swipe", "observe_screen")
    }
}

internal object ReviewArchive {
    private const val LIMIT = 20
    private const val LOCK = ".archive.lock"
    private val temporary = Regex("""run-?[0-9]{1,20}\.tmp""")
    @Volatile var directory: File? = null

    // @Synchronized 只管本进程。多个进程会初始化归档，必须在创建临时文件之前持锁。
    private fun withArchiveLock(dir: File, wait: Boolean, action: () -> Unit) {
        RandomAccessFile(File(dir, LOCK), "rw").use { file ->
            val lock = if (wait) file.channel.lock() else file.channel.tryLock()
            lock?.use { action() }
        }
    }

    @Synchronized fun save(task: JSONObject) {
        val dir = directory ?: return
        runCatching {
            dir.mkdirs()
            val success = task.optString("stop") == "DONE"
            if (success) task.remove("detail")
            val body = task.toString()
            withArchiveLock(dir, wait = true) {
                val tmp = File.createTempFile("run", ".tmp", dir)
                try {
                    tmp.writeText(body)
                    val prefix = if (success) "done-" else ""
                    check(tmp.renameTo(File(dir, prefix + tmp.nameWithoutExtension + ".json")))
                } finally { tmp.delete() }
            }
            recent()
            ActionTimeline.changed()
        }
    }
    private const val MAX_AGE = 14L * 24 * 60 * 60 * 1000
    private const val MAX_BYTES = 50L * 1024 * 1024
    @Volatile private var prefs: SharedPreferences? = null
    fun init(context: Context) {
        val app = context.applicationContext
        directory = File(app.noBackupFilesDir, "screen-reviews")
        prefs = app.getSharedPreferences("local_screen_review", Context.MODE_PRIVATE)
        recent()
    }
    var enhanced: Boolean
        get() = prefs?.getBoolean("failure_detail", false) == true
        set(value) { prefs?.edit { putBoolean("failure_detail", value) } }

    /** Full semantic observations and visual-only observations have different evidence. */
    fun permitted(pkg: String, nodes: JSONArray, extra: Set<String>): Boolean =
        nodes.length() > 0 && ReviewPicture.allowed(pkg, nodes, extra)

    fun detail(pkg: String, nodes: JSONArray, image: AgentModelClient.ModelImage?, screen: JSONObject?): JSONObject? {
        if (!enhanced) return null
        val extra = ActionSafetySettings.protectedApps().map { it.packageName }.toSet()
        val allowed = if (nodes.length() > 0) permitted(pkg, nodes, extra)
            else image != null && ReviewPicture.allowed(pkg, nodes, extra)
        if (!allowed) return null
        return ReviewPicture.make(nodes, image, screen)
    }
    @Synchronized fun recent(): List<File> {
        var bytes = 0L
        val cutoff = System.currentTimeMillis() - MAX_AGE
        val dir = directory ?: return emptyList()
        val files = dir.listFiles().orEmpty()
        val leftovers = files.filter { temporary.matches(it.name) }
        // 启动和打开记录不等另一个进程的写入。锁正忙时留到下次保存或读取再清。
        if (leftovers.isNotEmpty()) runCatching {
            withArchiveLock(dir, wait = false) {
                leftovers.filter { it.isFile }.forEach { it.delete() }
            }
        }
        return files.filter { it.extension == "json" }
            .sortedWith(compareBy<File> { it.name.startsWith("done-") }.thenByDescending { it.lastModified() })
            .let { ordered ->
                val kept = mutableListOf<File>()
                for (file in ordered) {
                    val size = file.length()
                    if (kept.size >= LIMIT || file.lastModified() < cutoff || size > MAX_BYTES - bytes) {
                        file.delete()
                    } else {
                        kept += file
                        bytes += size
                    }
                }
                kept.sortedByDescending { it.lastModified() }
            }
    }
    fun export(task: JSONObject, includeDetail: Boolean): String {
        // Rebuild from an allowlist. A later local field must not silently become part of exports.
        val projection = JSONObject()
        for (key in listOf("format", "elapsed", "stop")) projection.put(key, task.get(key))
        val steps = task.getJSONArray("steps")
        projection.put("steps", JSONArray().apply {
            for (i in 0 until steps.length()) {
                val value = steps.get(i)
                if (value is JSONObject && value.has("phase_ms")) {
                    val step = JSONObject(value.toString())
                    val phaseTimes = step.optJSONObject("phase_ms")
                    step.remove("phase_ms")
                    phaseTimes?.let { step.put("phase_ms", ScreenPhaseTiming.safeProjection(it)) }
                    put(step)
                } else put(value)
            }
        })
        task.optJSONObject("phase_ms")?.let { projection.put("phase_ms", ScreenPhaseTiming.safeProjection(it)) }
        if (includeDetail) task.optJSONObject("detail")?.let { projection.put("detail", it) }
        return projection.toString()
    }
    @Synchronized fun clear() {
        val dir = directory?.takeIf { it.isDirectory } ?: return
        // 保留锁文件本身，等待者与下一个写入者须使用同一把锁。
        runCatching {
            withArchiveLock(dir, wait = true) {
                dir.listFiles().orEmpty().filter {
                    it.isFile && (it.extension == "json" || temporary.matches(it.name))
                }.forEach { it.delete() }
            }
        }
    }
}
