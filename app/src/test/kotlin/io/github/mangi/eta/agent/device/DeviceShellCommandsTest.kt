package io.github.mangi.eta.agent.device

import io.github.mangi.eta.core.AndroidAgentLogger
import org.junit.Assert.*
import org.junit.Test

class DeviceShellCommandsTest {
    @Test fun unavailableRootNeverStartsAProcessAndBothFormatsRetainTheReason() {
        val commands = DeviceShellCommands(AndroidAgentLogger) { false }
        assertFalse(commands.isClosing)
        assertEquals(DeviceShellCommands.ShellTextResult(-1, "ROOT_REQUIRED"), commands.runSuText("true", 1))
        val binary = commands.runSuBytes("true", 1)
        assertEquals(-1, binary.exitCode)
        assertEquals("ROOT_REQUIRED", binary.stderr)
        assertEquals(0, binary.output.size)
        commands.close()
        commands.close()
        assertTrue(commands.isClosing)
    }
}
