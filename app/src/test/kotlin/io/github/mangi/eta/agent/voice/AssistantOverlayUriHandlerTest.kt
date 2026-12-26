package io.github.mangi.eta.agent.voice

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AssistantOverlayUriHandlerTest {
    @Test
    fun waitsForDismissalAndOnlyOpensWebDraftAndDialerWithANewTask() {
        for ((uri, action) in mapOf(
            "https://example.test/docs?q=1" to Intent.ACTION_VIEW,
            "http://example.test" to Intent.ACTION_VIEW,
            "mailto:someone@example.test" to Intent.ACTION_SENDTO,
            "tel:5550100" to Intent.ACTION_DIAL,
        )) {
            var afterDismiss: (() -> Unit)? = null
            var launched: Intent? = null
            val handler = AssistantOverlayUriHandler(
                dismiss = { afterDismiss = it },
                startActivity = { launched = it },
                onFailed = { fail("valid link") },
            )
            handler.openUri("  ${uri.replaceBefore(':', uri.substringBefore(':').uppercase())}  ")
            assertNull(launched)
            requireNotNull(afterDismiss).invoke()
            val intent = requireNotNull(launched)
            assertEquals(action, intent.action)
            assertEquals(uri, intent.dataString)
            assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
            if (action == Intent.ACTION_VIEW) assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
        }
    }

    @Test
    fun rejectsUnknownSchemesEmptyTargetsAndMisleadingAddressesWithoutDismissing() {
        val handler = AssistantOverlayUriHandler(
            dismiss = { fail("must remain visible") },
            startActivity = { fail("rejected link") },
            onFailed = { fail("not launched") },
        )
        for (uri in listOf("", "  ", "not a link", "https://", "http:///path", "tel:", "mailto:",
            "https://user@example.test", "https://bad host", "tel://host", "javascript:alert(1)",
            "intent://example.test", "file:///example", "content://example.test", "sms:5550100")) {
            handler.openUri(uri)
        }
    }

    @Test
    fun missingOrBlockedActivityReportsFailureWithoutThrowing() {
        for (failure in listOf(ActivityNotFoundException(), SecurityException())) {
            var errors = 0
            AssistantOverlayUriHandler(
                dismiss = { it() },
                startActivity = { throw failure },
                onFailed = { errors++ },
            ).openUri("https://example.test")
            assertEquals(1, errors)
        }
    }
}
