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

    @Test fun explicitPickerPreviewsOnlyMetadataAndRejectsMalformedFile() {
        val context = RuntimeEnvironment.getApplication()
        val fixture = File(context.cacheDir, "external-preview-synthetic.json").apply {
            writeText("""[{"uuid":"fixture","name":"Synthetic title","chat_messages":[
                {"sender":"human","text":"NEVER_RENDER_OR_EXECUTE"},
                {"sender":"assistant","content":[{"type":"image","url":"https://example.invalid/image"}]}
            ]}]""")
        }
        val initialStaging = context.cacheDir.listFiles().orEmpty()
            .filter { it.name.startsWith("external-chat-") }.map { it.name }.toSet()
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
                panel.tap("预览聊天记录")
                panel.waitFor("Synthetic title")
                panel.waitFor("共 1 段对话")
                assertNull(panel.find("NEVER_RENDER_OR_EXECUTE"))
                assertNull(panel.find("https://example.invalid/image"))
                assertEquals(initialStaging, context.cacheDir.listFiles().orEmpty()
                    .filter { it.name.startsWith("external-chat-") }.map { it.name }.toSet())
                panel.tap("关闭")
                fixture.writeText("[{")
                panel.tap("预览聊天记录")
                panel.waitFor("文件损坏或压缩包包含不安全条目。")
                panel.tap("关闭")
                assertEquals(initialStaging, context.cacheDir.listFiles().orEmpty()
                    .filter { it.name.startsWith("external-chat-") }.map { it.name }.toSet())
                cancel = true
                panel.tap("预览聊天记录")
                assertEquals(3, launches)
                assertNull(panel.find("仅供预览，不会导入、发送或执行内容，也不会加载图片和工具。"))
            }) {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                    DeviceModeScreens.SettingsProviders {
                        DataBackupScreen(
                            context = LocalContext.current,
                            onBack = {}, onReviewDevice = { error("Unexpected review") },
                            onExport = { _, _ -> error("Unexpected backup export") },
                            onImport = { _, _ -> error("Unexpected backup restore") },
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
}
