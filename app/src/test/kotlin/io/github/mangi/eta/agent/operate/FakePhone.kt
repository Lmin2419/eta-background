package io.github.mangi.eta.agent.operate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import io.github.mangi.eta.agent.media.AgentImageCodec
import io.github.mangi.eta.agent.model.AgentModelClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/**
 * 会动的假手机：几个应用、每个几页，点了真的会变。工具的参数和返回跟真机一样（观察编号、过期、`after`、`checked`）。
 * [blind] 里的应用不给无障碍节点（像微信、游戏、画布类应用那样），只能看截图：画面用真的位图画出来，点按按位置命中。
 * [actionMs]、[lookMs]、[launchMs] 是每次动作、观察、开应用假装花的时间：对比新旧两种做法的用时用真机上量到的数，单测填 0。
 */
internal class FakePhone(
    private val controller: io.github.mangi.eta.agent.runtime.AgentRunController? = null,
    private val actionMs: Long = 0,
    private val lookMs: Long = 0,
    private val launchMs: Long = 0,
    private val blind: Set<String> = emptySet(),
) : AgentModelClient.ToolExecutor {
    class Widget(
        val text: String = "", val desc: String = "", val hint: String = "", val kind: String = "TextView",
        val checked: Boolean? = null, val selected: Boolean = false, val inner: List<String> = emptyList(),
        val columns: Int = 1, val field: String = "", val onType: ((String) -> Unit)? = null, val onEnter: (() -> Unit)? = null, val onTap: (() -> Unit)? = null,
    )

    val calls = mutableListOf<String>()
    /** 动作前插一脚：模拟模型在想的时候屏幕自己变了。 */
    var beforeAction: (() -> Unit)? = null
    /** 动作后顺带的短提示。 */
    var toast: String? = null

    // ---------- 手机里的状态 ----------
    var bluetooth = true
    var dark = false
    var wifi = "Home-5G"
    var alarm730 = true
    var playing = ""
    val sent = mutableListOf<Pair<String, String>>()
    val typed = mutableMapOf<String, String>()
    var display = "0"
    private var pending: Pair<Long, String>? = null
    private var fresh = true
    /** 光标在哪个输入框里：没有节点时只能先点它再写。 */
    private var focus = ""
    var pkg = "com.android.launcher"
    val stack = ArrayDeque<String>()
    var page = 0
    private var ids = 0
    private var latest = ""

    private fun go(name: String) { stack.addLast(name); page = 0; focus = "" }
    private val apps = mapOf(
        "设置" to "com.android.settings", "微信" to "com.tencent.mm", "高德地图" to "com.autonavi.minimap", "计算器" to "com.miui.calculator",
        "网易云音乐" to "com.netease.cloudmusic", "淘宝" to "com.taobao.taobao", "时钟" to "com.android.deskclock",
    )

    private fun row(title: String, vararg more: String, tap: () -> Unit = {}) = Widget(kind = "LinearLayout", inner = listOf(title) + more, onTap = tap)
    private fun text(value: String) = Widget(value)
    private fun icon(desc: String, tap: () -> Unit) = Widget(desc = desc, kind = "ImageButton", onTap = tap)
    private fun button(value: String, tap: () -> Unit) = Widget(value, kind = "Button", onTap = tap)
    private fun switch(title: String, on: Boolean, tap: () -> Unit) = listOf(Widget(title), Widget(kind = "Switch", checked = on, onTap = tap))
    private fun input(id: String, hint: String, enter: (() -> Unit)? = null) =
        Widget(typed[id].orEmpty(), hint = hint, kind = "EditText", field = id, onType = { typed[id] = it }, onEnter = enter, onTap = { focus = id })

    /** 每页是几屏，往下滑换到下一屏。 */
    private fun pages(): List<List<Widget>> = when (pkg) {
        "com.android.settings" -> settings()
        "com.tencent.mm" -> listOf(wechat())
        "com.autonavi.minimap" -> listOf(map())
        "com.miui.calculator" -> listOf(calculator())
        "com.netease.cloudmusic" -> listOf(music())
        "com.taobao.taobao" -> shop()
        "com.android.deskclock" -> listOf(clock())
        else -> listOf(apps.keys.map { name -> button(name) { launch(apps.getValue(name)) } })
    }

    private fun settings(): List<List<Widget>> = when (stack.lastOrNull()) {
        "连接" -> listOf(listOf(icon("转到上一层级") { back() }, text("连接"), row("WLAN", wifi) { go("WLAN") }) +
            switch("蓝牙", bluetooth) { bluetooth = !bluetooth } + switch("NFC 和非接触式支付", true) {} + switch("飞行模式", false) {} +
            listOf(row("SIM 卡管理器"), row("移动热点和网络共享"), row("更多连接设置")))
        "WLAN" -> listOf(listOf(icon("转到上一层级") { back() }, text("WLAN")) + switch("开启", true) {} +
            listOf(text("当前网络"), row(wifi, "已连接"), text("可用网络")) +
            listOf("Office-5G", "Office-Guest", "TP-LINK_8842", "ChinaNet-abc").filter { it != wifi }
                .map { name -> row(name, "加密") { go("密码:$name") } })
        "显示" -> listOf(listOf(icon("转到上一层级") { back() }, text("显示"),
            Widget("浅色", kind = "RadioButton", checked = !dark, onTap = { dark = false }), Widget("深色", kind = "RadioButton", checked = dark, onTap = { dark = true })) +
            switch("护眼舒适保护", false) {} + listOf(row("动态流畅度", "自适应"), row("字体大小和样式"), row("屏幕超时", "10 分钟")))
        "关于手机" -> listOf(listOf(icon("转到上一层级") { back() }, text("关于手机"), text("Galaxy Z Fold7"), row("电话号码", "未知"),
            row("型号", "SM-F9660"), row("IMEI", "3500…"), row("状态信息"), row("软件信息") { go("软件信息") }))
        "软件信息" -> listOf(listOf(icon("转到上一层级") { back() }, text("软件信息"), row("One UI 版本", "8.5"), row("Android 版本", "16")))
        null -> listOf(
            listOf(text("设置"), Widget("搜索", kind = "TextView", onTap = {}), row("三星账户", "云服务"), row("连接", "WLAN · 蓝牙 · 飞行模式") { go("连接") },
                row("已连接的设备", "快速分享"), row("模式和日常程序"), row("声音和振动"), row("通知"), row("显示", "亮度 · 护眼 · 导航栏") { go("显示") }, row("电池", "电源使用量 · 充电")),
            listOf(row("壁纸和样式"), row("主题"), row("主屏幕"), row("锁定屏幕和 AOD"), row("安全和隐私"), row("位置"), row("应用程序"), row("常规管理"), row("辅助功能")),
            listOf(row("软件更新"), row("使用手册"), row("远程支持"), row("关于手机", "状态 · 法律信息 · 手机名称") { go("关于手机") }),
        )
        else -> {
            val name = stack.last().substringAfter(':')
            listOf(listOf(text(name), input("wifi", "密码"), Widget("显示密码", kind = "CheckBox", checked = false, onTap = {})) +
                switch("自动重新连接", true) {} + listOf(button("取消") { back() },
                button("连接") { if (typed["wifi"] == "pang2026") { wifi = name; back() } else toast = "密码错误" }))
        }
    }

    private fun wechat(): List<Widget> {
        val at = stack.lastOrNull()
        if (at?.startsWith("聊天:") == true) {
            val who = at.substringAfter(':')
            val draft = typed["chat"].orEmpty()
            return listOf(icon("返回") { back() }, text(who), icon("聊天信息") {}, text("好的，明天见")) +
                sent.filter { it.first == who }.map { text(it.second) } +
                listOf(icon("切换到按住说话") {}, input("chat", ""), icon("表情") {}) +
                if (draft.isEmpty()) listOf(icon("更多功能按钮，已折叠") {}) else listOf(button("发送") { sent += who to draft; typed["chat"] = "" })
        }
        fun chat(name: String, last: String, time: String) = row(name, last, time) { typed["chat"] = ""; go("聊天:$name") }
        return listOf(text("微信"), icon("搜索") {}, icon("更多功能按钮") {}, chat("文件传输助手", "[图片]", "21:03"), chat("产品周会群", "王经理：明天十点开会", "20:15"),
            chat("张三丰", "哈哈哈", "20:01"), chat("张三", "好的，明天见", "昨天"), chat("妈妈", "[语音] 5\"", "昨天"), chat("李四", "收到", "星期六"), chat("王经理", "方案我看过了", "12月14日"),
            Widget("微信", selected = true, onTap = {}), Widget("通讯录", onTap = {}), Widget("发现", onTap = {}), Widget("我", onTap = {}))
    }

    private fun map(): List<Widget> = when (stack.lastOrNull()) {
        null -> listOf(icon("我的") {}, Widget("搜索地点、公交、地铁", onTap = { typed["map"] = ""; go("搜索") }), button("打车") {}, button("导航") {}, button("公交地铁") { typed["map"] = ""; typed["mode"] = "公交"; go("选终点") },
            icon("图层") {}, icon("定位") {}, Widget("首页", selected = true, onTap = {}), Widget("附近", onTap = {}), Widget("消息", onTap = {}))
        "搜索" -> {
            val query = typed["map"].orEmpty()
            listOf(icon("返回") { back() }, input("map", "搜索地点、公交、地铁") { go("结果") }, button("搜索") { go("结果") }) +
                if (query.isEmpty()) listOf(text("历史记录"), row("首都机场T3航站楼"), row("公司"), row("家"))
                else listOf(row("北京南站", "火车站 · 丰台区") { go("北京南站") }, row("北京南站-地铁站", "地铁4号线 14号线") { go("北京南站-地铁站") }, row("北京南站(公交站)"))
        }
        "选终点" -> listOf(icon("返回") { back() }, text("我的位置"), input("map", "你要去哪儿")) +
            if (typed["map"].isNullOrEmpty()) listOf(text("历史记录"), row("家"), row("公司"))
            else listOf(row("北京南站", "火车站 · 丰台区") { go("路线") }, row("北京南站-地铁站", "地铁4号线 14号线") { go("路线") })
        "结果" -> listOf(icon("返回") { back() }, text("北京南站"), row("北京南站", "火车站", "丰台区永外大街12号", "距你 14.2 公里") { go("北京南站") }, row("北京南站停车场"))
        "路线" -> when (typed["mode"]) {
            "公交" -> listOf(icon("返回") { back() }, text("我的位置"), text("北京南站")) + modes("公交") +
                listOf(row("52 分钟", "地铁10号线 › 地铁4号线", "步行 640 米 · 5 元"), row("1 小时 5 分钟", "特8路 › 地铁4号线"), row("1 小时 12 分钟", "300快"))
            else -> listOf(icon("返回") { back() }, text("我的位置"), text("北京南站")) + modes("驾车") + listOf(row("38 分钟", "16 公里 · 红绿灯 12 个"), row("41 分钟", "18 公里 · 免费"), button("开始导航") {})
        }
        else -> listOf(icon("返回") { back() }, text(stack.last()), text("丰台区永外大街12号"), text("距你 14.2 公里"), button("收藏") {}, button("周边") {}, button("路线") { typed["mode"] = "驾车"; go("路线") }, button("导航") {})
    }

    private fun modes(now: String) = listOf("驾车", "打车", "公交", "骑行", "步行").map { name -> Widget(name, selected = name == now, onTap = { typed["mode"] = name }) }

    private fun calculator(): List<Widget> = listOf(Widget(display, desc = "结果")) +
        listOf("AC", "⌫", "%", "÷", "7", "8", "9", "×", "4", "5", "6", "-", "1", "2", "3", "+", "0", ".", "=").map { key ->
            Widget(key, kind = "Button", columns = 4, onTap = { press(key) })
        }

    private fun press(key: String) {
        when {
            key == "AC" -> { display = "0"; pending = null; fresh = true }
            key.first().isDigit() -> { display = if (fresh) key else display + key; fresh = false }
            key == "=" -> { calculate(); pending = null; fresh = true }
            key in listOf("×", "+", "-", "÷") -> { calculate(); pending = display.toLong() to key; fresh = true }
        }
    }

    private fun calculate() {
        val (left, op) = pending ?: return
        val right = display.toLong()
        display = when (op) { "×" -> left * right; "+" -> left + right; "-" -> left - right; else -> left / right }.toString()
    }

    private fun music(): List<Widget> = when (stack.lastOrNull()) {
        null -> listOf(icon("菜单") {}, Widget("晴天 周杰伦", onTap = { typed["music"] = ""; go("搜索") }), icon("听歌识曲") {}, row("每日推荐"), row("私人漫游"), row("歌单"), row("排行榜"),
            Widget("推荐", selected = true, onTap = {}), Widget("我的", onTap = {}))
        "搜索" -> listOf(icon("返回") { back() }, input("music", "晴天 周杰伦") { go("结果") }, button("搜索") { go("结果") }, text("热搜榜"), row("起风了"), row("孤勇者"))
        "结果" -> listOf(icon("返回") { back() }, input("music", "") {}, Widget("综合", selected = true, onTap = {}), Widget("单曲", onTap = {}), Widget("歌单", onTap = {}),
            row("晴天 (Live)", "群星 - 现场版") { playing = "晴天 (Live) 群星"; go("播放") }, row("晴天", "周杰伦 - 叶惠美") { playing = "晴天 周杰伦"; go("播放") }, row("晴天", "小A - 翻唱合集") { playing = "晴天 小A"; go("播放") })
        else -> listOf(icon("返回") { back() }, text(playing.substringBeforeLast(' ')), text(playing.substringAfterLast(' ')), icon("上一首") {}, icon("暂停") {}, icon("下一首") {}, text("00:03"), text("04:29"))
    }

    private fun shop(): List<List<Widget>> = when (stack.lastOrNull()) {
        null -> listOf(listOf(icon("扫一扫") {}, Widget("充电宝 20000毫安", onTap = { typed["shop"] = ""; go("搜索") }), button("搜索") { go("结果") }, row("聚划算"), row("百亿补贴"), row("淘宝直播"),
            Widget("首页", selected = true, onTap = {}), Widget("消息", onTap = {}), Widget("购物车", onTap = {}), Widget("我的淘宝", onTap = {})))
        "搜索" -> listOf(listOf(icon("返回") { back() }, input("shop", "充电宝 20000毫安") { go("结果") }, button("搜索") { go("结果") }, text("历史搜索"), Widget("机械键盘", onTap = {}), Widget("羽绒服", onTap = {})))
        else -> {
            val bySales = stack.last() == "销量"
            val goods = if (bySales) listOf(row("小米自带线充电宝 10000mAh", "¥79", "已售100万+"), row("罗马仕充电宝 20000mAh", "¥89", "已售60万+"), row("倍思充电宝", "¥129", "已售30万+"))
                else listOf(row("倍思充电宝", "¥129", "已售30万+", "广告"), row("安克充电宝 自带线", "¥199", "已售20万+"), row("小米自带线充电宝 10000mAh", "¥79", "已售100万+"))
            listOf(listOf(icon("返回") { back() }, input("shop", "") {}, Widget("综合", selected = !bySales, onTap = {}), Widget("销量", selected = bySales, onTap = { stack.removeLast(); go("销量") }), Widget("价格", onTap = {}), Widget("筛选", onTap = {})) + goods)
        }
    }

    private fun clock(): List<Widget> = listOf(text("闹钟"), icon("添加闹钟") {}, icon("更多选项") {}) +
        listOf(row("上午 6:30", "周一至周五"), Widget(desc = "上午 6:30", kind = "Switch", checked = false, onTap = {}), row("上午 7:30", "每天"),
            Widget(desc = "上午 7:30", kind = "Switch", checked = alarm730, onTap = { alarm730 = !alarm730 }), row("下午 2:00", "周六 · 午睡"), Widget(desc = "下午 2:00", kind = "Switch", checked = false, onTap = {}),
            Widget("闹钟", selected = true, onTap = {}), Widget("世界时钟", onTap = {}), Widget("秒表", onTap = {}), Widget("计时器", onTap = {}))

    fun launch(name: String) { pkg = name; stack.clear(); page = 0; typed.clear(); focus = "" }
    private fun back() { if (stack.isNotEmpty()) { stack.removeLast(); page = 0 } else pkg = "com.android.launcher" }

    // ---------- 工具 ----------

    private class Node(val widget: Widget, val text: String, val json: JSONObject)

    private fun nodes(): List<Node> {
        val out = mutableListOf<Node>()
        fun add(widget: Widget, text: String, kind: String, left: Int, top: Int, right: Int, bottom: Int, actionable: Boolean) {
            out += Node(widget, text, JSONObject().put("index", out.size).put("text", text).put("desc", widget.desc.takeIf { actionable || widget.inner.isEmpty() }.orEmpty())
                .put("class", "android.widget.$kind").put("package", pkg).put("view_id", "").put("bounds", "[$left,$top][$right,$bottom]")
                .put("center", JSONObject().put("x", (left + right) / 2).put("y", (top + bottom) / 2))
                .put("clickable", actionable && widget.onTap != null).put("long_clickable", false).put("scrollable", false).put("focused", false)
                .put("editable", actionable && widget.onType != null).put("password", false).put("enabled", true).apply {
                    if (actionable) widget.checked?.let { put("checked", it) }
                    if (widget.selected) put("selected", true)
                    if (actionable && widget.hint.isNotEmpty()) put("hint", widget.hint)
                })
        }
        val all = pages()
        if (all.size > 1) {
            val list = Widget(kind = "RecyclerView")
            add(list, "", "RecyclerView", 0, 200, 1080, 2300, true)
            out.last().json.put("scrollable", true)
        }
        var top = 200
        var column = 0
        all[page.coerceAtMost(all.lastIndex)].forEach { widget ->
            when {
                widget.kind == "Switch" && widget.desc.isEmpty() -> add(widget, "", "Switch", 880, top - 170, 1040, top - 50, true)
                widget.columns > 1 -> {
                    add(widget, widget.text, widget.kind, column * 270, top, column * 270 + 270, top + 180, true)
                    if (++column == widget.columns) { column = 0; top += 200 }
                }
                widget.inner.isNotEmpty() -> {
                    add(widget, "", widget.kind, 0, top, 860, top + 180, true)
                    widget.inner.forEachIndexed { line, value -> add(widget, value, "TextView", 60, top + 10 + line * 40, 800, top + 45 + line * 40, false) }
                    top += 200
                }
                else -> { add(widget, widget.text, widget.kind, 60, top, 860, top + 160, widget.onTap != null); top += 200 }
            }
        }
        if (isBlind && top > HEIGHT - 60) out.forEach { node ->
            val (l, t, r, b) = box(node)
            fun fit(y: Int) = 200 + (y - 200) * (HEIGHT - 260) / (top - 200)
            node.json.put("bounds", "[$l,${fit(t)}][$r,${fit(b)}]").put("center", JSONObject().put("x", (l + r) / 2).put("y", (fit(t) + fit(b)) / 2))
        }
        return out
    }

    private val isBlind get() = pkg in blind
    private fun box(node: Node) = Regex("-?\\d+").findAll(node.json.getString("bounds")).map { it.value.toInt() }.toList()

    /** 这一屏的截图：没有字的图标画成符号，开关画成滑块，和真的手机一样要看图才知道。 */
    fun picture(): AgentModelClient.ModelImage {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val ink = if (dark) Color.WHITE else Color.rgb(25, 25, 25)
        canvas.drawColor(if (dark) Color.rgb(20, 20, 20) else Color.rgb(246, 246, 246))
        fun write(value: String, x: Float, y: Float, size: Float, color: Int = ink, center: Boolean = false) {
            paint.color = color; paint.textSize = size; paint.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
            canvas.drawText(value, x, y - (paint.ascent() + paint.descent()) / 2, paint)
        }
        write("21:0${ids % 10}", 60f, 60f, 40f)
        val seen = mutableSetOf<Widget>()
        nodes().forEach { node ->
            val widget = node.widget
            if (widget.kind == "RecyclerView" || !seen.add(widget)) return@forEach
            val (l, t, r, b) = box(node).map(Int::toFloat)
            val middle = (t + b) / 2
            when {
                widget.kind == "Switch" -> {
                    paint.color = if (widget.checked == true) Color.rgb(52, 199, 89) else Color.rgb(190, 190, 190)
                    canvas.drawRoundRect(RectF(r - 130, middle - 36, r, middle + 36), 36f, 36f, paint)
                    paint.color = Color.WHITE
                    canvas.drawCircle(if (widget.checked == true) r - 38 else r - 92, middle, 30f, paint)
                }
                widget.columns > 1 -> {
                    paint.color = if (dark) Color.DKGRAY else Color.WHITE
                    canvas.drawRoundRect(RectF(l + 10, t + 8, r - 10, b - 8), 30f, 30f, paint)
                    write(widget.text, (l + r) / 2, middle, 60f, center = true)
                }
                widget.kind == "EditText" -> {
                    paint.color = if (dark) Color.DKGRAY else Color.WHITE
                    canvas.drawRoundRect(RectF(l, t + 10, r, b - 10), 24f, 24f, paint)
                    if (node.text.isEmpty()) write(widget.hint, l + 30, middle, 42f, Color.GRAY) else write(node.text, l + 30, middle, 44f)
                    if (widget.field == focus) { paint.color = Color.rgb(30, 120, 255); canvas.drawRect(l + 20, middle - 28, l + 24, middle + 28, paint) }
                }
                widget.inner.isNotEmpty() -> {
                    write(widget.inner.first(), l + 60, if (widget.inner.size > 1) t + (b - t) * 0.32f else middle, 46f)
                    if (widget.inner.size > 1) write(widget.inner.drop(1).joinToString("  "), l + 60, t + (b - t) * 0.72f, 32f, Color.GRAY)
                    paint.color = Color.LTGRAY; canvas.drawRect(l + 60, b, r, b + 2, paint)
                }
                widget.text.isEmpty() -> {
                    val symbol = SYMBOLS.entries.firstOrNull { it.key in widget.desc }?.value ?: widget.desc.take(1)
                    paint.color = if (dark) Color.DKGRAY else Color.rgb(225, 225, 228)
                    canvas.drawCircle((l + r) / 2, middle, (b - t) / 2 - 8, paint)
                    write(symbol, (l + r) / 2, middle, 56f, center = true)
                }
                widget.kind == "Button" -> {
                    paint.color = Color.rgb(30, 120, 255)
                    canvas.drawRoundRect(RectF(l, t + 12, r, b - 12), 40f, 40f, paint)
                    write(widget.text, (l + r) / 2, middle, 46f, Color.WHITE, center = true)
                }
                else -> {
                    widget.checked?.let { on ->
                        paint.style = Paint.Style.STROKE; paint.strokeWidth = 5f; paint.color = Color.rgb(30, 120, 255)
                        canvas.drawCircle(l + 30, middle, 26f, paint); paint.style = Paint.Style.FILL
                        if (on) canvas.drawCircle(l + 30, middle, 15f, paint)
                    }
                    write(widget.text, l + if (widget.checked != null) 80 else 30, middle, 46f, if (widget.selected) Color.rgb(30, 120, 255) else ink)
                }
            }
        }
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bitmap.recycle()
        return AgentImageCodec.fromScreenBytes(bytes, "screen", "image/png")
    }

    /** 某个东西在屏幕上的位置（0–999）；输入框写 `field:名字`。 */
    fun spotOf(name: String): Pair<Int, Int> {
        val hit = nodes().first { node -> node.widget.onTap != null && if (name.startsWith("field:")) node.widget.field == name.drop(6)
            else node.text == name || node.widget.desc == name || node.widget.inner.firstOrNull() == name }
        val (l, t, r, b) = box(hit)
        return (l + r) / 2 * 999 / WIDTH to (t + b) / 2 * 999 / HEIGHT
    }


    private fun observation(full: Boolean): JSONObject {
        latest = "o${++ids}"
        val shown = if (isBlind) emptyList() else nodes()
        return JSONObject().put("observation_id", latest).put("package", pkg).put("focus", JSONObject().put("package", pkg))
            .put("screen", JSONObject().put("width", WIDTH).put("height", HEIGHT).put("rotation", 0))
            .put("ui_nodes", JSONArray().also { array ->
                (if (full) shown else shown.take(30)).forEach { node ->
                    array.put(if (full) node.json else JSONObject(node.json.toString()).apply {
                        listOf("bounds", "package", "view_id", "long_clickable", "password", "enabled", "focused").forEach(::remove)
                        keys().asSequence().toList().forEach { key -> if (opt(key) == false && key != "checked" || opt(key) == "") remove(key) }
                    })
                }
            })
    }

    /** 屏幕的样子，用来算 `screen_changed`。 */
    private fun look(): String = pkg + nodes().joinToString("|") { it.json.toString() }

    private fun act(args: JSONObject, block: () -> JSONObject?): JSONObject {
        beforeAction?.let { beforeAction = null; it() }
        val wanted = args.optString("observation_id")
        if (wanted.isNotEmpty() && wanted != latest) return JSONObject().put("ok", false).put("code", "OBSERVATION_STALE").put("operationMayHaveRun", false)
        val before = look()
        toast = null
        val result = block() ?: JSONObject()
        if (!result.has("ok")) result.put("ok", true)
        if (!result.optBoolean("ok")) return result
        pause(actionMs)
        toast?.let { result.put("action_feedback", JSONObject().put("texts", JSONArray().put(JSONObject().put("text", it)))) }
        return result.put("after", observation(args.optInt("after_nodes") > 0).put("screen_changed", before != look()))
    }

    /** 花在手机上的时间。 */
    var spentMs = 0L
    private fun pause(ms: Long) { if (ms > 0) checkNotNull(controller).awaitRetryDelay(ms); spentMs += ms }

    private fun node(args: JSONObject): Node? = if (isBlind) null else nodes().getOrNull(args.optInt("index", -1))

    override fun execute(toolCall: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val args = JSONObject(toolCall.argumentsJson.ifBlank { "{}" })
        calls += toolCall.name
        val result = when (toolCall.name) {
            "observe_screen" -> { pause(lookMs); observation(true).put("ok", true) }
            "launch_app" -> {
                val target = args.optString("package_name").ifBlank { null } ?: args.optString("app_name").let { name -> apps[name] ?: apps.entries.firstOrNull { it.key in name || name.isNotEmpty() && name in it.key }?.value }
                if (target == null || target !in apps.values) JSONObject().put("ok", false).put("code", "APP_NOT_FOUND").put("message", "没有这个应用")
                else { launch(target); pause(launchMs); JSONObject().put("ok", true).put("package_name", target) }
            }
            "search_apps" -> JSONObject().put("ok", true).put("apps", JSONArray(apps.map { JSONObject().put("name", it.key).put("package", it.value) }))
            "tap_element", "long_press_element" -> act(args) {
                val hit = node(args)
                if (hit == null) JSONObject().put("ok", false).put("code", "INVALID_NODE_INDEX").put("message", "没有这个编号") else { hit.widget.onTap?.invoke(); null }
            }
            "tap", "tap_area" -> act(args) {
                fun real(value: Int, size: Int) = if (args.optString("coordinate_space") == "normalized") value * size / 999 else value
                val x = if (args.has("x")) real(args.getInt("x"), WIDTH) else (args.getInt("x1") + args.getInt("x2")) / 2
                val y = if (args.has("y")) real(args.getInt("y"), HEIGHT) else (args.getInt("y1") + args.getInt("y2")) / 2
                nodes().filter { it.widget.onTap != null }.firstOrNull { node ->
                    val (l, t, r, b) = box(node)
                    x in l..r && y in t..b
                }?.widget?.onTap?.invoke()
                null
            }
            "type_text" -> act(args) {
                val hit = if (args.has("index")) node(args) else nodes().firstOrNull { it.widget.onType != null && (!isBlind || it.widget.field == focus) }
                if (hit?.widget?.onType == null) JSONObject().put("ok", false).put("code", "NOT_EDITABLE").put("message", "不是输入框")
                else { hit.widget.onType.invoke(args.optString("text")); if (args.optBoolean("submit")) hit.widget.onEnter?.invoke(); null }
            }
            "scroll", "scroll_element" -> act(args) {
                val target = (page + if (args.optString("direction") == "down") 1 else -1).coerceIn(0, pages().lastIndex)
                JSONObject().put("moved", target != page).also { page = target }
            }
            "swipe" -> act(args) {
                val target = (page + if (args.optInt("y2") < args.optInt("y1")) 1 else -1).coerceIn(0, pages().lastIndex)
                page = target; null
            }
            "press_key" -> act(args) { if (args.optString("button").equals("HOME", true)) { pkg = "com.android.launcher"; stack.clear() } else if (args.optString("button").equals("ENTER", true)) nodes().firstOrNull { it.widget.onType != null }?.widget?.onEnter?.invoke() else back(); null }
            "wait", "wait_for_text", "wait_for_package" -> { pause(lookMs); JSONObject().put("ok", true).put("found", true) }
            "release_gui" -> JSONObject().put("ok", true)
            else -> JSONObject().put("ok", false).put("code", "UNKNOWN_TOOL").put("message", "这台手机没有这个工具")
        }
        // 读不出节点的应用：看屏幕、做完动作都自动带截图；要了截图的也带。
        val shown = result.has("ui_nodes") || result.has("after")
        val shot = shown && (isBlind || args.optBoolean("include_screenshot"))
        if (shot) pause(lookMs / 2)
        return AgentModelClient.ToolResult(result.toString(), images = if (shot) listOf(picture()) else emptyList())
    }

    companion object {
        const val WIDTH = 1080
        const val HEIGHT = 2400
        val ALL_APPS = setOf("com.android.settings", "com.tencent.mm", "com.autonavi.minimap", "com.miui.calculator",
            "com.netease.cloudmusic", "com.taobao.taobao", "com.android.deskclock")
        private val SYMBOLS = mapOf("返回" to "‹", "上一层级" to "‹", "搜索" to "Q", "更多" to "⋯", "添加" to "+", "表情" to "☺", "扫一扫" to "扫",
            "菜单" to "≡", "暂停" to "||", "上一首" to "|<", "下一首" to ">|", "按住说话" to "音", "聊天信息" to "⋯")
    }
}
