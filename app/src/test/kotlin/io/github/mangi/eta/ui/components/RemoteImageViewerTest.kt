package io.github.mangi.eta.ui.components

import io.github.mangi.eta.testing.awaitUntil
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** 电脑会话里点开图片：看图器向电脑取原图（`dsh-image:` 地址），取不到时说明原因，不是一片黑。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w411dp-h896dp-xhdpi")
class RemoteImageViewerTest {
    private lateinit var activity: ComponentActivity
    private lateinit var controller: org.robolectric.android.controller.ActivityController<ComponentActivity>
    private var panel: Stage3TestPanel? = null

    @Before
    fun setUp() {
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        activity = controller.get()
    }

    @After
    fun tearDown() {
        panel?.close()
        panel = null
        controller.pause().stop().destroy()
    }

    private fun open(loader: suspend (String) -> String?): Stage3TestPanel {
        var previewer: ChatImagePreviewer? = null
        panel = Stage3TestPanel(activity) {
            CompositionLocalProvider(LocalRemoteImageLoader provides loader) {
                ChatImagePreviewHost { previewer = LocalChatImagePreviewer.current }
            }
        }
        val p = panel!!
        p.advance(5)
        previewer!!.open(listOf("dsh-image:abc"))
        p.advance(60)
        return p
    }

    private fun hasText(p: Stage3TestPanel, text: String) = p.nodes().any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    @Test
    fun viewerFetchesTheDesktopImage() {
        val asked = mutableListOf<String>()
        val p = open { source -> asked += source; PNG_1PX }
        assertEquals(listOf("dsh-image:abc"), asked.distinct())
        assertEquals(false, hasText(p, activity.getString(R.string.chat_image_remote_failed)))
        assertNotNull(p.nodes().firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == activity.getString(R.string.action_save) } == true
        })
    }

    @Test
    fun toggleToolsKeepsTheImageOpenAndRestoresItsActions() {
        val p = open { PNG_1PX }
        fun toggle(label: Int) {
            val control = p.nodes().first { node ->
                node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == activity.getString(label)
            }
            p.click(control)
            p.advance(10)
        }
        toggle(R.string.image_hide_controls)
        assertEquals(false, hasText(p, activity.getString(R.string.action_save)))
        toggle(R.string.image_show_controls)
        assertEquals(true, hasText(p, activity.getString(R.string.action_save)))
    }

    @Test
    fun failedFetchExplainsInsteadOfShowingBlack() {
        val p = open { null }
        assertEquals(true, hasText(p, activity.getString(R.string.chat_image_remote_failed)))
    }

    @Test
    fun generatedImageMenuDeletesTheSelectedFileAndUndoPreservesIt() {
        val source = android.util.Base64.decode(PNG_1PX.substringAfter(','), android.util.Base64.DEFAULT)
        val store = io.github.mangi.eta.agent.imagegen.GeneratedImageStore
        val record = store.saveGeneratedImage(activity, source, "image/png", "Example", "Example", "local")
        val item = io.github.mangi.eta.agent.imagegen.GeneratedImageActivityPayload.GeneratedImageItem(record.id, record.filePath)
        val payload = io.github.mangi.eta.agent.imagegen.GeneratedImageActivityPayload(images = listOf(item))
        val message = io.github.mangi.eta.ui.model.ToolActivityMessageUi("picture", "image",
            io.github.mangi.eta.ui.model.ToolActivityStatusUi.Success, "", command = payload.encode())
        panel = Stage3TestPanel(activity) { ChatImagePreviewHost { GeneratedImageMessageCard(message) } }
        val p = panel!!
        fun waitFor(condition: () -> Boolean) {
            val end = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(8)
            awaitUntil(end, { condition() }) { p.advance(2) }
            org.junit.Assert.assertTrue(condition())
        }
        val more = activity.getString(R.string.action_more)
        fun moreButton() = p.nodes().firstOrNull { more in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
        waitFor { moreButton() != null }
        p.click(moreButton()!!)
        val delete = activity.getString(R.string.imagegen_gallery_delete_image_desc)
        waitFor { hasText(p, delete) }
        p.click(p.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == delete } })
        val pending = io.github.mangi.eta.ui.screens.imagegen.GalleryDeletion.pending
        waitFor { record.id in pending.value }
        val notice = requireNotNull(EtaToastCenter.current.value)
        assertEquals(activity.getString(R.string.eta_undo), notice.actionLabel)
        requireNotNull(notice.onAction).invoke()
        waitFor { record.id !in pending.value && moreButton() != null }
        assertEquals(record.id, store.findById(activity, record.id)?.id)
        org.junit.Assert.assertArrayEquals(source, java.io.File(record.filePath).readBytes())
    }

    private companion object {
        const val PNG_1PX = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
    }
}
