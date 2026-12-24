package io.github.mangi.eta.ui.theme

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 20 号方案 20.4：动画时长、弹簧参数只从 [EtaMotion] 取（第 5 节规则 3）。
 * 源码里出现 `tween(数字` 或 `spring(dampingRatio = 数字` / `stiffness = 数字` 就报错；
 * 循环动画（`infiniteRepeatable` 里的一圈）有自己的周期，不算。
 */
class MotionTokenSourceTest {
    private val sources = File("src/main/kotlin")
    private val tweenLiteral = Regex("""\btween\(\s*(durationMillis\s*=\s*)?\d""")
    private val springLiteral = Regex("""\bspring\([^)]*\b(dampingRatio|stiffness)\s*=\s*\d""")

    @Test fun durationsAndSpringsComeFromEtaMotion() {
        assertTrue("找不到源码目录 ${sources.absolutePath}", sources.isDirectory)
        val problems = mutableListOf<String>()
        sources.walk().filter { it.isFile && it.extension == "kt" && it.name != "EtaMotion.kt" }.forEach { file ->
            val lines = file.readLines()
            lines.forEachIndexed { index, line ->
                if (file.toPath().toString().contains("ui" + File.separator) && "EtaMotion.Default." in line) {
                    problems += "${file.name}:${index + 1}: bypasses the current reduce-motion setting"
                }
                if (!tweenLiteral.containsMatchIn(line) && !springLiteral.containsMatchIn(line)) return@forEachIndexed
                problems += "${file.relativeTo(sources)}:${index + 1}: ${line.trim()}"
            }
        }
        assertTrue("这些地方写死了时长或弹簧，改用 EtaMotion 的令牌：\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun taskInkIsSymmetricAndRespectsReducedMotion() {
        val motion = EtaMotion()
        assertTrue(motion.taskInkShiftDp == 5)
        assertTrue(motion.taskInkAlpha(1f) == motion.taskInkAlpha(-1f))
        assertTrue(motion.taskInkAlpha(0f) == 1f)
        assertTrue(kotlin.math.abs(motion.taskInkAlpha(-1.3f) - .32f) < .0001f)
        val reduced = EtaMotion(reduceMotion = true)
        assertTrue(reduced.taskInkShiftDp == 0 && reduced.taskInkAlpha(.7f) == 1f)
    }

    /** 用户两次反馈过「字体重影」：新字出来之前，底已经盖实、旧字已经让开。 */
    @Test fun newInkNeverOverlapsWhatItReplaces() {
        val motion = EtaMotion()
        for (step in 0..100) {
            val p = step / 100f
            if (motion.panelInk(p) > 0f) assertTrue("菜单还透着底下的字就出字了 $p", motion.panelAlpha(p) == 1f)
            if (motion.capsuleInk(p) > 0f) assertTrue("说明那行还没让开 $p", motion.capsuleLineDown(p) == 1f)
        }
        assertTrue(motion.panelInk(1f) == 1f && motion.capsuleInk(1f) == 1f && motion.capsuleBody(1f) == 1f && motion.panelAlpha(0f) == 0f)
    }

    @Test fun tokensStayOnTheScale() {
        val motion = EtaMotion()
        assertTrue(listOf(motion.micro, motion.short, motion.medium, motion.long, motion.page) == listOf(100, 180, 260, 380, 350))
        val reduced = EtaMotion(reduceMotion = true)
        assertTrue(listOf(reduced.micro, reduced.short, reduced.medium, reduced.long, reduced.page).all { it == 150 })
    }
}
