package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.agent.remote.DesktopActionCard
import kotlinx.serialization.json.JsonElement
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.agent.remote.DesktopDiffHunk
import io.github.mangi.eta.agent.remote.DesktopHunk
import io.github.mangi.eta.agent.remote.DesktopItem
import io.github.mangi.eta.ui.model.DiffLineKind
import io.github.mangi.eta.ui.model.DiffLineUi
import io.github.mangi.eta.ui.model.FileDiffUi
import io.github.mangi.eta.ui.model.TodoItemUi
import io.github.mangi.eta.ui.model.TodoStatusUi
import io.github.mangi.eta.ui.model.ToolActivityDetailUi
import io.github.mangi.eta.ui.model.WebSourceUi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/**
 * 电脑会话里 DSH 工具卡的样子：按工具种类给出标题（「读取 App.kt」「搜索“foo”」）和展开后的内容
 * （命令的退出码、改文件的逐行改动、待办清单、网页来源）。全是纯函数，界面和单测共用。
 *
 * 字段优先用插件 0.8.0 在截断参数前抽出的 `summary`；旧插件只有（可能被截断的）原始参数，能解析多少用多少。
 */
internal object DesktopToolPresentation {
    private val lenientJson = Json { isLenient = true }

    val SHELL_TOOLS = setOf("bash", "pwsh")
    private val FILE_TOOLS = setOf("edit", "write", "apply_patch", "str_replace_editor")

    /** 标题的种类；界面把它套进三语模板。[target] 是文件名、搜索词等，[count]/[done] 给待办和多文件用。 */
    enum class TitleKind { Plain, Read, Edit, Write, Create, Patch, PatchFiles, Grep, Glob, Fetch, Search, Skill, Todo, Job, Schedule, Terminal, Present }

    data class Title(val kind: TitleKind, val target: String, val count: Int = 0, val done: Int = 0)

    /** 工具调用的字段：插件给的 `summary`，没有时从原始参数里解析（旧插件或流式中的参数）。 */
    fun fields(summary: JsonObject?, args: String): JsonObject? {
        if (summary != null) return summary
        val parsed = runCatching { lenientJson.parseToJsonElement(args) as? JsonObject }.getOrNull() ?: return null
        // 旧插件没有 summary：把原始参数里的几个长字段换成和 summary 一样的形状。
        val extra = buildMap<String, JsonElement> {
            val old = parsed.string("old_string")
            val new = parsed.string("new_string")
            if (old != null || new != null) put("edit", JsonObject(mapOf("oldText" to JsonPrimitive(old.orEmpty()), "newText" to JsonPrimitive(new.orEmpty()))))
            parsed.string("content")?.let { put("lines", JsonPrimitive(lineCount(it))) }
        }
        return if (extra.isEmpty()) parsed else JsonObject(parsed + extra)
    }

