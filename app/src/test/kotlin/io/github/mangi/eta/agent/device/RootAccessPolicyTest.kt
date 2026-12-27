package io.github.mangi.eta.agent.device

import io.github.mangi.eta.core.AgentLogger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootAccessPolicyTest {
    @Test fun suCommandRequestsMountMasterBeforeCommandFlag() {
        assertEquals(listOf("su", "-mm", "-c", "id -u"), RootAccess.command("id -u"))
    }

    @Test fun firstDetectionRequestsAndExistingAuthorizationIsRechecked() {
        assertTrue(shouldRequestRoot(explicit = false, attempted = false, wasGranted = false))
        assertTrue(shouldRequestRoot(explicit = false, attempted = true, wasGranted = true))
    }

    @Test fun denialStaysQuietUntilUserRequestsAgain() {
        assertFalse(shouldRequestRoot(explicit = false, attempted = true, wasGranted = false))
        assertTrue(shouldRequestRoot(explicit = true, attempted = true, wasGranted = false))
    }

    @Test fun availabilityDoesNotGrantRootWhileWaiting() {
        assertFalse(RootAccessState(suPresent = true, isChecking = true).isGranted)
        assertFalse(RootAccessState(RootAccessStatus.TIMED_OUT, suPresent = true).isGranted)
        assertTrue(RootAccessState(RootAccessStatus.GRANTED, suPresent = true).isGranted)
    }

    @Test fun transientOrPostGrantFailurePreservesPreviousAuthorizationWhileExplicitDenialClearsIt() {
        val unavailable = BoundedRootCommandExecutor.Result.failed("ROOT_UNAVAILABLE")
        val timedOut = BoundedRootCommandExecutor.Result(
            exitCode = -2,
            stdout = "",
            stderr = "",
            timedOut = true,
            truncated = false,
        )
        val postGrantCommandFailure = BoundedRootCommandExecutor.Result(
            exitCode = 1,
            stdout = "",
            stderr = "sh: environment failure",
            timedOut = false,
            truncated = false,
            rootGranted = true,
        )
        val denied = BoundedRootCommandExecutor.Result(
            exitCode = 1,
            stdout = "",
            stderr = "Permission denied",
            timedOut = false,
            truncated = false,
        )
        val granted = BoundedRootCommandExecutor.Result(
            exitCode = 0,
            stdout = "0\n",
            stderr = "",
            timedOut = false,
            truncated = false,
            rootGranted = true,
        )

        assertEquals(RootAccessStatus.UNAVAILABLE to true, classifyRootProbeOutcome(wasGranted = true, unavailable))
        assertEquals(RootAccessStatus.TIMED_OUT to true, classifyRootProbeOutcome(wasGranted = true, timedOut))
        assertEquals(RootAccessStatus.UNAVAILABLE to true, classifyRootProbeOutcome(wasGranted = true, postGrantCommandFailure))
        assertEquals(RootAccessStatus.UNAVAILABLE to false, classifyRootProbeOutcome(wasGranted = false, postGrantCommandFailure))
        assertEquals(RootAccessStatus.DENIED to false, classifyRootProbeOutcome(wasGranted = true, denied))
        assertEquals(RootAccessStatus.GRANTED to true, classifyRootProbeOutcome(wasGranted = false, granted))
    }

    @Test fun executorSeparatesPostGrantFailureFromSuDenial() {
        var deniedCount = 0
        BoundedRootCommandExecutor(
            logger = NoopAgentLogger,
            rootAvailable = { true },
            onRootDenied = { deniedCount++ },
            processStarter = { script ->
                val hostScript = script
                    .replace("[ \"\$(id -u)\" = 0 ]", "true")
                    .replace("/system/bin/sh", "/bin/sh")
                ProcessBuilder("/bin/sh", "-c", hostScript).redirectErrorStream(false).start()
            },
        ).use { executor ->
            val failedAfterGrant = executor.execute("echo 'subcommand error' >&2; exit 1")
            assertEquals(1, failedAfterGrant.exitCode)
            assertTrue(failedAfterGrant.rootGranted)
            assertEquals("subcommand error\n", failedAfterGrant.stderr)
            assertEquals(0, deniedCount)
            assertEquals(
                RootAccessStatus.UNAVAILABLE to true,
                classifyRootProbeOutcome(wasGranted = true, failedAfterGrant),
            )
        }

        BoundedRootCommandExecutor(
            logger = NoopAgentLogger,
            rootAvailable = { true },
            onRootDenied = { deniedCount++ },
            processStarter = {
                ProcessBuilder("/bin/sh", "-c", "echo 'Permission denied' >&2; exit 13")
                    .redirectErrorStream(false)
                    .start()
            },
        ).use { executor ->
            val deniedResult = executor.execute("id -u")
            assertEquals("ROOT_REQUIRED", deniedResult.errorCode)
            assertFalse(deniedResult.rootGranted)
            assertEquals(1, deniedCount)
            assertEquals(
                RootAccessStatus.DENIED to false,
                classifyRootProbeOutcome(wasGranted = true, deniedResult),
            )
        }
    }

    @Test fun autoRetryRunsOnlyForPreviouslyGrantedNonDeniedStatesAfterCooldown() {
        assertTrue(shouldAutoRetryOnUse(RootAccessStatus.UNAVAILABLE, wasGranted = true, elapsedSinceLastRetryMs = 5_000L))
        assertTrue(shouldAutoRetryOnUse(RootAccessStatus.TIMED_OUT, wasGranted = true, elapsedSinceLastRetryMs = 6_000L))
        assertTrue(shouldAutoRetryOnUse(RootAccessStatus.UNKNOWN, wasGranted = true, elapsedSinceLastRetryMs = 5_000L))
        assertFalse(shouldAutoRetryOnUse(RootAccessStatus.UNAVAILABLE, wasGranted = true, elapsedSinceLastRetryMs = 4_999L))
        assertFalse(shouldAutoRetryOnUse(RootAccessStatus.DENIED, wasGranted = true, elapsedSinceLastRetryMs = 10_000L))
        assertFalse(shouldAutoRetryOnUse(RootAccessStatus.GRANTED, wasGranted = true, elapsedSinceLastRetryMs = 10_000L))
        assertFalse(shouldAutoRetryOnUse(RootAccessStatus.UNAVAILABLE, wasGranted = false, elapsedSinceLastRetryMs = 10_000L))
    }

    @Test fun unsupportedOptionFallsBackOnceOnlyForTheProbe() {
        val options = RootCommandOptions()
        val invocations = mutableListOf<List<String>>()
        var denials = 0
        BoundedRootCommandExecutor(
            logger = NoopAgentLogger,
            rootAvailable = { true },
            onRootDenied = { denials++ },
            processStarter = {
                val args = options.command("id -u")
                invocations += args
                val diagnostic = if ("-mm" in args) "su: invalid option -- 'm'" else "Permission denied"
                ProcessBuilder("/bin/sh", "-c", "echo \"$diagnostic\" >&2; exit 1").start()
            },
        ).use { executor ->
            repeat(2) {
                val result = options.probe { executor.execute("id -u") }
                assertEquals("ROOT_REQUIRED", result.errorCode)
            }
        }
        assertEquals(2, denials)
        assertEquals(listOf(
            listOf("su", "-mm", "-c", "id -u"),
            listOf("su", "-c", "id -u"),
            listOf("su", "-c", "id -u"),
        ), invocations)
        assertEquals(listOf("su", "-c", "command"), options.command("command"))
    }

    @Test fun denialTimeoutAndOrdinaryFailureNeverChangeSuOptions() {
        val options = RootCommandOptions()
        var probes = 0
        for (code in listOf("ROOT_REQUIRED", "ROOT_UNAVAILABLE", "ROOT_OUTPUT_FAILED")) {
            options.probe { probes++; BoundedRootCommandExecutor.Result.failed(code) }
            assertEquals(listOf("su", "-mm", "-c", "id"), options.command("id"))
        }
        assertEquals(3, probes)
    }

    private object NoopAgentLogger : AgentLogger {
        override fun debug(message: () -> String) = Unit
        override fun info(message: String) = Unit
        override fun warn(message: String) = Unit
        override fun error(message: String, throwable: Throwable?) = Unit
    }
}
