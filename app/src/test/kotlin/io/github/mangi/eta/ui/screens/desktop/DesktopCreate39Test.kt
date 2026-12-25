package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.agent.remote.desktopCreatedSessionId
import io.github.mangi.eta.agent.remote.safeDesktopError
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DesktopCreate39Test {
    @Test fun oldAndNewPluginMalformedResultNeverOpensPhantomConversation() {
        for (raw in listOf("null", "[]", "{}", """{"sessionId":null}""", """{"sessionId":"null"}""",
            """{"sessionId":"undefined"}""", """{"sessionId":" "}""", """{"sessionId":5}""")) {
            assertNull(raw, desktopCreatedSessionId(Json.parseToJsonElement(raw)))
        }
        assertEquals("new-id", desktopCreatedSessionId(Json.parseToJsonElement("""{"sessionId":"new-id"}""")))
    }

    @Test fun actualErrorCodesOrSpecificHostMessagesMapToUsefulHints() {
        assertEquals(DesktopFailureHint.SessionIdentity, desktopFailureHint("session-create/no-id", null))
        assertEquals(DesktopFailureHint.Workspace, desktopFailureHint("workspace/archived", "synthetic"))
        assertEquals(DesktopFailureHint.Preset, desktopFailureHint("preset/not-found", null))
        assertEquals(DesktopFailureHint.Login, desktopFailureHint("login/required", null))
        assertEquals(DesktopFailureHint.Model, desktopFailureHint("model/not-found", null))
        assertEquals(DesktopFailureHint.HostReady, desktopFailureHint("service/unavailable", null))
        assertEquals(DesktopFailureHint.DuplicateHost, desktopFailureHint("internal", "EADDRINUSE"))
        assertNull(desktopFailureHint("internal", "unclassified"))
    }

    @Test fun diagnosticCopiesDoNotExposeCompletePathsOrCredentials() {
        val raw = """
            ENOENT /home/fake/private workspace/log.txt
            Directory C:\Users\Fake\private workspace\notes.txt
            Missing /opt/synthetic/private/team
            Missing \\synthetic-server\private\folder
            URL https://fake-user:fake-password@example.invalid/path?key=synthetic-secret
            URL file:///synthetic/private/document.txt
            token: fake-token-value
        """.trimIndent()
        val scrubbed = safeDesktopError(raw)
        for (secret in listOf("private workspace", "log.txt", "notes.txt", "synthetic-server",
            "/opt", "document.txt", "fake-user", "fake-password", "synthetic-secret", "fake-token-value")) {
            assertFalse(secret, scrubbed.contains(secret, ignoreCase = true))
        }
        assertTrue(scrubbed.contains("ENOENT"))
        assertTrue(scrubbed.contains("Directory"))
        assertEquals(scrubbed, safeDesktopError(scrubbed))
    }
}
