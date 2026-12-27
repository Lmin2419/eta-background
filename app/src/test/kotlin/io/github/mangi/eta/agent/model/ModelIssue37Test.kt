package io.github.mangi.eta.agent.model

import org.junit.Assert.*
import org.junit.Test

class ModelIssue37Test {
    @Test fun errorsStayDistinctAndStructuredQuotaBeatsStatus() {
        val cases = mapOf("MODEL_CONNECTION_FAILED" to ModelIssue37.Network, "HTTP_401" to ModelIssue37.Key,
            "HTTP_402" to ModelIssue37.Balance, "HTTP_429" to ModelIssue37.Busy, "HTTP_404" to ModelIssue37.Missing,
            "HTTP_413" to ModelIssue37.Payload, "CONTEXT_OVERFLOW" to ModelIssue37.Context,
            "HTTP_503" to ModelIssue37.Outage, "HTTP_403" to ModelIssue37.Permission)
        for ((code, expected) in cases) {
            val text = ModelIssue37.describe(AgentModelFailure(code, false, "fixture"))
            assertEquals(expected, ModelIssue37.fromNotice(text))
        }
        val quota = AgentModelFailure.http(429, """{"error":{"code":"insufficient_quota"}}""")
        assertEquals(ModelIssue37.Balance, ModelIssue37.fromNotice(ModelIssue37.describe(quota)))
    }

    @Test fun unknownDiagnosticsHaveNoEmptyDialogAndPrivateFieldsStayOutOfCopy() {
        for (invalid in listOf("", "  ", "NULL", " null\n")) assertNull(ModelIssue37.diagnostic(invalid))
        val copied = checkNotNull(ModelIssue37.diagnostic("E_UNKNOWN user_token=sample-value\nhttps://example.org/sensitive"))
        assertTrue(copied.contains("E_UNKNOWN"))
        assertFalse(copied.contains("sample-value"))
        assertFalse(copied.contains("sensitive"))
    }

    @Test fun copiedDiagnosticNeverIncludesCommonCredentials() {
        for (sample in listOf("Bearer secret", "Authorization: Bearer secret", "?api_key=secret",
            "sk-secret", """{"token":"secret"}""", "X-API-KEY: secret")) {
            assertFalse(ModelIssue37.safe(sample).contains("secret"))
        }
        assertEquals(1024, ModelIssue37.safe("x".repeat(6000)).length)
    }
}
