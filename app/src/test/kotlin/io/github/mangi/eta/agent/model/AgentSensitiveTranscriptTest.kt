package io.github.mangi.eta.agent.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentSensitiveTranscriptTest {
    @Test
    fun memoryToolArgumentsAndResultsAreAlwaysSensitive() {
        assertTrue(AgentSensitiveToolPolicy.isSensitive("memory_get"))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("memory_write"))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("search_coloros_memories"))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("search_notification_history"))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("recent_app_activity"))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("get_health_summary"))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("search_personal_orders"))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("search_bills"))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("mcp_server_search_deadbeef"))
    }

    @Test
    fun sensitiveToolArgumentsAndResultAreRemovedTogether() {
        val callId = "call_sensitive"
        val messages = listOf(
            AgentMessage.assistant(
                toolCalls = listOf(
                    AgentModelClient.ToolCall(
                        id = callId,
                        name = "set_setting",
                        argumentsJson = """{"namespace":"global","key":"demo","value":"敏感值"}""",
                    ),
                ),
            ),
            AgentMessage.ToolResult(
                toolCallId = callId,
                content = """{"ok":true,"password":"secret-value"}""",
            ),
        )

        val encoded = AgentConversationCodec.transcript(
            messages = messages,
            startIndex = 0,
            sensitiveToolCallIds = setOf(callId),
        ).joinToString { it.content + it.toolCallsJson }

        assertFalse(encoded.contains("敏感值"))
        assertFalse(encoded.contains("secret-value"))
        assertTrue(encoded.contains("redacted"))
        assertTrue(encoded.contains("未写入持久会话"))
    }

    @Test
    fun consolidatedToolsAreJudgedByTheActionTheyResolveTo() {
        // 有参数时按实际落到的子动作判断。
        assertFalse(AgentSensitiveToolPolicy.isSensitive("device_info", """{"target":"status"}"""))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("device_info", """{"target":"setting","namespace":"secure","key":"demo"}"""))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("personal_search", """{"source":"notification_history","query":"快递"}"""))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("read_credentials", """{"kind":"sms_code"}"""))
        // 看不出子动作（参数缺失、写错或不是 JSON）时按最严处理。
        assertTrue(AgentSensitiveToolPolicy.isSensitive("device_info", "{}"))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("device_info", """{"target":"nope"}"""))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("device_info", "not json"))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("device_info"))
        // 普通工具不受影响。
        assertFalse(AgentSensitiveToolPolicy.isSensitive("web_search", """{"query":"天气"}"""))
        assertTrue(AgentSensitiveToolPolicy.isSensitive("set_setting", "{}"))
    }

    @Test
    fun consolidatedSensitiveCallIsRedactedFromTranscript() {
        val callId = "call_consolidated"
        val messages = listOf(
            AgentMessage.assistant(
                toolCalls = listOf(
                    AgentModelClient.ToolCall(
                        id = callId,
                        name = "personal_search",
                        argumentsJson = """{"source":"messages","query":"银行卡尾号"}""",
                    ),
                ),
            ),
            AgentMessage.ToolResult(
                toolCallId = callId,
                content = """{"ok":true,"items":[{"body":"secret-sms-body"}]}""",
            ),
        )

        // 不传 sensitiveToolCallIds：只靠编码器按工具与参数自己认出敏感调用。
        val encoded = AgentConversationCodec.transcript(messages = messages, startIndex = 0)
            .joinToString { it.content + it.toolCallsJson }

        assertFalse(encoded.contains("银行卡尾号"))
        assertFalse(encoded.contains("secret-sms-body"))
        assertTrue(encoded.contains("redacted"))
    }
}
