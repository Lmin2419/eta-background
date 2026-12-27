package io.github.mangi.eta.agent.device

import org.junit.Assert.*
import org.junit.Test

class InputPermissionTest {
    @Test fun classifyActualInputResponsesIncludingIncorrectSuccessCode() {
        for (line in listOf(
            "java.lang.SecurityException: Injecting to another application requires INJECT_EVENTS permission",
            "Permission Denial: injectInputEvent()",
            "sh: input: Permission denied",
            "SecurityException: injection forbidden",
        )) {
            assertTrue(InputPermission.denied(1, line))
            assertTrue(InputPermission.denied(0, line))
            assertFalse(InputPermission.denied(-1, line))
            assertFalse(InputPermission.denied(ShellActionOutcomePolicy.PROCESS_TIMEOUT_EXIT_CODE, line))
        }
    }

    @Test fun noGestureReplayOnUnrelatedFailure() {
        for (line in listOf("", "ROOT_REQUIRED", "INJECT_EVENTS granted", "SecurityException: cannot list packages",
            "Error: invalid arguments for command: tap", "InputManager rejected event")) {
            assertFalse(InputPermission.denied(1, line))
        }
    }
}
