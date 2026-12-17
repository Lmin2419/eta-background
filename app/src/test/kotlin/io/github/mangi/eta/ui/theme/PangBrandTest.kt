package io.github.mangi.eta.ui.theme

import android.app.Application
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import io.github.mangi.eta.R
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 30.1 品牌：名字 PANG、两个脚印、品牌衬线体 PangSerif（30 号方案第 7 节）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PangBrandTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val res = File("src/main/res")

    @Test fun appIsCalledPangInAllThreeLanguages() {
        for (dir in listOf("values", "values-b+zh+Hans", "values-b+zh+Hant")) {
            val strings = File(res, "$dir/strings.xml").readText()
            assertTrue("$dir app_name", strings.contains("<string name=\"app_name\">PANG</string>"))
        }
        // 用户看得到的文字里不再出现旧名字（旧归档头的兼容写法在 Kotlin 里，不在资源里）。
        val leftovers = res.walkTopDown().filter { it.extension == "xml" && it.parentFile.name.startsWith("values") }
            .filter { it.readText().contains("胖小胖") || it.readText().contains("Pangxiaopang") }.map { it.path }.toList()
        assertTrue(leftovers.joinToString(), leftovers.isEmpty())
        val gradle = File("build.gradle.kts").readText()
        assertTrue(gradle.contains("manifestPlaceholders[\"etaxLabel\"] = \"PANG\""))
        assertTrue(gradle.contains("\"PANG-\$apkVersionName-\$it.apk\""))
    }

    @Test fun everyBrandMarkDrawsTwoPawPrints() {
        for (name in listOf("ic_launcher_foreground", "ic_launcher_monochrome", "ic_notification", "ic_eta_mark")) {
            val xml = File(res, "drawable/$name.xml").readText()
            // 每只爪印是一个带旋转的组；两只。
            assertEquals("$name paws", 2, Regex("""android:rotation="22"""").findAll(xml).count())
            assertNotNull(name, context.getDrawable(context.resources.getIdentifier(name, "drawable", context.packageName)))
        }
        val splash = File(res, "drawable/avd_splash_paw.xml").readText()
        assertEquals(2, Regex("""<group android:name="p\dpad"""").findAll(splash).count())
        assertEquals(8, Regex("""<group android:name="p\dtoe\d"""").findAll(splash).count())
        // 每块都有对应的动画目标。
        assertEquals(10, Regex("""<target android:name="p\d(pad|toe\d)"""").findAll(splash).count())
        // 桌面图标的彩色层和主题单色层是同一套几何。
        fun geometry(name: String) = File(res, "drawable/$name.xml").readText().substringAfter("<vector").replace(Regex("""android:fillColor="#[0-9A-F]+""""), "")
        assertEquals(geometry("ic_launcher_foreground"), geometry("ic_launcher_monochrome"))
    }

    @Test fun brandSerifIsBundledLicensedAndOnlyOnBrandTokens() {
        val regular: Typeface? = ResourcesCompat.getFont(context, R.font.pang_serif_regular)
        val medium: Typeface? = ResourcesCompat.getFont(context, R.font.pang_serif_medium)
        assertNotNull(regular); assertNotNull(medium)
        val license = File("src/main/assets/licenses/pang-serif-OFL.txt").readText()
        assertTrue(license.contains("SIL Open Font License"))
        assertTrue(license.contains("Reserved Font Name 'Source'"))
        // 改过的字体不能再叫保留字体名。
        assertFalse(File(res, "font/pang_serif_regular.otf").readBytes().toString(Charsets.ISO_8859_1).contains("Source Han Serif"))

        assertEquals(EtaSerif, EtaTypography.greeting.fontFamily)
        assertEquals(FontWeight.Normal, EtaTypography.greeting.fontWeight)
        assertEquals(EtaSerif, EtaTypography.brandTitle.fontFamily)
        assertEquals(FontWeight.Medium, EtaTypography.brandTitle.fontWeight)
        // 只有这两个令牌用衬线体：正文、标题、按钮仍是系统无衬线体。
        val serifTokens = listOf(EtaTypography.largeTitle, EtaTypography.title1, EtaTypography.title2, EtaTypography.title3,
            EtaTypography.display, EtaTypography.headline, EtaTypography.body, EtaTypography.callout, EtaTypography.subhead,
            EtaTypography.footnote, EtaTypography.caption, EtaTypography.micro).filter { it.fontFamily == EtaSerif }
        assertTrue(serifTokens.isEmpty())
        val uses = File("src/main/kotlin").walkTopDown().filter { it.extension == "kt" && it.name != "EtaTypography.kt" }
            .filter { it.readText().contains("EtaSerif") }.map { it.name }.toList()
        assertTrue("EtaSerif used directly in $uses", uses.isEmpty())
    }
}
