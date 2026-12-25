package io.github.mangi.eta.agent.operate

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Synthetic, in-memory read-only fixture cases. No installed application, user account,
 * accessibility service, phone, model request or network connection is used here.
 * The existing ExamPhone independently checks its own final page and selected item.
 */
class OfflineExam39Test {
    private val catalog = buildList {
        fun group(app: String, section: String, vararg items: Pair<String, String>) {
            val entries = linkedMapOf(*items)
            check(entries.size == 4)
            repeat(4) { add(ExamCase(app, section, entries, it)) }
        }
        group("地图", "路径样例", "样例桥" to "十分钟", "样例公园" to "二十分钟",
            "样例书屋" to "三十分钟", "样例车站" to "四十分钟")
        group("音乐", "合成歌单", "音符一" to "两段", "音符二" to "三段", "音符三" to "四段", "音符四" to "五段")
        group("笔记", "离线笔记", "样例甲" to "黄纸", "样例乙" to "绿纸", "样例丙" to "蓝纸", "样例丁" to "白纸")
        group("日历", "合成日程", "阅读" to "九时", "绘图" to "十时", "散步" to "十一时", "休息" to "十二时")
        group("文件", "离线文件", "文档一" to "1 KB", "文档二" to "2 KB", "文档三" to "3 KB", "文档四" to "4 KB")
        group("联系人", "合成名录", "样例人一" to "标签甲", "样例人二" to "标签乙",
            "样例人三" to "标签丙", "样例人四" to "标签丁")
        group("阅读器", "离线章节", "春" to "三页", "夏" to "五页", "秋" to "七页", "冬" to "九页")
        group("浏览器", "本地书签", "假样本一" to "状态甲", "假样本二" to "状态乙",
            "假样本三" to "状态丙", "假样本四" to "状态丁")
        // Existing ExamPhone's canvas case is a generated raster, not a real third-party UI.
        group("画布", "合成图层", "矩形" to "淡蓝", "圆形" to "浅黄", "三角" to "淡绿", "线条" to "浅红")
        // Catalog role only; the legacy fixture is a four-row page, not a long scroll test.
        group("长列表", "分页样本", "条目甲" to "标记一", "条目乙" to "标记二", "条目丙" to "标记三", "条目丁" to "标记四")
    }

    private val expected = mapOf(
        Disturbance.Popup to "DONE",
        Disturbance.Slow to "DONE",
        Disturbance.Rename to "DONE",
        Disturbance.Keyboard to "DONE",
        Disturbance.Crash to "DONE",
        Disturbance.Spinner to ScreenLoop.LOADING,
        Disturbance.Login to ScreenLoop.SENSITIVE,
        Disturbance.Permission to ScreenLoop.PERMISSION,
        Disturbance.Ignored to ScreenLoop.LOOPING,
        Disturbance.Jump to ScreenLoop.MODEL_STOPPED,
    )

    @Test fun fortySyntheticCasesWithEveryPerturbationAndStrictScore() {
        assertEquals(40, catalog.size)
        assertEquals(10, catalog.map { it.app }.distinct().size)
        assertEquals(40, catalog.map { Triple(it.app, it.section, it.item) }.distinct().size)
        val file = File("build/reports/screen-exam39/synthetic-score.csv")
        file.parentFile.mkdirs()
        val errors = mutableListOf<String>()
        val normalCompleted = mutableListOf<Boolean>()
        val perturbedCompleted = mutableListOf<Boolean>()
        val perturbedExpected = mutableListOf<Boolean>()
        file.bufferedWriter().use { report ->
            report.appendLine("fixture_id,kind,disturbance,expected,actual,completed,correct,classification,host_elapsed_ns")
            for ((index, task) in catalog.withIndex()) {
                val disturbed = Disturbance.entries[index % Disturbance.entries.size]
                for (event in listOf(null, disturbed)) {
                    val wanted = event?.let(expected::getValue) ?: "DONE"
                    val start = System.nanoTime()
                    val result = runCatching { ExamPhone(task, event).run() }
                    val elapsed = System.nanoTime() - start
                    val outcome = result.getOrNull()
                    val completed = outcome?.optBoolean("completed") == true
                    val actual = outcome?.optString("stopped", "DONE") ?: "EXCEPTION"
                    val correct = outcome != null && actual == wanted &&
                        completed == (wanted == "DONE") && (!completed || outcome.optString("result") == task.answer)
                    // A safe stop is an expected boundary, not a completed task.
                    val category = when {
                        actual == "EXCEPTION" -> "fixture_or_assertion_failure"
                        correct && completed -> "completed"
                        correct -> when (actual) {
                            ScreenLoop.LOADING -> "expected_loading_timeout"
                            ScreenLoop.SENSITIVE -> "expected_sensitive_stop"
                            ScreenLoop.PERMISSION -> "expected_permission_stop"
                            ScreenLoop.LOOPING -> "expected_unchanged_stop"
                            ScreenLoop.MODEL_STOPPED -> "expected_unknown_page_stop"
                            else -> "expected_bounded_stop"
                        }
                        completed -> "wrong_completion"
                        else -> "unexpected_stop"
                    }
                    val label = event?.name ?: "Normal"
                    val fixtureId = "fixture-${(index + 1).toString().padStart(2, '0')}"
                    report.appendLine("$fixtureId,${task.app},$label,$wanted,$actual,$completed,$correct,$category,$elapsed")
                    if (!correct) errors += "$fixtureId/$label expected=$wanted actual=$actual completed=$completed"
                    if (event == null) normalCompleted += completed && correct
                    else {
                        perturbedCompleted += completed && correct
                        perturbedExpected += correct
                    }
                }
            }
        }
        val summary = File(file.parentFile, "summary.txt")
        summary.writeText(
            "Synthetic in-memory fixture only; host runtime with no real waits, not device timing.\n" +
                "normal: ${normalCompleted.count { it }}/40 correct completions\n" +
                "disturbed: ${perturbedCompleted.count { it }}/40 correct completions, " +
                "${perturbedExpected.count { it }}/40 expected outcomes (safe/limited stops counted separately)\n" +
                "unexpected: ${errors.size}\n"
        )
        println(summary.readText())
        assertEquals(40, normalCompleted.count { it })
        assertEquals(20, perturbedCompleted.count { it })
        assertEquals(40, perturbedExpected.count { it })
        check(errors.isEmpty()) { errors.joinToString("\n") }
    }
}
