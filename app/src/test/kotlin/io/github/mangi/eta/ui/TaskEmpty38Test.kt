package io.github.mangi.eta.ui

import io.github.mangi.eta.testing.awaitFor
import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.CommonTasksStore
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.EtaAppOverlayHost
import io.github.mangi.eta.ui.screens.tasks.TasksScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w250dp-h714dp-mdpi")
class TaskEmpty38Test {
    @Test fun singleCreateOpensEditorAndScheduleRemainsAvailable() {
        DeviceModeScreens.initEnvironment()
        val app = RuntimeEnvironment.getApplication()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val store = CommonTasksStore(app, scope)
        try {
            DeviceModeScreens.capture("task-empty38-editor", deviceMode = false, act = { panel ->
                check(awaitFor(600, { !store.busy }) { panel.advance() })
                panel.advance(12)
                fun texts(id: Int) = panel.nodes().filter { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == app.getString(id) }
                }
                fun icons(id: Int) = panel.nodes().filter {
                    app.getString(id) in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                }
                assertEquals(1, texts(R.string.common_tasks_empty).size)
                assertTrue(icons(R.string.common_tasks_create).isEmpty())
                assertEquals(1, icons(R.string.route_scheduled_tasks).size)
                panel.capture("task-empty38-cover")
                panel.click(texts(R.string.common_tasks_create).single())
                panel.advance(30)
                assertTrue(texts(R.string.common_tasks_name).isNotEmpty())
            }) {
                EtaAppOverlayHost { TasksScreen(store, {}, {}, {}, initialTab = 2) }
            }.bitmap.recycle()
        } finally {
            scope.cancel()
        }
    }
}
