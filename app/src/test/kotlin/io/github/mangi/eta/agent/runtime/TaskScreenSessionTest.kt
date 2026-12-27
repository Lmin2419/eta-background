package io.github.mangi.eta.agent.runtime

import io.github.mangi.eta.testing.awaitFor
import io.github.mangi.eta.agent.model.AgentModelClient
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskScreenSessionTest {
    @Test fun backUsesTheTaskObservationWithoutReopeningOrTakingAScreenshot() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = JSONObject(tools.execute(call("observe_screen", "{}"))!!.content)
        val result = JSONObject(tools.execute(call("press_key", JSONObject().put("button", "BACK")
            .put("observation_id", observed.getString("observation_id")).toString()))!!.content)
        assertTrue(result.getBoolean("ok"))
        // 按键后自动回看一次（等页面静下来 + 读树），模型不用再调 observe_screen。
        // 启动后自动回看（等静 + 读树），observe_screen 读树，按键前核对，按键，按键后回看。
        assertEquals(listOf("screen_open", "screen_wait", "screen_dump", "screen_dump", "screen_dump", "screen_key", "screen_wait", "screen_dump"),
            backend.names())
        assertTrue(result.getJSONObject("after").getString("observation_id") != observed.getString("observation_id"))
        assertEquals(4, backend.calls.last { it.name == "screen_key" }.arguments.getInt("code"))
        // 2026111623：返回键不点任何元素，带了旧编号也不拦（只核对屏幕和应用没变）；回车带旧编号仍被拒。
        assertTrue(JSONObject(tools.execute(call("press_key", """{"button":"BACK","observation_id":"old"}"""))!!.content).getBoolean("ok"))
        assertEquals(2, backend.names().count { it == "screen_key" })
        assertFalse(JSONObject(tools.execute(call("press_key", """{"button":"ENTER","observation_id":"old"}"""))!!.content).getBoolean("ok"))
        assertEquals(2, backend.names().count { it == "screen_key" })
    }

    @Test fun backCannotUseAnotherTasksObservationOrFallThroughToTheMainScreen() {
        val first = FakeBackend()
        val second = FakeBackend()
        val active = session(first)
        val unopened = session(second)
        active.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = JSONObject(active.execute(call("observe_screen", "{}"))!!.content)
        val args = JSONObject().put("button", "BACK").put("execution_location", "background")
            .put("observation_id", observed.getString("observation_id")).toString()
        assertTrue(JSONObject(active.execute(call("press_key", args))!!.content).getBoolean("ok"))
        assertEquals("BACKGROUND_SESSION_REQUIRED", JSONObject(unopened.execute(call("press_key", args))!!.content).getString("code"))
        assertTrue(second.calls.isEmpty())
    }

    @Test fun backStopsOnTakeoverOrGeometryChangeWithoutSendingAKey() {
        for (takenOver in listOf(true, false)) {
            val backend = FakeBackend()
            val tools = session(backend)
            tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
            val observed = JSONObject(tools.execute(call("observe_screen", "{}"))!!.content)
            backend.dumpResult = if (takenOver) """{"ok":false,"code":"APP_TAKEN_OVER"}""" else dumpJson(rotation = 1)
            val result = tools.execute(call("press_key", JSONObject().put("button", "BACK")
                .put("observation_id", observed.getString("observation_id")).toString()))!!
            assertFalse(JSONObject(result.content).getBoolean("ok"))
            assertFalse(backend.names().contains("screen_key"))
        }
    }

    @Test fun statusOnlyInspectsWithoutOpeningScreensOrPublishingObservationsAndRedactsOtherSessions() {
        val calls = mutableListOf<String>()
        val controller = AgentRunController()
        val task = TaskScreenSession("status", controller, object : ScreenToolBackend {
            override fun execute(name: String, arguments: String): String {
                calls += name
                return """{"engine":{"ok":true,"build":"test","token":"secret","sessions":[{"package":"private.other"}]},"session":{"mode":null,"display":-1},"observer":{"ok":false},"logs":"secret logs"}"""
            }
        }, { error("No screenshot") })
        val result = task.execute(call("observe_screen", """{"status_only":true,"execution_location":"background"}"""))!!
        val status = JSONObject(result.content)
        assertEquals(listOf("screen_state"), calls)
        assertTrue(status.getBoolean("status_only"))
        assertEquals("test", status.getJSONObject("engine").getString("build"))
        assertEquals(TaskExecutionLocation.FOREGROUND, task.currentLocation())
        assertFalse(status.has("observation_id"))
        assertFalse(result.content.contains("secret"))
        assertFalse(result.content.contains("private.other"))
    }

    @Test fun screenshotOnlyFailurePreservesTakeoverCodeAndRecovery() {
        val backend = FakeBackend()
        val task = session(backend)
        task.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        backend.shotResult = """{"ok":false,"code":"APP_TAKEN_OVER","recovery":{"next_action":"WAIT_FOR_USER"}}"""
        val result = JSONObject(task.execute(call("observe_screen", """{"include_ui_tree":false,"include_screenshot":true}"""))!!.content)
        assertEquals("APP_TAKEN_OVER", result.getString("code"))
        assertEquals("WAIT_FOR_USER", result.getJSONObject("recovery").getString("next_action"))
    }

    @Test fun swipeCanHoldBeforeDraggingWithoutAnotherPublicTool() {
        for (hold in listOf(0, 600)) {
            val backend = FakeBackend()
            val task = session(backend)
            task.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
            val observed = JSONObject(task.execute(call("observe_screen", "{}"))!!.content)
            val args = JSONObject().put("x1", 10).put("y1", 100).put("x2", 10).put("y2", 200)
                .put("coordinate_space", "display").put("hold_ms", hold)
                .put("observation_id", observed.getString("observation_id"))
            assertTrue(JSONObject(task.execute(call("swipe", args.toString()))!!.content).getBoolean("ok"))
            val gesture = backend.calls.last { it.name == "screen_swipe" || it.name == "screen_drag" }
            assertEquals(if (hold > 0) "screen_drag" else "screen_swipe", gesture.name)
            assertEquals(hold, gesture.arguments.optInt("hold_ms", 0))
            assertFalse(JSONObject(task.execute(call("swipe", args.toString()))!!.content).getBoolean("ok"))
        }
    }

    @Test fun malformedDragHoldIsRejectedBeforeInput() {
        for (hold in listOf<Any>(-1, 3001, 1.5, "500")) {
            val backend = FakeBackend()
            val task = session(backend)
            task.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
            val args = JSONObject().put("hold_ms", hold)
            assertEquals("INVALID_ARGUMENT", JSONObject(task.execute(call("swipe", args.toString()))!!.content).getString("code"))
            assertFalse(backend.names().any { it in setOf("screen_swipe", "screen_drag") })
        }
    }

    @Test fun nativeBackgroundInputCarriesShortFeedbackImagesAndStillInvalidatesTheOldObservation() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observation = JSONObject(tools.execute(call("observe_screen", """{"include_screenshot":true}"""))!!.content)
        backend.tapResult = """{"ok":true,"verified":false,"code":"ACTION_OUTCOME_UNKNOWN","operationMayHaveRun":true,"action_feedback":{"texts":[{"text":"校验失败"}]},"_feedback_images":[{"image":"AA==","width":540,"height":960}]}"""
        val args = JSONObject().put("x", 10).put("y", 10).put("coordinate_space", "screenshot")
            .put("observation_id", observation.getString("observation_id")).put("frame_id", "frame-1").toString()
        val result = tools.execute(call("tap", args))!!
        assertEquals("action_feedback", result.images.single().source)
        assertEquals("ACTION_OUTCOME_UNKNOWN", JSONObject(result.content).getString("code"))
        assertFalse(JSONObject(result.content).has("_feedback_images"))
        val retry = JSONObject(tools.execute(call("tap", args))!!.content)
        assertFalse(retry.getBoolean("ok"))
        assertEquals(1, backend.names().count { it == "screen_tap" })
    }

    @Test fun observationWithAScreenshotReadsNodesAndCapturesTogether() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val withImage = JSONObject(tools.execute(call("observe_screen", """{"include_screenshot":true}"""))!!.content)
        assertTrue(withImage.getBoolean("ok"))
        assertEquals(listOf(listOf("screen_dump", "screen_shot")), backend.batches)
        // A tree-only observation has nothing to run alongside and stays a single call.
        assertTrue(JSONObject(tools.execute(call("observe_screen", "{}"))!!.content).getBoolean("ok"))
        assertEquals(1, backend.batches.size)
    }

    private data class Call(val name: String, val arguments: JSONObject)

    private class FakeBackend : ScreenToolBackend {
        val calls = CopyOnWriteArrayList<Call>()
        @Volatile var openResult = """{"ok":true,"mode":"hidden","displayId":7,"display":7}"""
        @Volatile var dumpResult = dumpJson()
        @Volatile var shotResult = shotJson()
        @Volatile var tapResult = """{"ok":true,"accepted":true,"outcome":"CHANGED"}"""
        @Volatile var pressResult = """{"ok":true,"accepted":true}"""
        @Volatile var textResult = """{"ok":true,"accepted":true}"""
        @Volatile var keyResult = """{"ok":true}"""
        @Volatile var waitResult = """{"ok":true,"found":true}"""
        @Volatile var onExecute: ((String) -> Unit)? = null
        val batches = CopyOnWriteArrayList<List<String>>()

        override fun executeConcurrently(calls: List<Pair<String, String>>): List<String?> {
            batches += calls.map { it.first }
            return calls.map { (name, arguments) -> execute(name, arguments) }
        }

        override fun execute(name: String, arguments: String): String? {
            val json = runCatching { JSONObject(arguments) }.getOrDefault(JSONObject())
            calls += Call(name, json)
            onExecute?.invoke(name)
            return when (name) {
                "screen_open" -> openResult
                "screen_dump" -> dumpResult
                "screen_shot" -> shotResult
                "screen_tap", "screen_swipe", "screen_drag" -> tapResult
                "screen_press" -> pressResult
                "screen_text" -> textResult
                "screen_key" -> keyResult
                "screen_wait" -> waitResult
                "screen_finish" -> """{"ok":true}"""
                else -> """{"ok":false,"code":"UNKNOWN"}"""
            }
        }

        fun names(): List<String> = calls.map { it.name }
    }

    private fun session(
        backend: FakeBackend,
        controller: AgentRunController = AgentRunController(),
        rootAvailable: Boolean = true,
        locked: () -> Boolean = { false },
        pauseOnLock: Boolean = false,
    ): TaskScreenSession = TaskScreenSession(
        runId = "run-${System.nanoTime()}",
        controller = controller,
        backend = backend,
        readScreenshot = {
            AgentModelClient.ToolResult(
                content = """{"ok":true,"image_attached":true}""",
                images = listOf(AgentModelClient.ModelImage(
                    reference = "data:image/png;base64,AA==",
                    mimeType = "image/png",
                    bytes = 2,
                    width = 540,
                    height = 1200,
                )),
            )
        },
        rootAvailable = { rootAvailable },
        mainDisplayLocked = locked,
        pauseOnLock = pauseOnLock,
    )

    @Test
    fun ordinaryForegroundCallReturnsNullAndDoesNotTouchBackground() {
        val backend = FakeBackend()
        val tools = session(backend)
        assertNull(tools.execute(call("tap", """{"x":1,"y":2,"coordinate_space":"screen"}""")))
        assertNull(tools.execute(call("observe_screen", "{}")))
        assertEquals(TaskExecutionLocation.FOREGROUND, tools.currentLocation())
        assertTrue(backend.calls.isEmpty())
    }

    @Test
    fun backgroundObservationRequiresAnUnambiguousNonDefaultDisplayIdentity() {
        for (includeTree in listOf(true, false)) {
            for (invalidIdentity in listOf("missing", "main-screen", "conflicting")) {
                val backend = FakeBackend()
                val response = JSONObject(if (includeTree) backend.dumpResult else backend.shotResult)
                val geometry = response.getJSONObject("geometry")
                when (invalidIdentity) {
                    "missing" -> {
                        response.remove("displayId")
                        geometry.remove("displayId")
                    }
                    "main-screen" -> {
                        response.put("displayId", 0)
                        geometry.put("displayId", 0)
                    }
                    "conflicting" -> response.put("displayId", 99)
                }
                if (includeTree) backend.dumpResult = response.toString() else backend.shotResult = response.toString()
                val tools = session(backend)
                tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
                val observed = JSONObject(tools.execute(call(
                    "observe_screen",
                    JSONObject().put("include_ui_tree", includeTree).put("include_screenshot", !includeTree).toString(),
                ))!!.content)
                assertFalse("tree=$includeTree identity=$invalidIdentity: $observed", observed.getBoolean("ok"))
                assertFalse(observed.has("observation_id"))
                assertFalse(backend.names().contains("screen_tap"))
            }
        }
    }

    @Test
    fun backgroundLaunchObserveAndTapKeepOneTaskLocalObservation() {
        val backend = FakeBackend()
        val tools = session(backend)
        val launched = tools.execute(call(
            "launch_app",
            """{"package_name":"app.one","execution_location":"background"}""",
        ))!!
        assertTrue(JSONObject(launched.content).getBoolean("ok"))
        assertEquals(TaskExecutionLocation.BACKGROUND, tools.currentLocation())

        val observed = tools.execute(call(
            "observe_screen",
            """{"include_screenshot":true,"max_nodes":10}""",
        ))!!
        val observedJson = JSONObject(observed.content)
        assertTrue(observedJson.getBoolean("ok"))
        assertEquals("background", observedJson.getString("execution_location"))
        assertTrue(observedJson.getJSONObject("screenshot").getBoolean("attached"))
        assertEquals(1, observed.images.size)
        val observationId = observedJson.getString("observation_id")
        assertTrue(observationId.startsWith("bg-run-"))

        val tapped = tools.execute(call(
            "tap",
            """{"x":10,"y":20,"coordinate_space":"display","observation_id":"$observationId"}""",
        ))!!
        val tappedJson = JSONObject(tapped.content)
        assertTrue(tappedJson.getBoolean("ok"))
        assertEquals("background", tappedJson.getString("execution_location"))
        // 第一次是启动后的自动回看（默认上限）；之后都沿用观察时的 limit。
        assertEquals(listOf(60, 10, 10, 10), backend.calls.filter { it.name == "screen_dump" }.map { it.arguments.getInt("limit") })
        val tapCall = backend.calls.last { it.name == "screen_tap" }
        assertEquals(10, tapCall.arguments.getInt("x"))
        assertEquals(20, tapCall.arguments.getInt("y"))
        assertEquals("display", tapCall.arguments.getString("coordinate_space"))

        val repeated = tools.execute(call(
            "tap",
            """{"x":10,"y":20,"coordinate_space":"display","observation_id":"$observationId"}""",
        ))!!
        // 点完已自动登记了新的观察，旧编号被拒、不重放。
        assertEquals("OBSERVATION_MISMATCH", JSONObject(repeated.content).getString("code"))
        assertFalse(backend.calls.count { it.name == "screen_tap" } > 1)
    }

    @Test
    fun staticObservationRemainsValidWithoutTimeExpiry() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = tools.execute(call("observe_screen", "{}"))!!
        val id = JSONObject(observed.content).getString("observation_id")
        // 观察结果必须跨过旧的过期窗口仍可使用。
        val validAfter = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(80)
        check(awaitFor(1_000, { System.nanoTime() >= validAfter }))
        val tapped = tools.execute(call(
            "tap",
            """{"x":1,"y":1,"coordinate_space":"display","observation_id":"$id"}""",
        ))!!
        assertTrue(JSONObject(tapped.content).getBoolean("ok"))
    }

    @Test
    fun changedTreeInvalidatesTheOldObservationBeforeInput() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = tools.execute(call("observe_screen", "{}"))!!
        val id = JSONObject(observed.content).getString("observation_id")
        backend.dumpResult = dumpJson(text = "changed")

        val tapped = tools.execute(call(
            "tap_element",
            """{"index":0,"observation_id":"$id"}""",
        ))!!
        assertEquals("OBSERVATION_STALE", JSONObject(tapped.content).getString("code"))
        assertFalse(backend.calls.any { it.name == "screen_tap" })
    }

    @Test
    fun pauseResumeInvalidatesOldObservationWithoutReplayingInput() {
        val controller = AgentRunController()
        val backend = FakeBackend()
        val tools = session(backend, controller)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = tools.execute(call("observe_screen", "{}"))!!
        val id = JSONObject(observed.content).getString("observation_id")
        controller.pause()
        controller.resume()

        val tapped = tools.execute(call(
            "tap",
            """{"x":1,"y":1,"coordinate_space":"display","observation_id":"$id"}""",
        ))!!
        assertEquals("OBSERVE_AFTER_RESUME", JSONObject(tapped.content).getString("code"))
        assertFalse(backend.calls.any { it.name == "screen_tap" })
    }

    @Test
    fun uncertainTimeoutIsReturnedOnceAndNeverReplayed() {
        val backend = FakeBackend().apply {
            tapResult = """{"ok":false,"code":"TIMEOUT","operationMayHaveRun":true,"error":"timeout"}"""
        }
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = tools.execute(call("observe_screen", "{}"))!!
        val id = JSONObject(observed.content).getString("observation_id")

        val first = tools.execute(call(
            "tap",
            """{"x":1,"y":1,"coordinate_space":"display","observation_id":"$id"}""",
        ))!!
        assertEquals("TIMEOUT", JSONObject(first.content).getString("code"))
        assertEquals(1, backend.calls.count { it.name == "screen_tap" })

        val second = tools.execute(call(
            "tap",
            """{"x":1,"y":1,"coordinate_space":"display","observation_id":"$id"}""",
        ))!!
        // 结果不明也会自动回看、登记新的观察：旧编号被拒（不重放），换成 OBSERVATION_MISMATCH。
        assertEquals("OBSERVATION_MISMATCH", JSONObject(second.content).getString("code"))
        assertEquals(1, backend.calls.count { it.name == "screen_tap" })
    }

    @Test
    fun invalidDisplayCoordinateReturnsAStructuredError() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = tools.execute(call("observe_screen", "{}"))!!
        val id = JSONObject(observed.content).getString("observation_id")
        val result = tools.execute(call(
            "tap",
            """{"x":99999,"y":1,"coordinate_space":"display","observation_id":"$id"}""",
        ))!!
        assertEquals("INVALID_COORDINATE", JSONObject(result.content).getString("code"))
        assertFalse(backend.calls.any { it.name == "screen_tap" })
    }

    @Test
    fun explicitForegroundCannotSilentlyReplaceALiveBackgroundTask() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val result = tools.execute(call(
            "launch_app",
            """{"package_name":"app.two","execution_location":"foreground"}""",
        ))!!
        assertEquals("BACKGROUND_SESSION_ACTIVE", JSONObject(result.content).getString("code"))
        assertEquals(TaskExecutionLocation.BACKGROUND, tools.currentLocation())
        assertFalse(backend.calls.any { it.name == "screen_open" && it.arguments.optString("package") == "app.two" })
    }

    @Test
    fun android11PausesOnScreenOffAndDoesNotReplayWhenUnlocked() {
        val backend = FakeBackend()
        val controller = AgentRunController()
        var locked = false
        val screen = session(backend, controller, locked = { locked }, pauseOnLock = true)
        val launch = call("launch_app", """{"package_name":"app.one","execution_location":"background"}""")
        screen.execute(launch)
        val previous = backend.names()
        locked = true
        screen.onScreenOff()
        assertTrue(controller.isPaused)
        assertTrue(screen.pausedForLock())
        locked = false
        assertTrue(controller.isPaused)
        assertTrue(controller.resume())
        assertFalse(screen.pausedForLock())
        assertEquals(previous, backend.names())
        locked = true
        val rejected = JSONObject(screen.execute(call("observe_screen", "{}"))!!.content)
        assertEquals("SCREEN_LOCKED", rejected.getString("code"))
        assertTrue(screen.pausedForLock())
        assertEquals(previous, backend.names())
    }

    @Test
    fun android11CannotStartAnInvisibleBackgroundRunWhileAlreadyLocked() {
        val backend = FakeBackend()
        val screen = session(backend, locked = { true }, pauseOnLock = true)
        screen.onScreenOff()
        assertFalse(screen.pausedForLock())
        val result = screen.execute(call("launch_app", """{"package_name":"app.one"}"""))!!
        assertEquals("SCREEN_LOCKED", JSONObject(result.content).getString("code"))
        assertTrue(screen.pausedForLock())
        assertTrue(backend.calls.isEmpty())
    }

    @Test
    fun lockedMainScreenMovesAForegroundLaunchToTheBackgroundScreen() {
        val backend = FakeBackend()
        var locked = true
        val tools = session(backend, locked = { locked })
        val result = JSONObject(tools.execute(call("launch_app", """{"package_name":"com.tencent.mm"}"""))!!.content)
        assertTrue(result.getBoolean("ok"))
        assertTrue(result.getBoolean("moved_to_background"))
        assertEquals(TaskExecutionLocation.BACKGROUND, tools.currentLocation())
        assertEquals("com.tencent.mm", backend.calls.first { it.name == "screen_open" }.arguments.getString("package"))
        // 解锁后不会自己跑回主屏：同一任务继续在后台。
        locked = false
        assertEquals(TaskExecutionLocation.BACKGROUND, tools.currentLocation())
    }

    @Test
    fun lockedLaunchThatAlsoFailsInTheBackgroundStaysInTheForeground() {
        val backend = FakeBackend().apply { openResult = """{"ok":false,"code":"ENGINE_DOWN","error":"engine"}""" }
        val tools = session(backend, locked = { true })
        val result = JSONObject(tools.execute(call("launch_app", """{"package_name":"com.tencent.mm"}"""))!!.content)
        assertEquals("ENGINE_DOWN", result.getString("code"))
        assertTrue(result.getString("note").contains("前台要等用户解锁"))
        assertEquals(TaskExecutionLocation.FOREGROUND, tools.currentLocation())
    }

    @Test
    fun unlockedOrRootlessLaunchesStayOnTheMainScreen() {
        val backend = FakeBackend()
        assertNull(session(backend, locked = { false }).execute(call("launch_app", """{"package_name":"com.tencent.mm"}""")))
        assertNull(session(backend, rootAvailable = false, locked = { true })
            .execute(call("launch_app", """{"package_name":"com.tencent.mm"}""")))
        // 没给包名时没法在后台打开，交给前台（会按锁屏拒绝并说明怎么改后台）。
        assertNull(session(backend, locked = { true }).execute(call("launch_app", """{"app_name":"微信"}""")))
        assertTrue(backend.calls.isEmpty())
    }

    @Test
    fun backgroundLaunchFailureNeverFallsBackToMainScreen() {
        val backend = FakeBackend().apply { openResult = """{"ok":false,"code":"ENGINE_DOWN","error":"engine"}""" }
        val tools = session(backend)
        val result = tools.execute(call(
            "launch_app",
            """{"package_name":"app.one","execution_location":"background"}""",
        ))!!
        assertEquals("ENGINE_DOWN", JSONObject(result.content).getString("code"))
        assertEquals(TaskExecutionLocation.BACKGROUND, tools.currentLocation())
        assertEquals(listOf("screen_open"), backend.names())
        val followUp = tools.execute(call("tap", """{"x":1,"y":1,"coordinate_space":"display"}"""))!!
        assertEquals("BACKGROUND_OBSERVATION_REQUIRED", JSONObject(followUp.content).getString("code"))
        assertFalse(backend.calls.any { it.name == "screen_tap" })
    }

    @Test
    fun onscreenAdoptionIsRejectedAsBackgroundUnavailable() {
        val backend = FakeBackend().apply {
            openResult = """{"ok":true,"mode":"onscreen","displayId":0,"display":0}"""
        }
        val tools = session(backend)
        val result = tools.execute(call(
            "launch_app",
            """{"package_name":"app.one","execution_location":"background"}""",
        ))!!
        assertEquals("BACKGROUND_UNAVAILABLE", JSONObject(result.content).getString("code"))
        assertEquals(TaskExecutionLocation.BACKGROUND, tools.currentLocation())
    }

    @Test
    fun backgroundBackKeyUsesTheExistingEngineAndPasteStaysExplicitlyUnsupported() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = tools.execute(call("observe_screen", "{}"))!!
        val id = JSONObject(observed.content).getString("observation_id")

        val back = tools.execute(call(
            "press_key",
            """{"button":"BACK","observation_id":"$id"}""",
        ))!!
        assertTrue(JSONObject(back.content).getBoolean("ok"))
        val keyCall = backend.calls.last { it.name == "screen_key" }
        assertEquals(4, keyCall.arguments.getInt("code"))

        val paste = tools.execute(call("press_key", """{"button":"PASTE"}"""))!!
        assertTrue(paste.content, JSONObject(paste.content).getBoolean("ok"))
        assertEquals("background", JSONObject(paste.content).getString("execution_location"))
        assertEquals(279, backend.calls.last { it.name == "screen_key" }.arguments.getInt("code"))
        val panel = tools.execute(call("press_key", """{"button":"NOTIFICATIONS"}"""))!!
        assertEquals("BACKGROUND_UNSUPPORTED_OPERATION", JSONObject(panel.content).getString("code"))
        assertEquals(2, backend.calls.count { it.name == "screen_key" })
    }

    @Test
    fun appendingInAnAppWithoutNodesIsLeftToTheCursorInsteadOfBeingRefused() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        tools.execute(call("observe_screen", "{}"))
        // 有输入框节点、只是没有焦点：照旧要求指定。
        assertEquals("NODE_NOT_EDITABLE", JSONObject(tools.execute(call("type_text", """{"text":"补一句","mode":"append"}"""))!!.content).getString("code"))
        backend.dumpResult = JSONObject(backend.dumpResult).apply { getJSONArray("nodes").remove(1); put("count", 1) }.toString()
        tools.execute(call("observe_screen", "{}"))
        val typed = tools.execute(call("type_text", """{"text":"补一句","mode":"append"}"""))!!
        assertTrue(typed.content, JSONObject(typed.content).getBoolean("ok"))
        val sent = backend.calls.last { it.name == "screen_text" }.arguments
        assertTrue(sent.getBoolean("append"))
        assertEquals("补一句", sent.getString("text"))
    }

    @Test
    fun screenshotAndNodesFromDifferentDisplayAreRejected() {
        val backend = FakeBackend().apply {
            dumpResult = dumpJson().replace("\"displayId\": 7", "\"displayId\": 8")
        }
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = tools.execute(call("observe_screen", """{"include_screenshot":true}"""))!!
        assertEquals("BACKGROUND_OBSERVATION_CHANGED", JSONObject(observed.content).getString("code"))
        assertFalse(backend.calls.any { it.name == "screen_tap" })
    }

    @Test
    fun twoTaskSessionsKeepDifferentAppsAndObservations() {
        val firstBackend = FakeBackend().apply { dumpResult = dumpJson(text = "first") }
        val secondBackend = FakeBackend().apply { dumpResult = dumpJson(text = "second") }
        val first = session(firstBackend)
        val second = session(secondBackend)
        first.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        second.execute(call("launch_app", """{"package_name":"app.two","execution_location":"background"}"""))
        val firstId = JSONObject(first.execute(call("observe_screen", "{}"))!!.content).getString("observation_id")
        val secondId = JSONObject(second.execute(call("observe_screen", "{}"))!!.content).getString("observation_id")

        assertTrue(JSONObject(first.execute(call(
            "tap_element",
            """{"index":0,"observation_id":"$firstId"}""",
        ))!!.content).getBoolean("ok"))
        assertEquals("app.two", secondBackend.calls.first { it.name == "screen_open" }.arguments.getString("package"))
        assertTrue(JSONObject(second.execute(call(
            "tap_element",
            """{"index":0,"observation_id":"$secondId"}""",
        ))!!.content).getBoolean("ok"))
        assertEquals("app.one", firstBackend.calls.first { it.name == "screen_open" }.arguments.getString("package"))
    }

    @Test
    fun cancellationOfOneTaskDoesNotTerminateAnother() {
        val firstController = AgentRunController()
        val secondController = AgentRunController()
        // 页面一直没静下来（比如在放视频）：等待会一段一段地等，任务被停止时要马上结束。
        val entered = CountDownLatch(1)
        val busy = FakeBackend().apply {
            waitResult = """{"ok":false,"code":"UI_NOT_QUIET"}"""
        }
        val first = session(busy, firstController)
        val second = session(FakeBackend(), secondController)
        first.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        // 启动后的页面核对也会请求 screen_wait，计时从真正的 wait 开始。
        busy.onExecute = { name ->
            if (name == "screen_wait") {
                entered.countDown()
                check(awaitFor(2_000, { firstController.isCancelled }))
            }
        }
        var error: Throwable? = null
        val worker = Thread {
            try {
                first.execute(call("wait", """{"duration_ms":5000}"""))
            } catch (failure: Throwable) {
                error = failure
            }
        }
        worker.start()
        assertTrue(entered.await(1, TimeUnit.SECONDS))
        firstController.cancel("test")
        worker.join(2_000)
        assertFalse(worker.isAlive)
        assertTrue(error is AgentRunCancelledException)
        assertFalse(secondController.isCancelled)
        assertNotNull(second.execute(call("launch_app", """{"package_name":"app.two","execution_location":"background"}""")))
    }

    @Test
    fun realDumpFieldsSurviveTheNativeObservationConversion() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = JSONObject(
            tools.execute(call("observe_screen", """{"include_screenshot":true}"""))!!.content,
        )
        val nodes = observed.getJSONArray("ui_nodes")
        val button = nodes.getJSONObject(0)
        val edit = nodes.getJSONObject(1)
        assertEquals("android.widget.Button", button.getString("class"))
        assertEquals("app.one", button.getString("package"))
        assertTrue(button.getBoolean("clickable"))
        assertEquals("android.widget.EditText", edit.getString("class"))
        assertEquals("app.one", edit.getString("package"))
        assertEquals("app.one:id/input", edit.getString("view_id"))
        assertTrue(edit.getBoolean("editable"))
        assertTrue(edit.getBoolean("enabled"))
        assertEquals(16, edit.getJSONArray("actions").getInt(0))
    }

    @Test
    fun backgroundPasswordFieldStopsBeforeEditorOrPaste() {
        val backend = FakeBackend()
        backend.dumpResult = dumpJson().replace("\"edit\": true", "\"edit\": true, \"password\": true")
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val id = JSONObject(tools.execute(call("observe_screen", "{}"))!!.content).getString("observation_id")
        val result = tools.execute(call("type_text", """{"index":1,"text":"示例","observation_id":"$id"}"""))!!
        assertEquals("SENSITIVE_INPUT", JSONObject(result.content).getString("code"))
        assertFalse("screen_text" in backend.names())
    }

    @Test
    fun realEditableIndexTargetsTheInputByViewId() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = JSONObject(
            tools.execute(call("observe_screen", """{"include_screenshot":true}"""))!!.content,
        )
        val id = observed.getString("observation_id")
        val result = tools.execute(call(
            "type_text",
            """{"index":1,"text":"hello","observation_id":"$id"}""",
        ))!!
        assertTrue(JSONObject(result.content).getBoolean("ok"))
        val textCall = backend.calls.last { it.name == "screen_text" }
        assertEquals("app.one:id/input", textCall.arguments.getString("view_id"))
        assertFalse(textCall.arguments.has("index"))
    }

    @Test
    fun screenshotContractUsesScreenshotPixelsNotDisplayPixels() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = JSONObject(
            tools.execute(call("observe_screen", """{"include_screenshot":true}"""))!!.content,
        )
        val screenshot = observed.getJSONObject("coordinate_contract").getJSONObject("screenshot")
        assertEquals(540, screenshot.getInt("width"))
        assertEquals(1200, screenshot.getInt("height"))
        assertEquals(540, observed.getJSONObject("screenshot").getInt("width"))
        assertEquals(1200, observed.getJSONObject("screenshot").getInt("height"))
    }

    @Test
    fun screenshotCoordinatesAreCheckedAndScaledBeforeTheBackend() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = JSONObject(
            tools.execute(call("observe_screen", """{"include_screenshot":true}"""))!!.content,
        )
        val id = observed.getString("observation_id")
        val outside = tools.execute(call(
            "tap",
            """{"x":600,"y":10,"coordinate_space":"screenshot","frame_id":"frame-1","observation_id":"$id"}""",
        ))!!
        assertEquals("INVALID_COORDINATE", JSONObject(outside.content).getString("code"))
        assertFalse(backend.calls.any { it.name == "screen_tap" })

        val legal = tools.execute(call(
            "tap",
            """{"x":500,"y":1000,"coordinate_space":"screenshot","frame_id":"frame-1","observation_id":"$id"}""",
        ))!!
        assertTrue(JSONObject(legal.content).getBoolean("ok"))
        val tapCall = backend.calls.last { it.name == "screen_tap" }
        assertEquals(1000, tapCall.arguments.getInt("x"))
        assertEquals(2000, tapCall.arguments.getInt("y"))
    }

    @Test
    fun screenshotOnlyObservationRemainsUsableOnAnUnchangedScreen() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = JSONObject(
            tools.execute(call(
                "observe_screen",
                """{"include_ui_tree":false,"include_screenshot":true}""",
            ))!!.content,
        )
        assertTrue(observed.getBoolean("ok"))
        assertFalse(observed.getBoolean("ui_tree_read"))
        val id = observed.getString("observation_id")
        val tapped = tools.execute(call(
            "tap",
            """{"x":10,"y":20,"coordinate_space":"display","observation_id":"$id"}""",
        ))!!
        assertTrue(JSONObject(tapped.content).getBoolean("ok"))
        // 动作前核对只读几何（limit 0）；动作后的回看另读一次树。
        assertEquals(0, backend.calls.dropWhile { it.name != "screen_shot" }.first { it.name == "screen_dump" }.arguments.getInt("limit"))
        assertTrue(backend.calls.any { it.name == "screen_tap" })
    }

    @Test
    fun nodeAndScreenshotGeometryMismatchIsRejected() {
        val backend = FakeBackend().apply {
            dumpResult = dumpJson(rotation = 2)
            shotResult = shotJson(rotation = 0)
        }
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = tools.execute(call("observe_screen", """{"include_screenshot":true}"""))!!
        assertEquals("BACKGROUND_OBSERVATION_CHANGED", JSONObject(observed.content).getString("code"))
        assertFalse(backend.calls.any { it.name == "screen_tap" })
    }

    @Test
    fun rotationChangeInvalidatesTheOldObservationEvenWhenWidthAndHeightMatch() {
        for (includeTree in listOf(true, false)) {
            val backend = FakeBackend()
            val tools = session(backend)
            tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
            val observed = JSONObject(
                tools.execute(call(
                    "observe_screen",
                    """{"include_ui_tree":$includeTree,"include_screenshot":true}""",
                ))!!.content,
            )
            val id = observed.getString("observation_id")
            backend.dumpResult = dumpJson(rotation = 2)
            val result = tools.execute(call(
                "tap",
                """{"x":10,"y":20,"coordinate_space":"display","observation_id":"$id"}""",
            ))!!
            assertEquals("OBSERVATION_STALE", JSONObject(result.content).getString("code"))
            assertFalse(backend.calls.any { it.name == "screen_tap" })
        }
    }

    @Test
    fun displayIdChangeInvalidatesTheOldObservation() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = JSONObject(
            tools.execute(call("observe_screen", """{"include_screenshot":true}"""))!!.content,
        )
        val id = observed.getString("observation_id")
        backend.dumpResult = dumpJson(displayId = 8)
        val result = tools.execute(call(
            "tap",
            """{"x":10,"y":20,"coordinate_space":"display","observation_id":"$id"}""",
        ))!!
        assertEquals("OBSERVATION_STALE", JSONObject(result.content).getString("code"))
        assertFalse(backend.calls.any { it.name == "screen_tap" })
    }

    @Test
    fun uncertainOperationMayHaveRunAlwaysInvalidatesTheObservation() {
        val backend = FakeBackend()
        val tools = session(backend)
        tools.execute(call("launch_app", """{"package_name":"app.one","execution_location":"background"}"""))
        val observed = JSONObject(
            tools.execute(call("observe_screen", """{"include_screenshot":true}"""))!!.content,
        )
        val id = observed.getString("observation_id")
        backend.tapResult = """{"ok":false,"code":"GEOMETRY_CHANGED_DURING_OPERATION","operationMayHaveRun":true}"""
        tools.execute(call(
            "tap",
            """{"x":10,"y":20,"coordinate_space":"display","observation_id":"$id"}""",
        ))
        val retry = tools.execute(call(
            "tap",
            """{"x":10,"y":20,"coordinate_space":"display","observation_id":"$id"}""",
        ))!!
        assertEquals("OBSERVATION_MISMATCH", JSONObject(retry.content).getString("code"))
        assertEquals(1, backend.calls.count { it.name == "screen_tap" })
    }

    private fun call(name: String, arguments: String): AgentModelClient.ToolCall =
        AgentModelClient.ToolCall(id = name, name = name, argumentsJson = arguments)

    private companion object {
        fun dumpJson(text: String = "same", rotation: Int = 0, displayId: Int = 7): String = """
            {
              "ok": true,
              "displayId": $displayId,
              "geometry": {"displayId": $displayId, "width": 1080, "height": 2400, "rotation": $rotation, "density": 420},
              "count": 2,
              "nodes": [
                {"cls": "android.widget.Button", "pkg": "app.one", "text": "$text", "desc": "", "vid": "",
                 "edit": false, "click": true, "scrollable": false, "actions": [16], "enabled": true, "bounds": [0,0,100,100]},
                {"cls": "android.widget.EditText", "pkg": "app.one", "text": "", "desc": "input",
                 "vid": "app.one:id/input", "edit": true, "click": true, "scrollable": false, "actions": [16],
                 "enabled": true, "bounds": [0,200,500,300]}
              ]
            }
        """.trimIndent()

        fun shotJson(rotation: Int = 0, displayId: Int = 7): String = """
            {"ok":true,"path":"/tmp/bg-shot.png","frameId":"frame-1","displayId":$displayId,
             "width":540,"height":1200,"dims":"540x1200",
             "geometry":{"width":1080,"height":2400,"rotation":$rotation,"displayId":$displayId,
             "coordinateSpace":"display"},"scaleToDisplayX":2.0,"scaleToDisplayY":2.0}
        """.trimIndent()
    }
}
