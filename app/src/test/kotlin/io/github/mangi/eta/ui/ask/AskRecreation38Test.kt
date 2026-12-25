package io.github.mangi.eta.ui.ask

import android.app.Application
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.ViewModelProvider
import io.github.mangi.eta.data.datastore.SettingsDataStore
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Use the real PROCESS_TEXT Activity, without starting a model request or importing any external file. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w411dp-h840dp-mdpi")
class AskRecreation38Test {
    @Test fun unsentQuestionAndIdleSessionSurviveActivityRecreation() {
        SettingsDataStore.init(RuntimeEnvironment.getApplication())
        val intent = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
            .putExtra(Intent.EXTRA_PROCESS_TEXT, "这是一段验证用的文字。")
            .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        val host = Robolectric.buildActivity(AskActivity::class.java, intent).setup().visible()
        try {
            fun session() = ViewModelProvider(host.get())[AskSession::class.java]
            val original = session()
            val draft = "解释这段话的意思"
            assertNull(original.reply.value)
            assertTrue(editor(host.get()).config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(draft)))
            assertEquals(draft, editor(host.get()).config[SemanticsProperties.EditableText].text)
            assertNull(original.reply.value)
            host.recreate()
            assertSame("the actual AskSession is retained", original, session())
            assertEquals(draft, editor(host.get()).config[SemanticsProperties.EditableText].text)
            assertNull("restoring an unsent question must not start a model call", session().reply.value)
            assertFalse(session().opening || session().ready)
        } finally {
            host.pause().stop().destroy()
        }
    }

    private fun editor(activity: AskActivity): SemanticsNode {
        fun findRoot(view: View): ViewRootForTest? {
            if (view is ViewRootForTest) return view
            if (view is ViewGroup) for (index in 0 until view.childCount) {
                findRoot(view.getChildAt(index))?.let { return it }
            }
            return null
        }
        fun collect(node: SemanticsNode): Sequence<SemanticsNode> =
            sequenceOf(node) + node.children.asSequence().flatMap(::collect)
        repeat(40) {
            ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
            val root = findRoot(activity.window.decorView) ?: return@repeat
            root.measureAndLayoutForTest()
            val editable = collect(root.semanticsOwner.unmergedRootSemanticsNode).singleOrNull {
                it.config.contains(SemanticsActions.SetText) &&
                    it.config.getOrNull(SemanticsProperties.EditableText) != null
            }
            if (editable != null) return editable
        }
        error("AskCard editable field was not rendered")
    }
}
