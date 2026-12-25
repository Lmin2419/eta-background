package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.agent.remote.desktopCreatedSessionId
import io.github.mangi.eta.agent.remote.desktopCreatedSession
import io.github.mangi.eta.agent.remote.desktopLegacyWorkspaceCreatedSessionId
import io.github.mangi.eta.agent.remote.desktopRecoveredWorkspaceSession
import io.github.mangi.eta.agent.remote.DesktopBridgeException
import io.github.mangi.eta.agent.remote.DESKTOP_WORKSPACE_ATTACH_FAILED
import io.github.mangi.eta.agent.remote.desktopErrorDetail
import io.github.mangi.eta.agent.remote.safeDesktopError
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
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

    @Test fun knownTurnEndAndExplicitProviderStatusExplainRateLimitWithoutGuessing() {
        val item = io.github.mangi.eta.agent.remote.DesktopBridgeProtocol.parseItem(
            Json.parseToJsonElement(
                """{"k":"turn_end","seq":4,"turn":2,"reason":"error","message":"rate limited: try again later"}""",
            ).jsonObject,
        ) as io.github.mangi.eta.agent.remote.DesktopItem.TurnEnd
        assertEquals("rate limited: try again later", item.message)
        assertEquals(DesktopFailureHint.RateLimit, desktopFailureHint("", item.message))
        assertEquals(DesktopFailureHint.RateLimit, desktopFailureHint("error", item.message))
        for (code in listOf("429", "HTTP_429", "rate_limit_exceeded", "rate_limit_error")) {
            assertEquals(code, DesktopFailureHint.RateLimit, desktopFailureHint(code, null))
        }
        for (message in listOf("HTTP 429", "429 Too Many Requests", "HTTP 429: Too Many Requests")) {
            assertEquals(message, DesktopFailureHint.RateLimit, desktopFailureHint("", message))
        }
        for (message in listOf("The quota may be rate limited", "Please inspect rate limited: try again later",
            "rate limited: try again later but recovered", "read line 429", "job 429 failed", "not rate limited",
            "HTTP 4290", "429", "HTTP 429 is merely an example")) {
            assertNull(message, desktopFailureHint("", message))
        }
        assertNull(desktopFailureHint("offline", item.message))
        assertNull(desktopFailureHint("not-found", item.message))
        assertEquals(DesktopFailureHint.Workspace, desktopFailureHint("workspace/archived", item.message))
        assertEquals(DesktopFailureHint.WorkspaceMovedUnconfirmed, desktopFailureHint(DESKTOP_WORKSPACE_ATTACH_FAILED, item.message))
        assertEquals(DesktopFailureHint.Key, desktopFailureHint("internal", "missing API key"))
        val detail = DesktopBridgeException("error", requireNotNull(item.message)).diagnosticDetail
        assertEquals(item.message, detail)
        assertFalse(DesktopFailureHint.RateLimit.chooseModel)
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

    @Test fun exactLegacyAttachErrorRecoversOnlyKnownCreatedId() {
        val code = DESKTOP_WORKSPACE_ATTACH_FAILED
        val raw = """session "created-abc_39" was created but could not attach to workspace "old": its cwd resolves to 'E:\Projects\New Folder'"""
        assertEquals("created-abc_39", desktopLegacyWorkspaceCreatedSessionId(code, raw))
        assertEquals("created-abc_39", desktopLegacyWorkspaceCreatedSessionId(code, raw.replace("was created", "was forked")))
        assertNull(desktopLegacyWorkspaceCreatedSessionId(code, raw.replace("was created", "might be forked")))
        assertNull(desktopLegacyWorkspaceCreatedSessionId("internal", raw))
        assertNull(desktopLegacyWorkspaceCreatedSessionId(code, "please inspect: " + raw))
        assertNull(desktopLegacyWorkspaceCreatedSessionId(code, raw.replace("created-abc_39", "undefined")))
        assertNull(desktopLegacyWorkspaceCreatedSessionId(code, "workspace moved, session id is created-abc_39"))
        val recovered = desktopRecoveredWorkspaceSession(DesktopBridgeException(code, raw))!!
        assertEquals("created-abc_39", recovered.sessionId)
        assertTrue(recovered.workspaceMoved)
        assertNull(desktopRecoveredWorkspaceSession(DesktopBridgeException("other", raw)))
        assertEquals(DesktopFailureHint.WorkspaceMovedUnconfirmed, desktopFailureHint(code, "missing id"))
    }

    @Test fun newPluginMarksRelocationOnActualResultOnly() {
        val normal = desktopCreatedSession(Json.parseToJsonElement("""{"sessionId":"abc"}"""))!!
        assertFalse(normal.workspaceMoved)
        val moved = desktopCreatedSession(Json.parseToJsonElement("""{"sessionId":"abc","workspaceMoved":{}}"""))!!
        assertEquals("abc", moved.sessionId)
        assertTrue(moved.workspaceMoved)
        assertNull(desktopCreatedSession(Json.parseToJsonElement("""{"workspaceMoved":{}}""")))
        assertFalse(desktopCreatedSession(Json.parseToJsonElement("""{"sessionId":"abc","workspaceMoved":"yes"}"""))!!.workspaceMoved)
    }

    @Test fun relocationDetailsKeepDriveAndFolderNamesButNeverShowAccountOrToken() {
        val raw = """
            session "created-id" was created but could not attach to workspace "old": its cwd resolves to 'E:\Projects\New Folder'
            old F:\Users\Private Name\Old Folder\project
            new /home/private-user/Repo Folder/project
            new /Users/PrivateMac/Repo Folder/project
            Authorization: Bearer fake-credential
            token: secret-value
            sk-fake_key
        """.trimIndent()
        val redacted = desktopErrorDetail(DESKTOP_WORKSPACE_ATTACH_FAILED, raw)
        for (expected in listOf("E:\\Projects\\New Folder", "F:\\Users\\•••\\Old Folder", "/home/•••/Repo Folder", "/Users/•••/Repo Folder")) {
            assertTrue(expected, redacted.contains(expected))
        }
        for (secret in listOf("Private Name", "private-user", "PrivateMac", "fake-credential", "secret-value", "sk-fake_key")) {
            assertFalse(secret, redacted.contains(secret, ignoreCase = true))
        }
        assertEquals(redacted, desktopErrorDetail(DESKTOP_WORKSPACE_ATTACH_FAILED, redacted))
    }


    @Test fun ordinaryErrorKeepsSummaryAndOnlyShowsSanitizedPathsInLocalDetails() {
        val raw = """
            ENOENT F:\Users\Sample Account\Project Folder\doc.txt
            Missing /home/sample-user/Repo Folder/log.txt
            file:///E:/Users/Encoded%20Name/Project%20Folder/doc.txt?access_token=private-query
            file://sample:password@server/share/folder/document.txt
            https://account:private-pass@example.invalid/?token=private-url
            Authorization: Bearer private-bearer
            api_key: sk-private-key
        """.trimIndent()
        val error = DesktopBridgeException("workspace/not-found", raw)
        val summary = error.message.orEmpty()
        val detail = error.diagnosticDetail
        assertFalse(summary.contains("Project Folder"))
        assertFalse(summary.contains("Repo Folder"))
        assertFalse(summary.contains("Project%20Folder"))
        for (part in listOf("F:\\Users\\•••\\Project Folder\\doc.txt", "/home/•••/Repo Folder/log.txt",
            "file:///E:/Users/•••/Project%20Folder/doc.txt", "file://•••@server/share/folder/document.txt")) {
            assertTrue(part, detail.contains(part))
        }
        for (secret in listOf("Sample Account", "sample-user", "Encoded%20Name", "sample:password",
            "private-query", "private-pass", "private-url", "private-bearer", "sk-private-key")) {
            assertFalse(secret, detail.contains(secret, ignoreCase = true))
            assertFalse(secret, summary.contains(secret, ignoreCase = true))
        }
        assertNull(error.workspaceCreatedSessionId)
        assertEquals(DesktopFailureHint.Workspace, desktopFailureHint(error.code, error.message))
    }

}
