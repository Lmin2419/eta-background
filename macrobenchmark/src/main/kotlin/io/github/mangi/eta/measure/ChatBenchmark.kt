package io.github.mangi.eta.measure

import android.content.ComponentName
import android.content.Intent
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.MemoryUsageMetric
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val target = "io.github.mangi.etax.benchmark"
private const val waitMs = 15_000L

private fun prepareFixture() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val device = UiDevice.getInstance(instrumentation)
    val intent = Intent().setClassName(target, "io.github.mangi.eta.measure.ChatFixtureActivity")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    instrumentation.context.startActivity(intent)
    check(device.wait(Until.hasObject(By.text("500 fixture messages ready")), waitMs)) { "SEED_MISSING" }
    device.pressHome()
}

private fun MacrobenchmarkScope.openConversation() {
    val intent = Intent("io.github.mangi.eta.action.OPEN_CONVERSATION_ID").apply {
        component = ComponentName(target, "io.github.mangi.eta.ui.MainActivity")
        putExtra("io.github.mangi.eta.extra.CONVERSATION_ID", "benchmark-500")
    }
    startActivityAndWait(intent)
    check(device.wait(Until.hasObject(By.textContains("Benchmark message 499")), waitMs)) { "CHAT_MISSING" }
}

private fun MacrobenchmarkScope.scrollHistory() {
    val list = checkNotNull(device.wait(Until.findObject(By.scrollable(true)
        .hasDescendant(By.textContains("Benchmark message 499"))), waitMs))
    // UiObject2 reverses UP to a downward finger movement. The list extends under
    // both the title and the composer. A width-based top inset can hit the title.
    val bounds = list.visibleBounds
    val x = bounds.centerX()
    val y = bounds.top + bounds.height() / 3
    val bottom = bounds.bottom - bounds.height() / 4
    check(device.swipe(x, y, x, bottom, 12)) { "HISTORY_GESTURE_REJECTED" }
    val last = By.textContains("Benchmark message 499")
    check(device.wait(Until.gone(last), waitMs)) { "HISTORY_STILL_AT_END" }
    device.waitForIdle()
    check(!device.hasObject(last)) { "HISTORY_SNAPPED_BACK" }
    check(device.hasObject(By.textStartsWith("Benchmark message "))) { "HISTORY_LOST" }
}

@OptIn(ExperimentalMetricApi::class)
@RunWith(AndroidJUnit4::class)
class ChatBenchmark {
    private val mode = if (InstrumentationRegistry.getArguments().getString("profile") == "none")
        CompilationMode.None() else CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require)
    @get:Rule val benchmark = MacrobenchmarkRule()
    @Before fun seed() = prepareFixture()

    @Test fun coldStartup() = benchmark.measureRepeated(
        packageName = target, compilationMode = mode, metrics = listOf(StartupTimingMetric()), iterations = 5,
        startupMode = StartupMode.COLD, setupBlock = { pressHome() },
    ) { startActivityAndWait() }

    @Test fun openLongConversation() = benchmark.measureRepeated(
        packageName = target, compilationMode = mode, metrics = listOf(StartupTimingMetric(), FrameTimingMetric()), iterations = 5,
        startupMode = StartupMode.COLD, setupBlock = { pressHome() },
    ) { openConversation() }

    @Test fun scrollLongConversation() = benchmark.measureRepeated(
        packageName = target, compilationMode = mode, metrics = listOf(FrameTimingMetric(), MemoryUsageMetric(MemoryUsageMetric.Mode.Max)), iterations = 5,
        setupBlock = { killProcess(); openConversation() },
    ) { scrollHistory() }
}

@RunWith(AndroidJUnit4::class)
class ChatBaselineProfile {
    @get:Rule val profile = BaselineProfileRule()
    @Before fun seed() = prepareFixture()

