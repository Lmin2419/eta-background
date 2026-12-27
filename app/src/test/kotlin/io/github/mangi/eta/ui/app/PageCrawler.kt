package io.github.mangi.eta.ui.app

import io.github.mangi.eta.testing.awaitUntil
import android.app.Application
import android.content.Context
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.ui.app.hub.Onboarding
import io.github.mangi.eta.ui.components.EtaCouiSupport
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.dragFinger
import io.github.mangi.eta.ui.components.tapFinger
import io.github.mangi.eta.ui.navigation.AppRoute
import java.io.File
import kotlin.math.abs
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

/**
 * 第三轮功能巡检：按生产导航打开一个页面，用手指拖动滚到底，把页面上每个能点的控件依次点一遍。
 *
 * 每次点击记下：崩溃、跳到别的页、弹出面板 / 菜单 / 对话框、打开外部应用、页面内容变了、或者什么都没发生。
 * 开关点了必须翻转；页面上的每个控件都必须能滚到屏幕里（防止「拉不到底」）。
 * 点完后用返回键回到原页面，回不去就重开页面再滚到原来的位置接着点。
 */
internal class PageCrawler(private val route: AppRoute, private val skip: (String) -> Boolean = { false },
    private val prepare: (PageCrawler) -> Unit = {}, private var persist: Boolean = true,
    private val conversationId: String? = null,
    private val testFontScale: Float = 1f) {
    enum class Effect { CRASH, NAVIGATED, OVERLAY, EXTERNAL, CHANGED, CLOSED, TOGGLE_STUCK, NOT_SAVED, PICK_FAILED, NONE }
    private class Inner(val parent: String, val step: Int, val keys: List<String>)
    private val inners = mutableListOf<Inner>()
    data class Hit(val label: String, val effect: Effect, val detail: String = "")

    val hits = mutableListOf<Hit>()
    private var formPage = false
    private fun isSave(text: String) = text.startsWith("保存") || text.startsWith("Save")

    /**
     * 一定是坏了的结果：点了崩溃、控件滚不到屏幕里，以及开关/下拉没生效（[allowed] 里是查过、确实如此的）。
     */
    fun failures(allowed: (Hit) -> Boolean = { false }): List<String> =
        (seen - reachable).map { "滚不到屏幕里：$it" } +
            hits.filter { it.effect == Effect.CRASH || (it.effect in SUSPECT && !allowed(it)) }
                .map { "${it.effect} ${it.label} → ${it.detail}" } +
            fieldResults.filter { it.bad }.map { "输入框没居中：" + it.line().trim() }
    val seen = linkedSetOf<String>()
    val reachable = mutableSetOf<String>()
    val skipped = linkedSetOf<String>()
    /** 滚动次数到上限时，最后一屏底边才露出来的控件（不点、不算失败，报告里列出来）。 */
    val capped = linkedSetOf<String>()
    var title = ""
    var steps = 0
    var totalSteps = 0

    private val app = RuntimeEnvironment.getApplication() as Application
    private var controller = Robolectric.buildActivity(ComponentActivity::class.java)
    private var panel: Stage3TestPanel? = null

    private fun p() = panel!!
    /** 输入框单行文字是否上下居中，见 [FieldAlignmentProbe]。 */
    val fields = FieldAlignmentProbe { p() }
    /** 苹果规范量具（字号、对比度、可点区、截断、贴边），见 [HigProbe]。 */
    val hig = HigProbe { p() }
    private fun activity() = controller.get()
    private fun height() = (p().root() as View).height.toFloat()
    private fun width() = (p().root() as View).width.toFloat()

    fun open() {
        close()
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val initial = kotlinx.coroutines.runBlocking { AppearanceSettingsRepository.settings() }
        // 和 MainActivity 一样从设置仓库实时取外观：外观类开关改了要能看到。
        panel = Stage3TestPanel(activity(), blur = false, fontScale = testFontScale) {
            val appearance by AppearanceSettingsRepository.settingsFlow().collectAsState(initial = initial)
            AgentAppTheme(appearance = appearance.copy(blurEnabled = false), applyInterfaceScale = true) {
                AgentAppRoot(initialRoute = route, requestedConversationId = conversationId)
            }
        }
        p().advance(45)
        val loading = app.getString(io.github.mangi.eta.R.string.conversation_loading)
        val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20)
        fun ready() = p().nodes().none { n -> texts(n).any { it == loading } }
        // 冷启动是「首页 + 目标页」两层，目标页滑进来之前两层都在树里：等控件清单连续几次不变再开始。
        // 后台还在读仓库时清单可能暂时不变，保留至少 120ms 的连续稳定窗口（2026122106 CI）。
        var last = emptyList<String>()
        var stable = 0
        var stableSince = System.nanoTime()
        check(awaitUntil(deadline, { stable >= 6 && System.nanoTime() - stableSince >= 120_000_000L }) {
            p().advance(6)
            val now = visibleControls().map { it.first }
            stable = if (ready() && now == last) stable + 1 else 0
            if (stable == 0) stableSince = System.nanoTime()
            last = now
        }) { "Page controls did not settle before the crawl deadline" }
        prepare(this)
        if (title.isEmpty()) title = heading()
        drainStarted()
    }

    /** 点一下主窗口里名字是 [key] 的控件（给 [prepare] 用，比如先打开侧栏）。 */
    fun tapControl(key: String) {
        val node = visibleControls().firstOrNull { it.first == key }?.second ?: error("没有控件 $key：" + keys())
        act(key, node)
        p().advance(60)
    }

    // 给专项测试用的小工具。
    fun keys(): List<String> = visibleControls().map { it.first }
    /** 控件当前的开关状态；控件不可点（如保存中变灰）时为 null。 */
    fun toggle(key: String): ToggleableState? =
        visibleControls().firstOrNull { it.first == key }?.second?.config?.getOrNull(SemanticsProperties.ToggleableState)
    /** 连弹出窗口里的控件一起算。 */
    fun allKeys(): List<String> = allControls().map { it.first }
    fun tapAny(key: String) {
        val node = allControls().firstOrNull { it.first == key }?.second ?: error("没有控件 $key：" + allKeys())
        act(key, node)
        p().advance(60)
    }
    fun pageTexts(): List<String> = mainNodes().flatMap(::texts) + p().roots().size.toString()
    fun hasText(text: String) = p().nodes().any { n -> texts(n).any { it == text } }
    fun selected(key: String) = visibleControls().firstOrNull { it.first == key }?.second
        ?.config?.getOrNull(SemanticsProperties.Selected) == true
    fun waitUntil(seconds: Long = 5, condition: () -> Boolean): Boolean {
        val deadline = System.nanoTime() + seconds * 1_000_000_000L
        return awaitUntil(deadline, { condition() }) { p().advance(4) }
    }
    fun scrollDown() = dragOnce()
    /** 从当前位置一直滚到底，收集路上见到的所有控件。 */
    fun collectAll(maxSteps: Int = 30): Set<String> {
        val out = linkedSetOf<String>()
        repeat(maxSteps) {
            out += keys()
            val v = scrollValue()
            val k = keys()
            dragOnce()
            if (scrollValue() == v && keys() == k) return out
        }
        return out + keys()
    }
    fun shot(name: String) = p().capture(name)
    fun tap(x: Float, y: Float): String {
        drainStarted()
        p().tapFinger(x, y); p().advance(40)
        return "heading=" + heading() + " windows=" + p().roots().size + " started=" + drainStarted()
    }

    fun debugPath(text: String): String = buildString {
        val n = mainNodes().firstOrNull { texts(it).any { t -> t == text } } ?: return "missing"
        var x: SemanticsNode? = n
        while (x != null) { appendLine("  ${x.id} ${x.boundsInRoot} ${x.config.map { it.key.name }.joinToString(",")}"); x = x.parent }
    }

    fun close() {
        panel?.let { runCatching { it.close() } }
        panel = null
        runCatching { controller.pause().stop().destroy() }
    }

    private fun texts(node: SemanticsNode): List<String> =
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
            listOfNotNull(node.config.getOrNull(SemanticsProperties.EditableText)?.text)

    /** 主窗口里读屏能看到、且没被后画的节点盖住的节点（冷启动时首页还摆在目标页下面，见 [open]）。 */
    private fun mainNodes(): List<SemanticsNode> {
        val root = p().root().semanticsOwner.unmergedRootSemanticsNode
        val order = mutableListOf<SemanticsNode>()
        val end = mutableListOf<Int>()
        fun visit(n: SemanticsNode) {
            if (n.config.contains(SemanticsProperties.HideFromAccessibility) || !n.layoutInfo.isPlaced) return
            val at = order.size
            order += n; end += 0
            // clearAndSetSemantics 的子节点读屏看不到，也不单独算控件。
            if (!n.config.isClearingSemantics) n.children.forEach(::visit)
            end[at] = order.size
        }
        visit(root)
        fun important(n: SemanticsNode) = n.config.getOrNull(SemanticsActions.OnClick) != null ||
            n.config.getOrNull(SemanticsActions.ScrollBy) != null || n.config.getOrNull(SemanticsProperties.Text) != null ||
            n.config.getOrNull(SemanticsProperties.ContentDescription) != null
        // 整页底色的容器（Miuix 页面骨架带 BackgroundColor）也算盖住：上一页（首页）的按钮在它下面，手指点不到。
        val screen = order[0].boundsInRoot.width * order[0].boundsInRoot.height
        fun opaquePage(n: SemanticsNode) = n.config.any { it.key.name == "BackgroundColor" } &&
            n.boundsInRoot.width * n.boundsInRoot.height >= screen * 0.5f
        val covers = order.indices.filter { (important(order[it]) || opaquePage(order[it])) && order[it].boundsInRoot.width > 0f }
        return order.indices.filter { i ->
            val c = order[i].boundsInRoot.center
            i == 0 || covers.none { j -> j >= end[i] && order[j].boundsInRoot.contains(c) }
        }.map { order[it] }
    }

    fun heading(): String = mainNodes().filter { it.config.getOrNull(SemanticsProperties.Heading) != null && it.boundsInRoot.width > 0f }
        .flatMap { n -> texts(n) + n.children.flatMap(::texts) }.lastOrNull { it.isNotBlank() }.orEmpty()

    private fun clickable(n: SemanticsNode) = n.config.getOrNull(SemanticsActions.OnClick) != null &&
        n.config.getOrNull(SemanticsProperties.Disabled) == null

    /** 控件自己的字和子节点的字（遇到下一个可点控件就停），作为它的名字。 */
    fun label(n: SemanticsNode): String {
        val out = mutableListOf<String>()
        fun collect(x: SemanticsNode, top: Boolean) {
            if (!top && clickable(x)) return
            out += texts(x)
            if (!x.config.isClearingSemantics) x.children.forEach { collect(it, false) }
        }
        collect(n, true)
        val role = n.config.getOrNull(SemanticsProperties.Role)?.let { "[$it]" }.orEmpty()
        return (out.filter { it.isNotBlank() }.distinct().take(2).joinToString(" / ").take(60) + role).ifBlank { "(无名)$role" }
    }

    private fun visibleControls(): List<Pair<String, SemanticsNode>> = controlsIn(mainNodes())

    /** 主窗口（去掉被盖住的）加上弹出窗口里的控件：面板、对话框、菜单里的选项。 */
    private fun allControls(): List<Pair<String, SemanticsNode>> {
        val main = p().root()
        val popups = p().roots().filter { it !== main }.flatMap { r ->
            runCatching { r.measureAndLayoutForTest() }
            fun visit(n: SemanticsNode): List<SemanticsNode> =
                if (n.config.contains(SemanticsProperties.HideFromAccessibility)) emptyList()
                else listOf(n) + (if (n.config.isClearingSemantics) emptyList() else n.children.flatMap(::visit))
            visit(r.semanticsOwner.unmergedRootSemanticsNode)
        }
        return controlsIn(mainNodes() + popups)
    }

    private fun controlsIn(nodes: List<SemanticsNode>): List<Pair<String, SemanticsNode>> {
        val counts = mutableMapOf<String, Int>()
        fun keyed(base: String, n: SemanticsNode): Pair<String, SemanticsNode> {
            val k = counts.merge(base, 1, Int::plus)!! - 1
            return (if (k == 0) base else "$base#$k") to n
        }
        return nodes.filter { it.boundsInRoot.width > 1f && it.boundsInRoot.height > 1f }.flatMap { n ->
            listOfNotNull(
                if (clickable(n)) keyed(label(n), n) else null,
                // 长按菜单（消息、对话行……）单独算一个控件。
                if (n.config.getOrNull(SemanticsActions.OnLongClick) != null && n.config.getOrNull(SemanticsProperties.Disabled) == null)
                    keyed(label(n) + LONG, n) else null,
            )
        }
    }

    private fun act(key: String, node: SemanticsNode) {
        val action = if (key.substringBefore("#").endsWith(LONG)) SemanticsActions.OnLongClick else SemanticsActions.OnClick
        node.config[action].action!!.invoke()
    }

    private data class Snapshot(val heading: String, val windows: Int, val texts: List<String>, val toggles: Map<String, ToggleableState>,
        val focused: Int, val selected: Int, val controls: Set<String>, val panes: Int = 0, val all: Set<String> = emptySet())

    /** 两次快照的控件有多少相同：低于一半算换了一屏（进了别的页，或者面板 / 对话框盖住了页面）。 */
    private fun overlap(a: Set<String>, b: Set<String>): Float = if (a.isEmpty() && b.isEmpty()) 1f
        else (a intersect b).size.toFloat() / maxOf(a.size, b.size)

    private fun snapshot(): Snapshot {
        val all = p().nodes()
        val toggles = mutableMapOf<String, ToggleableState>()
        val controls = visibleControls()
        controls.forEach { (key, n) ->
            n.config.getOrNull(SemanticsProperties.ToggleableState)?.let { toggles[key] = it }
        }
        return Snapshot(heading(), p().roots().size, all.filter { it.boundsInRoot.height > 0f }.flatMap(::texts),
            toggles, all.count { it.config.getOrNull(SemanticsProperties.Focused) == true },
            all.count { it.config.getOrNull(SemanticsProperties.Selected) == true }, controls.map { it.first }.toSet(),
            all.count { it.config.getOrNull(SemanticsProperties.PaneTitle) != null }, allControls().map { it.first }.toSet())
    }

    private var lastPermission: Any? = null

    /** 打开了外部页面（系统设置、文件选择器、浏览器…）或者弹了系统权限请求。 */
    private fun drainStarted(): String? {
        var last: String? = null
        while (true) {
            val i = Shadows.shadowOf(app).nextStartedActivity ?: Shadows.shadowOf(activity()).nextStartedActivity ?: break
            last = i.action ?: i.component?.className ?: i.toString()
        }
        val permission = Shadows.shadowOf(activity()).lastRequestedPermission
        if (permission != null && permission !== lastPermission) {
            lastPermission = permission
            last = last ?: ("权限请求 " + permission.requestedPermissions.joinToString { it.substringAfterLast('.') })
        }
        return last
    }

    private fun scrollValue(): Float? = mainNodes().mapNotNull { n ->
        n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let { r -> n.boundsInRoot.width * n.boundsInRoot.height to r.value() }
    }.maxByOrNull { it.first }?.second

    private fun dragOnce() = p().dragFinger(fromX = width() * 0.5f, fromY = height() * 0.72f, toY = height() * 0.36f, settleFrames = 40)

    private fun record(visible: List<Pair<String, SemanticsNode>>) {
        val bottom = height() - 32f
        visible.forEach { (key, n) ->
            if (seen.add(key)) Unit
            val c = n.boundsInRoot.center
            if (c.y in 0f..bottom && c.x in 0f..width()) reachable += key
        }
    }

    private fun restored(base: Snapshot): Boolean {
        val now = snapshot()
        return now.windows <= base.windows && now.panes <= base.panes && now.focused <= base.focused &&
            overlap(now.controls, base.controls) >= 0.5f
    }

    private fun reopen() { open(); repeat(steps) { dragOnce() } }

    private fun restore(base: Snapshot) {
        repeat(4) {
            if (restored(base)) return
            activity().onBackPressedDispatcher.onBackPressed()
            p().advance(40)
        }
        if (!restored(base)) reopen()
    }

    /** 点一下，等界面变化（设置写进 DataStore 后界面才变，最多等 3 秒真实时间），判断效果。 */
    private fun perform(key: String, before: Snapshot, invoke: () -> Unit): Pair<Pair<Effect, String>, Snapshot?> {
        drainStarted()
        return try {
            invoke()
            p().advance(30)
            val wasToggle = before.toggles[key]
            var started = drainStarted()
            var after = snapshot()
            // 开关常是异步写（技能开关写索引期间整组变灰），等开关自己翻过来，别把「变灰」当成结果。
            val deadline = System.nanoTime() + (if (wasToggle != null) 6_000_000_000L else 3_000_000_000L)
            // 只少了控件、没多出新的：多半是保存中整页按钮变灰（如角色收藏），等它恢复后再判断。
            fun busyOnly() = after.windows == before.windows && after.panes == before.panes &&
                after.controls.size < before.controls.size && before.controls.containsAll(after.controls)
            fun settled() = started != null || after.windows != before.windows || after.panes != before.panes ||
                (if (wasToggle != null) after.toggles[key].let { it != null && it != wasToggle }
                else !busyOnly() && (after.controls != before.controls || after.texts != before.texts || after.selected != before.selected))
            awaitUntil(deadline, ::settled) {
                p().advance(4)
                started = started ?: drainStarted(); after = snapshot()
            }
            p().advance(10); after = snapshot(); started = started ?: drainStarted()
            val fresh = (after.all - before.all).take(3).joinToString("、")
            val effect = when {
                started != null -> Effect.EXTERNAL to started
                after.windows > before.windows -> Effect.OVERLAY to "新窗口：$fresh"
                after.panes > before.panes -> Effect.OVERLAY to "面板：$fresh"
                after.panes < before.panes || after.windows < before.windows -> Effect.CLOSED to ""
                overlap(after.controls, before.controls) < 0.5f -> Effect.NAVIGATED to fresh
                wasToggle != null && after.toggles[key] == wasToggle -> Effect.TOGGLE_STUCK to "$wasToggle"
                after.texts != before.texts || after.toggles != before.toggles || after.focused != before.focused ||
                    after.selected != before.selected -> Effect.CHANGED to fresh
                else -> Effect.NONE to ""
            }
            effect to after
        } catch (t: Throwable) {
            (Effect.CRASH to (t.toString().take(200) + " @ " + t.stackTrace.take(4).joinToString(" < "))) to null
        }
    }

    private fun clickOne(key: String, node: SemanticsNode) {
        if (skip(key)) { skipped += key; return }
        val before = snapshot()
        val (effect, after) = perform(key, before) { act(key, node) }
        if (effect.first == Effect.OVERLAY || effect.first == Effect.CHANGED) { fields.measureVisible("点「${title(key)}」后", ::label); hig.measureVisible("点「${title(key)}」后", ::label) }
        if (effect.first == Effect.OVERLAY) shotDir?.let { dir ->
            p().advance(40)
            runCatching { shot(File(dir, "${shotPrefix ?: name}-pop${++popShots}-${title(key).take(12).replace(Regex("[^\\p{L}\\p{N}]"), "")}.png")) }
        }
        // 弹出了面板 / 对话框 / 菜单：记下里面的控件，主循环结束后逐个点（下拉和开关另有检查）。
        val menuLike = effect.first == Effect.OVERLAY || (effect.first == Effect.CHANGED &&
            !key.endsWith("[DropdownList]") && before.toggles[key] == null)
        if (after != null && menuLike && inners.sumOf { it.keys.size } < MAX_INNER) {
            val innerKeys = (after.all - before.all).filterNot(skip).take(25)
            if (innerKeys.isNotEmpty()) inners += Inner(key, steps, innerKeys)
        }
        var result = effect
        // 选项多的下拉弹出来盖住了大半页，会被算成「跳到了别的页」，它其实还是下拉：照样选一项、查保存。
        if (result.first == Effect.NAVIGATED && key.endsWith("[DropdownList]")) result = Effect.OVERLAY to "选项盖住了页面"
        if (result.first == Effect.CHANGED || result.first == Effect.OVERLAY) result = followUp(key, node, before, result)
        hits += Hit(key, result.first, result.second)
        if (result.first == Effect.CRASH) { reopen(); return }
        // 开关点完翻回去：不少开关会收起下面的行（关掉自动标题、语音识别后相关设置就不显示了），
        // 不翻回去，后面的控件就点不到了。没弹窗时就地翻回（收起几行不是离开页面，不用按返回）。
        val was = before.toggles[key]
        fun flipBack() {
            val now = find(key) ?: return
            if (was == null || now.config.getOrNull(SemanticsProperties.ToggleableState) == was) return
            act(key, now)
            settle { toggle(key) == was }
        }
        if (was != null) snapshot().let { if (it.windows == before.windows && it.panes == before.panes) flipBack() }
        restore(before)
        if (was != null) { flipBack(); restore(before) }
    }

    /** 第二层：重新点开面板，点里面的一个控件。 */
    private fun clickInner(inner: Inner, key: String, keys: Set<String>) {
        val label = "${inner.parent} ▸ $key"
        goTo(inner.step, keys)
        val parent = find(inner.parent) ?: run { open(); steps = 0; goTo(inner.step, keys); find(inner.parent) }
        if (parent == null) { hits += Hit(label, Effect.NONE, "找不到上一层的控件"); return }
        val base = snapshot()
        act(inner.parent, parent)
        settle { allControls().any { it.first == key } }
        val node = allControls().firstOrNull { it.first == key }?.second
        if (node == null) { hits += Hit(label, Effect.NONE, "面板里没找到"); restore(base); return }
        val before = snapshot()
        val (effect, _) = perform(key, before) { act(key, node) }
        if (effect.first == Effect.OVERLAY || effect.first == Effect.CHANGED) { fields.measureVisible("点「${title(label)}」后", ::label); hig.measureVisible("点「${title(label)}」后", ::label) }
        hits += Hit(label, effect.first, effect.second)
        if (effect.first == Effect.CRASH) { reopen(); return }
        restore(base)
    }

    private fun subtreeTexts(n: SemanticsNode): List<String> = texts(n) + n.children.flatMap(::subtreeTexts)
    private fun title(key: String) = key.substringBefore(" / ").substringBefore("[").substringBefore("#")

    private fun settle(until: () -> Boolean) {
        val deadline = System.nanoTime() + 3_000_000_000L
        p().advance(20)
        awaitUntil(deadline, { until() }) { p().advance(4) }
        p().advance(10)
    }

    /** 开关：重开页面看是否保存住。下拉：选另一项，看行上显示的值变没变、重开页面后还在不在。 */
    private fun followUp(key: String, node: SemanticsNode, before: Snapshot, effect: Pair<Effect, String>): Pair<Effect, String> {
        val was = before.toggles[key]
        // 表单页（新建服务商、编辑定时任务…）要点「保存」才生效，重开页面草稿清空是对的：只看点了有没有变。
        if (was != null && !persist) return effect
        if (was != null) {
            val now = visibleControls().firstOrNull { it.first == key }?.second?.config?.getOrNull(SemanticsProperties.ToggleableState)
                ?: return effect
            reopen()
            val saved = find(key)?.config?.getOrNull(SemanticsProperties.ToggleableState) ?: return effect.first to "重开后没找到"
            return if (saved == now) effect.first to "已保存 $now" else Effect.NOT_SAVED to "点后 $now，重开后 $saved"
        }
        if (!key.endsWith("[DropdownList]")) return effect
        val current = subtreeTexts(node).toSet()
        // 只在看得见的控件和弹出窗口里找选项：盖在下面的首页按钮（如「搜索」）不是菜单项。
        val options = allControls().filter { (l, n) -> !l.endsWith(LONG) && n.boundsInRoot.height > 1f &&
            n.config.getOrNull(SemanticsProperties.EditableText) == null }
            .filter { (l, _) -> l !in before.controls && l.substringBefore("[") !in current &&
                l.substringBefore("[") !in setOf("取消", "关闭", "Cancel", "Close") }
        val pick = options.lastOrNull() ?: return effect.first to "菜单里没有可换的选项"
        val chosen = pick.first.substringBefore(" / ").substringBefore("[")
        val t = title(key)
        // 一页里可能有两行同名（外观 › 运行提示：手机任务、电脑任务各一行「屏幕流光」）：按点之前这一行的位置认行。
        val top = node.boundsInRoot.top
        fun row() = visibleControls().filter { title(it.first) == t }.minByOrNull { abs(it.second.boundsInRoot.top - top) }?.second
        fun shows() = row()?.let { r -> subtreeTexts(r).any { it == chosen } } == true
        pick.second.config[SemanticsActions.OnClick].action!!.invoke()
        settle(::shows)
        if (!shows()) return Effect.PICK_FAILED to "选了「$chosen」，行上没变"
        // 换了选项才露出来的输入框，等菜单收起、完整露出来再量。
        fields.measureVisible("选「$chosen」后", ::label)
        if (!persist) return effect.first to "选「$chosen」行上已变"
        reopen()
        return if (shows()) effect.first to "选「$chosen」已保存" else Effect.NOT_SAVED to "选了「$chosen」，重开后没了"
    }

    private fun drifted(keys: Set<String>): Boolean {
        val v = visibleControls().map { it.first }
        return v.isNotEmpty() && v.count { it in keys } * 2 < v.size
    }

    private fun find(key: String): SemanticsNode? =
        visibleControls().firstOrNull { (k, n) -> k == key && n.boundsInRoot.center.y in 0f..(height() - 32f) }?.second

    private fun goTo(step: Int, keys: Set<String>) {
        if (steps > step || drifted(keys)) { open(); steps = 0 }
        while (steps < step) { dragOnce(); steps++ }
    }

    /** 先滚到底清点控件（记下每个控件第几次滚动后出现），再逐个回到那个位置点一下。 */
    /** 设了就把每一屏存成 PNG（外屏等小尺寸巡检要看图），文件名 <shotPrefix>-<第几屏>.png。 */
    var shotDir: File? = null
    var shotPrefix: String? = null
    private var popShots = 0

    /** 主窗口加上弹出窗口，按各自在屏幕上的位置叠成一张图。 */
    fun shot(file: File) {
        val roots = runCatching { p().roots() }.getOrDefault(emptyList())
        val main = p().root() as View
        if (main.width <= 0 || main.height <= 0) return
        val image = android.graphics.Bitmap.createBitmap(main.width, main.height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(image)
        val origin = IntArray(2).also { main.getLocationOnScreen(it) }
        for (root in roots) {
            val v = root.view
            if (v.width <= 0 || v.height <= 0) continue
            val at = IntArray(2).also { v.getLocationOnScreen(it) }
            canvas.save(); canvas.translate((at[0] - origin[0]).toFloat(), (at[1] - origin[1]).toFloat()); v.draw(canvas); canvas.restore()
        }
        file.parentFile?.mkdirs()
        file.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    fun crawl(clicks: Boolean = true, maxSteps: Int = 25) {
        open(); steps = 0
        val stepOf = linkedMapOf<String, Int>()
        while (true) {
            val visible = visibleControls()
            val seenBefore = seen.toSet()
            record(visible)
            fields.measureVisible("第 ${steps + 1} 屏", ::label)
            hig.measureVisible("第 ${steps + 1} 屏", ::label)
            shotDir?.let { dir -> runCatching { shot(File(dir, "${shotPrefix ?: name}-${steps + 1}.png")) } }
            // 「保存」没填完时是灰的（不算控件），也要认出这是表单页。
            // 按钮的字在子节点上，用 label 取（含子节点）；灰按钮带 Disabled、不一定有 OnClick。
            if (mainNodes().any { n -> (n.config.getOrNull(SemanticsActions.OnClick) != null ||
                    n.config.contains(SemanticsProperties.Disabled)) && isSave(label(n)) }) formPage = true
            visible.forEach { (k, n) -> if (n.boundsInRoot.center.y in 0f..(height() - 32f)) stepOf.putIfAbsent(k, steps) }
            if (steps >= maxSteps) {
                // 滚到上限还没到底：最后一屏底边刚露出一点的控件没机会滚进来，不算「滚不到」（长列表如社区目录）。
                (seen - seenBefore - reachable).forEach { seen -= it; capped += it }
                break
            }
            val beforeValue = scrollValue()
            val beforeKeys = visible.map { it.first }
            dragOnce()
            if (scrollValue() == beforeValue && visibleControls().map { it.first } == beforeKeys) break
            steps++
        }
        totalSteps = steps
        // 有「保存」按钮的是表单页：改动要点保存才生效，不做重开页面的保存检查。
        if (formPage || stepOf.keys.any(::isSave)) persist = false
        if (clicks) {
            open(); steps = 0
            val keys = stepOf.keys
            for ((key, step) in stepOf) {
                goTo(step, keys)
                var node = find(key)
                var extra = 0
                while (node == null && extra++ < 2) { dragOnce(); steps++; node = find(key) }
                if (node == null) { open(); steps = 0; goTo(step, keys); node = find(key) }
                if (node == null) { hits += Hit(key, Effect.NONE, "回到原位置没找到"); continue }
                clickOne(key, node)
            }
            for (inner in inners.toList()) for (key in inner.keys) clickInner(inner, key, keys)
        }
        close()
    }

    val name: String get() = route.javaClass.simpleName

    private val fieldResults by lazy { fields.results() }

    fun report(): String = buildString {
        appendLine("## $name · $title · 滚动 $totalSteps 次 · 控件 ${seen.size} 个" +
            if (persist) "" else " · 表单页")
        (seen - reachable).forEach { appendLine("  !! 滚不到屏幕里：$it") }
        hits.forEach { appendLine("  ${it.effect.name.padEnd(12)} ${it.label}${if (it.detail.isNotEmpty()) "  → ${it.detail}" else ""}") }
        skipped.forEach { appendLine("  SKIP         $it") }
        capped.forEach { appendLine("  CAPPED       $it（滚动到上限，在最后一屏底边）") }
        (seen - hits.map { it.label }.toSet() - skipped).forEach { appendLine("  UNCLICKED    $it") }
        fieldResults.forEach { appendLine(it.line()) }
        fields.notes.forEach { appendLine(it) }
        hig.report().forEach { appendLine(it) }
    }

    companion object {
        const val LONG = " ⟪长按⟫"
        private val SUSPECT = setOf(Effect.TOGGLE_STUCK, Effect.NOT_SAVED, Effect.PICK_FAILED)
        private const val MAX_INNER = 80

        fun initEnvironment() {
            val app = RuntimeEnvironment.getApplication()
            DeviceModeScreens.initEnvironment()
            io.github.mangi.eta.data.repository.McpServerRepository.init(app)
            io.github.mangi.eta.data.repository.AgentMemoryRepository.init(app)
            io.github.mangi.eta.data.repository.ScheduledTaskRepository.init(app)
            io.github.mangi.eta.data.repository.CharacterRepository.initialize(app)
            // 和 EtaApp.onCreate 一样：这些设置存储在 Application 里初始化，测试用的普通 Application 不会做。
            io.github.mangi.eta.agent.safety.ActionSafetySettings.init(app)
            io.github.mangi.eta.agent.safety.ActionTimeline.init(app)
            io.github.mangi.eta.core.AppStrings.init(app)
            // Robolectric 默认没有外部存储目录，Environment.isExternalStorageManager() 会越界（真机不会）。
            org.robolectric.shadows.ShadowEnvironment.addExternalDir("crawl-external")
            Shadows.shadowOf(app as Application).declareActionUnbindable(AgentRuntimeWire.ACTION_BIND)
            app.getSharedPreferences("eta_hub", Context.MODE_PRIVATE).edit().putBoolean(Onboarding.PREF_SEEN, true).commit()
            EtaCouiSupport.shaders = false
            // 巡检会在外观页点深色、青瓷等主题，单例存储在同一测试进程里会带到下一页：每次开始复位成默认外观。
            kotlinx.coroutines.runBlocking {
                io.github.mangi.eta.data.repository.AppearanceSettingsRepository.update(io.github.mangi.eta.data.model.AppearanceSettings())
            }
        }

        fun write(name: String, text: String) {
            val out = File("build/reports/page-crawl/$name.txt")
            out.parentFile?.mkdirs()
            out.writeText(text)
            println(text)
        }
    }
}
