package io.github.mangi.eta.agent.device.harmony

import android.content.Context
import org.robolectric.RuntimeEnvironment
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityKeeper
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.device.RootShellDeviceController
import io.github.mangi.eta.agent.tool.AgentToolCapabilities
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.concurrent.thread

/** 对着假的鸿蒙调试服务，从「点连接」一直走到「替你点按、打字、开应用」。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class HarmonyLinkTest {
    private val context = RuntimeEnvironment.getApplication() as Context
    private var phone: FakeHdcd? = null

    @Before fun setUp() {
        HarmonyContainer.forTest = true
        Prefs.initLocal(context)
        HarmonyLink.resetForTest()
        HarmonyLink.keyForTest = KEY
        HarmonyLink.findPort = { phone?.let { HdcEndpoint("127.0.0.1", it.port) } }
        HarmonyLink.desktop = { null }
        HarmonyLink.outsideHosts = { emptyList() }
    }

    @After fun tearDown() {
        phone?.close()
        HarmonyLink.resetForTest()
        HarmonyContainer.forTest = null
        Prefs.setPhoneSystem("")
    }

    /** 扮演电脑插件：按真插件的规矩回话，把字节搬到假手机那边（或者按 [refuse] 拒绝）。 */
    private inner class FakeDesktop(private val refuse: String? = null) : java.io.Closeable {
        val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
        private val server = java.net.ServerSocket(0, 5, java.net.InetAddress.getLoopbackAddress())
        val config = io.github.mangi.eta.agent.remote.DesktopBridgeConfig("http://127.0.0.1:${server.localPort}", "test-token-0123456789abcdef")

        init { thread(isDaemon = true) { while (true) { val app = runCatching { server.accept() }.getOrNull() ?: break; thread(isDaemon = true) { runCatching { serve(app) }; app.close() } } } }

        private fun serve(app: java.net.Socket) {
            val input = java.io.DataInputStream(app.getInputStream())
            val head = StringBuilder().apply { while (!endsWith("\r\n\r\n")) append(input.readByte().toInt().toChar()) }.toString()
            check("Authorization: Bearer test-token-0123456789abcdef" in head)
            val target = java.net.URLDecoder.decode(Regex("GET /v1/hdc\\?to=(\\S+)").find(head)!!.groupValues[1], "UTF-8").also { asked += it }
            val output = app.getOutputStream()
            val stale = target.endsWith(":$STALE_PORT")
            if (refuse != null || stale) return output.write("HTTP/1.1 ${refuse ?: "424 Phone Refused"}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            val key = Regex("Sec-WebSocket-Key: (\\S+)").find(head)!!.groupValues[1]
            val accept = java.util.Base64.getEncoder().encodeToString(java.security.MessageDigest.getInstance("SHA-1")
                .digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()))
            output.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                "Sec-WebSocket-Accept: $accept\r\nX-Hdc-Port: ${phone!!.port}\r\n\r\n").toByteArray())
            val far = java.net.Socket("127.0.0.1", phone!!.port)
            thread(isDaemon = true) {
                val buffer = ByteArray(70_000)
                runCatching {
                    while (true) {
                        val size = far.getInputStream().read(buffer).takeIf { it >= 0 } ?: break
                        val header = java.nio.ByteBuffer.allocate(10).put(0x82.toByte()).put(127).putLong(size.toLong()).array()
                        output.write(header + buffer.copyOf(size))
                    }
                }
                app.close()
            }
            while (true) {
                val opcode = input.readUnsignedByte() and 0x0f
                val short = input.readUnsignedByte() and 0x7f
                val size = when (short) { 126 -> input.readUnsignedShort(); 127 -> input.readLong().toInt(); else -> short }
                val mask = ByteArray(4).also(input::readFully)
                val body = ByteArray(size).also(input::readFully)
                body.indices.forEach { body[it] = (body[it].toInt() xor mask[it and 3].toInt()).toByte() }
                if (opcode == 8) break
                far.getOutputStream().write(body)
            }
            far.close()
        }

        override fun close() = server.close()
    }

    private fun connect(address: String = ""): HarmonyLink.State {
        assertTrue(HarmonyLink.connect(context, address))
        val deadline = System.currentTimeMillis() + 20_000
        while (HarmonyLink.state.value.let { it.busy || it.phase == HarmonyLink.Phase.READY && it.checks.isEmpty() }) {
            check(System.currentTimeMillis() < deadline) { "stuck at ${HarmonyLink.state.value}" }
            Thread.sleep(10)
        }
        return HarmonyLink.state.value
    }

    private fun answer(command: String): Pair<ByteArray, Int> = when {
        "dumpLayout" in command -> LAYOUT.toByteArray() to 0
        "snapshot_display" in command -> "${SHOT.size}\n".toByteArray() + SHOT to 0
        command == "bm dump -a" -> "ID: 100:\n\tcom.example.notes\n\tcom.ohos.sceneboard\n".toByteArray() to 0
        command.startsWith("bm dump -n com.example.notes") -> APP.toByteArray() to 0
        command.startsWith("bm dump -n") -> "error: failed to get information".toByteArray() to 0
        command.startsWith("aa start") -> "start ability successfully.\n".toByteArray() to 0
        "uiInput" in command -> "No Error\n".toByteArray() to 0
        "param get" in command -> "Phone 6.0.0\n".toByteArray() to 0
        else -> "ok\n".toByteArray() to 0
    }

    @Test fun findsThePortAsksForTrustOnceAndChecksEverything() {
        phone = FakeHdcd(trustDelayMs = 2_300, execute = ::answer)
        val seen = java.util.concurrent.CopyOnWriteArrayList<HarmonyLink.Phase>()
        assertTrue(HarmonyLink.connect(context))
        while (HarmonyLink.state.value.checks.isEmpty()) { seen += HarmonyLink.state.value.phase; check(seen.size < 4_000); Thread.sleep(5) }
        assertTrue("弹窗没人点时界面要提醒去点", HarmonyLink.Phase.TRUST in seen)
        assertEquals(listOf("system", "screenshot", "layout", "input", "apps"), HarmonyLink.state.value.checks.map { it.id })
        assertTrue(HarmonyLink.state.value.checks.toString(), HarmonyLink.state.value.checks.all { it.ok })
        assertEquals("PANG", phone!!.hostNames.first())
        // 断了以后再连，手机不再问。
        phone!!.dropConnections()
        Thread.sleep(50)
        connect()
        assertEquals(1, phone!!.prompts.get())
        assertTrue(phone!!.signatureModes.all { it })
    }

    @Test fun olderPhonesUseTheOlderSignature() {
        phone = FakeHdcd(pss = false, execute = ::answer)
        assertEquals(HarmonyLink.Phase.READY, connect().phase)
        assertEquals(listOf(false), phone!!.signatureModes)
    }

    @Test fun refusalAndMissingPortAreToldApart() {
        assertEquals(HarmonyLink.Problem.PORT_NOT_FOUND, connect().problem)
        phone = FakeHdcd(allow = false)
        val refused = connect()
        assertEquals(HarmonyLink.Problem.DENIED, refused.problem)
        assertTrue("要带上手机自己说的话", "E000003" in refused.detail)
        assertEquals("被拒绝后不再弹第二次", 1, phone!!.prompts.get())
        assertNull(HarmonyLink.screen())
        assertFalse(HarmonyLink.paired(context))
    }

    @Test fun aTypedPortWorksWhenTheSearchFindsNothing() {
        val server = FakeHdcd(execute = ::answer).also { phone = it }
        HarmonyLink.findPort = { null }
        assertEquals(HarmonyLink.Phase.READY, connect(server.port.toString()).phase)
        assertEquals("127.0.0.1:${server.port}", Prefs.harmonyLinkEndpoint())
    }

    @Test fun guiToolsReconnectByThemselvesAfterThePortChanged() {
        val before = AgentToolCapabilities.capture(context)
        assertEquals("ACCESSIBILITY_UNAVAILABLE", before.unavailableCode("tap"))
        assertFalse(AgentAccessibilityKeeper.ensureEnabledForGuiOperation(context).available)
        phone = FakeHdcd(execute = ::answer)
        connect()
        assertNull(AgentToolCapabilities.capture(context).unavailableCode("tap"))
        // 用户关掉又打开无线调试：旧连接断了，端口也换了。
        phone!!.close()
        phone = FakeHdcd(execute = ::answer)
        assertTrue(AgentAccessibilityKeeper.ensureEnabledForGuiOperation(context).available)
        assertNotNull(HarmonyLink.screen())
        phone!!.close()
        phone = null
        HarmonyLink.screen()!!.key(HarmonyScreen.KEY_BACK)
        val lost = AgentAccessibilityKeeper.ensureEnabledForGuiOperation(context)
        assertFalse(lost.available)
        assertTrue("要说清去哪里恢复", "无线调试" in lost.message)
    }

    @Test fun theScreenIsReadAndOperatedThroughTheLink() {
        phone = FakeHdcd(execute = ::answer)
        connect()
        phone!!.commands.clear()
        val controller = RootShellDeviceController(AndroidAgentLogger, rootAvailable = { false })
        val seen = controller.observe(includeScreenshot = false, includeUiTree = true, maxNodes = 60)
        val json = JSONObject(seen.content)
        assertTrue(json.getBoolean("ok"))
        assertEquals(1216, json.getJSONObject("screen").getInt("width"))
        assertEquals("com.example.notes", json.getJSONObject("focus").getString("package"))
        val nodes = seen.elementObservation!!.nodes
        assertEquals("应用的控件排在状态栏前面", listOf("标题", "搜索", "删除", "12:30"), nodes.map { it.text.ifBlank { it.hint } })
        assertEquals("看一次只跑一条命令", 1, phone!!.commands.size)

        // 截图比屏幕小时，按屏幕的坐标点。
        val withShot = controller.observe(includeScreenshot = true, includeUiTree = false, maxNodes = 60)
        assertNotNull(withShot.image)
        assertEquals("harmony", JSONObject(withShot.content).getJSONObject("screenshot").getString("source"))
        assertEquals(1216, withShot.coordinateSpace!!.screenWidth)

        fun last() = phone!!.commands.last()
        assertTrue(JSONObject(controller.tapElement(seen.elementObservation, nodes[2].index)).getBoolean("ok"))
        assertEquals("uitest uiInput click 600 1050", last())
        assertTrue(JSONObject(controller.replaceText("it's 好", nodes[1].index, seen.elementObservation)).getBoolean("ok"))
        assertEquals("uitest uiInput inputText 600 350 'it'\\''s 好'", last())
        assertTrue("替换前先全选删掉", phone!!.commands.any { it.endsWith("keyEvent 2072 2017") } && phone!!.commands.any { it.endsWith("keyEvent 2055") })
        assertTrue(JSONObject(controller.inputText("追加")).getBoolean("ok"))
        assertEquals("uitest uiInput inputText 600 350 '追加'", last())
        controller.pressKey("ENTER")
        assertEquals("uitest uiInput keyEvent 2054", last())
        controller.swipe(600, 2000, 600, 1000, 500)
        assertEquals("uitest uiInput swipe 600 2000 600 1000 2000", last())
        assertEquals("DEVICE_UNSUPPORTED", JSONObject(controller.pressKey("RECENTS")).getString("code"))
        assertTrue(JSONObject(controller.waitForPackage("com.example.notes", 2_000)).getBoolean("ok"))
        assertEquals("ACTION_OUTCOME_UNKNOWN", run {
            phone!!.close(); JSONObject(controller.tap(10, 10)).getString("code")
        })
    }

    @Test fun appsOpenByTheirMainAbility() {
        phone = FakeHdcd(execute = ::answer)
        connect()
        val screen = HarmonyLink.screen()!!
        assertEquals(0, screen.launch("com.example.notes").exitCode)
        assertEquals("aa start -b com.example.notes -a NotesAbility", phone!!.commands.last())
        assertEquals("APP_NOT_FOUND", screen.launch("com.example.missing").text)
        phone!!.commands.clear()
        screen.launch("com.a; rm -rf /")
        assertTrue("包名不对就不发命令", phone!!.commands.isEmpty())
    }

    /** 用户真机上的样子：端口和手机显示的一样，PANG 这边却没人在听。 */
    @Test fun whenTheContainerIsCutOffTheComputerPassesItOn() {
        HarmonyLink.findPort = { null }
        HarmonyLink.ownHosts = { listOf("127.0.0.1", OWN) }
        val free = java.net.ServerSocket(0).use { it.localPort }
        val alone = connect("127.0.0.1:$free")
        assertEquals("没配电脑时要说清不是填错了", HarmonyLink.Problem.ISOLATED, alone.problem)

        phone = FakeHdcd(trustDelayMs = 2_300, execute = ::answer)
        FakeDesktop().use { desktop ->
            HarmonyLink.desktop = { desktop.config }
            // 端口是旧的：电脑先按填的试，不通就去问手机。
            val linked = connect("127.0.0.1:$STALE_PORT")
            assertEquals(linked.toString(), HarmonyLink.Phase.READY, linked.phase)
            assertTrue(linked.viaDesktop && linked.checks.all { it.ok })
            assertEquals(listOf("$OWN:$STALE_PORT", OWN), desktop.asked)
            assertEquals("$OWN:${phone!!.port}", Prefs.harmonyLinkEndpoint())
            // 断了再连，直接走电脑，手机不再问。
            desktop.asked.clear()
            phone!!.dropConnections()
            Thread.sleep(50)
            HarmonyLink.screen()!!.key(HarmonyScreen.KEY_BACK)
            assertTrue(AgentAccessibilityKeeper.ensureEnabledForGuiOperation(context).available)
            assertEquals(listOf("$OWN:${phone!!.port}"), desktop.asked)
            assertEquals(1, phone!!.prompts.get())
            assertEquals(0, HarmonyLink.screen()!!.key(HarmonyScreen.KEY_BACK).exitCode)
        }
    }

    @Test fun whatTheComputerSaysIsPassedOn() {
        HarmonyLink.findPort = { null }
        HarmonyLink.ownHosts = { listOf("127.0.0.1", OWN) }
        val cases = mapOf("404 Not Found" to HarmonyLink.Problem.DESKTOP_OLD, "502 Bad Gateway" to HarmonyLink.Problem.DESKTOP_OFFLINE,
            "424 Phone Unreachable" to HarmonyLink.Problem.DESKTOP_ELSEWHERE, "428 Port Unknown" to HarmonyLink.Problem.PORT_NOT_FOUND)
        cases.forEach { (answer, problem) ->
            FakeDesktop(refuse = answer).use { desktop ->
                HarmonyLink.desktop = { desktop.config }
                assertEquals(answer, problem, connect().problem)
            }
        }
        // 电脑整个连不上。
        assertEquals(HarmonyLink.Problem.DESKTOP_OFFLINE, connect().problem)
    }

    /**
     * 用户在卓易通里填的是无线调试页上的 Wi-Fi 地址，连到的是容器自己；手机在 172.17.1.1（小白调试助手 v2.5.0 的说明）。
     * 填的地址不通就换手机真正的地址，不用用户自己知道，也不用电脑。
     */
    @Test fun insideTheContainerThePhoneIsAtItsOwnAddress() {
        assertEquals("172.17.1.1", HdcDiscovery.outsideHosts(context).first())
        HarmonyLink.findPort = { null }
        HarmonyLink.ownHosts = { listOf("127.0.0.3") }
        HarmonyLink.nobodyListens = { true }
        HarmonyLink.outsideHosts = { listOf("127.0.0.1") }
        HarmonyLink.desktop = { error("不该去找电脑") }
        phone = FakeHdcd(execute = ::answer)
        val linked = connect("127.0.0.3:${phone!!.port}")
        assertEquals(linked.toString(), HarmonyLink.Phase.READY, linked.phase)
        assertFalse(linked.viaDesktop)
        assertEquals("下次直接用通了的地址", "127.0.0.1:${phone!!.port}", Prefs.harmonyLinkEndpoint())
    }

    /** 手机那一侧直接拒绝是端口不对；哪边都没人理才是被隔开了。 */
    @Test fun aWrongPortIsNotCalledIsolation() {
        HarmonyLink.findPort = { null }
        HarmonyLink.ownHosts = { listOf("127.0.0.3") }
        HarmonyLink.nobodyListens = { true }
        HarmonyLink.desktop = { null }
        HarmonyLink.outsideHosts = { listOf("127.0.0.4") }
        val wrong = connect("127.0.0.3:$STALE_PORT")
        assertEquals(HarmonyLink.Problem.REFUSED, wrong.problem)
        assertEquals("试过哪些要写出来", "127.0.0.3:$STALE_PORT · 127.0.0.4:$STALE_PORT", wrong.detail)
        HarmonyLink.outsideHosts = { emptyList() }
        assertEquals(HarmonyLink.Problem.ISOLATED, connect("127.0.0.3:$STALE_PORT").problem)
    }

    /** 真插件对真客户端：两边各自拿假对象测过，还要确认对得上。 */
    @Test fun theRealPluginCarriesTheRealClient() {
        val plugin = java.io.File("../dsh-bridge/lib/server.js").canonicalFile
        val node = runCatching { ProcessBuilder("node", "--version").start().waitFor() == 0 }.getOrDefault(false)
        org.junit.Assume.assumeTrue("这台机器没有 node", node && plugin.isFile)
        phone = FakeHdcd(execute = ::answer)
        val script = """
            import { startServer } from '${plugin.toURI()}'
            import { HdcRelay } from '${plugin.resolveSibling("hdc-relay.js").toURI()}'
            const logger = { info() {}, warn(text) { console.error(text) }, error(text) { console.error(text) } }
            const hdcRelay = new HdcRelay({ logger, allow: () => ({ host: '127.0.0.1', port: ${phone!!.port} }) })
            const server = await startServer({ bridge: {}, token: 'test-token-0123456789abcdef', host: '127.0.0.1', port: 0, logger, hdcRelay })
            console.log(server.port)
        """.trimIndent()
        val process = ProcessBuilder("node", "--input-type=module", "-e", script).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        try {
            val port = process.inputStream.bufferedReader().readLine().trim().toInt()
            HarmonyLink.findPort = { null }
            HarmonyLink.ownHosts = { listOf(OWN) }
            HarmonyLink.desktop = { io.github.mangi.eta.agent.remote.DesktopBridgeConfig("http://127.0.0.1:$port", "test-token-0123456789abcdef") }
            val linked = connect()
            assertEquals(linked.toString(), HarmonyLink.Phase.READY, linked.phase)
            assertTrue(linked.viaDesktop && linked.checks.all { it.ok })
            assertEquals("$OWN:${phone!!.port}", Prefs.harmonyLinkEndpoint())
        } finally { process.destroy() }
    }

    @Test fun thePhoneSystemCanBeChosenByHand() {
        HarmonyContainer.forTest = null
        assertFalse(HarmonyContainer.active(context))
        HarmonyContainer.choose(harmony = true)
        assertTrue(HarmonyContainer.active(context) && HarmonyContainer.known)
        HarmonyContainer.choose(harmony = false)
        assertFalse(HarmonyContainer.active(context) || HarmonyContainer.known)
    }

    private companion object {
        const val OWN = "192.168.5.20"
        const val STALE_PORT = 1
        val KEY = HdcKey.generate()
        val SHOT: ByteArray by lazy {
            java.io.ByteArrayOutputStream().also {
                android.graphics.Bitmap.createBitmap(608, 1344, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it)
            }.toByteArray()
        }
        const val APP = "com.example.notes:\n{\"entryModuleName\":\"entry\",\"hapModuleInfos\":[{\"moduleName\":\"feature\",\"mainAbility\":\"Other\"}," +
            "{\"moduleName\":\"entry\",\"mainAbility\":\"NotesAbility\"}]}"
        fun node(type: String, bounds: String, extra: String = "", children: String = "") =
            """{"attributes":{"type":"$type","bounds":"$bounds","visible":"true","enabled":"true"$extra},"children":[$children]}"""
        val LAYOUT = node("root", "[0,0][1216,2688]", children = listOf(
            node("WindowScene", "[0,0][1216,120]", ""","bundleName":"com.ohos.sceneboard"""", node("Text", "[40,30][200,90]", ""","text":"12:30"""")),
            node("WindowScene", "[0,0][1216,2688]", ""","bundleName":"com.example.notes"""", listOf(
                node("Text", "[100,150][700,250]", ""","text":"标题""""),
                node("TextInput", "[100,300][1100,400]", ""","hint":"搜索","focused":"true","clickable":"true""""),
                node("Button", "[500,1000][700,1100]", ""","text":"删除","clickable":"true""""),
                node("Text", "[0,0][0,0]", ""","text":"看不见""""),
            ).joinToString(",")),
        ).joinToString(","))
    }
}