    @Test fun startupAndHistory() = profile.collect(packageName = target) {
        pressHome()
        startActivityAndWait()
        openConversation()
        scrollHistory()
        // A deep-linked conversation uses the chat toolbar. Only the hub has the drawer
        // and task tab. Exercise the actual back affordance before looking for either.
        fun open(label: String, reason: String) {
            checkNotNull(device.wait(Until.findObject(By.desc(label)), waitMs)) { reason }.click()
            device.waitForIdle()
        }
        open("Back", "CHAT_BACK_MISSING")
        // The hub is composed underneath the exiting chat. An early click on its menu
        // button is delivered to the outgoing toolbar even though the node exists.
        check(device.wait(Until.gone(By.desc("Back")), waitMs)) { "CHAT_TOOLBAR_STILL_VISIBLE" }
        check(device.wait(Until.gone(By.textStartsWith("Benchmark message ")), waitMs)) { "CHAT_STILL_VISIBLE" }
        check(device.wait(Until.hasObject(By.desc("Tasks")), waitMs)) { "HUB_NOT_READY" }
        device.waitForIdle()
        // A wide workspace displays a permanent Settings link beside the hub. Remember
        // exactly those nodes so the route title cannot be mistaken for the link on exit.
        fun settingsBounds() = device.findObjects(By.text("Settings")).map { it.visibleBounds }
        val hubLinks = settingsBounds()
        val model = By.textContains("Default Model")
        check(!device.hasObject(model)) { "SETTINGS_VISIBLE_BEFORE_OPEN" }
        open("Open sidebar", "DRAWER_MISSING")
        check(device.wait(Until.hasObject(By.desc("Close sidebar")), waitMs)) { "DRAWER_NOT_OPEN" }
        device.waitForIdle()
        open("Settings", "SETTINGS_MISSING")
        check(device.wait(Until.hasObject(By.text("Settings")), waitMs)) { "SETTINGS_NOT_OPEN" }
        check(device.wait(Until.hasObject(model), waitMs)) { "SETTINGS_BODY_MISSING" }
        // Wait until the outgoing drawer is gone. The entering page title can already
        // be visible while the drawer is still handling system back.
        check(device.wait(Until.gone(By.desc("Close sidebar")), waitMs)) { "DRAWER_STILL_OPEN" }
        device.waitForIdle()
        check(settingsBounds().any { it !in hubLinks }) { "SETTINGS_TITLE_MISSING" }
        open("Back", "SETTINGS_BACK_MISSING")
        check(device.wait(Until.gone(By.desc("Back")), waitMs)) { "SETTINGS_BACK_STILL_VISIBLE" }
        check(device.wait(Until.gone(model), waitMs)) { "SETTINGS_BODY_STILL_VISIBLE" }
        if (hubLinks.isEmpty()) {
            check(device.wait(Until.gone(By.text("Settings")), waitMs)) { "SETTINGS_STILL_VISIBLE" }
        }
        check(device.wait(Until.hasObject(By.desc("Open sidebar")), waitMs)) { "HUB_NOT_RESTORED" }
        device.waitForIdle()
        check(settingsBounds() == hubLinks) { "SETTINGS_TITLE_OR_LINK_MISMATCH" }
        open("Tasks", "TASKS_MISSING")
        check(device.wait(Until.hasObject(By.desc("Scheduled Tasks")), waitMs)) { "TASKS_NOT_OPEN" }
        device.waitForIdle()

        // The isolated, signature-only fixture requires the instrumentation identity.
        fun openFixture(name: String) {
            val intent = Intent().setClassName(target, "io.github.mangi.eta.measure.ChatFixtureActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra("fixture", name)
            InstrumentationRegistry.getInstrumentation().context.startActivity(intent)
        }
        openFixture("desktop")
        check(device.wait(Until.hasObject(By.textContains("Desktop fixture message")), waitMs)) { "DESKTOP_CHAT_MISSING" }
        device.waitForIdle()
        checkNotNull(device.wait(Until.findObject(By.text("Desktop fixture")), waitMs)) { "DESKTOP_TITLE_MISSING" }.click()
        val sheet = By.text("Session settings")
        check(device.wait(Until.hasObject(sheet), waitMs)) { "SESSION_SHEET_MISSING" }
        device.waitForIdle()
        device.pressBack()
        check(device.wait(Until.gone(sheet), waitMs)) { "SESSION_SHEET_STILL_OPEN" }

        // Both fixtures use the same Activity. Wait for Back to restore the desktop
        // before replacing the task, and distinguish a stale scene from a missing button.
        val desktop = By.textContains("Desktop fixture message")
        check(device.wait(Until.hasObject(desktop), waitMs)) { "DESKTOP_NOT_RESTORED" }
        device.waitForIdle()
        openFixture("island")
        check(device.wait(Until.gone(desktop), waitMs)) { "DESKTOP_STILL_VISIBLE" }

        // Match the actual Compose button, not a host label or a synthetic tap point.
        val button = By.res("desktop_task_capsule").clickable(true)
        val island = By.res("desktop_task_capsule").clickable(true).descContains("Benchmark island")
        val card = By.text("Open this session")
        check(device.wait(Until.hasObject(button), waitMs)) { "ISLAND_MISSING" }
        device.waitForIdle()
        check(!device.hasObject(card)) { "ISLAND_ALREADY_OPEN" }
        checkNotNull(device.wait(Until.findObject(island), waitMs)) { "ISLAND_LABEL_MISSING" }.click()
        check(device.wait(Until.hasObject(card), waitMs)) { "ISLAND_NOT_OPEN" }
        device.waitForIdle()
        val header = By.text("Benchmark island")
        checkNotNull(device.wait(Until.findObject(header), waitMs)) { "ISLAND_HEADER_MISSING" }.click()
        check(device.wait(Until.gone(card), waitMs)) { "ISLAND_STILL_OPEN" }
        check(device.wait(Until.gone(header), waitMs)) { "ISLAND_HEADER_STILL_VISIBLE" }
        device.waitForIdle()
        check(device.hasObject(island)) { "ISLAND_LOST" }
    }
}