    fun title(name: String, fields: JsonObject?, result: DesktopItem.ToolResult?): Title {
        fields ?: return Title(TitleKind.Plain, "")
        val path = fields.string("file_path") ?: fields.string("path")
        return when {
            name in SHELL_TOOLS -> Title(TitleKind.Plain, fields.string("description") ?: "")
            name == "read" && path != null -> {
                val offset = fields.int("offset")
                Title(TitleKind.Read, shortPath(path) + (offset?.takeIf { it > 1 }?.let { " L$it" } ?: ""))
            }
            (name == "edit" || name == "str_replace_editor") && path != null -> Title(TitleKind.Edit, shortPath(path))
            name == "write" && path != null ->
                Title(if (result?.meta?.operation == "create") TitleKind.Create else TitleKind.Write, shortPath(path))
            name == "apply_patch" -> {
                val files = (fields["files"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.string("path") }.orEmpty()
                    .ifEmpty { result?.meta?.diffs?.map { it.path }?.distinct().orEmpty() }
                when (files.size) {
                    0 -> Title(TitleKind.Plain, "")
                    1 -> Title(TitleKind.Patch, shortPath(files.single()))
                    else -> Title(TitleKind.PatchFiles, "", count = files.size)
                }
            }
            name == "grep" && fields.string("pattern") != null -> Title(TitleKind.Grep, fields.string("pattern")!!)
            name == "glob" && fields.string("pattern") != null -> Title(TitleKind.Glob, fields.string("pattern")!!)
            name == "web_fetch" && fields.string("url") != null -> Title(TitleKind.Fetch, host(fields.string("url")!!))
            name == "web_search" -> (fields.string("query") ?: (fields["queries"] as? JsonArray)?.firstOrNull()?.let { (it as? JsonPrimitive)?.content })
                ?.let { Title(TitleKind.Search, it) } ?: Title(TitleKind.Plain, "")
            name == "skill" -> (fields.string("name") ?: fields.string("skill"))?.let { Title(TitleKind.Skill, it) } ?: Title(TitleKind.Plain, "")
            name == "todo_write" -> {
                val todos = todos(fields)
                Title(TitleKind.Todo, "", count = todos.size, done = todos.count { it.status == TodoStatusUi.Completed })
            }
            name.startsWith("job_") -> Title(TitleKind.Job, fields.string("job_id") ?: fields.string("jobId") ?: fields.string("id") ?: "")
            name.startsWith("schedule_") -> Title(TitleKind.Schedule, fields.string("title") ?: fields.string("name") ?: fields.string("schedule_id") ?: fields.string("id") ?: "")
            name.startsWith("terminal_") -> Title(TitleKind.Terminal, fields.string("title") ?: fields.string("id") ?: "")
            name == "present" && path != null -> Title(TitleKind.Present, shortPath(path))
            else -> Title(TitleKind.Plain, fields.string("description") ?: path?.let(::shortPath) ?: fields.string("pattern")
                ?: fields.string("query") ?: fields.string("url") ?: "")
        }
    }

    /** 命令行工具的命令（显示在展开后的命令块里）。 */
    fun command(name: String, fields: JsonObject?): String? =
        fields?.let { it.string("command") ?: it.string("cmd") }

    /**
     * 展开后的分类内容。[result] 为空表示还在运行（或被打断），这时改文件只能先显示模型想改的内容。
     * 不是 DSH 认识的工具、又没有任何额外内容时返回空，界面照旧显示通用卡片。
     */
    fun detail(name: String, fields: JsonObject?, result: DesktopItem.ToolResult?): ToolActivityDetailUi? {
        val shell = name in SHELL_TOOLS
        val exit = result?.exit
        val exitCode = when {
            !shell || result == null -> null
            exit != null -> exit.code
            // 命令行工具结果里没有退出标记：正常退出（0）；出错的结果（被拦下、超时等）不算。
            !result.isError -> 0
            else -> null
        }
        val files = result?.meta?.diffs?.takeIf { it.isNotEmpty() }?.let(::fileDiffs)
            ?: if (result == null && name in FILE_TOOLS) intendedDiff(fields) else emptyList()
        val created = if (name == "write" && result?.meta?.operation == "create") fields?.int("lines") else null
        val todos = if (name == "todo_write") todos(fields) else emptyList()
        val sources = result?.meta?.sources.orEmpty().map { WebSourceUi(it.url, it.title) }
        val detail = ToolActivityDetailUi(
            exitCode = exitCode,
            exitSignal = exit?.signal?.takeIf { shell },
            background = fields?.bool("run_in_background") == true,
            files = files,
            filesTruncated = result?.meta?.diffsTruncated == true,
            createdLines = created,
            todos = todos,
            sources = sources,
            omittedChars = result?.omitted ?: 0,
            resultSeq = result?.seq,
            images = result?.imageRefs.orEmpty().map(DesktopBridge::imageAddress),
            hiddenImages = result?.let { (it.images - it.imageRefs.size).coerceAtLeast(0) } ?: 0,
        )
        return detail.takeIf { shell || name in FILE_TOOLS || it != ToolActivityDetailUi(resultSeq = result?.seq) }
    }

    fun todos(fields: JsonObject?): List<TodoItemUi> =
        (fields?.get("todos") as? JsonArray)?.mapNotNull { element ->
            val todo = element as? JsonObject ?: return@mapNotNull null
            val content = todo.string("content") ?: return@mapNotNull null
            TodoItemUi(content, when (todo.string("status")) {
                "completed" -> TodoStatusUi.Completed
                "in_progress" -> TodoStatusUi.InProgress
                else -> TodoStatusUi.Pending
            })
        }.orEmpty()

    /** 同一文件的几段改动合在一起，段与段之间放一行省略号。 */
    fun fileDiffs(hunks: List<DesktopHunk>): List<FileDiffUi> =
        hunks.groupBy { it.path }.map { (path, parts) ->
            val lines = ArrayList<DiffLineUi>()
            parts.forEachIndexed { index, hunk ->
                if (index > 0) lines += DiffLineUi(DiffLineKind.Gap, "")
                lines += LineDiff.compare(hunk.oldText, hunk.newText)
            }
            FileDiffUi(path, lines, lines.count { it.kind == DiffLineKind.Added }, lines.count { it.kind == DiffLineKind.Removed },
                truncated = parts.any { it.truncated })
        }

    private fun intendedDiff(fields: JsonObject?): List<FileDiffUi> {
        val edit = fields?.get("edit") as? JsonObject ?: return emptyList()
        val path = fields.string("file_path") ?: fields.string("path") ?: return emptyList()
        return fileDiffs(listOf(DesktopHunk(path, edit.string("oldText")?.takeIf { it.isNotEmpty() }, edit.string("newText").orEmpty())))
    }

    /** 路径的最后两级（`ui/App.kt`），够分清又不占地方。 */
    fun shortPath(path: String): String {
        val parts = path.replace('\\', '/').trimEnd('/').split('/').filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> path
            parts.size == 1 -> parts.single()
            else -> parts.takeLast(2).joinToString("/")
        }
    }

