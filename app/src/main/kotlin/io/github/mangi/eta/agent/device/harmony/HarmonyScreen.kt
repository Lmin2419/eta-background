package io.github.mangi.eta.agent.device.harmony

import android.graphics.BitmapFactory
import android.graphics.Rect
import io.github.mangi.eta.agent.device.RootShellDeviceController.UiNode
import java.util.Base64
import org.json.JSONObject

/**
 * 经调试通道看鸿蒙的屏幕、操作它。用的都是鸿蒙自带的命令：`uitest`（读界面、点按）、`snapshot_display`（截屏）、
 * `aa`（打开应用）、`bm`（查应用）。操作的是用户眼前这块屏幕，没有后台虚拟屏。
 */
internal class HarmonyScreen(private val shell: (command: String, timeoutMs: Int) -> HdcOutput) {
    class Layout(val nodes: List<UiNode>, val frontBundle: String, val size: Pair<Int, Int>?)

    /** 最近一次看到的屏幕大小（像素）和前台应用。 */
    @Volatile var lastSize: Pair<Int, Int>? = null
        private set
    @Volatile var lastFront: String = ""
        private set
    /** 上一次没看成时手机自己说的话，只给检查结果用。 */
    @Volatile var lastProblem: String = ""
        private set
    @Volatile private var plainTransfer = true

    private fun problem(output: HdcOutput) {
        // 看成了一半的界面树、图片都不算「说的话」，不往外带。
        lastProblem = output.text.takeIf { text -> text.length < 400 && '{' !in text && text.none { it == '\uFFFD' } }.orEmpty().take(80)
    }

    fun size(): Pair<Int, Int>? = lastSize ?: layout(1)?.size ?: screenshot()?.let { lastSize }

    fun layout(maxNodes: Int): Layout? {
        val file = "/data/local/tmp/pang_layout.json"
        val output = shell("said=$(uitest dumpLayout -p $file 2>&1); cat $file 2>/dev/null || echo \"\$said\"; rm -f $file", LAYOUT_TIMEOUT_MS)
        return parseLayout(output.text, maxNodes).also { if (it == null) problem(output) }?.also { layout ->
            layout.size?.let { lastSize = it }
            lastFront = layout.frontBundle
        }
    }

    /** 屏幕的 JPEG；截不到返回 null。 */
    fun screenshot(): ByteArray? {
        val file = "/data/local/tmp/pang_screen.jpeg"
        fun take(read: String) = shell("said=$(snapshot_display -f $file 2>&1); $read 2>/dev/null || echo \"\$said\"; rm -f $file", SHOT_TIMEOUT_MS)
            .also(::problem).bytes
        // 先报文件大小再传内容：对得上说明传的时候没被改过；对不上就改成 Base64 再传，以后也都这样传。
        val jpeg = (if (plainTransfer) sized(take("[ -f $file ] && wc -c < $file && cat $file")) else null)
            ?: runCatching { Base64.getMimeDecoder().decode(take("base64 $file")) }.getOrNull()
                ?.takeIf(::isJpeg)?.also { plainTransfer = false }
            ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
        val shot = bounds.outWidth to bounds.outHeight
        val known = lastSize
        // 界面树给的大小优先（点按用的就是它的坐标）；转过屏、或还没读过界面树时才用截图的。
        if (shot.first > 0 && (known == null || known.first > known.second != shot.first > shot.second)) lastSize = shot
        return jpeg
    }

