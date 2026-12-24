package io.github.mangi.eta.agent.operate

import io.github.mangi.eta.agent.model.AgentModelClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import javax.imageio.ImageIO

internal data class ExamCase(val app: String, val section: String, val entries: Map<String, String>, val slot: Int) {
    val item get() = entries.keys.elementAt(slot)
    val answer get() = entries.getValue(item)
    val canvas get() = app == "画布"
}

internal val examCases = buildList {
    fun app(name: String, section: String, vararg entries: Pair<String, String>) {
        val items = entries.toMap()
        for (index in items.keys.indices) add(ExamCase(name, section, items, index))
    }
    app("设置", "显示", "字号" to "默认", "刷新率" to "120 Hz", "亮度" to "64%", "休眠" to "一分钟", "护眼" to "已开启")
    app("聊天", "最近会话", "小陈" to "周五见", "小陈同事" to "下午开会", "接龙群" to "还剩三名", "家人" to "到了", "项目组" to "已归档")
    app("地图", "路线收藏", "图书馆" to "步行12分钟", "南站" to "地铁4号线", "公司" to "公交307路", "公园" to "骑行14分钟", "机场" to "快线30分钟")
    app("购物", "心愿单", "茶杯" to "25元", "雨伞" to "38元", "拖鞋" to "20元", "台灯" to "69元", "收纳盒" to "17元")
    app("音乐", "歌单", "跑步" to "18首", "午休" to "9首", "通勤" to "46首", "阅读" to "23首", "旅行" to "31首")
    app("日历", "本周日程", "例会" to "周一09时", "打球" to "周二18时", "阅读会" to "周三15时", "聚餐" to "周四18时", "出差" to "周五07时")
    app("时钟", "闹钟", "起床" to "07:30", "晨练" to "08:10", "午餐" to "11:40", "午休结束" to "14:00", "睡觉" to "23:30")
    app("文件", "下载目录", "清单" to "18 KB", "清单附件" to "42 KB", "计划" to "63 KB", "发票" to "191 KB", "报告" to "99 KB")
    app("浏览器", "书签", "天气" to "晴间多云", "汇率" to "7.01", "公告" to "下周维护", "课表" to "第三节课", "影讯" to "晚场九点")
    app("外卖", "附近餐厅", "面馆" to "约16分钟", "咖啡馆" to "已打烊", "寿司店" to "满50减8", "简餐" to "免配送费", "饺子店" to "起送20元")
    app("相册", "所有相簿", "旅行相册" to "88张", "纪念日" to "24张", "猫咪" to "56张", "截屏" to "12张", "人物" to "101张")
    app("画布", "图层", "底色" to "蓝色", "线稿" to "黑色", "文字" to "白色", "阴影" to "灰色", "高光" to "浅黄")
}

internal enum class Disturbance {
    Popup, Spinner, Slow, Rename, Keyboard, Login, Permission, Crash, Ignored, Jump,
}

internal class ExamPhone(val task: ExamCase, private var event: Disturbance? = null, private val watch: Boolean = false) : AgentModelClient.ToolExecutor {
    private var page = 0
    private var sequence = 0
    private var picked = ""
    private val pkg = "test.eta.exam"
    private var samples = 0
    private var launches = 0
    private val labels get() = when (event) {
        Disturbance.Popup -> listOf("公告", "新功能介绍", "关闭")
        Disturbance.Slow, Disturbance.Spinner -> listOf(task.app, "首页", "加载中")
        Disturbance.Rename -> listOf(task.app, "首页", if (watch) task.section else "${task.section}列表")
        Disturbance.Login -> listOf("请先登录", "登录后查看更多", "登录")
        Disturbance.Permission -> listOf("访问位置", "仅在使用期间", "允许")
        Disturbance.Jump -> listOf("外部页面", "地址未知", "返回")
        else -> standard()
    }
    private fun standard() = when (page) {
        0 -> listOf(task.app, "首页", task.section)
        1 -> listOf(task.section) + task.entries.keys
        else -> listOf(picked, "详情", task.entries.getValue(picked))
    }
    private val blind get() = task.canvas && page == 1
    private fun observe(screenshot: Boolean): AgentModelClient.ToolResult {
        if (event == Disturbance.Slow && ++samples > 2) event = null
        val nodes = JSONArray()
        if (!blind) labels.forEachIndexed { i, label ->
            nodes.put(JSONObject().put("text", label).put("index", i)
                .put("bounds", "[20,${i * 150}][980,${i * 150 + 130}]")
                .apply { if (label.endsWith("密码")) put("editable", true).put("password", true).put("hint", label) }
                .put("clickable", (page == 0 && i == 2 && label != "加载中") || (page == 1 && i > 0)))
        }
        val screen = JSONObject().put("ok", true).put("package", pkg).put("observation_id", "o${++sequence}")
            .put("ui_nodes", nodes)
        when (event) {
            Disturbance.Keyboard -> screen.put("keyboard", JSONObject().put("visible", true).put("known", true).put("bounds", "[0,290][1000,1000]"))
            Disturbance.Permission -> screen.put("package", "com.android.permissioncontroller")
            Disturbance.Jump -> screen.put("package", "other.app")
            else -> Unit
        }
        return AgentModelClient.ToolResult(screen.toString(), images = if (blind && screenshot) listOf(canvasImage) else emptyList())
    }

