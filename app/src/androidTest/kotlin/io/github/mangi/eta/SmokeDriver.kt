package io.github.mangi.eta

import android.app.*
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.device.ShellGrants
import io.github.mangi.eta.agent.device.adb.AdbGrantRunner
import io.github.mangi.eta.ui.navigation.*
import io.github.mangi.eta.ui.app.hub.Onboarding
import androidx.compose.runtime.key
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.view.WindowInsets
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import android.graphics.Color
import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.mangi.eta.agent.runtime.TaskPreviewActivity
import io.github.mangi.eta.ui.MainActivity
import io.github.mangi.eta.ui.screens.browser.AgentBrowserActivity
import io.github.mangi.eta.ui.app.*
import io.github.mangi.eta.agent.overlay.*
import io.github.mangi.eta.data.model.AppearanceSettings
import java.io.File

/** Installed only on a blank Actions emulator. Images contain synthetic tasks only. */
class SmokeDriver : Instrumentation() {
    private lateinit var args: Bundle
    override fun onCreate(arguments: Bundle) {
        super.onCreate(arguments)
        args = arguments
        start()
    }
    @Volatile private lateinit var host: MainActivity
    @Volatile private var browser: AgentBrowserActivity? = null
    @Volatile private var preview: TaskPreviewActivity? = null
    override fun callActivityOnDestroy(activity: Activity) {
        super.callActivityOnDestroy(activity)
        if (activity === preview) preview = null
        if (browser === activity) browser = null
    }