    fun tap(x: Int, y: Int) = input("click $x $y")
    fun longPress(x: Int, y: Int) = input("longClick $x $y")

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): HdcOutput {
        val distance = kotlin.math.hypot((x2 - x1).toDouble(), (y2 - y1).toDouble())
        return input("swipe $x1 $y1 $x2 $y2 ${(distance * 1000 / durationMs.coerceAtLeast(1)).toInt().coerceIn(200, 40_000)}")
    }

    fun key(name: String) = input("keyEvent $name")

    /** 往 (x, y) 的输入框里打字；[clear] 先全选删掉原来的。 */
    fun type(x: Int, y: Int, text: String, clear: Boolean): HdcOutput {
        if (clear) {
            val cleared = listOf({ tap(x, y) }, { key(KEY_SELECT_ALL) }, { key(KEY_DELETE) }).map { it() }.firstOrNull { !succeeded(it) }
            if (cleared != null) return cleared
            if (text.isEmpty()) return HdcOutput(0, ByteArray(0))
        }
        return input("inputText $x $y ${quote(text)}")
    }

    /** 从顶边往下拉：左边是通知，右边是控制中心。 */
    fun openPanel(quickSettings: Boolean): HdcOutput {
        val (width, height) = size() ?: return HdcOutput(1, "NO_SCREEN_SIZE".toByteArray())
        val x = (width * if (quickSettings) 0.85f else 0.2f).toInt()
        return swipe(x, 2, x, height / 2, 300)
    }

    fun launch(bundle: String): HdcOutput {
        if (!BUNDLE.matches(bundle)) return HdcOutput(1, "bad bundle name".toByteArray())
        val ability = mainAbility(shell("bm dump -n $bundle", QUERY_TIMEOUT_MS).text)
            ?: return HdcOutput(1, "APP_NOT_FOUND".toByteArray())
        return checked(shell("aa start -b $bundle -a $ability", QUERY_TIMEOUT_MS))
    }

    fun openLink(uri: String): HdcOutput = checked(shell("aa start -U ${quote(uri)}", QUERY_TIMEOUT_MS))

    /** 手机上装的鸿蒙应用的包名。 */
    fun bundles(): List<String> = parseBundles(shell("bm dump -a", QUERY_TIMEOUT_MS).text)

    fun systemVersion(): String = shell("param get const.product.software.version", QUERY_TIMEOUT_MS).text.take(80)

    private fun input(action: String): HdcOutput = checked(shell("uitest uiInput $action", INPUT_TIMEOUT_MS))

    companion object {
        private const val INPUT_TIMEOUT_MS = 10_000
        private const val LAYOUT_TIMEOUT_MS = 12_000
        private const val SHOT_TIMEOUT_MS = 12_000
        private const val QUERY_TIMEOUT_MS = 10_000
        const val KEY_BACK = "Back"
        const val KEY_HOME = "Home"
        const val KEY_ENTER = "2054"
        const val KEY_PASTE = "2072 2038"
        private const val KEY_SELECT_ALL = "2072 2017"
        private const val KEY_DELETE = "2055"
        private val BUNDLE = Regex("""[A-Za-z]\w*(\.\w+)+""")
        private val EDITABLE = Regex("TextInput|TextArea|TextField|RichEditor|Search|EditText", RegexOption.IGNORE_CASE)
        private val BOUNDS = Regex("""\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""")
        /** 桌面、状态栏、锁屏、控制中心都是它画的。 */
        private const val SYSTEM_UI = "com.ohos.sceneboard"

        fun succeeded(output: HdcOutput) = output.exitCode == 0

        internal fun quote(text: String) = "'" + text.replace("\u0000", "").replace("'", "'\\''") + "'"

        /** 这些命令失败时也常常以 0 退出，只在文字里说。成功时 `uitest` 说的是「No Error」。 */
        internal fun checked(output: HdcOutput): HdcOutput {
            if (output.exitCode != 0) return output
            val said = output.text.replace("No Error", "", ignoreCase = true)
            return if (Regex("error|fail|usage|invalid", RegexOption.IGNORE_CASE).containsMatchIn(said)) HdcOutput(1, output.bytes) else output
        }

        private fun isJpeg(raw: ByteArray) = raw.size > 4 && raw[0] == 0xff.toByte() && raw[1] == 0xd8.toByte()

        /** 「大小\n内容」；大小对不上返回 null。 */
        internal fun sized(raw: ByteArray): ByteArray? {
            val line = raw.indexOf('\n'.code.toByte()).takeIf { it in 1..16 } ?: return null
            val size = raw.decodeToString(0, line).trim().toIntOrNull() ?: return null
            return raw.copyOfRange(line + 1, raw.size).takeIf { it.size == size && isJpeg(it) }
        }

        internal fun parseBundles(text: String): List<String> =
            text.lineSequence().map(String::trim).filter(BUNDLE::matches).distinct().sorted().toList()

        internal fun mainAbility(text: String): String? {
            val start = text.indexOf('{').takeIf { it >= 0 } ?: return null
            val info = runCatching { JSONObject(text.substring(start)) }.getOrNull() ?: return null
            val modules = info.optJSONArray("hapModuleInfos") ?: return null
            val entry = info.optString("entryModuleName")
            val list = (0 until modules.length()).mapNotNull(modules::optJSONObject)
                .sortedByDescending { entry.isNotBlank() && (it.optString("moduleName") == entry || it.optString("name") == entry) }
            return list.firstNotNullOfOrNull { module ->
                sequenceOf(module.optString("mainAbility"), module.optString("mainElementName"),
                    module.optJSONArray("abilityInfos")?.optJSONObject(0)?.optString("name").orEmpty())
                    .firstOrNull { Regex("""[A-Za-z_][\w.]*""").matches(it) }
            }
        }

        /**
         * `uitest dumpLayout` 的 JSON 树摊平成和安卓一样的节点表。应用窗口排在前面，状态栏那些放最后：
         * 表有长度上限，别让状态栏先占满。应用名只写在窗口那一层，往下沿用。
         */
        internal fun parseLayout(text: String, maxNodes: Int): Layout? {
            val start = text.indexOf('{').takeIf { it >= 0 } ?: return null
            val root = runCatching { JSONObject(text.substring(start)) }.getOrNull() ?: return null
            val screen = root.optJSONObject("attributes")?.optString("bounds")?.toRect()?.takeIf { it.width() > 0 && it.height() > 0 }
            fun children(node: JSONObject) = node.optJSONArray("children")?.let { list ->
                (0 until list.length()).mapNotNull(list::optJSONObject)
            }.orEmpty()
            fun bundle(node: JSONObject) = node.optJSONObject("attributes")?.optString("bundleName").orEmpty()
            val windows = children(root).sortedBy { bundle(it) == SYSTEM_UI }
            val nodes = ArrayList<UiNode>()
            val stack = ArrayDeque<Pair<JSONObject, String>>()
            windows.asReversed().forEach { stack.addLast(it to bundle(root)) }
            var focusedBundle = ""
            while (stack.isNotEmpty() && nodes.size < maxNodes) {
                val (node, inherited) = stack.removeLast()
                val owner = bundle(node).ifBlank { inherited }
                children(node).asReversed().forEach { stack.addLast(it to owner) }
                val attributes = node.optJSONObject("attributes") ?: continue
                fun flag(name: String) = attributes.optString(name) == "true"
                val bounds = attributes.optString("bounds").toRect() ?: continue
                if (attributes.optString("visible") == "false" || bounds.width() <= 2 || bounds.height() <= 2) continue
                if (screen != null && !Rect.intersects(bounds, screen)) continue
                val focused = flag("focused")
                if (focused && focusedBundle.isEmpty()) focusedBundle = owner
                val label = attributes.optString("text").take(120)
                val description = attributes.optString("description").take(120)
                val type = attributes.optString("type")
                val editable = EDITABLE.containsMatchIn(type)
                if (label.isBlank() && description.isBlank() && !flag("clickable") && !flag("scrollable") && !focused && !editable) continue
                nodes += UiNode(
                    index = nodes.size, text = label, desc = description, className = type, packageName = owner,
                    viewId = attributes.optString("id").ifBlank { attributes.optString("key") }, bounds = bounds,
                    clickable = flag("clickable"), longClickable = flag("longClickable"), scrollable = flag("scrollable"),
                    focused = focused, editable = editable, password = false,
                    enabled = attributes.optString("enabled") != "false",
                    checked = flag("checked").takeIf { flag("checkable") }, selected = flag("selected"),
                    hint = attributes.optString("hint").take(120),
                )
            }
            val front = windows.firstOrNull { bundle(it).isNotBlank() }?.let(::bundle).orEmpty()
            return Layout(nodes, focusedBundle.ifBlank { front }, screen?.let { it.width() to it.height() })
        }

        private fun String.toRect(): Rect? = BOUNDS.find(this)?.groupValues?.drop(1)?.map(String::toInt)?.let { Rect(it[0], it[1], it[2], it[3]) }
    }
}
