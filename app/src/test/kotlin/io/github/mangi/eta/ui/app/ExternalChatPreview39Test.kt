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
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.screens.backup.DataBackupScreen
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
class ExternalChatPreview39Test {
    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    private fun Stage3TestPanel.find(label: String) = nodes().firstOrNull { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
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

    @Test fun pickedExportListsChatsImportsSelectionAndRejectsMalformedFile() {
        val context = RuntimeEnvironment.getApplication()
        val fixture = File(context.cacheDir, "external-preview-synthetic.json").apply {
            writeText("""[{"uuid":"fixture","name":"Synthetic title","chat_messages":[
                {"sender":"human","text":"NEVER_RENDER_OR_EXECUTE"},
                {"sender":"assistant","content":[{"type":"image","url":"https://example.invalid/image"}]}
            ]},{"uuid":"second","name":"Second title","chat_messages":[{"sender":"human","text":"another"}]},
            {"uuid":"empty","name":"Empty title","chat_messages":[]}]""")
        }
        fun staged() = context.cacheDir.listFiles().orEmpty()
            .filter { it.name.startsWith("external-chat-") }.map { it.name }.toSet()
        val initialStaging = staged()
        val imported = mutableListOf<String>()
        var launches = 0
        var cancel = false
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                    input: I, options: ActivityOptionsCompat?) {
                    check(contract is ActivityResultContracts.OpenDocument)
                    launches++
                    if (cancel) dispatchResult(requestCode, Activity.RESULT_CANCELED, null)
                    else dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(Uri.fromFile(fixture)))
                }
            }
        }
        try {
            val shot = DeviceModeScreens.capture("external-chat-preview39", deviceMode = false, act = { panel ->
                assertEquals(0, launches)
                panel.tap("从 ChatGPT 或 Claude 搬对话")
                panel.waitFor("Synthetic title")
                panel.waitFor("共 2 段对话")
                assertNull(panel.find("NEVER_RENDER_OR_EXECUTE"))
                assertNull(panel.find("https://example.invalid/image"))
                assertEquals("读的是私有目录里的那一份", 1, (staged() - initialStaging).size)
                panel.waitFor("搬 2 段对话")
                panel.tap("Second title")
                panel.tap("搬 1 段对话")
                panel.waitFor("从 ChatGPT 或 Claude 搬对话")
                val deadline = System.nanoTime() + 8_000_000_000L
                while (staged() != initialStaging && System.nanoTime() < deadline) { panel.advance(2); Thread.sleep(10) }
                assertEquals(listOf("fixture"), imported)
                assertEquals("写完就删", initialStaging, staged())
                panel.advance(25)
                assertNull("搬完面板自己收起", panel.find("只搬文字，图片和附件不搬。已有的对话不会动。"))
                fixture.writeText("[{")
                panel.tap("从 ChatGPT 或 Claude 搬对话")
                panel.waitFor("文件是坏的，换一份再试。")
                panel.tap("关闭")
                assertEquals(initialStaging, staged())
                cancel = true
                panel.tap("从 ChatGPT 或 Claude 搬对话")
                assertEquals(3, launches)
                assertNull(panel.find("只搬文字，图片和附件不搬。已有的对话不会动。"))
            }) {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                    DeviceModeScreens.SettingsProviders {
                        DataBackupScreen(
                            context = LocalContext.current,
                            onBack = {}, onReviewDevice = { error("Unexpected review") },
                            onExport = { _, _ -> error("Unexpected backup export") },
                            onImport = { _, _ -> error("Unexpected backup restore") },
                            onImportChats = { preview, selected, progress ->
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    preview.applySelection(selected) { chat -> imported += chat.id; progress(imported.size); true }
                                }
                            },
                        )
                    }
                }
            }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            assertTrue(shot.ink > 300)
        } finally {
            fixture.delete()
        }
    }

    /** 只为留图：一份有十四段对话的导出，停在挑选列表上。 */
    @Test fun pickerListIsReadable() {
        val context = RuntimeEnvironment.getApplication()
        val titles = listOf("周末去哪玩", "旧电脑怎么清理", "帮我改一封请假邮件", "冰箱里还剩什么能做", "一个特别长的标题用来看它在一行里怎么收尾不会把右边的勾挤掉")
        val fixture = File(context.cacheDir, "external-list-synthetic.json").apply {
            writeText((1..14).joinToString(",", "[", "]") { i ->
                val messages = (1..i).joinToString(",") { """{"sender":"${if (it % 2 == 1) "human" else "assistant"}","text":"synthetic $it"}""" }
                """{"uuid":"chat-$i","name":"${titles[i % titles.size]}","updated_at":"2025-11-${10 + i}T08:00:00Z","chat_messages":[$messages]}"""
            })
        }
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(Uri.fromFile(fixture)))
                }
            }
        }
        try {
            for ((dark, scale) in listOf(false to 1f, true to 1f, false to 2f)) {
                val shot = DeviceModeScreens.capture("external-chat-list39-${if (dark) "dark" else "light"}-${scale.toInt()}",
                    deviceMode = false, dark = dark, fontScale = scale, act = { panel ->
                        panel.tap("从 ChatGPT 或 Claude 搬对话")
                        panel.waitFor("搬 14 段对话")
                        panel.tap("帮我改一封请假邮件")
                    }) {
                    CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                        DeviceModeScreens.SettingsProviders {
                            DataBackupScreen(context = LocalContext.current, onBack = {}, onReviewDevice = {},
                                onExport = { _, _ -> error("Unexpected") }, onImport = { _, _ -> error("Unexpected") },
                                onImportChats = { _, _, _ -> error("Unexpected") })
                        }
                    }
                }
                assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            }
        } finally {
            fixture.delete()
        }
    }
}
