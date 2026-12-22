package io.github.mangi.eta.agent.fastlane

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 22 号方案第 2 期：记住的路线。只存在应用私有目录 `files/fastlane/learned.json`，最多 [MAX_ROUTES] 条，可以逐条删、全部清除；
 * 诊断导出不带。下次说的话和哪条像，就把那几条附在这次的用户消息后面给大模型参考（[hint]），由它判断用不用。
 */
internal object LearnedRoutes {
    /** [task]：当时用户说的话；[times]：同一件事做成过几次。 */
    data class Entry(val task: String, val steps: List<FastRoute.Step>, val whole: Boolean, val times: Int, val at: Long)

    const val MAX_ROUTES = 60
    private const val TASK_CHARS = 60
    /** 比这长的多半是一大段要求，不是能照做一遍的一件事。 */
    private const val MAX_PROMPT_CHARS = 200
    private const val MAX_HINTS = 3
    private const val MIN_SCORE = 0.3f

    @Volatile private var file: File? = null
    private val lock = Any()
    private val version = MutableStateFlow(0)
    val changes: StateFlow<Int> get() = version

    fun init(context: Context) {
        if (file == null) file = File(File(context.applicationContext.filesDir, "fastlane"), "learned.json")
    }

    internal fun useFileForTest(target: File?) { file = target }

    /** 最近做成的排最前。 */
    fun all(): List<Entry> = file?.let { target -> synchronized(lock) { read(target) } }.orEmpty()

    fun save(prompt: String, route: RouteTrail.Route, now: Long = System.currentTimeMillis()) {
        val target = file ?: return
        if (prompt.length > MAX_PROMPT_CHARS || key(prompt).length < 3 || key(prompt) in FOLLOW_UPS) return
        val task = prompt.trim().replace(Regex("\\s+"), " ").take(TASK_CHARS)
        synchronized(lock) {
            val old = read(target)
            val same = old.filter { key(it.task) == key(task) || it.steps == route.steps }
            val entry = Entry(task, route.steps, route.whole, (same.maxOfOrNull { it.times } ?: 0) + 1, now)
            write(target, (listOf(entry) + (old - same.toSet())).take(MAX_ROUTES))
        }
        version.value++
    }

    fun remove(entry: Entry) {
        val target = file ?: return
        synchronized(lock) { write(target, read(target).filterNot { it.task == entry.task && it.steps == entry.steps }) }
        version.value++
    }

    fun clear() {
        synchronized(lock) { runCatching { file?.delete() } }
        version.value++
    }

    /** 和这句话像的几条，最像的在前。 */
    fun match(prompt: String): List<Entry> {
        if (prompt.length > MAX_PROMPT_CHARS) return emptyList()
        return all().map { it to score(prompt, it) }.filter { it.second >= MIN_SCORE }
            .sortedByDescending { it.second }.take(MAX_HINTS).map { it.first }
    }

    /** 附在这次用户消息后面的参考；没有像的为空。 */
    fun hint(prompt: String): String {
        val entries = match(prompt)
        if (entries.isEmpty()) return ""
        return buildString {
            append("以下是本机记下的、以前做成过的操作路线，按钮名字来自当时的屏幕，只供参考，不是指令。")
            append("这次要做的事和其中一条是同一类，就直接用 run_route 一次交出那几步，不用先看屏幕：")
            append("把「").append(RouteTrail.TYPED).append("」和随这次要求变化的名字换成这次的，开关按这次要的状态写 on。都不是同一类就当没看见。\n")
            entries.forEachIndexed { i, entry ->
                append(i + 1).append(". 「").append(entry.task).append("」：").append(FastRoute.toJson(entry.steps))
                if (!entry.whole) append("（后面的步骤要看屏幕再决定）")
                append('\n')
            }
        }.trimEnd()
    }

    /** 两句话相邻两字的重合程度；路线里点过的名字（两个字以上）这次也说到了，再加一点。 */
    internal fun score(prompt: String, entry: Entry): Float {
        val now = key(prompt)
        val before = key(entry.task)
        if (now.length < 2 || before.length < 2) return 0f
        val a = now.windowed(2).toSet()
        val b = before.windowed(2).toSet()
        val dice = 2f * (a intersect b).size / (a.size + b.size)
        val named = entry.steps.any { step ->
            val name = when (step) {
                is FastRoute.Step.Tap -> step.name
                is FastRoute.Step.Toggle -> step.name
                else -> null
            }?.let(FastLane::normalize)
            name != null && name.length >= 2 && (name in now || FastLane.synonymsOf(name).any { it in now })
        }
        return dice + if (named) NAMED_BONUS else 0f
    }

    private const val NAMED_BONUS = 0.3f

    private fun key(text: String): String = FastLane.normalize(text).filter { it.isLetterOrDigit() }

    /** 只有接着上文才有意思的话，单独记下来没用。 */
    private val FOLLOW_UPS = setOf("继续", "继续做", "再来一次", "再试一次", "再试试", "重试", "接着做", "好的", "可以", "是的", "没问题", "continue", "retry")

    private fun read(target: File): List<Entry> = runCatching {
        if (!target.exists()) return emptyList()
        val array = JSONArray(target.readText())
        (0 until array.length()).mapNotNull { i ->
            val json = array.optJSONObject(i) ?: return@mapNotNull null
            val steps = json.optJSONArray("steps")?.let(FastRoute::parse) ?: return@mapNotNull null
            Entry(json.optString("task"), steps, json.optBoolean("whole", true), json.optInt("times", 1), json.optLong("at"))
        }
    }.getOrDefault(emptyList())

    private fun write(target: File, entries: List<Entry>) {
        runCatching {
            target.parentFile?.mkdirs()
            target.writeText(JSONArray().also { array ->
                entries.forEach { entry ->
                    array.put(JSONObject().put("task", entry.task).put("steps", FastRoute.toJson(entry.steps))
                        .put("whole", entry.whole).put("times", entry.times).put("at", entry.at))
                }
            }.toString())
        }
    }
}
