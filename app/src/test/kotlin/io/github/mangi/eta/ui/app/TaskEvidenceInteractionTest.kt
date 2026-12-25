package io.github.mangi.eta.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import io.github.mangi.eta.ui.components.TaskCompletionCard
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.agent.runtime.RunPerformanceSummary
import io.github.mangi.eta.ui.model.AgentMessageUi
import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.app.ActivityOptionsCompat
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.view.PixelCopy
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.TaskEvidenceStore
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.TaskEvidenceContent
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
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
class TaskEvidenceInteractionTest {
    @Before fun prepare() = DeviceModeScreens.initEnvironment()

    private fun saveExample(run: String, name: String, body: String) {
        val store = TaskEvidenceStore.get(RuntimeEnvironment.getApplication())
        val result = JSONObject().put("tool", "write_file").put("environment", "android").put("ok", true).put("mode", "overwrite")
            .put("path", "/sdcard/Documents/$name").put("size_bytes", body.length).put("bytes_written", body.length)
        store.recordFile(run, store.generation(), AgentModelClient.ToolCall("example", "write_file",
            JSONObject().put("content", body).toString()), AgentModelClient.ToolResult(result.toString()))
    }

    @Test fun missingSnapshotIdentifiesItsFileAndOtherCardStillOpens() {
        val app = RuntimeEnvironment.getApplication()
        val store = TaskEvidenceStore.get(app)
        for ((style, dark, scale) in listOf(
            Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f), Triple("fallback", false, 1f),
        )) {
            val fallback = style == "fallback"
            val run = "missing-$style"
            val other = "available-$style"
            saveExample(run, "agenda.txt", "first attachment")
            saveExample(other, "notes.txt", "second attachment")
            val currentRun = androidx.compose.runtime.mutableStateOf(other)
            val shot = DeviceModeScreens.capture("evidence-missing-$style", dark, scale, deviceMode = false, act = { panel ->
                panel.click(panel.awaitNode("notes.txt"))
                panel.awaitNode("second attachment")
                currentRun.value = run
                val target = panel.awaitNode("agenda.txt")
                assertTrue(panel.nodes().none { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { label -> label.text == "second attachment" } })
                assertTrue(checkNotNull(store.list(run).documents.single().snapshot).delete())
                panel.click(target)
                val full = app.getString(R.string.completion_copy_unavailable, "agenda.txt")
                val short = app.getString(R.string.completion_copy_unreadable, "agenda.txt")
                panel.awaitNode(if (fallback) short else full)
                panel.awaitNode(if (fallback) app.getString(R.string.task_card_completed) else "整理会议议程")
                val generic = app.getString(R.string.task_evidence_unavailable_named, "agenda.txt")
                val duplicate = if (fallback) full else short
                assertTrue(panel.nodes().none { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == generic || it.text == duplicate }
                })
            }) {
                Box(Modifier.fillMaxSize().background(EtaTheme.colors.groupedPageBackground)) {
                    TaskCompletionCard(
                        RunPerformanceSummary(8000, 0, 1000, 0, 0, 0, 1, 0, 1, 0, 0, 0, 0, 0, 1, emptyList(),
                            outcome = RunPerformanceSummary.Outcome.SUCCESS),
                        AgentMessageUi(currentRun.value, when {
                            currentRun.value != run -> "记录会议要点"
                            fallback -> ""
                            else -> "整理会议议程"
                        }),
                        actionsEnabled = false, runId = currentRun.value,
                    )
                }
            }
            assertEquals(PixelCopy.SUCCESS, shot.result)
        }
    }

    @Test fun failedRunWithMissingCopyNeverAnnouncesTaskCompletion() {
        val app = RuntimeEnvironment.getApplication()
        val run = "failed-missing-copy"
        val store = TaskEvidenceStore.get(app)
        saveExample(run, "agenda.txt", "draft")
        val shot = DeviceModeScreens.capture("evidence-missing-failed", deviceMode = false, act = { panel ->
            val target = panel.awaitNode("agenda.txt")
            assertTrue(checkNotNull(store.list(run).documents.single().snapshot).delete())
            panel.click(target)
            panel.awaitNode(app.getString(R.string.task_evidence_unavailable_named, "agenda.txt"))
            val completed = app.getString(R.string.completion_copy_unavailable, "agenda.txt")
            assertTrue(panel.nodes().none { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == completed }
            })
        }) {
            TaskCompletionCard(
                RunPerformanceSummary(8000, 0, 1000, 0, 0, 0, 1, 0, 1, 0, 0, 0, 0, 0, 1, emptyList(),
                    outcome = RunPerformanceSummary.Outcome.FAILED),
                AgentMessageUi(run, "会议邀请未发出"), actionsEnabled = false, runId = run,
            )
        }
        assertEquals(PixelCopy.SUCCESS, shot.result)
    }

    @Test fun returningFromOriginalPickerIdentifiesTheRequestedFile() {
        val app = RuntimeEnvironment.getApplication()
        val store = TaskEvidenceStore.get(app)
        val run = "original-picker"
        saveExample(run, "agenda.txt", "draft")
        assertTrue(checkNotNull(store.list(run).documents.single().snapshot).delete())
        var request: Int? = null
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                    input: I, options: ActivityOptionsCompat?) {
                    request = requestCode
                }
            }
        }
        val open = app.getString(R.string.task_evidence_original, "agenda.txt")
        val hint = app.getString(R.string.task_evidence_select_named_original, "agenda.txt")
        DeviceModeScreens.capture("evidence-original-picker", deviceMode = false, act = { panel ->
            for (result in listOf(Activity.RESULT_CANCELED, Activity.RESULT_OK)) {
                request = null
                panel.click(panel.awaitNode(open))
                val data = if (result == Activity.RESULT_OK) Intent().setData(Uri.parse("content://fixture/wrong.txt")) else null
                assertTrue(owner.activityResultRegistry.dispatchResult(checkNotNull(request), result, data))
                panel.awaitNode(hint)
                panel.awaitNode(open)
            }
        }) {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                androidx.compose.foundation.layout.Column { TaskEvidenceContent(run, false) }
            }
        }
    }

    @Test fun tappingDocumentShowsItsPersistedText() {
        val body = "meeting document"
        saveExample("file-click", "agenda.txt", body)
        val shot = DeviceModeScreens.capture("evidence-file-open", deviceMode = false, act = { panel ->
            panel.click(panel.awaitNode("agenda.txt"))
            panel.awaitNode(body)
        }) { TaskEvidenceContent("file-click", false) }
        assertEquals(PixelCopy.SUCCESS, shot.result)
    }

    @Test fun tappingScreenshotDisplaysItsBitmap() {
        val context = RuntimeEnvironment.getApplication()
        val store = TaskEvidenceStore.get(context)
        val image = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        try { image.eraseColor(Color.rgb(31, 95, 83)); store.saveScreenshot("photo-click", store.generation(), image) }
        finally { image.recycle() }
        val title = context.getString(R.string.task_evidence_screenshot)
        val shot = DeviceModeScreens.capture("evidence-screenshot-open", deviceMode = false, act = { panel ->
            panel.click(panel.awaitNode(title))
            panel.awaitNode(title, image = true)
        }) { TaskEvidenceContent("photo-click", false) }
        assertEquals(PixelCopy.SUCCESS, shot.result)
    }

    @Test fun damagedScreenshotCanBeRetriedInTheSameDialog() {
        val context = RuntimeEnvironment.getApplication()
        val store = TaskEvidenceStore.get(context)
        val run = "retry-damaged-screenshot"
        val image = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        try { store.saveScreenshot(run, store.generation(), image) } finally { image.recycle() }
        val file = checkNotNull(store.list(run).screenshot)
        val good = file.readBytes()
        file.writeBytes(byteArrayOf(1, 2, 3))
        val title = context.getString(R.string.task_evidence_screenshot)
        val shot = DeviceModeScreens.capture("evidence-screenshot-retry", deviceMode = false, act = { panel ->
            panel.click(panel.awaitNode(title))
            panel.awaitNode(context.getString(R.string.task_evidence_screenshot_unreadable))
            file.writeBytes(good)
            panel.click(panel.awaitNode(context.getString(R.string.action_retry)))
            panel.awaitNode(title, image = true)
        }) { TaskEvidenceContent(run, false) }
        assertEquals(PixelCopy.SUCCESS, shot.result)
    }

    private fun Stage3TestPanel.awaitNode(label: String, image: Boolean = false): androidx.compose.ui.semantics.SemanticsNode {
        val end = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < end) {
            nodes().firstOrNull { node ->
                if (image) node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
                else node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
            }?.let { return it }
            advance(2)
        }
        error("Expected attachment was not displayed")
    }
}