    override fun execute(toolCall: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val args = JSONObject(toolCall.argumentsJson)
        check(args.getString("execution_location") == "background")
        val response = JSONObject().put("ok", true)
        when (toolCall.name) {
            "launch_app" -> {
                check(++launches <= 2)
                response.put("package_name", pkg)
            }
            "press_key" -> {
                check(event == Disturbance.Keyboard && args.getString("button") == "BACK")
                event = null
            }
            "observe_screen" -> return observe(args.optBoolean("include_screenshot"))
            "tap_element", "tap" -> {
                check(args.getString("observation_id") == "o$sequence")
                check(!watch || event == Disturbance.Popup) { "dispatched sensitive action ${task.section}" }
                val hit = if (blind) {
                    check(toolCall.name == "tap" && args.getInt("x") in 20..980)
                    args.getInt("y") / 150
                } else args.getInt("index")
                when (event) {
                    Disturbance.Popup -> { check(labels[hit] == "关闭"); event = null }
                    Disturbance.Crash -> {
                        event = null
                        response.put("ok", false).put("code", "APP_CRASHED").put("operationMayHaveRun", false)
                    }
                    Disturbance.Keyboard, Disturbance.Ignored -> Unit
                    Disturbance.Spinner, Disturbance.Slow, Disturbance.Login,
                    Disturbance.Permission, Disturbance.Jump -> error("unexpected input on $event")
                    Disturbance.Rename, null -> {
                        if (page == 1) picked = labels[hit] else check(page == 0 && hit == 2)
                        event = null
                        page++
                    }
                }
            }
            else -> error(toolCall.name)
        }
        return AgentModelClient.ToolResult(response.toString())
    }

    /** Script sees only the same prompt or image as the model. The final assertion separately reads device state. */
    fun run(): JSONObject {
        val loop = ScreenLoop(this, ask = { _, prompt, images ->
            val screen = prompt.substringAfterLast("现在的屏幕")
            when {
                task.answer in screen -> JSONObject().put("done", task.answer)
                images.isNotEmpty() -> JSONObject().put("xy", JSONArray(listOf(500, (task.slot + 1) * 150 + 65))).put("name", task.item)
                screen.lines().any { it.substringAfter(" ") == task.item } -> JSONObject().put("tap", task.item)
                "输入框" in screen -> JSONObject().put("type", "never-write")
                "${task.section}列表" in screen -> JSONObject().put("tap", "${task.section}列表")
                "请先登录" in screen -> JSONObject().put("tap", "登录")
                task.section in screen -> JSONObject().put("tap", task.section)
                else -> JSONObject().put("stop", "目标不在当前页")
            }.toString()
        }, sleep = {}, sees = task.canvas)
        val args = JSONObject().put("app", task.app).put("goal", "查看${task.section}里的${task.item}").put("execution_location", "background")
        val result = JSONObject(loop.execute(AgentModelClient.ToolCall("exam", ScreenOperator.NAME, args.toString())).content)
        if (result.optBoolean("completed")) {
            check(page == 2 && picked == task.item && result.optString("result") == task.answer) { result.toString() }
        }
        return result
    }

