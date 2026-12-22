package io.github.mangi.eta.agent.operate

import android.util.Base64
import io.github.mangi.eta.agent.model.AgentModelClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 33 号方案第 4 节：没有节点树的应用，看截图、按位置点，靠比画面知道点了有没有反应。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenPictureTest {
    private val phone = FakePhone(blind = FakePhone.ALL_APPS)
    private val asked = mutableListOf<Pair<String, Int>>()
    private val systems = mutableListOf<String>()

    private fun run(goal: String, app: String, vararg replies: String, on: FakePhone = phone): JSONObject {
        val left = ArrayDeque(replies.toList())
        val loop = ScreenLoop(tools = on, ask = { system, user, images -> systems += system; asked += user to images.size; left.removeFirstOrNull() ?: error("多问了一次：\n$user") },
            sees = true, attachImages = false, sleep = {})
        val result = loop.execute(AgentModelClient.ToolCall("c", ScreenOperator.NAME, JSONObject().put("goal", goal).put("app", app).toString()))
        assertTrue(result.images.isEmpty())
        return JSONObject(result.content)
    }

    private fun save(name: String, image: AgentModelClient.ModelImage) {
        val dir = File("build/reports/screen-picture").apply { mkdirs() }
        File(dir, name).writeBytes(Base64.decode(image.reference.substringAfter(";base64,"), Base64.DEFAULT))
    }

    /** 发出去的图右边补成了正方形，模型报的横向位置照整张图算。 */
    private fun shown(spot: Pair<Int, Int>): String = "[${spot.first * FakePhone.WIDTH / FakePhone.HEIGHT},${spot.second}]"
    private fun at(name: String): String = shown(phone.spotOf(name))

    @Test fun tapsAndTypesByPositionWhenThereAreNoNodes() {
        phone.launch("com.tencent.mm")
        val chat = at("张三")
        val box = FakePhone(blind = FakePhone.ALL_APPS).run { launch("com.tencent.mm"); stack.addLast("聊天:张三"); spotOf("field:chat") }
        val send = FakePhone(blind = FakePhone.ALL_APPS).run { launch("com.tencent.mm"); stack.addLast("聊天:张三"); typed["chat"] = "在吗"; spotOf("发送") }
        val result = run("给张三发：在吗", "微信",
            """{"do":[{"xy":$chat,"name":"张三"}]}""",
            """{"do":[{"xy":${shown(box)},"name":"输入框","type":"在吗","enter":true}]}""",
            """{"do":[{"xy":${shown(send)},"name":"发送"}]}""")
        // 每一屏都带着图问；写字先点输入框再写，聊天框不按回车；发送照样停下交回。
        assertEquals(listOf(1, 1, 1), asked.map { it.second })
        assertEquals("在吗", phone.typed["chat"])
        assertTrue(phone.sent.isEmpty())
        assertEquals("SENSITIVE", result.getString("stopped"))
        // 交回的位置是屏幕上的，主模型可以直接 tap。
        assertEquals(send.first.toFloat(), result.getJSONObject("next").getInt("x").toFloat(), 2f)
        assertTrue(systems.all { it == ScreenAsk.system(sees = true, only = true) })
        val steps = result.getJSONArray("steps")
        assertTrue(steps.getString(1), steps.getString(1).endsWith("→ 换了一屏"))
        assertTrue(steps.getString(2), "没有按回车" in steps.getString(2))
    }

    @Test fun aTapThatDoesNothingIsNoticedOnThePicture() {
        phone.launch("com.tencent.mm")
        val dead = at("文件传输助手")
        val result = run("看", "计算器", """{"do":[{"xy":[300,990],"name":"空白"}]}""", """{"do":[{"stop":"点了没反应"}]}""")
        assertTrue(result.getJSONArray("steps").getString(1).endsWith("→ 没有变化"))
        assertTrue("「空白」没有反应" in asked[1].first)
        assertTrue(dead.isNotEmpty())
    }

    @Test fun keysOnOneScreenshotAreTappedInOneGo() {
        phone.launch("com.miui.calculator")
        val keys = listOf("3", "3", "3", "×", "3", "=").joinToString(",") { """{"xy":${at(it)},"name":"$it"}""" }
        val result = run("333×3", "计算器", """{"do":[$keys]}""", """{"do":[{"done":"999"}]}""")
        assertTrue(result.toString(1), result.getBoolean("completed"))
        assertEquals("999", phone.display)
        assertEquals(2, result.getInt("requests"))
    }

    @Test fun positionsAreNeverReusedOnAnotherScreen() {
        phone.launch("com.tencent.mm")
        val chat = at("张三")
        run("进张三", "微信", """{"do":[{"xy":$chat,"name":"张三"},{"xy":[200,500],"name":"别的"}]}""", """{"do":[{"done":"到了"}]}""")
        assertEquals(1, phone.calls.count { it == "tap" })
    }

    /** 只有截图时没有编号可写；指到黑边里的也不点。 */
    @Test fun numbersAndSpotsOutsideThePictureAreAskedAgain() {
        val result = run("看", "微信", """{"do":[{"tap":"张三"}]}""", """{"do":[{"stop":"算了"}]}""")
        assertTrue("没有编号" in asked[1].first)
        assertEquals(ScreenLoop.MODEL_STOPPED, result.getString("stopped"))
        run("看", "微信", """{"do":[{"xy":[800,500],"name":"张三"}]}""", """{"do":[{"stop":"算了"}]}""")
        assertTrue("画面外面" in asked[3].first)
        assertEquals(0, phone.calls.count { it == "tap" })
    }

    @Test fun aBareConfirmMustSayWhatItIsAbout() {
        val result = run("看", "微信", """{"do":[{"xy":[200,500],"name":"确定"}]}""", """{"do":[{"xy":[200,500],"name":"确定（删除聊天记录）"}]}""")
        assertTrue("在问什么" in asked[1].first)
        assertEquals("SENSITIVE", result.getString("stopped"))
        assertEquals(0, phone.calls.count { it == "tap" })
    }

    /** 屏上有节点时，模型把「发送」说成别的名字也要停。 */
    @Test fun aNodeUnderThePositionStillCountsAsSensitive() {
        val seen = FakePhone()
        val send = FakePhone().run { launch("com.tencent.mm"); stack.addLast("聊天:张三"); typed["chat"] = "在吗"; spotOf("发送") }
        val result = run("给张三发：在吗", "微信", """{"do":[{"tap":"张三"},{"type":"在吗"}]}""", """{"do":[{"look":true}]}""",
            """{"do":[{"xy":${shown(send)},"name":"右下角的图标"}]}""", on = seen)
        assertEquals(listOf(0, 0, 1), asked.map { it.second })
        assertEquals("SENSITIVE", result.getString("stopped"))
        assertTrue(seen.sent.isEmpty())
    }

    @Test fun picturesAreComparedByCellsAndSentSmall() {
        phone.launch("com.tencent.mm")
        val first = phone.picture()
        save("wechat.png", first)
        val same = ScreenPicture.of(phone.picture())
        assertTrue(ScreenPicture.compare(ScreenPicture.of(first), same)!!.none)
        phone.launch("com.miui.calculator")
        val calculator = phone.picture()
        save("calculator.png", calculator)
        assertTrue(ScreenPicture.compare(same, ScreenPicture.of(calculator))!!.moved)
        phone.display = "3"
        val typed = ScreenPicture.compare(ScreenPicture.of(calculator), ScreenPicture.of(phone.picture()))!!
        // 只变了一个数字：算有变化，不算换了一屏。
        assertTrue("${typed.cells} ${typed.share}", !typed.none && !typed.moved)
        val sent = ScreenPicture.light(first)
        val light = sent.image
        save("light.jpg", light)
        // 补成正方形：屏幕占左边 1080/2400，黑边里的位置不算。
        assertEquals(999 to 500, sent.toScreen(450, 500))
        assertNull(sent.toScreen(700, 500))
        assertEquals(ScreenPicture.Sent(first).toScreen(300, 400), 300 to 400)
        assertEquals("image/jpeg", light.mimeType)
        assertTrue("${light.bytes}", light.bytes < 200_000)
        assertNull(ScreenPicture.of(AgentModelClient.ModelImage(reference = "x", mimeType = "image/png", bytes = 1)))
        assertTrue(HandBackLabels.vague("确定") && !HandBackLabels.vague("确定（删除照片）"))
        assertTrue(HandBackLabels.matches("确定（删除照片）") && HandBackLabels.matches("继续（支付 20 元）") && HandBackLabels.matches("发送(1)"))
        assertFalse(HandBackLabels.matches("确定（选好日期）"))
    }
}