    private fun waitBrowser(visible: Boolean) {
        val until = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < until) {
            waitForIdleSync()
            val active = browser
            if (visible && active?.hasWindowFocus() == true) return
            if (!visible && active == null && host.hasWindowFocus()) return
            SystemClock.sleep(50)
        }
        sendStatus(1, Bundle().apply {
            putString("browserTimeout", "expectedOpen=$visible browserAlive=" + (browser != null) +
                " hostFocused=" + host.hasWindowFocus() + " hostDestroyed=" + host.isDestroyed)
        })
        error("Browser activity did not change state")
    }

    private fun closeBrowser() {
        waitBrowser(true)
        // Focus may be in WebView/IME. Dispatch to the exact resumed Activity being measured.
        val target = checkNotNull(browser)
        runOnMainSync {
            check(target.hasWindowFocus() && !target.isFinishing)
            target.onBackPressedDispatcher.onBackPressed()
        }
        waitBrowser(false)
        check(target.isDestroyed)
    }

    override fun callActivityOnResume(activity: Activity) {
        super.callActivityOnResume(activity)
        if (activity is TaskPreviewActivity) preview = activity
        if (activity is MainActivity) host = activity
        if (activity is AgentBrowserActivity) browser = activity
    }
    private fun resumePageHost() {
        waitForIdleSync()
        if (host.isDestroyed || host.isFinishing || !host.lifecycle.currentState
                .isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            host = startActivitySync(Intent(targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
            waitForIdleSync()
        }
        check(!host.isDestroyed && !host.isFinishing)
    }

    private fun awaitScaledHost(old: MainActivity) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            waitForIdleSync()
            val current = host
            if (current !== old && !current.isDestroyed && !current.isFinishing &&
                current.resources.configuration.fontScale == 2f) return
            SystemClock.sleep(50)
        }
        error("Expected resumed activity at 200%")
    }
    override fun onStart() {
        try {
            check(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
            val suite = checkNotNull(args.getString("suite"))
            if (suite == "power-audio") {
                powerAudio42()
                finish(Activity.RESULT_OK, Bundle().apply { putString("result", "OK") })
                return
            }
            if (suite == "lossTool" || suite == "lossText") {
                // The synthetic writer has no registered run. A parallel MainActivity startup
                // would consume the checkpoint before the shell could interrupt this process.
                // Only the subsequent real relaunch should start recovery.
                waitForIdleSync()
                recoverySmoke(targetContext.applicationContext as Application, suite)
                error("Checkpoint writer returned before process loss")
            }
            if (suite in listOf("manual", "pages", "vivo", "wake-ui", "accessibility", "accessops", "exam39", "stress", "leak39", "endurance39")) {
                // Set the fixture before MainActivity can start the first-run route.
                // No permission grant. Use the state after the user declined notifications
                // so the terminal probe measures the terminal, not PermissionController.
                check(targetContext.getSharedPreferences("eta_hub", 0).edit()
                    .putBoolean(Onboarding.PREF_SEEN, true).commit())
                check(targetContext.getSharedPreferences("eta_execution_notifications", 0).edit()
                    .putBoolean("requested", true).commit())
            }
            // MainActivity owns the conversation index. Replacing its Compose content
            // reuses that ViewModel, so persist the fixtures before the first load.
            if (suite in listOf("pages", "stress", "leak39")) {
                val app = targetContext.applicationContext as Application
                seedConversations(app)
                kotlinx.coroutines.runBlocking {
                    check(AgentConversationStore.loadAllMessages(app, "crawl-a").size == 4)
                    check(AgentConversationStore.loadAllMessages(app, "crawl-b").size == 1)
                }
            }
            host = startActivitySync(Intent(targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
            when (suite) {
                "retirement42" -> {
                    check(BuildConfig.DEBUG)
                    val prefs = targetContext.getSharedPreferences("eta_agent_preferences", 0)
                    val until = SystemClock.uptimeMillis() + 15000L
                    while (!prefs.getBoolean("legacy_debug_cleanup_v1", false) && SystemClock.uptimeMillis() < until) {
                        SystemClock.sleep(100)
                    }
                    // Normal app startup has to perform the migration.
                    check(prefs.getBoolean("legacy_debug_cleanup_v1", false))
                    check(!prefs.contains("harmony_link_endpoint") && !prefs.contains("harmony_link_via_desktop"))
                    check(!targetContext.noBackupFilesDir.resolve("hdc").exists())
                    check(prefs.getBoolean("builtin_adb_paired", false))
                    check(prefs.getString("phone_system", null) == "harmony")
                    islandUpgrade42(host)
                    check(targetContext.noBackupFilesDir.resolve("adb/adbkey.bin").readText() == "fixture-adb/adbkey.bin")
                }
                "overlay" -> overlay()
                "manual" -> manualPreview()
                "pages" -> pages()
                "vivo", "wake-ui" -> vivo42()
                "wireless" -> wireless42()
                "accessibility" -> accessibility42()
                "accessops" -> accessibility42(operations = true)
                "exam39" -> accessibility42(exam = true)
                "stress" -> stress()
                "leak39" -> stressMemory39()
                "endurance39" -> endurance39()
                "seed", "verify" -> upgrade(suite == "seed")
                "lossVerify" -> recoverySmoke(host.application, suite)
                else -> error("unknown suite")
            }
            if (suite == "pages") {
                val pdf = io.github.mangi.eta.agent.document.documentSmoke38(targetContext)
                sendStatus(1, Bundle().apply { putString("document", pdf) })
                resumePageHost()
                artifactPageSmoke(driver, host, { rotateProbe(it) }, ::snap)
                val returnedBy = SystemClock.uptimeMillis() + 10_000
                while (!host.hasWindowFocus() && SystemClock.uptimeMillis() < returnedBy) SystemClock.sleep(80)
                check(host.hasWindowFocus())
                sendStatus(1, Bundle().apply { putString("localWeb", "script,dialog-cancel,header,rotation,return") })
            }
            finish(Activity.RESULT_OK, Bundle().apply { putString("result","OK") })
        } catch (e: Throwable) {
            finish(Activity.RESULT_CANCELED, Bundle().apply {
                putString("failure", e.javaClass.simpleName)
                val frames = e.stackTrace.filter { it.className.startsWith("io.github.mangi.eta.") }
                putString("frames", frames.take(4).joinToString { it.fileName.orEmpty() + ":" + it.lineNumber })
            })
        }
    }
    // Instrumentation otherwise disables the accessibility overlay we are testing.
    private val driver by lazy { getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES) }
    private fun snap(label: String) {
        val bitmap = checkNotNull(driver.takeScreenshot())
        File(targetContext.filesDir, "$label.png").outputStream().use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))
        }
        bitmap.recycle()
        driver.executeShellCommand("dumpsys window windows").let {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().useLines { lines ->
                File(targetContext.filesDir, "$label.txt").writeText(lines.filter { l ->
                    l.contains("mFrame=") || l.contains(" mWindowFrames=") || l.contains("Frames: parent=")
                }.joinToString("\n"))
            }
        }
    }
    private fun rotateProbe(rotation: Int) {
        // Android 11 lacks the newer wm user-rotation spelling. Ask the framework
        // directly and wait for the actual display, not just shell command exit.
        if (android.os.Build.VERSION.SDK_INT == 30) {
            check(driver.setRotation(rotation))
            val end = SystemClock.uptimeMillis() + 10_000
            while (host.display?.rotation != rotation && SystemClock.uptimeMillis() < end) {
                SystemClock.sleep(80)
            }
            check(host.display?.rotation == rotation)
        } else command("wm user-rotation lock $rotation")
    }

    private fun command(cmd: String) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(driver.executeShellCommand(cmd)).use { it.readBytes() }
    }
    private fun seedConversations(app: Application = host.application) {
        val a = io.github.mangi.eta.ui.model.AgentChatHomeUiState(messages = listOf(
            io.github.mangi.eta.ui.model.UserMessageUi("u1", "帮我查一下明天的天气"),
            io.github.mangi.eta.ui.model.AgentMessageUi("a1", "明天多云转晴，最高 18 度。\n\n- 早上带件外套\n- 下午适合出门"),
            io.github.mangi.eta.ui.model.UserMessageUi("u2", "再写一段 Kotlin 示例"),
            io.github.mangi.eta.ui.model.AgentMessageUi("a2", "```kotlin\nfun main() = println(\"hi\")\n```"),
        ), input = "", isStreaming = false, thinkingEnabled = false)
        val b = a.copy(messages = listOf(io.github.mangi.eta.ui.model.UserMessageUi("b1", "旅行行程规划")))
        kotlinx.coroutines.runBlocking {
            AgentConversationStore.save(app, "crawl-a", mapOf("crawl-a" to a, "crawl-b" to b),
                mapOf("crawl-a" to "明天的天气", "crawl-b" to "旅行行程"), mapOf("crawl-a" to 2L, "crawl-b" to 1L))
        }
    }

    private fun upgrade(seed: Boolean) {
        val app = host.application
        // Binding context only: no importing, replacing, or reseeding on the new app.
        io.github.mangi.eta.data.repository.CharacterRepository.initialize(app)
        io.github.mangi.eta.data.repository.ScheduledTaskRepository.init(app)
        io.github.mangi.eta.data.repository.ProviderRepository.init(app)
        val settings = app.getSharedPreferences("eta_hub",0)
        if (seed) {
            seedConversations()
            check(settings.edit().putBoolean(Onboarding.PREF_SEEN,true).commit())
        }
        kotlinx.coroutines.runBlocking {
            if (seed) {
                io.github.mangi.eta.data.repository.CharacterRepository.create(
                    io.github.mangi.eta.agent.roleplay.CharacterCardCodec.create("Offline36"))
                io.github.mangi.eta.data.repository.ScheduledTaskRepository.saveTask(
                    io.github.mangi.eta.data.model.ScheduledTask("upgrade","Offline36","Demo",enabled=false))
                io.github.mangi.eta.data.repository.ProviderRepository.ensureBuiltInsMerged()
                val ids = io.github.mangi.eta.data.repository.ProviderRepository.allProviders().map { it.id }.toSet()
                check(ids.isNotEmpty() && settings.edit().putStringSet("smokeIds",ids).commit())
            }
            check(settings.getBoolean(Onboarding.PREF_SEEN,false))
            check(io.github.mangi.eta.data.repository.CharacterRepository.list().any { it.card.name == "Offline36" })
            check(io.github.mangi.eta.data.repository.ScheduledTaskRepository.getTask("upgrade")?.enabled == false)
            check(settings.getBoolean(Onboarding.PREF_SEEN, false))
            val before = checkNotNull(settings.getStringSet("smokeIds",null))
            check(io.github.mangi.eta.data.repository.ProviderRepository.allProviders().map { it.id }.containsAll(before))
            check(AgentConversationStore.loadAllMessages(app,"crawl-a").size == 4)
            check(AgentConversationStore.loadAllMessages(app,"crawl-b").size == 1)
        }
    }
    /** Real task parked by run.py. Click the same two enabled controls TalkBack sees. */
    private fun manualPreview() {
        fun click(tag: String) {
            fun activate(node: SemanticsNode): Boolean {
                if (node.config.getOrNull(SemanticsProperties.TestTag) != tag) return node.children.any(::activate)
                if (node.config.contains(SemanticsProperties.Disabled) || node.boundsInRoot.isEmpty) return false
                return node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true
            }
            fun visit(view: View): Boolean {
                if (!view.isShown || view.alpha == 0f) return false
                if (view is ViewRootForTest) return activate(view.semanticsOwner.unmergedRootSemanticsNode)
                return view is ViewGroup && (0 until view.childCount).any { visit(view.getChildAt(it)) }
            }
            val until = SystemClock.uptimeMillis() + 20_000L
            var tapped = false
            while (!tapped && SystemClock.uptimeMillis() < until) {
                runOnMainSync { tapped = preview?.window?.peekDecorView()?.let(::visit) == true }
                if (!tapped) SystemClock.sleep(80)
            }
            sendStatus(1, Bundle().apply { putString("manual", "$tag tapped=$tapped") })
            check(tapped)
        }
        runOnMainSync {
            host.startActivity(Intent(host, TaskPreviewActivity::class.java)
                .putExtra("run_id", "eta-smoke")
                .putExtra("package", "io.github.mangi.etax.smoke"))
        }
        click("preview_primary")
        click("preview_foreground")
        val until = SystemClock.uptimeMillis() + 12_000L
        while (preview != null && SystemClock.uptimeMillis() < until) SystemClock.sleep(80)
        check(preview == null)
    }

    // Real secure, non-focusable window. Do not require a live model, engine or a user's task.
    private fun exercisePreview(step: Int, onClosed: ((Activity, View) -> Unit)? = null) {
        // Use the resumed host as caller. A separate task with empty affinity may return to
        // the launcher on finish, masking whether this particular window was actually removed.
        runOnMainSync {
            check(preview == null && host.hasWindowFocus())
            host.startActivity(Intent(host, TaskPreviewActivity::class.java)
                .putExtra("run_id", "synthetic-$step")
                .putExtra("package", targetContext.packageName))
        }
        val opening = SystemClock.uptimeMillis() + 10_000
        var attached = false
        // Waiting for a globally idle queue has no timeout. A continuously
        // animating preview can starve IdleHandler long past this deadline.
        while (!attached && SystemClock.uptimeMillis() < opening) {
            runOnMainSync {
                attached = preview?.window?.peekDecorView()?.let { it.isAttachedToWindow && it.isLaidOut } == true
            }
            if (!attached) SystemClock.sleep(50)
        }
        check(attached) { "preview did not lay out" }
        val target = checkNotNull(preview)
        runOnMainSync {
            check(preview === target && !target.isFinishing)
            check(target.window.decorView.isAttachedToWindow)
            check(target.window.attributes.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
            target.finish()
        }
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            var released = false
            runOnMainSync {
                released = preview == null && target.isDestroyed && !target.window.decorView.isAttachedToWindow &&
                    host.hasWindowFocus()
            }
            if (released) break
            SystemClock.sleep(50)
        }
        runOnMainSync {
            val detached = !target.window.decorView.isAttachedToWindow
            sendStatus(1, Bundle().apply {
                putString("previewClosed", "round=$step released=${preview == null} destroyed=${target.isDestroyed} detached=$detached hostFocused=${host.hasWindowFocus()}")
            })
            check(preview == null && target.isDestroyed && detached && host.hasWindowFocus())
            onClosed?.invoke(target, target.window.decorView)
        }
    }

    private fun stress() {
        val app = host.application
        io.github.mangi.eta.data.repository.CharacterRepository.initialize(app)
        io.github.mangi.eta.data.repository.McpServerRepository.init(app)
        io.github.mangi.eta.data.repository.ScheduledTaskRepository.init(app)
        io.github.mangi.eta.data.repository.ProviderRepository.init(app)
        fun sample(name: String): Int {
            var result = -1
            var types = ""
            runOnMainSync {
                val windows = android.view.inspector.WindowInspector.getGlobalWindowViews()
                    .filter { it.isAttachedToWindow }
                result = windows.size
                types = windows.groupingBy {
                    val type = (it.layoutParams as? WindowManager.LayoutParams)?.type
                    // Never record titles, navigation data or URLs. Associate the root with
                    // its actual Activity, including instances other than the current one.
                    val owner = generateSequence(it.context) { context ->
                        (context as? android.content.ContextWrapper)?.baseContext
                    }.take(12).filterIsInstance<Activity>().firstOrNull()
                    val kind = when (owner) {
                        is AgentBrowserActivity -> "browser"
                        is TaskPreviewActivity -> "preview"
                        is MainActivity -> "host"
                        else -> "other"
                    }
                    it.javaClass.simpleName + "@" + type + "-" + kind
                }.eachCount().toString()
            }
            val stats = android.os.Debug.MemoryInfo()
            android.os.Debug.getMemoryInfo(stats)
            File(targetContext.filesDir, "retained.txt").appendText("$name windows=$result pssKb="+stats.totalPss+" native="+android.os.Debug.getNativeHeapAllocatedSize()+" $types\n")
            return result
        }
        runOnMainSync { host.setContent { } }
        waitForIdleSync()
        SystemClock.sleep(1000)
        fun heap(label: String) {
            // Analyze only aggregate counts here. A raw heap never leaves the sandbox.
            val dump = File.createTempFile("synthetic-", ".hprof", targetContext.cacheDir)
            try {
                android.os.Debug.dumpHprofData(dump.absolutePath)
                check(dump.length() > 0)
                val runtime = Runtime.getRuntime()
                val used = runtime.totalMemory() - runtime.freeMemory()
                File(targetContext.filesDir, "retained.txt").appendText(
                    "$label hprofBytes=" + dump.length() + " usedBytes=$used\n")
            } finally {
                check(dump.delete() || !dump.exists())
            }
        }
        heap("before")
        val before = sample("before")
        repeat(30) { step ->
            for (route in listOf(AppRoute.Home, AppRoute.Browser(), AppRoute.Terminal)) {
                if (route is AppRoute.Browser) {
                    // The app opens a native Activity directly. The restored-route bridge
                    // immediately removes itself from the back stack and cannot be reused
                    // as the trigger for 30 consecutive launches from a retained host.
                    check(browser == null && host.hasWindowFocus())
                    runOnMainSync {
                        host.startActivity(AgentBrowserActivity.createIntent(host, route.sessionKey))
                    }
                    waitBrowser(true)
                    val opened = checkNotNull(browser)
                    runOnMainSync { check(opened.window.decorView.isAttachedToWindow) }
                    check(sample("round=$step browser-open") > before)
                    closeBrowser()
                    runOnMainSync { check(!opened.window.decorView.isAttachedToWindow) }
                } else {
                    runOnMainSync {
                        host.setContent { key(step, route) {
                            AgentAppTheme(AppearanceSettings(),true) {
                                AgentAppRoot(initialRoute = route, requestedConversationId = if (route == AppRoute.Home) "crawl-a" else null)
                            }
                        } }
                    }
                    waitForIdleSync()
                    SystemClock.sleep(800)
                }
                runOnMainSync { host.setContent { } }
                waitForIdleSync()
                SystemClock.sleep(150)
                sample("round=$step " + route.javaClass.simpleName)
            }
            exercisePreview(step)
            sample("round=$step Preview")
        }
        SystemClock.sleep(1000)
        heap("after")
        check(sample("after") == before)
        check(browser == null)
        check(host.hasWindowFocus())
    }

    /** Separate instrumentation suite: do not consume the legacy stress/Monkey budget. */
    private fun stressMemory39() {
        val samples = File(targetContext.filesDir, "leak39.jsonl")
        samples.writeText("") // never report a prior run if initialization fails
        val selectedScene = checkNotNull(args.getString("leakScene"))
        check(selectedScene in listOf("browser", "preview", "conversation", "image", "assistant")) { "unknown leak39 scene" }
        val app = host.application
        io.github.mangi.eta.data.repository.CharacterRepository.initialize(app)
        io.github.mangi.eta.data.repository.McpServerRepository.init(app)
        io.github.mangi.eta.data.repository.ScheduledTaskRepository.init(app)
        io.github.mangi.eta.data.repository.ProviderRepository.init(app)
        runOnMainSync { host.setContent { } }
        waitForIdleSync()
        SystemClock.sleep(1000)
        fun attachedWindows(): Int {
            var count = -1
            runOnMainSync {
                count = android.view.inspector.WindowInspector.getGlobalWindowViews().count { it.isAttachedToWindow }
            }
            return count
        }
        val expectedWindows = attachedWindows()
        check(expectedWindows > 0 && host.hasWindowFocus() && browser == null && preview == null)
        fun assertClosed() {
            waitForIdleSync()
            check(browser == null && preview == null && host.hasWindowFocus())
            check(attachedWindows() == expectedWindows) { "leak39 attached windows did not return to baseline" }
        }
        // Weak references are observations, never strong references to a retired tree.
        // Their survival identifies a retention candidate but not its reference chain.
        fun measureScene(scene: String, retireObservable: Boolean, action: (Int, (Activity, View) -> Unit) -> Unit) {
            val oldActivities = mutableListOf<java.lang.ref.WeakReference<Activity>>()
            val oldViews = mutableListOf<java.lang.ref.WeakReference<View>>()
            val retired: (Activity, View) -> Unit = { activity, view ->
                oldActivities += java.lang.ref.WeakReference(activity)
                oldViews += java.lang.ref.WeakReference(view)
            }
            fun snapshot(round: Int) {
                assertClosed()
                // Request full collection and finalization only in this disposable stress
                // driver. Android may still retain some objects; do not zero the counters.
                Runtime.getRuntime().gc()
                System.runFinalization()
                Runtime.getRuntime().gc()
                SystemClock.sleep(150)
                waitForIdleSync()
                assertClosed()
                val runtime = Runtime.getRuntime()
                val memory = android.os.Debug.MemoryInfo()
                android.os.Debug.getMemoryInfo(memory)
                val row = org.json.JSONObject()
                    .put("schema", 1).put("scene", scene).put("round", round).put("gc_requested", true)
                    .put("java_used_bytes", runtime.totalMemory() - runtime.freeMemory())
                    .put("native_alloc_bytes", android.os.Debug.getNativeHeapAllocatedSize())
                    .put("pss_kib", memory.totalPss).put("attached_windows", attachedWindows())
                    .put("retired_activity_alive", if (retireObservable) oldActivities.count { it.get() != null } else org.json.JSONObject.NULL)
                    .put("retired_view_alive", if (retireObservable) oldViews.count { it.get() != null } else org.json.JSONObject.NULL)
                samples.appendText(row.toString() + "\n")
                sendStatus(1, Bundle().apply { putString("leak39", row.toString()) })
                // The harness itself must not accumulate already-cleared reference wrappers.
                oldActivities.removeAll { it.get() == null }
                oldViews.removeAll { it.get() == null }
            }
            // Separate 10 warm-up rounds from the 60 measured rounds; don't silently
            // count the old 30-round smoke or a partially opened scene as warm-up.
            repeat(10) { index -> action(index, retired); assertClosed() }
            snapshot(0)
            repeat(60) { index ->
                action(index + 10, retired)
                assertClosed()
                if ((index + 1) % 10 == 0) snapshot(index + 1)
            }
        }
        if (selectedScene == "browser") measureScene("browser", true) { _, retired ->
            val route = AppRoute.Browser()
            check(browser == null && host.hasWindowFocus())
            runOnMainSync { host.startActivity(AgentBrowserActivity.createIntent(host, route.sessionKey)) }
            waitBrowser(true)
            val opened = checkNotNull(browser)
            val decor = opened.window.decorView
            runOnMainSync { check(decor.isAttachedToWindow) }
            check(attachedWindows() > expectedWindows)
            closeBrowser()
            runOnMainSync {
                check(!decor.isAttachedToWindow && opened.isDestroyed)
                retired(opened, decor)
            }
        }
        if (selectedScene == "preview") measureScene("preview", true) { step, retired ->
            exercisePreview(step + 100, retired)
        }
        // Both surfaces below run only the app's production Compose components with synthetic
        // local content, not the assistant service, microphone, network or permission flows.
        fun awaitFixture(label: String, condition: () -> Boolean) {
            val deadline = SystemClock.uptimeMillis() + 12_000
            while (SystemClock.uptimeMillis() < deadline) {
                waitForIdleSync()
                var ready = false
                runOnMainSync { ready = condition() }
                if (ready) return
                SystemClock.sleep(80)
            }
            error("leak39 fixture did not settle: $label")
        }
        if (selectedScene == "image") {
            var viewer: io.github.mangi.eta.ui.components.ChatImagePreviewer? = null
            runOnMainSync {
                host.setContent {
                    AgentAppTheme(AppearanceSettings(), true) {
                        io.github.mangi.eta.ui.components.ChatImagePreviewHost {
                            viewer = io.github.mangi.eta.ui.components.LocalChatImagePreviewer.current
                        }
                    }
                }
            }
            awaitFixture("image host") { viewer != null }
            val imageLabel = host.getString(R.string.chat_image_attachment)
            measureScene("image", false) { step, _ ->
                // A distinct generated local 512px image per round exercises actual bitmap
                // decoding and LRU churn. No URL, real attachment, save/share or file access.
                val bitmap = android.graphics.Bitmap.createBitmap(512, 512, android.graphics.Bitmap.Config.ARGB_8888)
                val bytes = java.io.ByteArrayOutputStream()
                try {
                    bitmap.eraseColor(Color.rgb(step, 70, 180))
                    check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bytes))
                } finally {
                    bitmap.recycle()
                }
                val source = "data:image/png;base64," +
                    android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP)
                runOnMainSync {
                    val imageViewer = checkNotNull(viewer)
                    check(imageViewer.request == null)
                    imageViewer.open(listOf(source))
                }
                // Canvas content description exists only once the real bitmap has decoded.
                awaitFixture("image rendered") {
                    viewer?.targetOpen == true && foregroundContains(imageLabel) &&
                        foregroundContains(host.getString(R.string.action_save))
                }
                runOnMainSync { checkNotNull(viewer).dismiss() }
                // The real exit transition clears the request; never use immediate forced close.
                awaitFixture("image dismissed") {
                    viewer?.request == null && !foregroundContains(imageLabel)
                }
            }
            runOnMainSync { host.setContent { }; viewer = null }
        }
        if (selectedScene == "assistant") measureScene("assistant", false) { step, _ ->
            // Public panel component only. No service, voice capture, wake intent or app handoff.
            val visible = androidx.compose.runtime.mutableStateOf(true)
            val entrance = androidx.compose.runtime.mutableStateOf(false)
            val exiting = androidx.compose.runtime.mutableStateOf(false)
            val label = "Synthetic local answer $step"
            var ready = 0
            var closed = 0
            val state = io.github.mangi.eta.agent.voice.EtaVoiceUiState(
                listOf(io.github.mangi.eta.ui.model.UserMessageUi("q-$step", "Synthetic question"),
                    io.github.mangi.eta.ui.model.AgentMessageUi("a-$step", label)),
                io.github.mangi.eta.agent.voice.EtaVoicePhase.READY,
                io.github.mangi.eta.agent.voice.EtaVoiceStatus.Completed,
            )
            runOnMainSync {
                host.setContent {
                    AgentAppTheme(AppearanceSettings(), true) {
                        if (visible.value) io.github.mangi.eta.agent.voice.EtaVoicePanel(
                            speechLevel = { 0f }, state = state, input = "",
                            speech = io.github.mangi.eta.agent.voice.EtaSpeechState(),
                            recognitionEnabled = true, entranceComplete = entrance.value,
                            onEntranceFinished = { entrance.value = true }, onContentReady = { ready++ },
                            onInputFocus = {}, onMicrophone = {}, onCancelSpeech = {}, onFinishSpeech = {},
                            onDownloadModel = {}, onOpenSpeechSettings = {}, onKeyboard = {}, inputFocusRequestKey = -1,
                            canOpenConversation = false, handoffRunning = false, exitRequested = exiting.value,
                            onExitFinished = { closed++; visible.value = false }, onInputChange = {},
                            onSuggestionClick = {}, onSubmit = {}, onStop = {}, onClose = { exiting.value = true },
                            onOpenConversation = {},
                        )
                    }
                }
            }
            awaitFixture("assistant rendered") { ready > 0 && foregroundContains(label) }
            runOnMainSync { exiting.value = true }
            awaitFixture("assistant dismissed") {
                closed == 1 && !visible.value && !foregroundContains(label)
            }
            runOnMainSync { host.setContent { } }
            waitForIdleSync()
        }
        if (selectedScene == "conversation") measureScene("conversation", false) { step, _ ->
            for ((id, expected) in listOf("crawl-a" to "帮我查一下明天的天气", "crawl-b" to "旅行行程规划")) {
                runOnMainSync {
                    host.setContent { key(step, id) {
                        AgentAppTheme(AppearanceSettings(), true) {
                            AgentAppRoot(initialRoute = AppRoute.Home, requestedConversationId = id)
                        }
                    } }
                }
                val deadline = SystemClock.uptimeMillis() + 12_000
                var ready = false
                while (!ready && SystemClock.uptimeMillis() < deadline) {
                    waitForIdleSync()
                    runOnMainSync { ready = foregroundContains(expected) }
                    if (!ready) SystemClock.sleep(100)
                }
                if (!ready) sendStatus(1, Bundle().apply {
                    putString("missingFixture", "scene=conversation step=$step id=$id focused=${host.hasWindowFocus()}")
                })
                check(ready) { "leak39 seeded conversation did not render" }
            }
            runOnMainSync { host.setContent { } }
            waitForIdleSync()
            SystemClock.sleep(150)
        }
    }
    /** 200 completed local-component cycles. No model call, external navigation or background action. */
    private fun endurance39() {
        val output = File(targetContext.filesDir, "endurance39.jsonl")
        output.writeText("")
        val variant = checkNotNull(args.getString("enduranceFixture"))
        check(variant in listOf("small", "large")) { "unknown endurance39 fixture" }
        val large = variant == "large"
        val app = host.application
        io.github.mangi.eta.data.repository.CharacterRepository.initialize(app)
        io.github.mangi.eta.data.repository.McpServerRepository.init(app)
        io.github.mangi.eta.data.repository.ScheduledTaskRepository.init(app)
        io.github.mangi.eta.data.repository.ProviderRepository.init(app)
        val ids: List<String>
        val labels: List<String>
        fun seedLargeFixture(): Pair<List<String>, List<String>> {
            // Keep fixture construction in its own call; do not retain the full synthetic
            // state map in the 200-round measurement stack after durable seeding.
            val keys = List(1000) { "endurance39-$it" }
            val longId = keys.last()
            val states = keys.associateWith { id ->
                val messages: List<io.github.mangi.eta.ui.model.AgentChatMessageUi> = if (id == longId) {
                    List(2000) { n ->
                        if (n % 2 == 0) io.github.mangi.eta.ui.model.UserMessageUi("u-$n", "Synthetic question $n")
                        else io.github.mangi.eta.ui.model.AgentMessageUi("a-$n", "Synthetic answer $n")
                    }
                } else listOf(io.github.mangi.eta.ui.model.UserMessageUi("u-$id", "Synthetic short $id"))
                io.github.mangi.eta.ui.model.AgentChatHomeUiState(messages = messages,
                    input = "", isStreaming = false, thinkingEnabled = false)
            }
            kotlinx.coroutines.runBlocking {
                AgentConversationStore.save(app, keys.first(), states,
                    keys.associateWith { "Synthetic $it" }, keys.withIndex().associate { (n, key) -> key to n.toLong() })
                val stored = AgentConversationStore.loadAsync(app, AgentConversationStore.InitialSelection.Blank)
                check(stored.titles.keys.containsAll(keys))
                check(AgentConversationStore.loadAllMessages(app, longId).size == 2000)
            }
            return listOf(keys.first(), longId) to
                listOf("Synthetic short " + keys.first(), "Synthetic answer 1999")
        }
        if (large) {
            val fixture = seedLargeFixture()
            ids = fixture.first
            labels = fixture.second
        } else {
            seedConversations()
            ids = listOf("crawl-a", "crawl-b")
            labels = listOf("帮我查一下明天的天气", "旅行行程规划")
        }
        runOnMainSync { host.setContent { } }
        waitForIdleSync()
        fun windows(): Int {
            var count = -1
            runOnMainSync {
                count = android.view.inspector.WindowInspector.getGlobalWindowViews().count { it.isAttachedToWindow }
            }
            return count
        }
        val baseline = windows()
        check(baseline > 0 && host.hasWindowFocus())
        fun awaitMain(label: String, condition: () -> Boolean) {
            val deadline = SystemClock.uptimeMillis() + 15_000
            while (SystemClock.uptimeMillis() < deadline) {
                waitForIdleSync()
                var ready = false
                runOnMainSync { ready = condition() }
                if (ready) return
                SystemClock.sleep(50)
            }
            error("endurance39 fixture did not settle: $label")
        }
        fun timed(action: () -> Unit): Long {
            val start = SystemClock.elapsedRealtimeNanos()
            action()
            return ((SystemClock.elapsedRealtimeNanos() - start) / 1_000_000L).coerceAtLeast(0)
        }
        // Only query the package's visible synthetic document in the existing isolated WebView
        // activity. No screenshots, no node text export, and no shell/permission operation.
        fun awaitLocalWeb(label: String) {
            val deadline = SystemClock.uptimeMillis() + 20_000
            fun hasText(node: android.view.accessibility.AccessibilityNodeInfo): Boolean {
                if (node.isVisibleToUser && node.text?.toString()?.contains(label) == true) return true
                return (0 until node.childCount).any { index -> node.getChild(index)?.let(::hasText) == true }
            }
            while (SystemClock.uptimeMillis() < deadline) {
                val root = driver.rootInActiveWindow
                if (root != null && root.packageName?.toString() == targetContext.packageName &&
                    hasText(root)) return
                SystemClock.sleep(80)
            }
            error("endurance39 isolated local document was not visible")
        }
        repeat(200) { index ->
            val round = index + 1
            // Open two known, distinct conversations using the actual application root and
            // persisted fixture. Timings are semantic-ready wall-clock, not display FPS.
            fun openConversation(which: Int): Long = timed {
                runOnMainSync {
                    host.setContent { key(round, ids[which]) {
                        AgentAppTheme(AppearanceSettings(), true) {
                            AgentAppRoot(initialRoute = AppRoute.Home, requestedConversationId = ids[which])
                        }
                    } }
                }
                awaitMain("conversation") {
                    foregroundContains(labels[which]) && !foregroundContains(labels[1 - which])
                }
            }
            val first = openConversation(0)
            val second = openConversation(1)
            var viewer: io.github.mangi.eta.ui.components.ChatImagePreviewer? = null
            runOnMainSync {
                host.setContent {
                    AgentAppTheme(AppearanceSettings(), true) {
                        io.github.mangi.eta.ui.components.ChatImagePreviewHost {
                            viewer = io.github.mangi.eta.ui.components.LocalChatImagePreviewer.current
                        }
                    }
                }
            }
            awaitMain("image host") { viewer != null }
            val bitmap = android.graphics.Bitmap.createBitmap(512, 512, android.graphics.Bitmap.Config.ARGB_8888)
            val bytes = java.io.ByteArrayOutputStream()
            try {
                bitmap.eraseColor(Color.rgb(index, 70, 180))
                check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bytes))
            } finally { bitmap.recycle() }
            val imageSource = "data:image/png;base64," +
                android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP)
            val photo = host.getString(R.string.chat_image_attachment)
            val imageOpen = timed {
                runOnMainSync {
                    val previewer = checkNotNull(viewer)
                    check(previewer.request == null)
                    previewer.open(listOf(imageSource))
                }
                awaitMain("image rendered") {
                    viewer?.targetOpen == true && foregroundContains(photo) &&
                        foregroundContains(host.getString(R.string.action_save))
                }
            }
            val imageClose = timed {
                runOnMainSync { checkNotNull(viewer).dismiss() }
                awaitMain("image dismissed") { viewer?.request == null && !foregroundContains(photo) }
            }
            runOnMainSync { host.setContent { }; viewer = null }
            waitForIdleSync()
            val marker = "Synthetic local document $round"
            // Real, non-exported local preview in :artifact with network blocked by production
            // code. Unlike a normal browser session this has no URL or external destination.
            val intent = io.github.mangi.eta.ui.artifact.ArtifactWebActivity.prepare(targetContext,
                "<html><head><title>Synthetic report</title></head><body><h2>$marker</h2></body></html>")
            val token = checkNotNull(intent.getStringExtra("card"))
            check(token.matches(Regex("[a-f0-9-]{36}")))
            val ownFile = File(targetContext.cacheDir, "artifact-view/$token")
            val webOpen = timed {
                runOnMainSync { host.startActivity(intent) }
                awaitLocalWeb(marker)
            }
            val webReturn = timed {
                // Back is directed only after verifying the visible fixture belongs to our package.
                sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                awaitMain("local return") { host.hasWindowFocus() }
                val cleanupDeadline = SystemClock.uptimeMillis() + 5_000
                while (ownFile.exists() && SystemClock.uptimeMillis() < cleanupDeadline) SystemClock.sleep(50)
                check(!ownFile.exists()) { "endurance39 isolated document was not disposed" }
            }
            val returned = openConversation(1)
            runOnMainSync { host.setContent { } }
            awaitMain("closed") { host.hasWindowFocus() && browser == null && preview == null }
            check(windows() == baseline)
            // No explicit GC: report actual aggregate process usage at the completed round.
            // Main process only; isolated artifact process memory is not represented.
            val runtime = Runtime.getRuntime()
            val memory = android.os.Debug.MemoryInfo()
            android.os.Debug.getMemoryInfo(memory)
            val row = org.json.JSONObject().put("schema", 1).put("fixture", variant)
                .put("round", round).put("conversation_first_ms", first)
                .put("conversation_second_ms", second).put("image_open_ms", imageOpen)
                .put("image_close_ms", imageClose).put("local_web_open_ms", webOpen)
                .put("local_web_return_ms", webReturn).put("conversation_return_ms", returned)
                .put("main_java_used_bytes", runtime.totalMemory() - runtime.freeMemory())
                .put("main_native_alloc_bytes", android.os.Debug.getNativeHeapAllocatedSize())
                .put("main_pss_kib", memory.totalPss).put("main_attached_windows", windows())
            output.appendText(row.toString() + "\n")
            sendStatus(1, Bundle().apply { putString("endurance39", row.toString()) })
        }
    }

    /** Wait out the rotation / resize before putting a probe into the resumed activity. */
    private fun awaitPageWindow(index: Int) {
        val deadline = SystemClock.uptimeMillis() + 15_000
        var diagnostic = "waiting"
        var previous: MainActivity? = null
        var stable = 0
        while (SystemClock.uptimeMillis() < deadline) {
            waitForIdleSync()
            runOnMainSync {
                val active = host
                val decor = active.window.decorView
                val bounds = active.windowManager.currentWindowMetrics.bounds
                val landscape = index in 28..35
                val ready = !active.isFinishing && !active.isDestroyed && active.hasWindowFocus() &&
                    decor.width == bounds.width() && decor.height == bounds.height() &&
                    (decor.width > decor.height) == landscape && decor.width != decor.height &&
                    (index < 44 || decor.width == 1768)
                diagnostic = "probe=$index focus=${active.hasWindowFocus()} decor=${decor.width}x${decor.height}" +
                    " bounds=${bounds.width()}x${bounds.height()} state=${active.lifecycle.currentState}"
                stable = if (ready && previous === active) stable + 1 else 0
                previous = active
            }
            if (stable >= 4) return
            SystemClock.sleep(100)
        }
        sendStatus(1, Bundle().apply { putString("windowTimeout", diagnostic) })
        snap("failed-ready-window$index")
        error("Page window did not settle at probe $index")
    }

    /** Read the visible Compose nodes directly. Hint text can disappear from the
     * merged EditText exposed by UiAutomation even when it is being drawn. */
    private fun foregroundContains(expected: String): Boolean {
        val decor = host.window.decorView
        if (!host.hasWindowFocus() || !decor.isShown || !decor.isAttachedToWindow) return false
        fun matches(node: SemanticsNode): Boolean {
            val semantics = node.config
            if (semantics.contains(SemanticsProperties.HideFromAccessibility)) return false
            val bounds = node.boundsInRoot
            if (!bounds.isEmpty && bounds.right > 0f && bounds.bottom > 0f &&
                bounds.left < decor.width && bounds.top < decor.height &&
                (semantics.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.contains(expected, true) } ||
                    semantics.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.contains(expected, true) })
            ) return true
            return node.children.any { matches(it) }
        }
        fun visit(view: View): Boolean {
            if (!view.isShown || view.alpha == 0f) return false
            if (view is ViewRootForTest) return matches(view.semanticsOwner.unmergedRootSemanticsNode)
            return view is ViewGroup && (0 until view.childCount).any { visit(view.getChildAt(it)) }
        }
        return visit(decor)
    }

    /** Only inspect the synthetic page. Do not export the node tree or title text. */
    private fun awaitPageContent(route: AppRoute) {
        val expected = host.getString(when (route) {
            AppRoute.Home -> R.string.hub_compose_hint
            AppRoute.Settings -> R.string.hub_me_default_model
            AppRoute.AppearanceSettings -> R.string.appearance_group_color
            AppRoute.Terminal -> R.string.route_terminal
            else -> return
        })
        val deadline = SystemClock.uptimeMillis() + 12_000
        while (SystemClock.uptimeMillis() < deadline) {
            var found = false
            runOnMainSync { found = foregroundContains(expected) }
            if (found) {
                sendStatus(1, Bundle().apply { putString("ready", route.javaClass.simpleName) })
                return
            }
            SystemClock.sleep(100)
        }
        snap("failed-ready-" + route.javaClass.simpleName)
        error("Expected page content missing for " + route.javaClass.simpleName)
    }

    /**
     * Exercise the shipping post-connection grant runner on an actual Android 17 shell.
     * The offline AVD supplies the authorised shell via UiAutomation, not Wi-Fi pairing.
     * The shell output never enters instrumentation results, files or logs.
     */
    private fun wireless42() {
        check(BuildConfig.DEBUG && android.os.Build.VERSION.SDK_INT == 37 &&
            android.os.Build.MODEL.contains("sdk") && targetContext.packageName == "io.github.mangi.etax")
        val shell = object : AdbGrantRunner.ShellSession {
            override fun close() = Unit
            override fun run(command: String, stdin: ByteArray?, timeoutMs: Int): ShellGrants.ShellOutput {
                check(stdin == null)
                // UiAutomation splits the executable on whitespace. Send the original
                // quoted command on stdin and save its status before printing anything.
                val pipes = driver.executeShellCommandRw("sh")
                val text = android.os.ParcelFileDescriptor.AutoCloseInputStream(pipes[0]).bufferedReader().use { out ->
                    android.os.ParcelFileDescriptor.AutoCloseOutputStream(pipes[1]).bufferedWriter().use {
                        it.write("$command 2>&1\nrc=\$?\necho\necho EXIT=\$rc\n")
                    }
                    out.readText().trim()
                }
                val exit = text.substringAfterLast("EXIT=", "").toIntOrNull() ?: -1
                val body = text.substringBeforeLast("EXIT=").trim()
                return ShellGrants.ShellOutput(exit, stdout = body, stderr = body)
            }
        }
        check(shell.run("id -u").stdout == "2000")
        val runner = AdbGrantRunner(findPort = { 1 }, open = { shell }, wirelessSwitch = null)
        val steps = ShellGrants.stepsFor(targetContext)
        check(steps.any { it.id == "local_network" })
        val done = kotlinx.coroutines.runBlocking { runner.run(steps) }
        check(done is AdbGrantRunner.Outcome.Done)
        done.results.forEach { result ->
            sendStatus(1, Bundle().apply { putString("shellGrant", result.id + " ok=" + result.ok) })
        }
        check(done.results.size == steps.size && done.results.all { it.ok })
        for (permission in listOf("RECORD_AUDIO", "POST_NOTIFICATIONS", "ACCESS_LOCAL_NETWORK", "WRITE_SECURE_SETTINGS")) {
            check(targetContext.checkSelfPermission("android.permission.$permission") ==
                android.content.pm.PackageManager.PERMISSION_GRANTED)
        }
        check(android.provider.Settings.canDrawOverlays(targetContext))
        sendStatus(1, Bundle().apply { putString("wireless42", "post-connection-shell checked=" + steps.size) })
    }

    /** Blank debug AVD only. No property writes, installs or assistant changes. */
    private fun vivo42() {
        val sdk = android.os.Build.VERSION.SDK_INT
        check((sdk == 30 || sdk == 37) && BuildConfig.DEBUG)
        val repo = io.github.mangi.eta.data.repository.LanguageSettingsRepository(host)
        val original = repo.selectedLocale()
        // Block 9 also compiles before block 8 is merged. Missing probes must fail the job.
        val vendor = Class.forName("io.github.mangi.eta.agent.device.VendorSettings")
        val vendorInstance = vendor.getField("INSTANCE").get(null)
        fun inject(value: String?) {
            vendor.getMethod("setVivoVersionForTest", String::class.java).invoke(vendorInstance, value)
            check(vendor.getMethod("property", String::class.java)
                .invoke(vendorInstance, "ro.vivo.os.version") == value.orEmpty())
        }
        fun text(name: String): String {
            val id = host.resources.getIdentifier(name, "string", targetContext.packageName)
            check(id != 0) { "Missing string $name" }
            return host.getString(id)
        }
        fun switchLanguage(locale: java.util.Locale?) {
            val old = host
            runOnMainSync {
                repo.selectLocale(locale)
                old.recreate()
            }
            val end = SystemClock.uptimeMillis() + 15_000
            while (SystemClock.uptimeMillis() < end) {
                waitForIdleSync()
                val current = host
                if (current !== old && !current.isDestroyed && current.hasWindowFocus() &&
                    (locale == null || current.resources.configuration.locales[0] == locale)) {
                    check(repo.selectedLocale() == locale)
                    return
                }
                SystemClock.sleep(100)
            }
            error("Language did not apply on the next activity: $locale")
        }
        var pageId = 0
        fun open(route: AppRoute) {
            // setContent can reuse the composition. A remembered NavBackStack ignores
            // later changes to initialRoute, and the group remembers the vendor probe.
            val id = ++pageId
            runOnMainSync {
                host.setContent {
                    key(id) {
                        AgentAppTheme(AppearanceSettings(), true) { AgentAppRoot(initialRoute = route) }
                    }
                }
            }
            waitForIdleSync()
            SystemClock.sleep(1500)
            if (route == AppRoute.Permissions) {
                val deadline = SystemClock.uptimeMillis() + 8000
                var visible = false
                do {
                    runOnMainSync { visible = foregroundContains(text("ui_permission_health_3048bb")) }
                    if (!visible) SystemClock.sleep(100)
                } while (!visible && SystemClock.uptimeMillis() < deadline)
                check(visible) { "Permissions route not visible" }
            }
        }
        // Android 11's text search can miss Compose virtual descendants. Traverse the
        // actual active accessibility tree as well. Never accept off-screen matches.
        fun visibleBounds(label: String): android.graphics.Rect? {
            val root = driver.rootInActiveWindow ?: return null
            if (root.packageName?.toString() != targetContext.packageName) return null
            fun bounds(node: android.view.accessibility.AccessibilityNodeInfo): android.graphics.Rect? {
                if (!node.isVisibleToUser ||
                    (node.text?.contains(label) != true && node.contentDescription?.contains(label) != true)) return null
                return android.graphics.Rect().also(node::getBoundsInScreen).takeUnless { it.isEmpty }
            }
            root.findAccessibilityNodeInfosByText(label).forEach { bounds(it)?.let { rect -> return rect } }
            fun visit(node: android.view.accessibility.AccessibilityNodeInfo): android.graphics.Rect? {
                bounds(node)?.let { return it }
                for (i in 0 until node.childCount) {
                    visit(node.getChild(i) ?: continue)?.let { return it }
                }
                return null
            }
            return visit(root)
        }
        fun find(label: String, maxScrolls: Int): android.graphics.Rect? {
            val dm = host.resources.displayMetrics
            val x = dm.widthPixels / 2
            for (step in 0..maxScrolls) {
                visibleBounds(label)?.let { return it }
                if (step < maxScrolls) {
                    command("input swipe $x ${dm.heightPixels * 3 / 4} $x ${dm.heightPixels / 3} 510")
                    SystemClock.sleep(750)
                }
            }
            return null
        }
        fun wakeMatrix() {
            check(sdk == 37 && host.resources.configuration.fontScale == 2f)
            inject("OriginOS 7")
            // A reconstructed window must not receive stale virtual IDs from
            // the previous theme. Wait for the actual text before scrolling;
            // swiping a visible guide away once is enough to miss it forever.
            fun findFresh(label: String, maxScrolls: Int, centerLowerRows: Boolean = false): android.graphics.Rect {
                val dm = host.resources.displayMetrics
                for (step in 0..maxScrolls) {
                    val deadline = SystemClock.uptimeMillis() + if (step == 0) 3500L else 1000L
                    do {
                        waitForIdleSync()
                        if (android.os.Build.VERSION.SDK_INT >= 34) driver.clearCache()
                        val bounds = visibleBounds(label)
                        if (bounds != null) {
                            // Compose exposes partially visible rows in its accessibility tree.
                            // Keep the complete guide/action clear of the bottom of the sheet.
                            if (!centerLowerRows || bounds.bottom <= dm.heightPixels * 9 / 10) return bounds
                            break
                        }
                        SystemClock.sleep(120)
                    } while (SystemClock.uptimeMillis() < deadline)
                    if (step < maxScrolls) {
                        val x = dm.widthPixels / 2
                        command("input swipe $x ${dm.heightPixels * 3 / 4} $x ${dm.heightPixels / 2} 650")
                        SystemClock.sleep(650)
                    }
                }
                error("Visible wake content missing")
            }
            // Each real screen is entered again from the settings route. Do not
            // substitute a screenshot fixture or compose an isolated row.
            for ((tag, width, height) in listOf(Triple("outer", 1172, 2748), Triple("inner", 2200, 2480))) {
                command("wm size ${width}x$height")
                val until = SystemClock.uptimeMillis() + 12000
                while (host.windowManager.currentWindowMetrics.bounds.width() != width &&
                    SystemClock.uptimeMillis() < until) SystemClock.sleep(120)
                check(host.windowManager.currentWindowMetrics.bounds.width() == width)
                for (locale in repo.supportedLocales) {
                    for (dark in listOf(false, true)) {
                        switchLanguage(locale)
                        val mode = if (dark) io.github.mangi.eta.data.model.AppearanceThemeMode.DARK
                            else io.github.mangi.eta.data.model.AppearanceThemeMode.LIGHT
                        val observed = java.util.concurrent.atomic.AtomicReference<Boolean>()
                        val applied = java.util.concurrent.atomic.AtomicReference<androidx.compose.ui.unit.Density>()
                        val id = ++pageId
                        runOnMainSync {
                            host.setContent {
                                key(id) {
                                    AgentAppTheme(AppearanceSettings(themeMode = mode), true,
                                        onResolvedDarkModeChange = observed::set) {
                                        val density = androidx.compose.ui.platform.LocalDensity.current
                                        androidx.compose.runtime.SideEffect { applied.set(density) }
                                        AgentAppRoot(initialRoute = AppRoute.SettingsCategory("Assistant"))
                                    }
                                }
                            }
                        }
                        waitForIdleSync()
                        SystemClock.sleep(1550)
                        val label = "wake-" + locale.toLanguageTag() + "-" + mode.name + "-" + tag
                        val wake = findFresh(text("native_assistant_title"), 9)
                        command("input tap ${wake.centerX()} ${wake.centerY()}")
                        SystemClock.sleep(1750)
                        check(observed.get() == dark)
                        val actual = checkNotNull(applied.get())
                        check(host.resources.configuration.fontScale == 2f && actual.fontScale == 2f)
                        check(host.resources.displayMetrics.density == actual.density && actual.density == 3f)
                        check((width / actual.density >= 600f) == (tag == "inner"))
                        check(host.windowManager.currentWindowMetrics.bounds.width() == width)
                        check(host.resources.configuration.locales[0] == locale)
                        snap(label)
                        findFresh(text("vivo_assistant_guide"), 12, centerLowerRows = true)
                        snap("$label-guide")
                        findFresh(text("power_wake_action_pair"), 12, centerLowerRows = true)
                        snap("$label-primary")
                        sendStatus(1, Bundle().apply {
                            putString("wakeUi42", "$label width=$width density=${actual.density} font=${actual.fontScale}")
                        })
                    }
                }
            }
        }
        try {
            check(repo.supportedLocales.map { it.toLanguageTag() }.toSet() == setOf("en", "zh-Hans", "zh-Hant"))
            if (args.getString("suite") == "wake-ui") return wakeMatrix()
            for (locale in repo.supportedLocales) {
                switchLanguage(locale)
                open(AppRoute.Settings)
                awaitPageContent(AppRoute.Settings)
                if (sdk == 37) {
                    // New Compose semantics can precede the compositor by a frame.
                    // Require the visible, localized Settings label on both sides
                    // of an accessibility idle period, without repeating navigation.
                    val model = text("hub_me_default_model")
                    val until = SystemClock.uptimeMillis() + 8000
                    var visible: Boolean
                    do {
                        if (android.os.Build.VERSION.SDK_INT >= 34) driver.clearCache()
                        visible = visibleBounds(model) != null
                        if (!visible) SystemClock.sleep(100)
                    } while (!visible && SystemClock.uptimeMillis() < until)
                    check(visible)
                    driver.waitForIdle(320, 5000)
                    checkNotNull(visibleBounds(model))
                    check(host.resources.configuration.locales[0] == locale)
                }
                snap("locale-" + locale.toLanguageTag())
            }
            inject(null)
            open(AppRoute.Permissions)
            val title = text("vivo_title")
            snap("ordinary-permissions")
            check(find(title, 7) == null)
            open(AppRoute.Settings)
            awaitPageContent(AppRoute.Settings)
            inject(if (sdk == 37) "OriginOS 7" else "OriginOS 1.0")
            open(AppRoute.Permissions)
            snap("vivo-initial")
            checkNotNull(find(title, 9)) { "vivo group missing" }
            snap("vivo-permissions")
            if (sdk == 37) {
                for (name in listOf("vivo_start", "vivo_popup", "vivo_lock")) {
                    checkNotNull(find(text(name), 4))
                    snap(name)
                }
            }
            checkNotNull(find(text("vivo_battery"), 4)) { "vivo battery guidance missing" }
            snap("vivo-permissions-bottom")
            open(AppRoute.SettingsCategory("Assistant"))
            val entry = text(if (sdk == 30) "device_wake_methods" else "native_assistant_title")
            val wake = checkNotNull(find(entry, 6))
            command("input tap ${wake.centerX()} ${wake.centerY()}")
            SystemClock.sleep(1500)
            checkNotNull(find(entry, 3)) { "Missing wake methods" }
            snap("vivo-wake")
            checkNotNull(find(text("vivo_assistant_guide"), 4)) { "Missing vivo wake guide" }
            snap("vivo-guide")
        } finally {
            inject(null)
            runOnMainSync { repo.selectLocale(original) }
        }
    }

    /** Only the app's accessibility service interacts with the synthetic target. */
    private fun accessibility42(operations: Boolean = false, exam: Boolean = false) {
        check(BuildConfig.DEBUG)
        val fixture = "io.github.mangi.etax.smoke"
        val start = SystemClock.elapsedRealtime()
        var last = start
        var passed = 0
        fun mark(stage: String) {
            val now = SystemClock.elapsedRealtime()
            sendStatus(1, Bundle().apply { putString("access42", "$stage ms=${now - last} total=${now - start} lookups=$passed/10") })
            last = now
        }
        command("settings put secure enabled_accessibility_services " +
            targetContext.packageName + "/io.github.mangi.eta.agent.accessibility.AgentAccessibilityService")
        command("settings put secure accessibility_enabled 1")
        val until = SystemClock.uptimeMillis() + 12000
        while (AgentAccessibilityService.current() == null && SystemClock.uptimeMillis() < until) {
            SystemClock.sleep(100)
        }
        val service = checkNotNull(AgentAccessibilityService.current())
        fun read(verify: (AgentAccessibilityService.NodeSnapshot) -> Boolean): AgentAccessibilityService.NodeSnapshot {
            val end = SystemClock.uptimeMillis() + 6000
            do {
                val tree = service.captureNodeSnapshot(120)
                if (tree != null && tree.packageName == fixture && verify(tree)) return tree
                SystemClock.sleep(120)
            } while (SystemClock.uptimeMillis() < end)
            if (operations) error("TasksActivity readback timed out")
            error("Fixture not ready after $passed successful lookups")
        }
        if (exam) return exam39(service, fixture, ::read)
        if (operations) return accessOps42(service, fixture, ::read)
        mark("connected")
        command("am start -W -n $fixture/.SmokeActivity")
        val first = stableFixtureNode(::read) { it.desc == "Arm smoke input" && it.clickable }
        mark("launch")
        val armed = service.clickNode(first, first.nodes.single { it.desc == "Arm smoke input" }.index)
        if (!armed.ok) mark("arm-" + armed.code)
        check(armed.ok)
        val focus = stableFixtureNode(::read) { it.focused && it.editable && !it.password }
        val field = focus.nodes.first { it.focused && it.editable && !it.password }
        mark("focus")
        check(service.setTextNode(focus, field.index, "测试中文").ok)
        read { tree -> tree.nodes.any { it.editable && it.text == "测试中文" } }
        mark("chinese")
        val items = listOf("字号", "刷新率", "亮度", "休眠", "护眼", "小陈", "小陈同事", "接龙群", "家人", "项目组")
        val answers = listOf("默认", "120 Hz", "64%", "一分钟", "已开启", "周五见", "下午开会", "还剩三名", "到了", "已归档")
        for ((i, label) in items.withIndex()) {
            // Arrival of the answer can precede the accessibility content event. Require
            // a fresh, stable target before a single dispatch. Never replay a click.
            var previous: android.graphics.Rect? = null
            val tree = read { s ->
                val node = s.nodes.singleOrNull { it.text == label && it.clickable && it.enabled }
                val stable = node != null && !node.bounds.isEmpty && node.bounds == previous
                previous = node?.bounds?.let { android.graphics.Rect(it) }
                stable
            }
            val node = tree.nodes.single { it.text == label }
            val outcome = service.clickNode(tree, node.index)
            if (!outcome.ok) mark("click-$i-" + outcome.code)
            check(outcome.ok)
            read { s -> s.nodes.any { it.text == "$label · " + answers[i] } }
            passed++
            mark("lookup-$i")
        }
        // A text event can precede the corresponding surface swap. Wait for the same
        // window, content generation and bounds twice before the first pixel check.
        // This only polls the tree, never replays a lookup or an assertion.
        stableFixtureNode(::read) { it.text == "项目组 · 已归档" }
        driver.waitForIdle(250, 3000)
        repeat(2) { i ->
            // No root or adb screenshot fallback. Verify real pixels in the app path.
            val shot = captureAccessDisplay(service)
            try {
                val sample = shot.getPixel(shot.width / 2, shot.height / 4)
                check((sample and 0xffffff) == (("项目组 · 已归档").hashCode() and 0xffffff))
                File(targetContext.filesDir, "access-$i.png").outputStream().use {
                    check(shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally { shot.recycle() }
            mark("capture-$i")
        }
        check(service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
        val back = SystemClock.uptimeMillis() + 6000
        while (SystemClock.uptimeMillis() < back && !host.hasWindowFocus()) SystemClock.sleep(100)
        check(host.hasWindowFocus())
        mark("back")
    }

    /** Re-observe before dispatch, never retry input. A newly attached view may still be moving. */
    private fun stableFixtureNode(
        read: ((AgentAccessibilityService.NodeSnapshot) -> Boolean) -> AgentAccessibilityService.NodeSnapshot,
        matches: (AgentAccessibilityService.UiNode) -> Boolean,
    ): AgentAccessibilityService.NodeSnapshot {
        var previous: AgentAccessibilityService.NodeSnapshot? = null
        return read { current ->
            val old = previous
            previous = current
            val node = current.nodes.singleOrNull(matches)
            node != null && node.enabled && !node.bounds.isEmpty && !current.truncated &&
                old != null && current.serviceToken == old.serviceToken &&
                current.windowId == old.windowId && current.contentGeneration == old.contentGeneration &&
                old.nodes.singleOrNull(matches) == node
        }
    }

    /** First 20 normal OfflineExamTest questions, reordered. Use only current visible node labels. */
    private fun exam39(
        service: AgentAccessibilityService,
        fixture: String,
        read: ((AgentAccessibilityService.NodeSnapshot) -> Boolean) -> AgentAccessibilityService.NodeSnapshot,
    ) {
        check(android.os.Build.VERSION.SDK_INT == 30)
        val catalog = listOf(
            listOf("路径样例", "样例书屋 · 三十分钟", "样例桥 · 十分钟", "样例车站 · 四十分钟", "样例公园 · 二十分钟"),
            listOf("合成歌单", "音符三 · 四段", "音符二 · 三段", "音符四 · 五段", "音符一 · 两段"),
            listOf("离线笔记", "样例乙 · 绿纸", "样例丁 · 白纸", "样例甲 · 黄纸", "样例丙 · 蓝纸"),
            listOf("合成日程", "散步 · 十一时", "绘图 · 十时", "阅读 · 九时", "休息 · 十二时"),
            listOf("离线文件", "文档四 · 4 KB", "文档三 · 3 KB", "文档一 · 1 KB", "文档二 · 2 KB"),
        )
        fun click(label: String) {
            fun candidate(node: AgentAccessibilityService.UiNode) =
                node.packageName == fixture && node.enabled && node.clickable && node.text == label && !node.bounds.isEmpty
            val tree = stableFixtureNode(read, ::candidate)
            val outcome = service.clickNode(tree, tree.nodes.single(::candidate).index)
            if (!outcome.ok) sendStatus(1, Bundle().apply { putString("exam39Failure", outcome.code) })
            check(outcome.ok)
        }
        command("am start -W -n $fixture/.ExamActivity")
        var count = 0
        for (section in catalog) {
            for (expected in section.drop(1)) {
                val start = SystemClock.elapsedRealtime()
                click(section.first())
                click(expected.substringBefore(" · "))
                read { tree -> tree.nodes.singleOrNull { it.desc == "当前内容" }?.text == expected }
                click("回到列表")
                read { tree -> tree.nodes.any { it.text == "离线练习" } }
                count++
                sendStatus(1, Bundle().apply {
                    putString("exam39", "passed=$count/20 ms=${SystemClock.elapsedRealtime() - start}")
                })
            }
        }
        check(count == 20)
    }

    private fun captureAccessDisplay(service: AgentAccessibilityService): android.graphics.Bitmap =
        checkNotNull(service.javaClass.methods.first {
            it.name.substringBefore('$') == "captureDisplayForMasking"
        }.invoke(service) as? android.graphics.Bitmap)

    /** One dispatch per task. Poll only fresh observations of our synthetic foreground app. */
    private fun accessOps42(
        service: AgentAccessibilityService,
        fixture: String,
        read: ((AgentAccessibilityService.NodeSnapshot) -> Boolean) -> AgentAccessibilityService.NodeSnapshot,
    ) {
        val start = SystemClock.elapsedRealtime()
        var passed = 0
        var failure = ""
        fun step(name: String, perform: () -> Unit) {
            val index = passed + 1
            val before = SystemClock.elapsedRealtime()
            failure = "readback"
            try {
                perform()
                passed++
            } finally {
                val now = SystemClock.elapsedRealtime()
                val reason = if (passed == index) "" else " failure=$failure"
                sendStatus(1, Bundle().apply {
                    putString("accessops", "step=$index name=$name ms=${now - before} total=${now - start} passed=$passed/10$reason")
                })
            }
        }
        fun dispatched(result: AgentAccessibilityService.NodeActionResult) {
            if (!result.ok) failure = result.code
            check(result.ok)
        }
        fun expect(text: String, verify: (AgentAccessibilityService.NodeSnapshot) -> Boolean = { true }) {
            val tree = read { snapshot ->
                snapshot.nodes.singleOrNull { it.desc == "操作结果" }?.text == text && verify(snapshot)
            }
            check(!tree.truncated)
        }
        fun target(matches: (AgentAccessibilityService.UiNode) -> Boolean):
            Pair<AgentAccessibilityService.NodeSnapshot, AgentAccessibilityService.UiNode> {
            var previous: AgentAccessibilityService.UiNode? = null
            var window = -1
            val snapshot = read { tree ->
                val node = tree.nodes.singleOrNull {
                    it.packageName == fixture && it.enabled && !it.bounds.isEmpty && matches(it)
                }
                val stable = node != null && node == previous && tree.windowId == window
                previous = node
                window = tree.windowId
                stable
            }
            return snapshot to checkNotNull(previous)
        }
        fun click(label: String) {
            val (tree, button) = target { it.clickable && it.text == label }
            dispatched(service.clickNode(tree, button.index))
        }
        fun searchField(node: AgentAccessibilityService.UiNode) =
            node.desc == "搜索框" && node.editable && !node.password

        step("launch") {
            command("am start -W -n $fixture/.TasksActivity")
            expect("开始")
        }
        step("focus") {
            val (tree, field) = target(::searchField)
            check(!field.focused)
            dispatched(service.clickNode(tree, field.index))
            expect("已聚焦") { snapshot -> snapshot.nodes.any { searchField(it) && it.focused } }
        }
        step("chinese") {
            val (tree, field) = target { searchField(it) && it.focused }
            dispatched(service.setTextNode(tree, field.index, "测试中文"))
            expect("已输入") { snapshot -> snapshot.nodes.any { searchField(it) && it.text == "测试中文" } }
        }
        step("search") {
            click("搜索")
            expect("搜索结果")
        }
        step("swipe") {
            val (tree, list) = target { it.desc == "选项列表" && it.scrollable }
            check(tree.nodes.none { it.text == "阅读设置" })
            val box = list.bounds
            val x = box.exactCenterX()
            dispatched(service.gestureSwipe(x, box.top + box.height() * 0.85f, x, box.top + box.height() * 0.20f, 450L))
            target { it.clickable && it.text == "阅读设置" && box.contains(it.bounds.centerX(), it.bounds.centerY()) }
        }
        step("settings") {
            click("阅读设置")
            expect("设置页")
        }
        step("enable") {
            click("护眼模式")
            expect("已开启")
        }
        step("disable") {
            click("护眼模式")
            expect("已关闭")
        }
        step("image") {
            click("查看图片")
            target { it.desc == "操作结果" && it.text == "图片" }
            failure = "screenshot"
            val shot = captureAccessDisplay(service)
            try {
                val sample = shot.getPixel(shot.width / 2, shot.height / 6)
                File(targetContext.filesDir, "accessops.png").outputStream().use {
                    check(shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                }
                failure = "pixel"
                check((sample and 0xffffff) == 0x3c826b)
            } finally { shot.recycle() }
        }
        step("back") {
            expect("图片")
            dispatched(service.globalActionResult("BACK"))
            expect("已返回")
        }
        check(passed == 10)
    }

    private fun pages() {
        val app = host.application
        io.github.mangi.eta.data.repository.CharacterRepository.initialize(app)
        io.github.mangi.eta.data.repository.McpServerRepository.init(app)
        io.github.mangi.eta.data.repository.ScheduledTaskRepository.init(app)
        io.github.mangi.eta.data.repository.ProviderRepository.init(app)
        val routes = kotlinx.coroutines.runBlocking {
            val role = io.github.mangi.eta.data.repository.CharacterRepository.create(
                io.github.mangi.eta.agent.roleplay.CharacterCardCodec.create("观测员"))
            val server = io.github.mangi.eta.data.repository.McpServerRepository.add(
                io.github.mangi.eta.data.model.McpServerSetting("crawl", "本地天气示例", "https://weather.invalid", enabled = false), "")
            val task = io.github.mangi.eta.data.model.ScheduledTask("crawl", "整理每周笔记", "汇总本周的记录", enabled = false)
            io.github.mangi.eta.data.repository.ScheduledTaskRepository.saveTask(task)
            io.github.mangi.eta.data.repository.ProviderRepository.ensureBuiltInsMerged()
            val provider = io.github.mangi.eta.data.repository.ProviderRepository.allProviders().first()
            val catalog = io.github.mangi.eta.data.repository.CommunityCatalogRepository.loadLocal(app).providers.first()
            arrayOf(AppRoute.CharacterDetail(role.id), AppRoute.CharacterEditor(role.id), AppRoute.CharacterMemory(role.id),
                AppRoute.ScheduledTaskDetail(task.id), AppRoute.ScheduledTaskEditor(taskId = task.id),
                AppRoute.McpServerDetail(server.id), AppRoute.ModelProviderDetail(provider.id),
                AppRoute.CommunityCatalogProvider(catalog.id))
        }

        val pages = listOf(AppRoute.Home, AppRoute.Settings, AppRoute.AppearanceSettings, AppRoute.SettingsSearch,
        AppRoute.ModelProviders, AppRoute.ModelProviderNew(NewProviderType.OpenAiCompatible),
        AppRoute.ModelProviderNew(NewProviderType.Anthropic), AppRoute.ModelProviderNew(NewProviderType.Gemini),
        AppRoute.ModelProviderNew(NewProviderType.Custom),
        AppRoute.CommunityCatalog, AppRoute.ModelPresets, AppRoute.ConversationTitleSettings,
        AppRoute.ContextCompactionSettings, AppRoute.IslandCalibration, AppRoute.Poker, AppRoute.AssistantOverlaySettings, AppRoute.AssistantSettings,
            AppRoute.Tools, AppRoute.WebToolsSettings, AppRoute.McpServers,
        AppRoute.Subagents, AppRoute.SystemEnhance, AppRoute.Permissions, AppRoute.ActionSafety, AppRoute.ActionTimeline,
        AppRoute.EvidenceStorage, AppRoute.LocalDiagnostics, AppRoute.Usage, AppRoute.DataBackup,
            AppRoute.SpeechSettings, AppRoute.SpeechRecognition,
        AppRoute.SpeechSynthesis, AppRoute.SpeechOss, AppRoute.DesktopSessions, AppRoute.DesktopSchedules,
        AppRoute.DesktopBridgeSettings, AppRoute.DesktopChat("crawl"),
            AppRoute.Terminal, AppRoute.LinuxFiles("debian"),
        AppRoute.CommonTasks, AppRoute.Browser(),
            AppRoute.Tasks(), AppRoute.ScheduledTasks,
        AppRoute.ScheduledTaskEditor(), AppRoute.Skills, AppRoute.Memory, AppRoute.Characters, AppRoute.CharacterEditor(),
        AppRoute.CharacterPersona, AppRoute.ImageGenGallery, AppRoute.ImageGenSettings, AppRoute.LinuxEnvironment,
        AppRoute.SharedFolders, AppRoute.Workspace, AppRoute.Onboarding) + routes.toList() +
            io.github.mangi.eta.ui.SettingsCategory.entries.filter { it.direct == null }.map { AppRoute.SettingsCategory(it.name) }
        check(pages.size >= 57)
        for ((i, route) in pages.withIndex()) {
            // A previous root destination can exit the activity on Back. Start the next
            // independent probe only after the new host is resumed, never on a dead view.
            resumePageHost()
            sendStatus(1, Bundle().apply { putString("page", "$i " + route.javaClass.simpleName) })
            when (i) {
                10 -> command("cmd uimode night yes")
                20 -> {
                    // fontScale is intentionally absent from MainActivity.configChanges.
                    val old = host
                    command("settings put system font_scale 2.0")
                    awaitScaledHost(old)
                }
                28 -> rotateProbe(1)
                36 -> rotateProbe(0)
                44 -> command("wm size 1768x2208")
            }
            if (i == 10 || i == 20 || i == 28 || i == 36 || i == 44) awaitPageWindow(i)
            runOnMainSync {
                host.setContent {
                    key(i) { AgentAppTheme(AppearanceSettings(), true) {
                        AgentAppRoot(initialRoute = route)
                    } }
                }
            }
            waitForIdleSync()
            if (i == 0) awaitPageWindow(i)
            SystemClock.sleep(1300)
            check(!host.isFinishing && !host.isDestroyed)
            if (route is AppRoute.Browser) waitBrowser(true) else awaitPageContent(route)
            snap("page-$i-" + route.javaClass.simpleName)
            if (route != AppRoute.Home) {
                if (route is AppRoute.Browser) closeBrowser()
                else runOnMainSync { host.onBackPressedDispatcher.onBackPressed() }
                waitForIdleSync()
                sendStatus(1, Bundle().apply { putString("back", "$i finishing=" + host.isFinishing) })
            }
            SystemClock.sleep(500)
        }
    }
    private fun relativeTiming39(event: Long, start: Long): Long =
        if (event < 0 || event < start) -1 else event - start

    /** API 30–32 在中间挖孔岛显示时，通知栏必须能从时钟处拉下来。 */
    private fun verifyIslandShade(top: Int, height: Int) {
        val density = host.resources.displayMetrics.density
        val metrics = host.windowManager.currentWindowMetrics
        val statusHeight = CapsulePlacement.statusBarHeight(host.windowManager, density)
        // Calibrating the app's island leaves the emulated display's physical corner hole intact.
        // Start at the clock, just beyond that hole, still within the island's vertical touch band.
        val holes = host.display?.cutout?.boundingRects.orEmpty()
        val left = holes.filter { it.top < statusHeight && it.left < metrics.bounds.width() / 4 }
            .maxOfOrNull { it.right } ?: 0
        val x = maxOf((36 * density).toInt(), left + (22 * density).toInt())
        val y = (top + (minOf(top + height, statusHeight) - top) / 2).coerceIn(1, statusHeight - 1)
        check(x < metrics.bounds.width() / 3 && holes.none { it.contains(x, y) })
        val bottom = metrics.bounds.height() * 3 / 4
        fun awaitActive(packageName: String) {
            val end = SystemClock.uptimeMillis() + 4000
            while (SystemClock.uptimeMillis() < end) {
                if (driver.rootInActiveWindow?.packageName?.toString() == packageName) return
                SystemClock.sleep(80)
            }
            error("Notification shade focus did not change")
        }
        awaitActive(targetContext.packageName)
        try {
            sendStatus(1, Bundle().apply { putString("shadeStart42", "x=$x y=$y left=$left") })
            command("input swipe $x $y $x $bottom 450")
            awaitActive("com.android.systemui")
            snap("island-shade")
            sendStatus(1, Bundle().apply { putString("islandShade42", "systemui from clock x=$x y=$y") })
        } finally {
            command("cmd statusbar collapse")
        }
        awaitActive(targetContext.packageName)
    }

    private fun overlay() {
        lateinit var view: ComposeView
        lateinit var capsule: DesktopCapsuleWindow
        val taps = java.util.concurrent.atomic.AtomicInteger()
        val island = args.getString("cutout") == "yes"
        if (island) {
            command("settings put secure enabled_accessibility_services " +
                targetContext.packageName + "/io.github.mangi.eta.agent.accessibility.AgentAccessibilityService")
            command("settings put secure accessibility_enabled 1")
            val until = SystemClock.uptimeMillis() + 12000
            while (AgentAccessibilityService.current() == null && SystemClock.uptimeMillis() < until) {
                SystemClock.sleep(100)
            }
        }
        val windowHost = if (island) checkNotNull(AgentAccessibilityService.current()) else host
        val wm = checkNotNull(windowHost.getSystemService(WindowManager::class.java))
        val type = if (island) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        var tapOffset = 0
        val outsideY = host.windowManager.currentWindowMetrics.bounds.height() * 3 / 4
        // Same host/screen recording/size as the production overlay test. The
        // control changes only a blank view's colour on click. Record callback
        // time, not a claim that the display presented this frame.
        var controlEventAt = -1L
        var controlDispatchAt = -1L
        var controlDrawAt = -1L
        var controlChanged = false
        runOnMainSync {
            val control = object : View(host) {
                override fun onDraw(canvas: android.graphics.Canvas) {
                    super.onDraw(canvas)
                    canvas.drawColor(if (controlChanged) Color.GRAY else Color.WHITE)
                    if (controlChanged && controlDrawAt < 0) controlDrawAt = SystemClock.uptimeMillis()
                }
            }.apply {
                setOnTouchListener { _, event ->
                    if (event.actionMasked == android.view.MotionEvent.ACTION_UP) {
                        controlEventAt = event.eventTime
                        controlDispatchAt = SystemClock.uptimeMillis()
                    }
                    false
                }
                setOnClickListener {
                    controlChanged = true
                    invalidate()
                }
            }
            host.setContentView(control)
        }
        waitForIdleSync()
        val controlCommandAt = SystemClock.uptimeMillis()
        command("input tap 15 " + outsideY)
        val controlCommandEnd = SystemClock.uptimeMillis()
        SystemClock.sleep(500)
        runOnMainSync {
            sendStatus(1, Bundle().apply {
                putString("overlayControl39",
                    "commandMs=${controlCommandEnd - controlCommandAt}" +
                        " upEventMs=" + relativeTiming39(controlEventAt, controlCommandAt) +
                        " upDispatchMs=" + relativeTiming39(controlDispatchAt, controlCommandAt) +
                        " changedDrawMs=" + relativeTiming39(controlDrawAt, controlCommandAt))
            })
        }
        var hostUpEvent = -1L
        var hostUpDispatch = -1L
        var commandAt = -1L
        runOnMainSync {
            host.setContentView(View(host).apply {
                setBackgroundColor(Color.WHITE)
                setOnClickListener { taps.incrementAndGet() }
                setOnTouchListener { _, event ->
                    if (commandAt >= 0 && hostUpDispatch < 0 &&
                        event.actionMasked == android.view.MotionEvent.ACTION_UP) {
                        hostUpEvent = event.eventTime
                        hostUpDispatch = SystemClock.uptimeMillis()
                    }
                    false
                }
            })
            if (island) {
                val screen = checkNotNull(CameraHoles.screen(windowHost))
                val detected = CameraHoles.detected(windowHost, screen)
                val native = CapsulePlacement.resolve(windowHost, wm, type).island
                sendStatus(1, Bundle().apply {
                    putString("cutout", "screen=$screen detected=$detected nativeIsland=" + (native != null))
                })
                if (native == null) {
                    // AOSP's corner hole cannot fit both wings. Exercise the separate user calibration path.
                    // Do not label the corrected run as a native center-hole detection.
                    check(windowHost.getSystemService(android.hardware.display.DisplayManager::class.java)
                        ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.cutout != null)
                    val calibrated = CameraHole.guess(screen.size, windowHost.resources.displayMetrics.density)
                    check(CameraHoles.save(screen, calibrated))
                    sendStatus(1, Bundle().apply { putString("calibrated", calibrated.encode()) })
                }
                val plan = checkNotNull(CapsulePlacement.resolve(windowHost, wm, type).island)
                check(plan.top + plan.dropTop >= CapsulePlacement.statusBarHeight(wm, plan.density))
                // Aim for the left wing, never the physical camera or the transparent window margin.
                tapOffset = plan.holeX - plan.gap / 2 - plan.wing(0) / 2
            }
            capsule = DesktopCapsuleWindow(windowHost, wm, type,
                createView = { context, body ->
                    ComposeView(context).also {
                        view = it
                        it.setViewTreeLifecycleOwner(host)
                        it.setViewTreeViewModelStoreOwner(host)
                        it.setViewTreeSavedStateRegistryOwner(host)
                        it.setContent { AgentAppTheme(AppearanceSettings(),false) { body() } }
                    }
                }, onOpen = {})
            capsule.update(listOf(DesktopCapsuleTask("demo","Offline task")))
        }
        fun at(label: String): Int {
            SystemClock.sleep(900)
            var fits = false
            runOnMainSync {
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                val bounds = host.windowManager.currentWindowMetrics.bounds
                val rect = android.graphics.Rect(loc[0], loc[1], loc[0] + view.width, loc[1] + view.height)
                fits = capsule.showing && view.isAttachedToWindow && bounds.contains(rect)
                sendStatus(1, Bundle().apply { putString("geometry", "$label $rect / $bounds") })
            }
            snap(label)
            check(fits)
            return view.height
        }
        val start = at("appear")
        val point = IntArray(2)
        runOnMainSync { view.getLocationOnScreen(point) }
        if (island && android.os.Build.VERSION.SDK_INT < 33) verifyIslandShade(point[1], start)
        fun tap() = command("input tap " + (point[0]+view.width/2+tapOffset) + " " + (point[1]+start/2))
        tap()
        check(at("expanded") > start)
        val areas = mutableListOf<Long>()
        val resize = View.OnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            areas.add((r - l).toLong() * (b - t))
        }
        var expandedArea = -1L
        var firstShrinkAt = -1L
        var firstDrawAt = -1L
        var firstDrawAfterUpAt = -1L
        // Independent of the existing 500ms sampling window: a delayed shrink
        // remains observable, but cannot change its pass/fail status.
        val timingResize = View.OnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            if (commandAt >= 0 && firstShrinkAt < 0 && (r - l).toLong() * (b - t) < expandedArea)
                firstShrinkAt = SystemClock.uptimeMillis()
        }
        val timingDraw = android.view.ViewTreeObserver.OnDrawListener {
            if (commandAt >= 0) {
                val now = SystemClock.uptimeMillis()
                if (firstDrawAt < 0) firstDrawAt = now
                if (hostUpDispatch >= 0 && firstDrawAfterUpAt < 0) firstDrawAfterUpAt = now
            }
        }
        lateinit var drawObserver: android.view.ViewTreeObserver
        runOnMainSync {
            expandedArea = view.width.toLong() * view.height
            areas.add(expandedArea)
            view.addOnLayoutChangeListener(resize)
            view.addOnLayoutChangeListener(timingResize)
            drawObserver = view.viewTreeObserver
            drawObserver.addOnDrawListener(timingDraw)
            commandAt = SystemClock.uptimeMillis()
        }
        command("input tap 15 " + host.windowManager.currentWindowMetrics.bounds.height() * 3 / 4)
        val commandEnd = SystemClock.uptimeMillis()
        SystemClock.sleep(500)
        var settled = false
        runOnMainSync {
            view.removeOnLayoutChangeListener(resize)
            settled = view.height <= start && areas.zipWithNext().all { (a, b) -> a >= b }
        }
        sendStatus(1, Bundle().apply { putString("shrink", "areas=$areas settled500=$settled") })
        try {
            check(at("collapsed") <= start && settled && taps.get() == 1)
        } finally {
            runOnMainSync {
                view.removeOnLayoutChangeListener(timingResize)
                if (drawObserver.isAlive) drawObserver.removeOnDrawListener(timingDraw)
                else view.viewTreeObserver.removeOnDrawListener(timingDraw)
                sendStatus(1, Bundle().apply {
                    putString("overlayTiming39",
                        "commandMs=${commandEnd - commandAt}" +
                            " upEventMs=" + relativeTiming39(hostUpEvent, commandAt) +
                            " upDispatchMs=" + relativeTiming39(hostUpDispatch, commandAt) +
                            " firstShrinkMs=" + relativeTiming39(firstShrinkAt, commandAt) +
                            " firstDrawMs=" + relativeTiming39(firstDrawAt, commandAt) +
                            " firstDrawAfterUpMs=" + relativeTiming39(firstDrawAfterUpAt, commandAt) +
                            " settled500=$settled taps=${taps.get()}")
                })
            }
        }
        runOnMainSync { host.window.insetsController?.hide(WindowInsets.Type.statusBars()) }
        // The production watcher samples once per second then settles and tucks the window to 1px.
        SystemClock.sleep(2200)
        snap("fullscreen")
        check(view.height <= 1)
        runOnMainSync { host.window.insetsController?.show(WindowInsets.Type.statusBars()) }
        SystemClock.sleep(1000)
        check(at("restored") == start)
        for (rotation in listOf(1,0)) {
            rotateProbe(rotation)
            SystemClock.sleep(900)
            runOnMainSync { capsule.refit() }
            at("rotate$rotation")
        }
        if (!island && android.os.Build.VERSION.SDK_INT >= 36) {
            // Real Activity, WindowManager and status bar. Only container identity
            // and the desktop task are simulated on the Actions emulator.
            val container = io.github.mangi.eta.agent.device.HarmonyContainer
            val previous = container.forTest
            val task = listOf(DesktopCapsuleTask("demo", "Offline task"))
            lateinit var gate: OverlayOrientation
            val restored = java.util.concurrent.atomic.AtomicBoolean()
            fun rotate(wide: Boolean) {
                rotateProbe(if (wide) 1 else 0)
                val deadline = SystemClock.uptimeMillis() + 5000
                while (SystemClock.uptimeMillis() < deadline) {
                    val bounds = host.windowManager.currentWindowMetrics.bounds
                    if ((bounds.width() > bounds.height()) == wide) return
                    SystemClock.sleep(100)
                }
                error("Requested orientation not reached")
            }
            fun bars(show: Boolean) = runOnMainSync {
                val types = WindowInsets.Type.systemBars()
                if (show) host.window.insetsController?.show(types) else host.window.insetsController?.hide(types)
            }
            try {
                container.forTest = false
                rotate(true)
                runOnMainSync { capsule.refit() }
                bars(false)
                SystemClock.sleep(2500)
                snap("android-landscape-full")
                check(!host.window.decorView.rootWindowInsets.isVisible(WindowInsets.Type.statusBars()))
                check(view.height <= 1)
                bars(true)
                rotate(false)
                SystemClock.sleep(1200)
                runOnMainSync {
                    capsule.update(emptyList())
                    container.forTest = true
                    gate = OverlayOrientation(host) {
                        capsule.update(task)
                        restored.set(true)
                    }
                    check(!gate.check())
                    capsule.update(task)
                }
                at("container-portrait")
                rotate(true)
                runOnMainSync {
                    check(gate.check(capsule.covered))
                    capsule.update(emptyList())
                }
                SystemClock.sleep(700)
                check(!view.isAttachedToWindow && !capsule.showing)
                snap("container-landscape")
                val beforeTap = taps.get()
                command("input tap " + host.windowManager.currentWindowMetrics.bounds.centerX() + " 160")
                waitForIdleSync()
                check(taps.get() == beforeTap + 1)
                bars(false)
                SystemClock.sleep(900)
                snap("container-landscape-full")
                check(!host.window.decorView.rootWindowInsets.isVisible(WindowInsets.Type.statusBars()))
                check(!view.isAttachedToWindow && !capsule.showing)
                bars(true)
                rotate(false)
                val end = SystemClock.uptimeMillis() + 6000
                while (!restored.get() && SystemClock.uptimeMillis() < end) {
                    runOnMainSync { gate.check() }
                    SystemClock.sleep(150)
                }
                check(restored.get())
                at("container-restored")
                bars(false)
                SystemClock.sleep(2200)
                snap("container-portrait-full")
                check(!host.window.decorView.rootWindowInsets.isVisible(WindowInsets.Type.statusBars()))
                check(view.height <= 1)
            } finally {
                container.forTest = previous
                bars(true)
                rotate(false)
            }
        }
        if (island && args.getString("fold") == "yes") {
            check(android.os.Build.VERSION.SDK_INT == 37)
            // AOSP emulates a corner hole. Simulate two explicitly calibrated cameras
            // on the same task, not two independent starts of the capsule.
            runOnMainSync {
                host.setContent {
                    AgentAppTheme(AppearanceSettings(), true) {
                        AgentOverlayGlow(AgentOverlayState.Initial, ScreenCornerRadii(42f, 42f, 42f, 42f))
                    }
                }
            }
            val centers = mutableListOf<Int>()
            for ((width, height, tag) in listOf(Triple(1172, 2748, "outer"), Triple(2200, 2480, "inner"),
                Triple(1172, 2748, "refolded"))) {
                command("wm size ${width}x$height")
                val deadline = SystemClock.uptimeMillis() + 10_000
                while (SystemClock.uptimeMillis() < deadline) {
                    val screen = CameraHoles.screen(windowHost)
                    if (screen?.size?.width == width && screen.size.height == height &&
                        wm.currentWindowMetrics.bounds.width() == width) break
                    SystemClock.sleep(100)
                }
                val screen = checkNotNull(CameraHoles.screen(windowHost))
                check(screen.size.width == width && screen.size.height == height && screen.rotation == 0)
                val hole = CameraHole.guess(screen.size, windowHost.resources.displayMetrics.density)
                check(CameraHoles.save(screen, hole))
                runOnMainSync { capsule.refit() }
                at(tag)
                runOnMainSync {
                    val xy = IntArray(2).also(view::getLocationOnScreen)
                    val plan = checkNotNull(CapsulePlacement.resolve(windowHost, wm, type).island)
                    val x = xy[0] + view.width / 2 + plan.holeX
                    val y = xy[1] + plan.holeY
                    check(kotlin.math.abs(x - hole.centerX) <= 1 && kotlin.math.abs(y - hole.centerY) <= 1)
                    centers.add(x)
                    sendStatus(1, Bundle().apply { putString("fold42", "$tag x=$x y=$y") })
                }
            }
            check(centers[0] != centers[1] && centers[0] == centers[2])
        }
        runOnMainSync { capsule.update(emptyList()) }
        SystemClock.sleep(500)
        check(!view.isAttachedToWindow)
        snap("finished")
        if (island && android.os.Build.VERSION.SDK_INT >= 36) {
            // The next size launches a new instrumented process. Let this live service
            // unbind normally before instrumentation exits and its binder dies.
            checkNotNull(AgentAccessibilityService.current()).disableSelf()
            val until = SystemClock.uptimeMillis() + 5000
            while (AgentAccessibilityService.current() != null && SystemClock.uptimeMillis() < until) {
                SystemClock.sleep(50)
            }
            check(AgentAccessibilityService.current() == null) { "Overlay service still bound after teardown" }
            sendStatus(1, Bundle().apply { putString("overlayTeardown42", "unbound") })
        }
    }
}
