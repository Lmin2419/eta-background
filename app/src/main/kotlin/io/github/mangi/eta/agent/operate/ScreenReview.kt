package io.github.mangi.eta.agent.operate

import io.github.mangi.eta.agent.safety.ActionTimeline
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One ScreenLoop invocation. No package, model text, input, conversation or persistent identifiers. */
internal class ScreenReview {
    private val steps = JSONArray()
    private val words = mutableMapOf<String, Int>()
    private var pending = "observe"
    private var target = -1
    private var x = -1
    private var y = -1
    private var nodes = JSONArray()
    private var rationale = "inspect"
    private val calls = mutableListOf<String>()

    fun decide(act: ScreenAct, index: Int?, snapshot: JSONArray?) {
        nodes = snapshot ?: JSONArray()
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
            act is ScreenAct.Scroll && act.until.isNotEmpty() -> "seek"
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
                .put("text", token).put("class", category).put("length", text.length))
        }
        return view
    }

    fun result(code: String, ms: Long) {
        if (steps.length() >= 48) return
        steps.put(JSONObject().put("decision", pending).put("why", rationale).put("target", target)
            .put("x", x).put("y", y).put("calls", JSONArray(calls)).put("ms", ms.coerceAtLeast(0))
            .put("result", code).put("nodes", project(nodes)))
        nodes = JSONArray()
        calls.clear()
    }

    fun finish(code: String, last: JSONArray?, ms: Long): JSONObject {
        if (steps.length() == 0 || steps.getJSONObject(steps.length() - 1).optString("result") != code && code != "DONE") {
            pending = "observe"
            target = -1
            x = -1
            y = -1
            rationale = "inspect"
            nodes = last ?: JSONArray()
            result(code, 0)
        }
        return JSONObject().put("format", 1).put("elapsed", ms.coerceAtLeast(0))
            .put("stop", code).put("steps", steps)
    }

    companion object {
        private val numbers = Regex("-?[0-9]+")
        private val common = setOf("设置", "搜索", "返回", "确定")
        private val tools = setOf("launch_app", "tap", "tap_element", "long_press", "long_press_element",
            "type_text", "press_key", "scroll", "swipe", "observe_screen")
    }
}

internal object ReviewArchive {
    private const val LIMIT = 20
    @Volatile var directory: File? = null
    @Synchronized fun save(task: JSONObject) {
        val dir = directory ?: return
        runCatching {
            dir.mkdirs()
            val tmp = File.createTempFile("run", ".tmp", dir)
            try {
                tmp.writeText(task.toString())
                check(tmp.renameTo(File(dir, tmp.nameWithoutExtension + ".json")))
            } finally { tmp.delete() }
            recent().drop(LIMIT).forEach { it.delete() }
            ActionTimeline.changed()
        }
    }
    @Synchronized fun recent() = directory?.listFiles().orEmpty().filter { it.extension == "json" }
        .sortedByDescending { it.lastModified() }
    @Synchronized fun clear() { directory?.deleteRecursively() }
}
