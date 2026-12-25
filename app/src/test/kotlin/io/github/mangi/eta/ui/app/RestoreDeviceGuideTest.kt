package io.github.mangi.eta.ui.app

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.app.ActivityOptionsCompat
import io.github.mangi.eta.data.repository.EtaBackupSummary
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.screens.backup.DataBackupScreen
import java.io.File
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RestoreDeviceGuideTest {
    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    private fun Stage3TestPanel.find(label: String) = nodes().firstOrNull { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    }

    private fun Stage3TestPanel.waitFor(label: String) {
        val deadline = System.nanoTime() + 8_000_000_000L
        while (find(label) == null && System.nanoTime() < deadline) {
            advance(2)
            Thread.sleep(10)
        }
        assertNotNull("Missing $label", find(label))
    }

    private fun Stage3TestPanel.tap(label: String) {
        waitFor(label)
        click(requireNotNull(find(label)))
        advance(25)
    }

    @Test fun guideFollowsSuccessfulImportAndCanBeDismissed() {
        scenario("restore-guide-light", dark = false, scale = 1f)
        scenario("restore-guide-dark", dark = true, scale = 1f)
        scenario("restore-guide-font200", dark = false, scale = 2f)
    }

    private fun scenario(name: String, dark: Boolean, scale: Float) {
        val context = RuntimeEnvironment.getApplication()
        val fixture = File(context.cacheDir, "restore-guide-fixture.json").apply { writeText("{}") }
        var reviews = 0
        var imports = 0
        var reject = true
        val picker = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                    input: I, options: ActivityOptionsCompat?) {
                    check(contract is ActivityResultContracts.OpenDocument)
                    dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(Uri.fromFile(fixture)))
                }
            }
        }
        val shot = DeviceModeScreens.capture(name, dark = dark, fontScale = scale, deviceMode = false, act = { panel ->
            assertNull(panel.find("检查本机设置"))
            panel.tap("导入数据")
            panel.tap("取消")
            assertEquals(0, imports)
            assertNull(panel.find("检查本机设置"))
            panel.tap("导入数据")
            panel.tap("导入")
            // 读文件在后台线程：先等导入真的跑过，再等界面离开忙碌状态（那行字在开始忙之前也在）。
            val deadline = System.nanoTime() + 8_000_000_000L
            while (imports == 0 && System.nanoTime() < deadline) { panel.advance(2); Thread.sleep(10) }
            panel.waitFor("保存可直接阅读的文件，无需密码")
            assertEquals(1, imports)
            assertNull(panel.find("检查本机设置"))
            reject = false
            panel.tap("导入数据")
            panel.tap("导入")
            panel.waitFor("数据已恢复")
            assertEquals(0, reviews)
            panel.tap("检查本机设置")
            assertEquals(1, reviews)
            if (scale == 1f && !dark) {
                panel.tap("完成")
                assertNull(panel.find("检查本机设置"))
                panel.tap("导入数据")
                panel.tap("导入")
                panel.waitFor("数据已恢复")
            }
        }) {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                DeviceModeScreens.SettingsProviders {
                    DataBackupScreen(context = LocalContext.current, onBack = {}, onReviewDevice = { reviews++ },
                        onExport = { _, _ -> error("Unexpected export") },
                        onImportChats = { _, _, _ -> error("Unexpected chat import") },
                        onImport = { stream, password ->
                            assertNull(password)
                            assertEquals("{}", stream.bufferedReader().readText())
                            imports++
                            if (reject) throw IllegalArgumentException("fixture")
                            EtaBackupSummary(1, 1, 2, 3, 0)
                        })
                }
            }
        }
        assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
        assertTrue(shot.ink > 300)
    }
}