    fun host(url: String): String = runCatching { java.net.URI(url).host }.getOrNull()?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: url

    private fun lineCount(text: String): Int = if (text.isEmpty()) 0 else text.split('\n').size - if (text.endsWith('\n')) 1 else 0

    private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
    private fun JsonObject.int(key: String) = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
    private fun JsonObject.bool(key: String) = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
}

/**
 * 两段文本的逐行对比。DSH 给的每段改动两边都带三行上下文，通常只有几十行：
 * 先去掉相同的开头和结尾，中间用最长公共子序列；中间太大时退回「整段删掉、整段加上」，不卡界面。
 */
internal object LineDiff {
    private const val MAX_CELLS = 250_000

    fun compare(oldText: String?, newText: String): List<DiffLineUi> {
        val old = oldText?.split('\n') ?: emptyList()
        val new = if (newText.isEmpty() && oldText != null) emptyList() else newText.split('\n')
        var prefix = 0
        while (prefix < old.size && prefix < new.size && old[prefix] == new[prefix]) prefix++
        var suffix = 0
        while (suffix < old.size - prefix && suffix < new.size - prefix && old[old.size - 1 - suffix] == new[new.size - 1 - suffix]) suffix++
        val out = ArrayList<DiffLineUi>(old.size + new.size)
        for (i in 0 until prefix) out += DiffLineUi(DiffLineKind.Context, old[i])
        val a = old.subList(prefix, old.size - suffix)
        val b = new.subList(prefix, new.size - suffix)
        if (a.size.toLong() * b.size > MAX_CELLS) {
            a.forEach { out += DiffLineUi(DiffLineKind.Removed, it) }
            b.forEach { out += DiffLineUi(DiffLineKind.Added, it) }
        } else {
            out += middle(a, b)
        }
        for (i in old.size - suffix until old.size) out += DiffLineUi(DiffLineKind.Context, old[i])
        return out
    }