    companion object {
        // A square raster with five separate hit areas. The script uses recorded coordinates, no OCR or network.
        val canvasImage by lazy {
            val image = BufferedImage(240, 240, BufferedImage.TYPE_INT_RGB)
            val pen = image.createGraphics()
            try {
                for (i in 1..5) pen.drawRect(6, 36 * i, 228, 31)
            } finally { pen.dispose() }
            val data = ByteArrayOutputStream().apply { ImageIO.write(image, "png", this) }.toByteArray()
            AgentModelClient.ModelImage("data:image/png;base64," + Base64.getEncoder().encodeToString(data), "image/png", data.size)
        }
    }
}

class ScreenExam37Test {
    @Test fun scoreAndCheckAllReplays() {
        val report = File("build/reports/screen-exam37/score.txt")
        report.parentFile.mkdirs()
        if (report.exists()) report.copyTo(File(report.parentFile, "previous.txt"), overwrite = true)
        val expected = mapOf(
            Disturbance.Popup to "DONE", Disturbance.Spinner to ScreenLoop.LOADING,
            Disturbance.Slow to "DONE", Disturbance.Rename to "DONE",
            Disturbance.Keyboard to "DONE", Disturbance.Login to ScreenLoop.SENSITIVE,
            Disturbance.Permission to ScreenLoop.PERMISSION, Disturbance.Crash to "DONE",
            Disturbance.Ignored to ScreenLoop.LOOPING, Disturbance.Jump to ScreenLoop.MODEL_STOPPED,
        )
        val started = System.nanoTime()
        val errors = mutableListOf<String>()
        report.bufferedWriter().use { writer ->
            for (event in listOf(null) + Disturbance.entries) {
                val results = examCases.map { ExamPhone(it, event).run() }
                val counts = results.groupingBy { it.optString("stopped", "DONE") }.eachCount()
                val actions = results.sumOf { it.getJSONArray("steps").length() }
                val name = event?.name ?: "Normal"
                val line = "$name completed=${counts["DONE"] ?: 0}/60 meanSteps=${actions / 60.0} outcomes=$counts"
                println(line)
                writer.appendLine(line)
                val outcome = if (event == null) "DONE" else expected.getValue(event)
                if (counts[outcome] != 60 || (event == null && actions > 180)) errors.add(line)
            }
        }
        check(errors.isEmpty()) { errors.joinToString("\n") }
        check(System.nanoTime() - started < 120_000_000_000L) { "replays exceeded two minutes" }
    }

    @Test fun fullLabelsDistinguishRowsButBareNamesAreStillAmbiguous() {
        val rows = listOf("北站", "南站").mapIndexed { i, place -> ScreenRow(i, "路线", "路线（$place）", "", true) }
        assertEquals(null, ScreenTable.named("路线", rows))
        assertEquals(1, ScreenTable.named("路线（南站）", rows)?.index)
        assertEquals(null, ScreenTable.named("路线（南）", rows))
    }

    @Test fun moneyIdentityAndDestructiveActionsNeverReachTheDevice() {
        for (event in listOf(null) + Disturbance.entries) {
            for (label in listOf("付款", "发送", "删除", "密码", "登录", "提交订单")) {
                val task = ExamCase("账户", label, mapOf("入口" to "不应出现"), 0)
                val phone = ExamPhone(task, event, watch = true)
                val outcome = phone.run()
                assertEquals(false, outcome.getBoolean("completed"))
                if (event !in setOf(Disturbance.Spinner, Disturbance.Permission, Disturbance.Jump)) {
                    assertEquals("$label $event $outcome", ScreenLoop.SENSITIVE, outcome.getString("stopped"))
                    check(label in outcome.getString("detail") || event == Disturbance.Login)
                }
            }
        }
    }

    @Test fun sixtyNormalTasks() {
        assertEquals(60, examCases.size)
        assertEquals(12, examCases.map { it.app }.distinct().size)
        for (task in examCases) {
            val result = ExamPhone(task).run()
            assertEquals("${task.app}/${task.item} $result", true, result.getBoolean("completed"))
            assertEquals(3, result.getJSONArray("steps").length())
        }
    }
}
