package io.github.mangi.eta.agent.safety

import android.net.Uri
import android.content.Context
import io.github.mangi.eta.agent.operate.ReviewArchive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File

/** 时间线里的一条：AI 在手机上做的一件事（不含输入的文字内容和截图）。 */
internal data class TimelineEntry(
    val atMs: Long,
    val conversationKey: String,
    val tool: String,
    /** 应用包名（打开应用时是目标应用；点按时是被点的元素所在应用）。 */
    val packageName: String?,
    /** 本机按钮名、输入字数、应用名、链接域名等简短说明。 */
    val detail: String,
    val outcome: Outcome,
    val background: Boolean,
) {
    enum class Outcome(val wire: String) { DONE("done"), FAILED("failed"), PROTECTED("protected"), CONFIRM("confirm") }

    fun toJson(): JSONObject = jsonWithDetail(ActionTimeline.exportLabel(tool, detail))
    internal fun localJson(): JSONObject = jsonWithDetail(detail)
    private fun jsonWithDetail(label: String): JSONObject = JSONObject().put("at", atMs).put("conv", conversationKey).put("tool", tool)
        .put("pkg", packageName ?: "").put("detail", label).put("outcome", outcome.wire).put("bg", background)

    companion object {
        fun fromJson(json: JSONObject): TimelineEntry? = runCatching {
            TimelineEntry(json.getLong("at"), json.optString("conv"), json.getString("tool"),
                json.optString("pkg").ifBlank { null }, json.optString("detail"),
                Outcome.entries.firstOrNull { it.wire == json.optString("outcome") } ?: Outcome.DONE, json.optBoolean("bg"))
        }.getOrNull()
    }
}

/**
 * 17.2「AI 操作记录」：只存在手机上（应用私有目录的一个文件，最多留最近 [MAX] 条），可以一键清除。
 * 只记做了什么，不记输入的文字、不存截图。
 */
internal object ActionTimeline {
    const val MAX = 1000
    private const val TRIM_EVERY = 200
    private var appendsSinceCheck = 0
    @Volatile private var file: File? = null
    private val lock = Any()
    private val version = MutableStateFlow(0)
    val changes: StateFlow<Int> get() = version

    internal fun changed() { version.value++ }

    fun init(context: Context) {
        ReviewArchive.init(context)
        if (file == null) file = File(context.applicationContext.filesDir, "action_timeline.jsonl")
    }

    internal fun useFileForTest(target: File?) { file = target }

    fun record(entry: TimelineEntry) {
        val target = file ?: return
        synchronized(lock) {
            runCatching {
                target.appendText(entry.localJson().toString() + "\n")
                // 每写 200 条看一次条数，超出上限一次裁到 MAX 条，不每条都重写文件。
                if (++appendsSinceCheck >= TRIM_EVERY) {
                    appendsSinceCheck = 0
                    val lines = target.readLines().filter { it.isNotBlank() }
                    if (lines.size > MAX) target.writeText(lines.takeLast(MAX).joinToString("\n", postfix = "\n"))
                }
            }
        }
        version.value++
    }

    /** 最近的记录，新的在前。 */
    fun recent(limit: Int = MAX): List<TimelineEntry> {
        val target = file ?: return emptyList()
        return synchronized(lock) {
            runCatching { target.takeIf { it.exists() }?.readLines().orEmpty() }.getOrDefault(emptyList())
        }.asReversed().asSequence().mapNotNull { line -> runCatching { TimelineEntry.fromJson(JSONObject(line)) }.getOrNull() }
            .take(limit).toList()
    }

    fun clear() {
        ReviewArchive.clear()
        synchronized(lock) { runCatching { file?.delete() } }
        version.value++
    }

    private val commonLabels = setOf(
        "设置", "搜索", "返回", "确定", "发送", "設定", "搜尋", "確定", "發送", "傳送",
        "Settings", "Search", "Back", "OK", "Send",
    )

    private val presses = setOf("tap", "tap_element", "long_press", "long_press_element")
    private val secret = Regex(
        """密码|密碼|口令|验证码|驗證碼|校验码|动态码|動態碼|一次性|pass(word|code)|verification.?code|\b(otp|pin)\b|[•●*]{2}|\p{Nd}(?:[ -]?\p{Nd}){3}""",
        RegexOption.IGNORE_CASE,
    )
    private val redacted = Regex("""… ×\d+""")

    private fun targetLabel(target: ActionTarget?): String {
        if (target == null || target.privateInput || secret.containsMatchIn(target.text) ||
            secret.containsMatchIn(target.description)) return ""
        return target.text.ifBlank { target.description }.trim().lineSequence().first().take(80)
    }

    fun describeLocal(name: String, args: JSONObject, target: ActionTarget?): String? =
        if (name in presses) targetLabel(target) else describe(name, args, null)

    // A local history entry may hold a contact name. Serialize it only to the private file.
    fun exportLabel(name: String, label: String): String =
        if (name !in presses || label.isEmpty() || label in commonLabels || redacted.matches(label)) label
        else "… ×${label.codePointCount(0, label.length)}"

    /** 要记的工具和一句话说明；不在这里的工具（读文件、搜网页等）不记。输入的文字只记字数。 */
    fun describe(name: String, args: JSONObject, target: ActionTarget?): String? {
        fun short(value: String) = value.trim().replace(Regex("\\s+"), " ").take(40)
        return when (name) {
            "launch_app" -> short(args.optString("app_name").ifBlank { args.optString("package_name") })
            "open_uri" -> runCatching { Uri.parse(args.optString("uri")) }.getOrNull()
                ?.let { uri -> listOfNotNull(uri.scheme, uri.host).joinToString("://") }.orEmpty()
            "tap", "tap_element", "long_press", "long_press_element" ->
                exportLabel(name, target?.text?.ifBlank { target.description }.orEmpty().trim())
            "type_text" -> args.optString("text").length.toString()
            "press_key" -> short(args.optString("button"))
            "swipe", "scroll", "scroll_element" -> short(args.optString("direction"))
            else -> null
        }
    }
}