    private fun middle(a: List<String>, b: List<String>): List<DiffLineUi> {
        val n = a.size
        val m = b.size
        // lcs[i][j]：a[i..] 与 b[j..] 的最长公共子序列长度。
        val lcs = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            lcs[i][j] = if (a[i] == b[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }
        val out = ArrayList<DiffLineUi>(n + m)
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                a[i] == b[j] -> { out += DiffLineUi(DiffLineKind.Context, a[i]); i++; j++ }
                lcs[i + 1][j] >= lcs[i][j + 1] -> { out += DiffLineUi(DiffLineKind.Removed, a[i]); i++ }
                else -> { out += DiffLineUi(DiffLineKind.Added, b[j]); j++ }
            }
        }
        while (i < n) out += DiffLineUi(DiffLineKind.Removed, a[i++])
        while (j < m) out += DiffLineUi(DiffLineKind.Added, b[j++])
        return out
    }

    /** 电脑给的统一 diff 段（每行带 `+`/`-`/空格前缀）换成带行号的行，段之间放省略行。 */
    fun unified(hunks: List<DesktopDiffHunk>): List<DiffLineUi> {
        val out = ArrayList<DiffLineUi>()
        hunks.forEachIndexed { index, hunk ->
            if (index > 0) out += DiffLineUi(DiffLineKind.Gap, "")
            var oldLine = hunk.oldStart
            var newLine = hunk.newStart
            for (line in hunk.lines) {
                val body = if (line.isEmpty()) "" else line.substring(1)
                when (line.firstOrNull()) {
                    '+' -> out += DiffLineUi(DiffLineKind.Added, body, newNumber = newLine++)
                    '-' -> out += DiffLineUi(DiffLineKind.Removed, body, oldNumber = oldLine++)
                    else -> out += DiffLineUi(DiffLineKind.Context, body, oldNumber = oldLine++, newNumber = newLine++)
                }
            }
        }
        return out
    }
}

/**
 * 回答里的 ```action-card 代码块：DSH 从这里读出推荐卡，桌面版把代码块藏起来、在回答下面画成卡片。
 * 规则按 DSH：最多缩进三格的三个以上反引号或波浪号开头、语言是 action-card；同字符不短于开头的一行收尾；
 * 没收尾的一直到末尾（流式输出时正好先藏起来）。列表项里的代码块很少见，这里不处理。
 */
internal object ActionCardFences {
    private val OPENING = Regex("^ {0,3}(`{3,}|~{3,})\\s*([A-Za-z0-9_-]*)[^`]*$")
    private val lenientJson = Json { isLenient = true }

    /** 去掉推荐卡代码块后的文字，和每个代码块的内容。 */
    fun split(text: String): Pair<String, List<String>> {
        if (!text.contains("action-card", ignoreCase = true)) return text to emptyList()
        val kept = ArrayList<String>()
        val found = ArrayList<String>()
        var closing: Regex? = null
        var card: MutableList<String>? = null
        for (line in text.split('\n')) {
            val open = closing
            if (open == null) {
                val match = OPENING.matchEntire(line.trimEnd('\r'))
                if (match != null) {
                    val marker = match.groupValues[1]
                    closing = Regex("^ {0,3}${Regex.escape(marker.substring(0, 1))}{${marker.length},}[ \\t]*$")
                    card = if (match.groupValues[2].equals("action-card", ignoreCase = true)) ArrayList() else null
                    if (card == null) kept += line
                } else {
                    kept += line
                }
            } else if (open.matches(line.trimEnd('\r'))) {
                card?.let { found += it.joinToString("\n") } ?: run { kept += line }
                closing = null
                card = null
            } else {
                card?.add(line) ?: run { kept += line }
            }
        }
        card?.let { found += it.joinToString("\n") }
        return kept.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim('\n') to found
    }

    /** 代码块里的卡片（标题、说明、动作种类）；内容不完整（还在生成）或不合格时为空。 */
    fun parse(messageId: String, content: String): DesktopActionCard? {
        val json = runCatching { lenientJson.parseToJsonElement(content) as? JsonObject }.getOrNull() ?: return null
        val title = (json["title"] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val brief = (json["brief"] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val action = (json["action"] as? JsonPrimitive)?.content.orEmpty()
        return DesktopActionCard(messageId, null, action, title, brief, null)
    }
}
