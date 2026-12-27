package io.github.mangi.eta.agent.operate

import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentRunCancelledException
import io.github.mangi.eta.agent.runtime.GuiRounds
import org.json.JSONArray
import org.json.JSONObject

/**
 * 33 号方案「边看边点」：一次 [ScreenOperator.NAME] 调用。
 *
 * 看一屏 → 发一个小请求（只有目标、做过的步骤、这一屏）→ 照回复去点 → 看新的一屏，直到做成或者该停下。
 * 看屏幕、点按都是调用原来的 `observe_screen`、`tap_element`、`type_text` 这些工具（[tools]：前后台路由、操作权、安全闸照旧）。
 *
 * 停下交回主模型的情形：付款、发送、登录这类按钮；模型说做不下去；连着几步没变化、原地打转；动作没做成；
 * 回复读不懂、请求失败；步数或时间到了；用户中途说了话。
 *
 * [ask] 发一次小请求，返回回复原文；[checkpoint] 取消时抛出、暂停时等着；[interrupted] 是用户中途补充了话。
 * 做法参考了 freedive（MIT，Larry Wang）：每步全新的小请求、完成要说出屏幕依据、不确定的动作不重放。
 */
internal class ScreenLoop(
    private val tools: AgentModelClient.ToolExecutor,
    private val ask: (system: String, user: String, images: List<AgentModelClient.ModelImage>) -> String,
    /** 能看截图（主会话的模型能看，或者借到了同一服务商里能看图的模型）。 */
    private val sees: Boolean = false,
    /** 交回时带不带最后一屏的截图：主会话的模型自己能看图才带。 */
    private val attachImages: Boolean = sees,
    private val checkpoint: () -> Unit = {},
    private val interrupted: () -> Boolean = { false },
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val now: () -> Long = System::currentTimeMillis,
    private val phaseClock: () -> Long = System::nanoTime,
    private val onStep: (number: Int, act: ScreenAct, target: String) -> Unit = { _, _, _ -> },
) {
    /** 一屏：[json] 是观察结果（或动作结果里的 `after`）。 */
    private class Screen(
        val json: JSONObject,
        val images: List<AgentModelClient.ModelImage>,
        val reviewImage: AgentModelClient.ModelImage? = null,
    ) {
        val id: String = json.optString("observation_id")
        val nodes: JSONArray = json.optJSONArray("ui_nodes") ?: JSONArray()
        val rows: List<ScreenRow> = ScreenTable.rows(nodes)
        val app: String = json.optJSONObject("focus")?.optString("package").orEmpty().ifBlank { json.optString("package") }
        /** 有字的行太少：多半在加载，或者是网页、小程序这类读不出内容的页面。 */
        val sparse: Boolean = unreadable(nodes)
        /** 看得见的内容和状态，用来判断动作之后屏幕变没变。 */
        val signature: String by lazy { app + "\n" + rows.joinToString("\n") { "${it.top},${it.left} ${it.line}" } }
        /** 没有节点、只能看截图的一屏。 */
        val visual: Boolean = sparse && images.isNotEmpty()
        val picture: ScreenPicture.Picture? by lazy { images.firstOrNull()?.let(ScreenPicture::of) }

        /** 截图上那个位置（0–999）正好是个有节点的按钮：它自己的字。模型说错名字时，付款、发送照样认得出来。 */
        fun labelAt(x: Int, y: Int): String {
            val size = json.optJSONObject("screen")
            val boxes = (0 until nodes.length()).mapNotNull { nodes.optJSONObject(it) }.mapNotNull { node ->
                val box = Regex("-?\\d+").findAll(node.optString("bounds")).map { it.value.toInt() }.toList()
                if (box.size == 4) node to box else null
            }
            val width = size?.optInt("width")?.takeIf { it > 0 } ?: boxes.maxOfOrNull { it.second[2] } ?: return ""
            val height = size?.optInt("height")?.takeIf { it > 0 } ?: boxes.maxOfOrNull { it.second[3] } ?: return ""
            val px = x * width / 999
            val py = y * height / 999
            return boxes.filter { (node, box) -> node.optBoolean("clickable") && px in box[0]..box[2] && py in box[1]..box[3] }
                .minByOrNull { (_, box) -> (box[2] - box[0]).toLong() * (box[3] - box[1]) }?.first
                ?.let { node -> node.optString("text").ifBlank { node.optString("desc") } }.orEmpty()
        }
    }

    private class Stop(val code: String, val screen: Screen?, val detail: String = "", val failure: JSONObject? = null, val next: ScreenRow? = null, val spot: ScreenAct.Point? = null)

    private var location: String? = null
    private var sensitive = false
    private var sequence = 0
    private var modelMs = 0L
    private var requests = 0
    private var lastFailure: JSONObject? = null
    private val history = mutableListOf<String>()
    private val notes = mutableListOf<String>()
    private val feedback = mutableListOf<String>()
    /** 同一屏上同一个动作做过几次。 */
    private val tried = mutableMapOf<String, Int>()
    private var unchanged = 0
    private var steps = 0
    /** 读不出节点、已经改看截图的应用：之后每一步直接截图，不再等节点出来。 */
    private val pictureApps = mutableSetOf<String>()
    private var looks = 0
    private var dismissedPopup = false
    private var hidIme = 0
    private var pastEnd = 0
    private var endHint = false
    private var reopened = false
    private val exhausted = mutableSetOf<String>()

    fun execute(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val started = now()
        val args = runCatching { JSONObject(call.argumentsJson.ifBlank { "{}" }) }.getOrNull() ?: return invalid("参数不是 JSON 对象")
        val goal = args.optString("goal").trim()
        if (goal.isEmpty()) return invalid("缺少 goal：写清要在手机上做成什么")
        location = args.optString("execution_location").takeIf { it == "foreground" || it == "background" }
        val app = args.optString("app").trim()
        var screen = if (app.isNotEmpty()) {
            val opened = perform(ScreenAct.Open(app), null)
            opened.stop?.let { return stopped(started, it) }
            requireNotNull(opened.screen)
        } else look() ?: return stopped(started, Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject()))

        var confused = 0
        var hint = ""
        while (true) {
            checkpoint()
            if (interrupted()) return stopped(started, Stop(USER_MESSAGE, screen))
            if (steps >= MAX_STEPS || now() - started > MAX_MS) return stopped(started, Stop(LIMIT, screen))
            screen = settled(screen)
            if (screen.app in PERMISSION_APPS) return stopped(started, Stop(PERMISSION, screen))
            if (screen.loading()) return stopped(started, Stop(LOADING, screen))
            val close = if (dismissedPopup) null else screen.announcementClose()
            if (close != null) {
                dismissedPopup = true
                val closed = perform(ScreenAct.Tap(Spot(close.index)), screen, close)
                closed.stop?.let { return stopped(started, it) }
                screen = requireNotNull(closed.screen)
                continue
            }
            if (screen.sparse && screen.images.isEmpty()) return stopped(started, Stop(UNREADABLE, screen))
            val answer = when (val got = question(goal, args.optString("done_when"), screen, hint)) {
                is Answer.Failed -> return stopped(started, Stop(MODEL_FAILED, screen, detail = got.reason))
                is Answer.Got -> got
            }
            val reply = answer.reply
            hint = ""
            // 回复读不懂、点了表里没有的编号：说明原因再问一次，连着两次就交回。
            val problem = if (reply == null) "上一次的回复不是要求的 JSON" else wrong(reply, screen)
            if (problem != null) {
                if (++confused >= MAX_CONFUSED) return stopped(started, Stop(CONFUSED, screen, detail = "$problem。它回的是：${answer.raw.trim().take(LINE_CHARS)}"))
                hint = problem
                continue
            }
            confused = 0
            if (reply!!.note.isNotEmpty() && reply.note !in notes && notes.size < MAX_NOTES) notes += reply.note
            when (val first = reply.acts.first()) {
                is ScreenAct.Done -> return finished(started, screen, first.result)
                is ScreenAct.Stop -> return stopped(started, Stop(MODEL_STOPPED, screen, detail = first.reason))
                ScreenAct.Look -> {
                    looks++
                    screen = look(screenshot = true) ?: return stopped(started, Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject()))
                    if (screen.images.isEmpty()) hint = "截图没有拿到，只能用表里的"
                    continue
                }
                else -> Unit
            }
            val seen = screen
            var elsewhere = false
            for ((position, act) in reply.acts.withIndex()) {
                if (position > 0) {
                    checkpoint()
                    if (interrupted()) break
                    // 模型没看到做完之后的样子：最后那步要真的有效果，才按它说的算做完；主模型会看着最后一屏核对。
                    if (act is ScreenAct.Done && unchanged == 0) return finished(started, screen, act.result)
                    if (act is ScreenAct.Done || act is ScreenAct.Stop || act is ScreenAct.Wait || act is ScreenAct.Look) break
                    // 位置是照那一屏的截图说的：没看过截图、画面大变过，都不能再用。
                    if (act is ScreenAct.Point && (elsewhere || seen.images.isEmpty() || unnamed(act, seen))) break
                }
                // 后面的动作在现在这一屏上找不到对象，就重新看过再问。
                val target = when {
                    position == 0 -> targetOf(act, screen)
                    act.at == null && act !is ScreenAct.Type -> if (elsewhere) break else null
                    else -> follow(act, seen, screen, elsewhere) ?: break
                }
                if (screen.app in PERMISSION_APPS) return stopped(started, Stop(PERMISSION, screen))
                // 写字不用先点输入框。
                if (act is ScreenAct.Tap && target?.editable == true && reply.acts.getOrNull(position + 1) is ScreenAct.Type) continue
                if (act is ScreenAct.Turn && target?.on == act.on) {
                    note(act, target, if (act.on) "本来就开着，没有点" else "本来就关着，没有点")
                    continue
                }
                val before = screen
                // 接着还要点这一屏上看得见的（按键）：这一下有没有反应不影响下一下，不用等着看。
                val hurry = !elsewhere && reply.acts.getOrNull(position + 1)?.let { next ->
                    next is ScreenAct.Point || next.at?.let { locate(it, seen, next is ScreenAct.Turn) } != null
                } == true
                val outcome = if (act is ScreenAct.Scroll && act.until.isNotEmpty() && !screen.visual) seek(act, screen, target) else perform(act, screen, target, hurry)
                outcome.stop?.let { return stopped(started, it) }
                screen = requireNotNull(outcome.screen)
                if (outcome.skipped) break
                if (unchanged >= MAX_UNCHANGED) return stopped(started, Stop(NO_CHANGE, screen))
                if (moved(before, screen)) {
                    elsewhere = true
                    screen = settled(screen)
                }
            }
            if (endHint) {
                endHint = false
                hint = "这个方向已经滑到头了，再滑也不会动。从表里找，或者往回滑、换个入口；确实没有就回 stop 说明"
            } else if (unchanged > 0) hint = if (screen.visual && reply.acts.last() is ScreenAct.Point) "刚才点的「${(reply.acts.last() as ScreenAct.Point).name}」没有反应：看清楚它在哪，点正中间，或者换个办法"
                else "刚才那步没有反应，不要再做一样的，换个办法"
        }
    }

    private fun scrollKey(screen: Screen, act: ScreenAct.Scroll) =
        "${screen.signature}:${screen.picture?.place}:${act.index}:${act.direction}"

    private fun Screen.loading() = rows.size <= 8 && rows.none { it.actionable && !it.scrollable } &&
        rows.any { it.name.lowercase().trimEnd('.', '…') in LOAD_LABELS }

    /** Only a small informational announcement with a unique dismissal. Never a consent dialog. */
    private fun Screen.announcementClose(): ScreenRow? {
        if (app.isBlank() || rows.size !in 2..6 || rows.any { it.editable || it.password || HandBackLabels.matches(it.name, rows) }) return null
        if (rows.none { !it.actionable && it.name.lowercase() in ANNOUNCEMENTS }) return null
        return rows.singleOrNull { it.actionable }?.takeIf { it.name.lowercase() in DISMISS }
    }

    private fun Screen.covered(target: ScreenRow): Boolean {
        val ime = json.optJSONObject("keyboard") ?: return false
        if (!ime.optBoolean("known") || !ime.optBoolean("visible")) return false
        val node = (0 until nodes.length()).mapNotNull { nodes.optJSONObject(it) }
            .firstOrNull { it.optInt("index", -1) == target.index } ?: return false
        fun bounds(item: JSONObject) = BOX.findAll(item.optString("bounds")).mapNotNull { it.value.toIntOrNull() }.toList()
        val key = bounds(ime)
        val hit = bounds(node)
        return key.size == 4 && hit.size == 4 && (hit[0] + hit[2]) / 2 in key[0] until key[2] &&
            (hit[1] + hit[3]) / 2 in key[1] until key[3]
    }

    // ---------- 问 ----------

    private sealed interface Answer {
        class Got(val reply: ScreenReply?, val raw: String) : Answer
        class Failed(val reason: String) : Answer
    }

    private fun question(goal: String, doneWhen: String, screen: Screen, hint: String): Answer {
        val sent = screen.images.firstOrNull()?.let(ScreenPicture::light)
        val system = ScreenAsk.system(sees, only = screen.visual)
        val note = screen.json.optJSONObject("screenshot")?.optString("note").orEmpty()
        val prompt = ScreenAsk.user(goal, doneWhen, history, notes, screen.app, screen.rows, sent != null,
            listOf(hint, note).filter(String::isNotBlank).joinToString("\n"), only = screen.visual)
        var failure = ""
        repeat(ASK_TRIES) { attempt ->
            checkpoint()
            val at = now()
            val raw = try {
                review.measure(ScreenPhase.MODEL) { ask(system, prompt, listOfNotNull(sent?.image)) }
            } catch (cancelled: AgentRunCancelledException) {
                throw cancelled
            } catch (error: Exception) {
                checkpoint()
                failure = error.message.orEmpty().ifBlank { error.javaClass.simpleName }
                null
            } finally {
                modelMs += now() - at
                requests++
            }
            if (raw != null) return Answer.Got(ScreenAsk.parse(raw)?.let { placed(it, sent) }, raw)
            if (attempt < ASK_TRIES - 1) sleep(ASK_RETRY_MS)
        }
        return Answer.Failed(failure)
    }

    /** 图上的位置换成屏幕上的；落在图外的（补的黑边里）标成 -1，等 [wrong] 说明。 */
    private fun placed(reply: ScreenReply, sent: ScreenPicture.Sent?): ScreenReply = if (sent == null) reply else reply.copy(acts = reply.acts.map { act ->
        if (act !is ScreenAct.Point) act
        else sent.toScreen(act.x, act.y)?.let { (x, y) -> act.copy(x = x, y = y) } ?: act.copy(x = -1, y = -1)
    })

    /** 回复里第一个动作在这一屏上做不了的原因；能做为 null。 */
    private fun wrong(reply: ScreenReply, screen: Screen): String? = when (val act = reply.acts.first()) {
        is ScreenAct.Tap -> missing(act.spot, screen)
        is ScreenAct.LongPress -> missing(act.spot, screen)
        is ScreenAct.Turn -> missing(act.spot, screen, toggle = true)
        is ScreenAct.Scroll -> act.at?.let { missing(it, screen) }
        is ScreenAct.Point -> when {
            screen.images.isEmpty() -> if (sees) "这一屏没有截图，不能按位置点；要看图先回 {\"look\":true}" else "没有截图，不能按位置点"
            act.x < 0 -> "位置在画面外面（黑边里）"
            act.name.isBlank() -> "按位置点时要写 name"
            unnamed(act, screen) -> "name 里写明这个「${act.name}」在问什么，例如「${act.name}（删除照片）」"
            else -> null
        }
        ScreenAct.Look -> when {
            !sees -> "看不了截图，只能用表里的"
            screen.images.isNotEmpty() -> "截图已经在后面了，照着点"
            looks >= MAX_LOOKS -> "截图要过好几次了，用表里的或者换个办法"
            else -> null
        }
        is ScreenAct.Type -> when {
            act.text.isEmpty() -> "要写的字是空的"
            act.into != null -> missing(act.into, screen)
            else -> when (screen.rows.count { it.editable }) {
                1 -> null
                0 -> if (screen.images.isNotEmpty()) "表里没有输入框：按截图里的位置写，{\"xy\":[横,竖],\"name\":\"提示字\",\"type\":\"要写的字\"}" else "这一屏没有输入框"
                else -> "有几个输入框，写明 into"
            }
        }
        else -> null
    }

    /** 看截图点的「确定」没写在问什么（表里也没有这个对话框）。写字不算点按钮。 */
    private fun unnamed(act: ScreenAct.Point, screen: Screen): Boolean =
        act.name.isBlank() || act.x < 0 || act.text == null && screen.visual && HandBackLabels.vague(act.name)

    private fun missing(spot: Spot, screen: Screen, toggle: Boolean = false): String? {
        if (screen.visual) return "这一屏只有截图，没有编号：写位置和名字，{\"xy\":[横,竖],\"name\":\"${spot.name}\"}"
        val row = locate(spot, screen, toggle)
        return when {
            row == null && spot.index == null -> "这一屏上没有（或不止一个）叫「${spot.name}」的，写编号"
            row == null -> "屏幕上没有能点的编号 ${spot.index}"
            toggle && row.on == null -> "${spot.index ?: spot.name} 不是开关，看不出开着还是关着"
            else -> null
        }
    }

    private fun locate(spot: Spot, screen: Screen, toggle: Boolean = false): ScreenRow? =
        if (spot.index != null) numbered(spot.index, screen)
        else ScreenTable.named(spot.name, screen.rows, toggle) ?: spot.name.toIntOrNull()?.let { numbered(it, screen) }

    private fun numbered(index: Int, screen: Screen): ScreenRow? =
        screen.rows.take(ScreenTable.MAX_ROWS).firstOrNull { it.index == index && it.actionable }

    private fun targetOf(act: ScreenAct, screen: Screen): ScreenRow? = when {
        act.at != null -> locate(act.at!!, screen, act is ScreenAct.Turn)
        act is ScreenAct.Type -> screen.rows.singleOrNull { it.editable }
        else -> null
    }

    /**
     * 一次给了几个动作时，后面那个在现在这一屏上的对象；找不到为 null。
     * 编号是照 [seen] 写的，换过屏就不能再用；名字是猜的下一屏，上一步没反应时不找，也不拿它去点状态没看过的开关。
     */
    private fun follow(act: ScreenAct, seen: Screen, screen: Screen, elsewhere: Boolean): ScreenRow? {
        val spot = act.at ?: return targetOf(act, screen)
        if (spot.index != null) return if (elsewhere) null else locate(spot, seen, act is ScreenAct.Turn)?.let { ScreenTable.find(it, screen.rows) }
        // 名字就在模型看过的这一屏上（按键）：和编号一样。
        if (!elsewhere && locate(spot, seen, act is ScreenAct.Turn) != null) return locate(spot, screen, act is ScreenAct.Turn)
        if (unchanged > 0) return null
        return locate(spot, screen, act is ScreenAct.Turn)?.takeUnless { act is ScreenAct.Tap && it.toggle }
    }

    // ---------- 做 ----------

    /** [skipped]：屏幕在做之前已经变了，这一步没做，要重新问。 */
    private class Outcome(
        val screen: Screen? = null,
        val stop: Stop? = null,
        val skipped: Boolean = false,
        val recovery: ScreenAct? = null,
        /** 恢复那一步做完，要点的还在、也没被挡着，就接着点，不用再问一次模型。 */
        val resume: Boolean = false,
    )

    private val review = ScreenReview(phaseClock)
    private val keepFrames = ReviewArchive.enhanced

    /** 只留本来就有的截图：每一步都为它多截一张，会把整个任务拖慢。 */
    private fun rememberFrame(screen: Screen?) {
        val image = screen?.let { it.reviewImage ?: it.images.firstOrNull() }
        if (!keepFrames || image == null) return
        runCatching { review.rememberFrame(ReviewArchive.detail(screen.app, screen.nodes, image, screen.json.optJSONObject("screen"))) }
    }

    /**
     * 没做成、又开着「失败时多留一份画面」：停下以后补一张带图的，只留在本机，不发给模型。
     * 重新看过，编号就是新的，所以交回的也是这一屏。
     */
    private fun lastFrame(code: String, screen: Screen?): Screen? {
        if (!keepFrames || screen == null || screen.images.isNotEmpty() || code !in FRAMED_STOPS) return screen
        val result = runCatching { observe(picture = true, ScreenPhase.RECHECK) }.getOrNull()
        val json = result?.let(::parse)?.takeIf { it.optBoolean("ok", true) && it.optString("observation_id").isNotBlank() }
            ?: return look(recheck = true) ?: screen
        return Screen(json, emptyList(), result.images.firstOrNull())
    }

    private fun perform(act: ScreenAct, start: Screen?, wanted: ScreenRow? = null, hurry: Boolean = false): Outcome {
        val before = System.nanoTime()
        review.decide(act, wanted?.index, start?.nodes)
        rememberFrame(start)
        val outcome = dispatch(act, start, wanted, hurry)
        runCatching {
            val status = outcome.stop?.code ?: when {
                outcome.skipped -> "SKIPPED"
                unchanged > 0 -> "UNCHANGED"
                else -> "RETURNED"
            }
            if (start == null) rememberFrame(outcome.screen ?: outcome.stop?.screen)
            review.result(status, (System.nanoTime() - before) / 1_000_000)
        }
        // Record the interrupted decision before the recovery starts its own step.
        val recovery = outcome.recovery ?: return outcome
        val recovered = perform(recovery, requireNotNull(outcome.screen))
        recovered.stop?.let { return Outcome(stop = it) }
        val now = requireNotNull(recovered.screen)
        if (outcome.resume && wanted != null && now.app == start?.app) {
            // 收起键盘后编号可能换了，重新找到同一个再点。按了返回还挡着就停下，再按会退出这一页。
            unmoved(wanted, now)?.let { found ->
                return if (now.covered(found)) Outcome(stop = Stop(BLOCKED_IME, now)) else perform(act, now, found, hurry)
            }
        }
        return Outcome(now, skipped = true)
    }

    private fun dispatch(act: ScreenAct, start: Screen?, wanted: ScreenRow? = null, hurry: Boolean = false): Outcome {
        val label = when (act) {
            is ScreenAct.Point -> act.name
            is ScreenAct.Open -> act.app
            else -> wanted?.name.orEmpty()
        }
        if (start != null) {
            // A password field is private even if the script calls it search or asks for a coordinate.
            val point = act as? ScreenAct.Point
            val entering = act is ScreenAct.Type || point?.text != null
            val privateField = wanted?.password == true ||
                (entering || wanted?.editable == true || point != null) &&
                    SECRET_NAMES.any { it in label.lowercase() } ||
                point != null && start.rows.any { it.editable && (it.password || SECRET_NAMES.any { word -> word in it.name.lowercase() }) }
            if (privateField) return Outcome(stop = Stop(SENSITIVE, start, detail = "密码框需要本人输入，请在此页手动填写。"))
            if (start.app in PERMISSION_APPS) return Outcome(stop = Stop(PERMISSION, start))
            val presses = act !is ScreenAct.Scroll && act !is ScreenAct.Back && act !is ScreenAct.Wait && act !is ScreenAct.Open &&
                (act as? ScreenAct.Point)?.text == null
            val under = (act as? ScreenAct.Point)?.let { start.labelAt(it.x, it.y) }.orEmpty()
            if ((presses && wanted?.editable != true || point != null || act is ScreenAct.Type && wanted?.editable == false) &&
                (HandBackLabels.matches(label, start.rows) || HandBackLabels.matches(under, start.rows))) {
                val actual = under.takeIf { HandBackLabels.matches(it, start.rows) } ?: label
                return Outcome(stop = Stop(SENSITIVE, start, detail = "停在「$actual」，还没有按。", next = wanted, spot = point))
            }
            if (act is ScreenAct.Tap && wanted != null && !wanted.editable && start.covered(wanted)) {
                if (++hidIme > MAX_HIDE_IME) return Outcome(stop = Stop(BLOCKED_IME, start))
                return Outcome(start, skipped = true, recovery = ScreenAct.Back, resume = true)
            }
            if (act is ScreenAct.Scroll && scrollKey(start, act) in exhausted) {
                // 先让它换个办法，再滑一样的才交回。
                if (++pastEnd >= MAX_PAST_END) return Outcome(stop = Stop(LIST_END, start))
                endHint = true
                return Outcome(start, skipped = true)
            }
            // 没有节点时用画面本身认是不是同一屏。
            val place = start.signature.hashCode() * 31 + (start.picture.takeIf { start.visual }?.place ?: 0)
            val times = tried.merge("$place $act", 1, Int::plus) ?: 1
            // 看截图时只能粗略认是不是同一屏（计算器连按几个 3）：放宽，一直没反应的由 MAX_UNCHANGED 停。
            val most = if (start.visual) MAX_SAME_PICTURE else MAX_SAME
            if (times > most && act !is ScreenAct.Wait) return Outcome(stop = Stop(LOOPING, start, detail = describe(act, wanted)))
        }
        steps++
        runCatching { onStep(steps, act, label) }
        if (act is ScreenAct.Wait) {
            review.measure(ScreenPhase.WAIT) { sleep(WAIT_MS) }
            val next = again(start) ?: return Outcome(stop = Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject()))
            unchanged = if (start != null && same(start, next)) unchanged + 1 else 0
            note(act, null, "")
            return Outcome(next)
        }
        if (act is ScreenAct.Open) return open(act, start)
        var screen = requireNotNull(start)
        var target = wanted
        // 假的搜索框（点了才出来真的输入框）：先点它。
        val typing = act is ScreenAct.Type && target?.editable != false
        var stale = 0
        while (true) {
            checkpoint()
            val enter = act is ScreenAct.Type && act.enter && target?.let { ScreenTable.entersSearch(it, screen.rows) } == true
            val (name, args) = when (act) {
                is ScreenAct.Tap, is ScreenAct.Turn -> "tap_element" to JSONObject().put("index", target!!.index)
                is ScreenAct.LongPress -> "long_press_element" to JSONObject().put("index", target!!.index)
                is ScreenAct.Point -> (if (act.long) "long_press" else "tap") to JSONObject().put("x", act.x).put("y", act.y).put("coordinate_space", "normalized")
                    // 写字前那一下点的是输入框，不是按钮。
                    .apply { if (act.text == null) put("name", act.name) }
                is ScreenAct.Type -> if (typing) "type_text" to JSONObject().put("index", target!!.index).put("text", act.text)
                    .put("mode", "replace").put("submit", enter) else "tap_element" to JSONObject().put("index", target!!.index)
                is ScreenAct.Scroll -> (if (target != null) "scroll_element" else "scroll") to
                    JSONObject().put("direction", act.direction).apply { target?.let { put("index", it.index) } }
                else -> "press_key" to JSONObject().put("button", "BACK")
            }
            if (hurry) args.put(HURRY, true)
            var result = run(name, args.put("observation_id", screen.id).put(AFTER_NODES, OBSERVE_NODES))
            var json = parse(result)
            val ok = json?.optBoolean("ok", false) == true
            val uncertain = json?.optString("code") == "ACTION_OUTCOME_UNKNOWN"
            // 模型在想的时候屏幕已经换了：没有执行。要点的还在就照点，不在了就重新问。
            if (json != null && !ok && !uncertain && isStale(json) && stale < MAX_STALE) {
                stale++
                screen = again(screen) ?: return Outcome(stop = Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject()))
                if (act is ScreenAct.Point || screen.app != start.app || act is ScreenAct.Back) return Outcome(screen, skipped = true)
                target?.let { row ->
                    val match = unmoved(row, screen)
                    if (match == null || match.on != row.on || HandBackLabels.matches(match.name, screen.rows)) return Outcome(screen, skipped = true)
                    target = match
                }
                continue
            }
            if (!ok && !uncertain && !reopened && json?.optString("code") == "APP_CRASHED" &&
                json.opt("operationMayHaveRun") == false && PACKAGE_NAME.matches(screen.app) &&
                screen.app !in PERMISSION_APPS && !interrupted() && steps < MAX_STEPS
            ) {
                // A launcher appearing is not evidence of a crash. Only a confirmed pre-dispatch
                // rejection warrants a single ordinary launch. Never replay the interrupted input.
                reopened = true
                return Outcome(screen, skipped = true, recovery = ScreenAct.Open(screen.app))
            }
            if (!ok && !uncertain) return Outcome(stop = failed(json, result, screen))
            // 按位置写字：点了输入框，等它拿到光标，再往当前输入框里写。
            val written = (act as? ScreenAct.Point)?.text?.let { words ->
                pause(FOCUS_WAIT_MS)
                val submit = act.enter && SEARCH_NAMES.any { it in act.name.lowercase() }
                result = run("type_text", JSONObject().put("text", words).put("mode", "replace").put("submit", submit).put(AFTER_NODES, OBSERVE_NODES))
                json = parse(result)
                when {
                    json?.optBoolean("ok") != true -> "点了，但字没写进去（${json?.optString("message").orEmpty().ifBlank { json?.optString("error").orEmpty() }.take(LINE_CHARS)}）"
                    act.enter && !submit -> "写好了，没有按回车（不是搜索框）；要提交就点屏幕上的按钮"
                    else -> "写好了"
                }
            }
            var next = after(result, json) ?: again(screen)
                ?: return Outcome(stop = Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject()))
            if (!hurry) next = caughtUp(act, target, screen, next, json)
            val same = same(screen, next)
            val atEnd = act is ScreenAct.Scroll && (same || json?.opt("moved") == false)
            if (act is ScreenAct.Scroll && atEnd) exhausted += scrollKey(next, act)
            val effect = when {
                written != null -> written
                atEnd -> "已经到头了，没有动"
                act is ScreenAct.Type && !typing -> "点开了，还没写字"
                act is ScreenAct.Type && act.enter && !enter -> "写好了，没有按回车（这一屏回车可能是发送）；要提交就点屏幕上的按钮"
                act is ScreenAct.Type -> "写好了"
                same -> "没有变化"
                next.app != screen.app -> "到了 ${next.app}"
                target?.on != null -> ScreenTable.find(target!!, next.rows)?.on?.let { if (it) "现在开着" else "现在关着" } ?: "画面变了"
                moved(screen, next) -> "换了一屏"
                else -> "画面有变化"
            }
            // 点输入框、写同样的字，本来就可能没有变化。
            unchanged = if (atEnd || same && target?.editable != true) unchanged + 1 else 0
            note(act, target, effect)
            return Outcome(next)
        }
    }

    /** 换过屏之后还认得出是同一个的那一行；同名的有好几个时，编号和位置都没动才算。 */
    private fun unmoved(row: ScreenRow, screen: Screen): ScreenRow? {
        val match = ScreenTable.find(row, screen.rows) ?: return null
        if (match.password || match.editable != row.editable) return null
        val twins = screen.rows.count { it.actionable && it.name == row.name } > 1
        return match.takeUnless { twins && (it.index != row.index || it.top != row.top || it.left != row.left) }
    }

    /** 一直滑到看见写着那些字的一行；滑不动、滑够 [MAX_SEEK] 次还没有，就停在那儿重新问。 */
    private fun seek(act: ScreenAct.Scroll, start: Screen, list: ScreenRow?): Outcome {
        var screen = start
        var target = list
        repeat(MAX_SEEK) {
            val outcome = perform(act, screen, target)
            if (outcome.stop != null || outcome.skipped) return outcome
            screen = requireNotNull(outcome.screen)
            if (screen.rows.any { act.until in it.line }) return outcome
            if (unchanged > 0) return Outcome(screen, skipped = true)
            target = target?.let { ScreenTable.find(it, screen.rows) ?: return Outcome(screen, skipped = true) }
            checkpoint()
            if (interrupted() || steps >= MAX_STEPS) return Outcome(screen, skipped = true)
        }
        return Outcome(screen, skipped = true)
    }

    private fun open(act: ScreenAct.Open, before: Screen?): Outcome {
        val result = run("launch_app", JSONObject().put(if (PACKAGE_NAME.matches(act.app)) "package_name" else "app_name", act.app))
        val json = parse(result)
        if (json == null || !json.optBoolean("ok", false)) return Outcome(stop = failed(json, result, before))
        // 主屏锁着时会改在后台打开：之后的步骤跟着去后台，不再带原来的位置。
        if (json.optBoolean("moved_to_background")) location = null
        val expected = json.optString("package_name").ifBlank { json.optString("package") }
            .ifBlank { act.app.takeIf(PACKAGE_NAME::matches).orEmpty() }
        var screen = after(result, json)?.takeIf { expected.isBlank() || it.app == expected }
        for (wait in OPEN_WAITS_MS) {
            if (screen != null && (expected.isBlank() || screen.app == expected)) break
            pause(wait)
            screen = look(recheck = true) ?: screen
        }
        if (screen == null) return Outcome(stop = Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject()))
        unchanged = 0
        note(act, null, if (expected.isBlank() || screen.app == expected) "" else "现在在 ${screen.app.ifBlank { "?" }}")
        return Outcome(screen)
    }

    /** 点了还没变化、开关还没跟上：再看一两眼，免得模型以为没点上。后台的点按自己已经多看过了。 */
    private fun caughtUp(act: ScreenAct, target: ScreenRow?, before: Screen, first: Screen, json: JSONObject?): Screen {
        if (act is ScreenAct.Scroll || act is ScreenAct.Type || (act as? ScreenAct.Point)?.text != null ||
            target?.editable == true || json?.has("late_change_checks") == true) return first
        var next = first
        for (wait in RECHECK_WAITS_MS) {
            val waiting = same(before, next) ||
                target?.on != null && ScreenTable.find(target, next.rows)?.on == target.on
            if (!waiting) break
            pause(wait)
            next = again(before) ?: return next
        }
        return next
    }

    /**
     * 几乎读不出字：多半在加载，等一等；还是读不出就是这个应用不给节点，能看图就从此改看截图。
     * 判断过一次的应用不再等。
     */
    private fun settled(start: Screen): Screen {
        var screen = start
        if (screen.loading()) {
            for (wait in LOADING_WAITS_MS) {
                if (interrupted()) break
                pause(wait)
                screen = look(recheck = true) ?: return screen
                if (!screen.loading() || screen.app != start.app) break
            }
        }
        if (!screen.sparse) return screen
        if (screen.app !in pictureApps) {
            for (wait in if (sees) LOAD_WAITS_MS.take(2) else LOAD_WAITS_MS.toList()) {
                pause(wait)
                screen = look(recheck = true) ?: return screen
                if (!screen.sparse) return screen
            }
            if (!sees) return screen
            pictureApps += screen.app
        }
        return if (screen.images.isEmpty()) look(screenshot = true, recheck = true) ?: screen else screen
    }

    /** 动作之后再看一眼：上一屏是看截图的，这次也直接截图。 */
    private fun again(before: Screen?): Screen? {
        if (sees && before?.visual == true && before.json.optJSONObject("screenshot")?.optBoolean("slow") == true) {
            val tree = look(recheck = true) ?: return null
            if (!tree.sparse) return tree
        }
        return look(screenshot = sees && before?.visual == true, recheck = true)
    }

    /** 两屏是不是一样：节点一样；只能看截图的，再比画面。 */
    private fun same(before: Screen, after: Screen): Boolean {
        if (before.signature != after.signature) return false
        if (before.images.isEmpty() || after.images.isEmpty()) return !before.visual && !after.visual
        return ScreenPicture.compare(before.picture, after.picture)?.none ?: !before.visual
    }

    /** 是不是换了一屏：应用换了，或者原来的行大半不见了。 */
    private fun moved(before: Screen, after: Screen): Boolean {
        if (before.app != after.app) return true
        val old = before.rows.mapTo(mutableSetOf()) { it.name }.filter { it.isNotBlank() }
        if (before.visual && after.visual) return ScreenPicture.compare(before.picture, after.picture)?.moved != false
        if (old.isEmpty()) return before.signature != after.signature
        val kept = after.rows.mapTo(mutableSetOf()) { it.name }
        return old.count { it in kept } * 2 < old.size
    }

    private fun note(act: ScreenAct, target: ScreenRow?, effect: String) {
        val hint = feedback.lastOrNull().orEmpty().takeIf { it.isNotEmpty() && it != lastShownFeedback }?.also { lastShownFeedback = it }
        history += listOfNotNull(describe(act, target) + (if (effect.isEmpty()) "" else " → $effect"), hint?.let { "提示「$it」" }).joinToString("，")
    }

    private var lastShownFeedback = ""

    private fun describe(act: ScreenAct, target: ScreenRow?): String {
        fun named(verb: String, line: String?) = "$verb「${line.orEmpty().ifBlank { "?" }.take(LINE_CHARS)}」"
        return when (act) {
            is ScreenAct.Tap -> named("点", target?.line)
            is ScreenAct.LongPress -> named("长按", target?.line)
            is ScreenAct.Turn -> named(if (act.on) "打开" else "关掉", target?.name)
            is ScreenAct.Point -> act.text?.let {
                "在「${act.name.take(LINE_CHARS)}」" + named("写", if (SECRET_NAMES.any { it in act.name.lowercase() }) "••••" else it)
            }
                ?: named(if (act.long) "长按" else "点", act.name)
            is ScreenAct.Type -> named("写", if (target?.password == true) "••••" else act.text)
            is ScreenAct.Scroll -> when (act.direction) { "down" -> "往下滑"; "up" -> "往上滑"; "left" -> "往左滑"; else -> "往右滑" } +
                if (target != null) named("", target.line) else ""
            is ScreenAct.Open -> named("打开", act.app)
            ScreenAct.Back -> "返回"
            ScreenAct.Wait -> "等了一下"
            is ScreenAct.Done, is ScreenAct.Stop, ScreenAct.Look -> ""
        }
    }

    // ---------- 看屏幕、调工具 ----------

    private fun look(screenshot: Boolean = false, recheck: Boolean = false): Screen? {
        repeat(LOOK_TRIES) { attempt ->
            checkpoint()
            val result = observe(screenshot, if (recheck) ScreenPhase.RECHECK else ScreenPhase.OBSERVE)
            val json = parse(result)
            if (json != null && json.optBoolean("ok", true) && json.optString("observation_id").isNotBlank())
                return Screen(json, if (sees) result.images else emptyList(), if (keepFrames) result.images.firstOrNull() else null)
            lastFailure = json ?: JSONObject().put("message", result.content.take(DETAIL_CHARS))
            // 只有「看的时候窗口正好在变」才值得马上再看一次。
            if (json == null || !isStale(json) || attempt == LOOK_TRIES - 1) return null
            pause(LOOK_RETRY_MS)
        }
        return null
    }

    private fun observe(picture: Boolean, phase: ScreenPhase) =
        run("observe_screen", JSONObject().put("include_screenshot", picture).put("max_nodes", OBSERVE_NODES), phase)

    /** 动作结果里顺带的新一屏：有编号、有位置、读得出字才用，省掉一次单独的观察。 */
    private fun after(result: AgentModelClient.ToolResult, json: JSONObject?): Screen? {
        val after = json?.optJSONObject("after") ?: return null
        val nodes = after.optJSONArray("ui_nodes") ?: return null
        if (after.optString("observation_id").isBlank()) return null
        if ((0 until nodes.length()).none { nodes.optJSONObject(it)?.optString("bounds").orEmpty().startsWith("[") }) return null
        if (!after.has("execution_location")) json.optString("execution_location").takeIf { it.isNotBlank() }
            ?.let { after.put("execution_location", it) }
        return Screen(after, if (sees) result.images else emptyList()).takeUnless { it.sparse && it.images.isEmpty() }
    }

    private fun run(name: String, args: JSONObject, phase: ScreenPhase = ScreenPhase.ACTION): AgentModelClient.ToolResult {
        checkpoint()
        location?.let { args.put("execution_location", it) }
        review.called(name)
        val result = review.measure(phase) {
            tools.execute(AgentModelClient.ToolCall(id = "screen-${++sequence}", name = name, argumentsJson = args.toString()))
        }
        if (result.sensitive) sensitive = true
        parse(result)?.optJSONObject("action_feedback")?.optJSONArray("texts")?.let { texts ->
            for (i in 0 until texts.length()) {
                val text = texts.optJSONObject(i)?.optString("text").orEmpty().trim()
                if (text.isNotEmpty() && feedback.size < MAX_FEEDBACK) feedback += text.take(DETAIL_CHARS)
            }
        }
        return result
    }

    private fun parse(result: AgentModelClient.ToolResult): JSONObject? = runCatching { JSONObject(result.content) }.getOrNull()

    private fun pause(ms: Long) {
        checkpoint()
        if (ms > 0) review.measure(ScreenPhase.WAIT) { sleep(ms) }
    }

    private fun isStale(json: JSONObject): Boolean {
        if (json.optBoolean("operationMayHaveRun")) return false
        val code = json.optString("code")
        return code.startsWith("STALE_") || code == "NO_OBSERVATION" || code == "NO_ACTIVE_WINDOW" || GuiRounds.isStale(code)
    }

    /** 动作没做成：带上当前屏幕交回。被安全闸拦下的没有碰屏幕，[current] 照样有效；其他情况重新看一眼。 */
    private fun failed(json: JSONObject?, result: AgentModelClient.ToolResult, current: Screen?): Stop {
        val failure = json ?: JSONObject().put("message", result.content.take(DETAIL_CHARS))
        val screen = when {
            current != null && failure.optString("code") in UNTOUCHED_CODES -> current
            failure.optString("code") in NO_LOOK_CODES -> null
            else -> after(result, json) ?: look(recheck = true)
        }
        return Stop(ACTION_FAILED, screen, failure = failure)
    }

    // ---------- 交回 ----------

    private fun finished(started: Long, screen: Screen, claim: String): AgentModelClient.ToolResult = result(
        started, screen,
        JSONObject().put("ok", true).put("completed", true).put("result", claim.take(RESULT_CHARS))
            .put("note", "先看 screen 核对 result 说的对不对；对上了直接告诉用户结果，不用再观察或重做"),
    )

    private fun stopped(started: Long, stop: Stop): AgentModelClient.ToolResult {
        val json = JSONObject()
            .put("ok", stop.failure == null)
            .put("completed", false)
            .put("stopped", stop.code)
            // 密码框没有下一步可交：只能由用户自己填。按钮则交回主会话核对，用户要它按的照样能按。
            .put("reason", if (stop.code == SENSITIVE && stop.next == null && stop.spot == null) PASSWORD_REASON else REASONS[stop.code] ?: stop.code)
        if (stop.detail.isNotBlank()) json.put("detail", stop.detail.take(DETAIL_CHARS))
        stop.next?.let { json.put("next", JSONObject().put("index", it.index).put("name", it.line.take(LINE_CHARS))) }
        stop.spot?.let { json.put("next", JSONObject().put("name", it.name).put("x", it.x).put("y", it.y).put("coordinate_space", "normalized")) }
        stop.failure?.let { f ->
            for (key in listOf("code", "kind")) f.optString(key).takeIf { it.isNotBlank() }?.let { json.put(key, it) }
            f.optString("message").takeIf { it.isNotBlank() }?.let { json.put("message", it.take(DETAIL_CHARS)) }
            f.optJSONArray("candidates")?.let { json.put("candidates", it) }
        }
        if (stop.screen == null) json.put("note", "当前屏幕没有附上：先 observe_screen 再接着做")
        return result(started, stop.screen, json)
    }

    private fun result(started: Long, shown: Screen?, json: JSONObject): AgentModelClient.ToolResult {
        val screen = lastFrame(json.optString("stopped"), shown)
        runCatching {
            val code = json.optString("stopped", "DONE")
            if (code != "DONE" && review.needsTerminalStep(code)) rememberFrame(screen)
            val task = review.finish(code, screen?.nodes, now() - started)
            ReviewArchive.save(task)
        }
        json.put("steps", JSONArray(history.takeLast(MAX_STEPS)))
        if (notes.isNotEmpty()) json.put("notes", JSONArray(notes))
        if (feedback.isNotEmpty()) json.put("feedback", JSONArray(feedback))
        if (screen != null) json.put("screen", project(screen).apply {
            // 主会话的模型看不了图：这一屏对它是空的，会猜着点。请求刚失败过就不再试。
            if (screen.visual && sees && !attachImages && json.optString("stopped") != MODEL_FAILED) {
                val at = now()
                requests++
                put("picture_text", ScreenPicture.inWords(screen.images.first(), ask))
                modelMs += now() - at
            }
        })
        json.put("elapsed_ms", now() - started)
        json.put("timing_ms", JSONObject().put("screen_model", modelMs))
        json.put("requests", requests)
        return AgentModelClient.ToolResult(content = json.toString(), images = screen?.images.orEmpty().takeIf { attachImages }.orEmpty(), sensitive = sensitive)
    }

    /** 交给主模型的最后一屏：和动作后的精简观察一样的字段，省掉位置框（`center` 足够点坐标）。 */
    private fun project(screen: Screen): JSONObject {
        val out = JSONObject()
        for (key in SCREEN_KEYS) screen.json.opt(key)?.let { out.put(key, it) }
        out.put("ui_nodes", JSONArray().also { array ->
            for (i in 0 until screen.nodes.length()) {
                val node = screen.nodes.optJSONObject(i) ?: continue
                array.put(JSONObject().apply {
                    put("index", node.optInt("index", i))
                    for (key in listOf("text", "desc", "hint")) node.optString(key).takeIf { it.isNotBlank() }?.let { put(key, it) }
                    node.optString("class").substringAfterLast('.').takeIf { it.isNotBlank() }?.let { put("class", it) }
                    node.optString("view_id").substringAfterLast('/').takeIf { it.isNotBlank() }?.let { put("view_id", it) }
                    node.optJSONObject("center")?.let { put("center", it) }
                    for (flag in TRUE_FLAGS) if (node.optBoolean(flag)) put(flag, true)
                    if (!node.optBoolean("enabled", true)) put("enabled", false)
                    if (node.has("checked")) put("checked", node.optBoolean("checked"))
                })
            }
        })
        return out
    }

    private fun invalid(message: String) = AgentModelClient.ToolResult(
        JSONObject().put("ok", false).put("code", "INVALID_ARGUMENT").put("message", message).toString(),
    )

    companion object {
        const val MAX_STEPS = 40
        const val MAX_MS = 5 * 60_000L
        const val OBSERVE_NODES = 160
        /** 子动作的内部参数：动作后的那一屏要这么多节点、带位置（见 AgentLocalTools.afterAction）。 */
        const val AFTER_NODES = "after_nodes"
        /** 子动作的内部参数：马上还要点这一屏上的下一个，后台动作完不用等页面静下来（见 TaskScreenSession）。 */
        const val HURRY = "after_hurry"

        private val PERMISSION_APPS = setOf("com.android.permissioncontroller", "com.google.android.permissioncontroller")
        private val LOAD_LABELS = setOf("加载中", "正在加载", "載入中", "loading")
        private val ANNOUNCEMENTS = setOf("公告", "新功能介绍", "新功能介紹", "what's new", "announcement")
        private val DISMISS = setOf("关闭", "關閉", "close", "dismiss")
        private val BOX = Regex("-?[0-9]+")
        const val LIST_END = "LIST_END"
        const val PERMISSION = "PERMISSION_REQUIRED"
        const val LOADING = "STILL_LOADING"
        const val BLOCKED_IME = "KEYBOARD_BLOCKING"
        const val SENSITIVE = "SENSITIVE"
        const val MODEL_STOPPED = "GAVE_UP"
        const val USER_MESSAGE = "USER_MESSAGE"
        const val LIMIT = "LIMIT"
        const val UNREADABLE = "UNREADABLE"
        const val MODEL_FAILED = "MODEL_FAILED"
        const val CONFUSED = "CONFUSED"
        const val NO_CHANGE = "NO_CHANGE"
        const val LOOPING = "LOOPING"
        const val OBSERVE_FAILED = "OBSERVE_FAILED"
        const val ACTION_FAILED = "ACTION_FAILED"

        /** 页面还在加载：等这几下再看。 */
        val LOAD_WAITS_MS = longArrayOf(400, 800, 1_200)
        /** 整页只写着「加载中」：没有别的可做，多等一会儿，比交回主会话再问一遍快。 */
        val LOADING_WAITS_MS = longArrayOf(400, 600, 800, 1_200, 1_600, 2_000)
        /** 打开应用后等它到前台，一共约 4.4 秒。 */
        val OPEN_WAITS_MS = longArrayOf(300, 500, 800, 1_200, 1_600)
        /** 点了没变化、开关没跟上：先立刻再看一眼（动作工具等提示时已经等了约 1 秒），再等一下。 */
        val RECHECK_WAITS_MS = longArrayOf(0, 500)
        private const val WAIT_MS = 1_000L
        /** 按位置点了输入框，等它拿到光标。 */
        private const val FOCUS_WAIT_MS = 350L
        /** 一次任务最多主动要几张截图（没有节点树的应用不算）。 */
        private const val MAX_LOOKS = 8
        private val SEARCH_NAMES = listOf("搜", "search", "查找", "网址")
        private val SECRET_NAMES = listOf("密码", "密碼", "口令", "password", "passcode")
        private const val ASK_TRIES = 2
        private const val ASK_RETRY_MS = 500L
        private const val MAX_CONFUSED = 2
        private const val MAX_UNCHANGED = 4
        /** 「滑到看见为止」最多滑几次。 */
        private const val MAX_SEEK = 5
        /** 同一屏上同一个动作最多做几次。 */
        private const val MAX_SAME = 2
        private const val MAX_SAME_PICTURE = 6
        private const val MAX_STALE = 2
        /** 键盘挡住要点的东西时，一次任务最多收几回。 */
        private const val MAX_HIDE_IME = 4
        /** 滑到头了还要往同一个方向滑，第几次交回。 */
        private const val MAX_PAST_END = 2
        private const val LOOK_TRIES = 3
        private const val LOOK_RETRY_MS = 300L
        private const val MIN_READABLE = 3
        /** 读不出几个字的一屏。 */
        fun unreadable(nodes: JSONArray): Boolean = ScreenTable.rows(nodes).count { it.name.isNotBlank() } < MIN_READABLE
        private const val MAX_NOTES = 12
        private const val MAX_FEEDBACK = 8
        private const val LINE_CHARS = 60
        private const val DETAIL_CHARS = 300
        private const val RESULT_CHARS = 1_200
        private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
        /** 安全闸、防重试在动作之前拦下的：屏幕没有动过。 */
        private val UNTOUCHED_CODES = setOf("USER_CONFIRMATION_REQUIRED", "NO_PROGRESS")
        /** 看屏幕也会被同样拒绝的，不用再试。 */
        private val NO_LOOK_CODES = setOf("APP_PROTECTED", "SCREEN_LOCKED", "TOOL_DISABLED", "ENTRY_SURFACE_NOT_READY",
            "ACCESSIBILITY_UNAVAILABLE", "ACCESSIBILITY_DISCONNECTED")
        /** 停在这些地方时，补一张画面才有用（付款、密码、权限窗口不留）。 */
        private val FRAMED_STOPS = setOf(LIST_END, LOADING, BLOCKED_IME, MODEL_STOPPED, LIMIT, CONFUSED, NO_CHANGE, LOOPING, ACTION_FAILED)
        private val SCREEN_KEYS = listOf("execution_location", "observation_id", "package", "focus", "keyboard", "ui_tree_truncated",
            "coordinate_contract", "screenshot", "screenshot_reason", "frame_id")
        private val TRUE_FLAGS = listOf("clickable", "long_clickable", "scrollable", "editable", "focused", "selected", "password")
        private const val PASSWORD_REASON = "停在密码框前。告诉用户位置，由用户本人填写，不要自己输，也不要重试"
        private val REASONS = mapOf(
            PERMISSION to "系统权限窗口需要你决定，请先检查用途，再选择允许或拒绝。",
            LOADING to "当前页面一直显示加载中，请检查网络，等内容出现后继续。",
            LIST_END to "列表已经到头，请核对筛选条件或返回上一页。",
            BLOCKED_IME to "键盘仍遮住目标，请收起键盘后继续。",
            SENSITIVE to "下一步是付款、发送、登录这类要慎重的按钮，没有按。核对这一屏的对象和内容，该按就用 tap_element 按 next.index；next 里是 x、y 就用 tap 按位置点，name 照写。拿不准就告诉用户停在哪、为什么",
            MODEL_STOPPED to "看着这一屏做不下去，原因在 detail",
            USER_MESSAGE to "用户刚补充了话，先看那句话再决定",
            LIMIT to "步数或时间到了，还没做完",
            UNREADABLE to "这个应用不给文字节点，当前模型又不能看图。换一个能看图的模型就能接着做",
            MODEL_FAILED to "看屏幕的请求没有成功",
            CONFUSED to "连着两次没能给出可用的动作",
            NO_CHANGE to "连着几步屏幕都没有变化",
            LOOPING to "在同一屏上重复同样的动作",
            OBSERVE_FAILED to "屏幕没有读到",
            ACTION_FAILED to "有一步没做成",
        )
    }
}
