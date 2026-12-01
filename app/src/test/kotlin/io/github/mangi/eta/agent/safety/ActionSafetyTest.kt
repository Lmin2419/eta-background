package io.github.mangi.eta.agent.safety

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 17.2：按钮文字识别、「用户回复后的下一轮才放行」、AI 不碰的应用怎么拦。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ActionSafetyTest {
    @Before fun reset() = CriticalActionLedger.clearForTest()

    private val bank = ProtectedApp("com.example.bank", "示例银行")
    private val all = ActionSafetySnapshot(listOf(bank), CriticalActionKind.entries.toSet())

    private fun gate(runId: String, snapshot: ActionSafetySnapshot = all, foreground: String? = "com.example.chat",
        uri: String? = null, clock: Long = 1_000_000L) =
        ActionSafetyGate("conv-1", runId, { snapshot }, { uri }, { foreground }, { clock })

    private fun args(vararg pairs: Pair<String, Any>) = JSONObject().apply { pairs.forEach { (k, v) -> put(k, v) } }

    @Test fun classifiesButtonsNotEntries() {
        assertEquals(CriticalActionKind.PAY, CriticalActions.classify("立即支付"))
        assertEquals(CriticalActionKind.PAY, CriticalActions.classify("确认转账"))
        assertEquals(CriticalActionKind.PAY, CriticalActions.classify("Pay now"))
        assertNull(CriticalActions.classify("支付宝"))
        assertNull(CriticalActions.classify("转账记录"))
        assertNull(CriticalActions.classify("支付设置"))
        assertNull(CriticalActions.classify("Payment"))
        assertEquals(CriticalActionKind.SEND, CriticalActions.classify("发送"))
        assertEquals(CriticalActionKind.SEND, CriticalActions.classify("发送(3)"))
        assertEquals(CriticalActionKind.SEND, CriticalActions.classify("Send"))
        assertNull(CriticalActions.classify("Sender"))
        assertEquals(CriticalActionKind.DELETE, CriticalActions.classify("删除"))
        assertEquals(CriticalActionKind.DELETE, CriticalActions.classify("删除聊天记录"))
        assertEquals(CriticalActionKind.DELETE, CriticalActions.classify("", "Delete"))
        assertNull(CriticalActions.classify("这条消息里提到了要删除的东西和别的很多说明文字"))
        assertNull(CriticalActions.classify("打开"))
    }

    @Test fun criticalActionNeedsAnotherTurn() {
        val target = { ActionTarget("立即支付", "", "com.example.shop") }
        val first = gate("run-1").check("tap_element", args("index" to 3), background = false, target = target)
        assertEquals("USER_CONFIRMATION_REQUIRED", first?.optString("code"))
        assertEquals("pay", first?.optString("kind"))
        // 同一轮里模型自己再试：仍然拦。
        assertEquals("USER_CONFIRMATION_REQUIRED", gate("run-1").check("tap", args("x" to 1, "y" to 2), false, target)?.optString("code"))
        // 用户回复后的下一轮：放行一次。
        assertNull(gate("run-2").check("tap_element", args("index" to 3), false, target))
        // 再下一次又要问。
        assertEquals("USER_CONFIRMATION_REQUIRED", gate("run-3").check("tap_element", args("index" to 3), false, target)?.optString("code"))
    }

    @Test fun confirmationExpiresAndKindsCanBeTurnedOff() {
        val target = { ActionTarget("删除", "", "com.example.notes") }
        assertTrue(gate("run-1", clock = 0L).check("tap_element", args(), false, target) != null)
        // 15 分钟后之前那次不算数，下一轮还要问。
        assertTrue(gate("run-2", clock = 16 * 60_000L).check("tap_element", args(), false, target) != null)
        val noDelete = ActionSafetySnapshot(listOf(bank), setOf(CriticalActionKind.PAY, CriticalActionKind.SEND))
        assertNull(gate("run-9", snapshot = noDelete).check("tap_element", args(), false, target))
    }

    @Test fun protectedAppsAreNotOpenedObservedOrTapped() {
        assertEquals("APP_PROTECTED", gate("r").check("launch_app", args("package_name" to bank.packageName), false) { null }?.optString("code"))
        assertEquals("APP_PROTECTED", gate("r").check("launch_app", args("app_name" to " 示例 银行 "), true) { null }?.optString("code"))
        assertNull(gate("r").check("launch_app", args("package_name" to "com.example.chat"), false) { null })
        assertEquals("APP_PROTECTED", gate("r", uri = bank.packageName).check("open_uri", args("uri" to "bank://pay"), false) { null }?.optString("code"))
        // 前台是受保护的应用：不观察、不操作；后台屏不看主屏的前台。
        assertEquals("APP_PROTECTED", gate("r", foreground = bank.packageName).check("observe_screen", args(), false) { null }?.optString("code"))
        assertNull(gate("r", foreground = bank.packageName).check("observe_screen", args(), true) { null })
        // 要点的元素属于受保护的应用。
        assertEquals("APP_PROTECTED", gate("r").check("tap_element", args(), true) { ActionTarget("确定", "", bank.packageName) }?.optString("code"))
        assertNull(gate("r").check("tap_element", args(), true) { ActionTarget("确定", "", "com.example.chat") })
    }
}
