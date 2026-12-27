package io.github.mangi.eta.hook.system

import io.github.mangi.eta.config.AssistantControlProtocol
import io.github.mangi.eta.config.PowerAssistantTarget
import io.github.mangi.eta.core.ModuleConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantBindingTest {
    @Test
    fun `OEM target has no managed assistant binding`() {
        assertNull(assistantBindingFor(PowerAssistantTarget.OEM))
        assertFalse(
            shouldConfigureAssistant(
                autoConfigEnabled = true,
                target = PowerAssistantTarget.OEM,
            ),
        )
    }

    @Test
    fun `Gemini and Eta use their own packages and components`() {
        val gemini = requireNotNull(assistantBindingFor(PowerAssistantTarget.GEMINI))
        val eta = requireNotNull(assistantBindingFor(PowerAssistantTarget.ETA))

        assertEquals(ModuleConfig.GOOGLE_PACKAGE, gemini.packageName)
        assertEquals(ModuleConfig.GOOGLE_ASSISTANT_COMPONENT, gemini.componentName)
        assertEquals(ModuleConfig.ETA_PACKAGE, eta.packageName)
        assertEquals(ModuleConfig.ETA_VOICE_INTERACTION_COMPONENT, eta.componentName)
        // etax: applicationId 与源码包名不同，短名只在类名落在应用包内时才省略前缀。
        val serviceClass = "io.github.mangi.eta.agent.voice.EtaVoiceInteractionService"
        val expectedShort = if (serviceClass.startsWith("${ModuleConfig.ETA_PACKAGE}.")) {
            "${ModuleConfig.ETA_PACKAGE}/${serviceClass.removePrefix(ModuleConfig.ETA_PACKAGE)}"
        } else {
            "${ModuleConfig.ETA_PACKAGE}/$serviceClass"
        }
        assertEquals(expectedShort, eta.shortComponentName)
        assertEquals(ModuleConfig.GOOGLE_ASSISTANT_COMPONENT, gemini.shortComponentName)
        assertTrue(
            isSameComponentName(
                eta.componentName,
                expectedShort,
            ),
        )
        assertFalse(
            isSameComponentName(
                eta.componentName,
                gemini.componentName,
            ),
        )
    }

    @Test
    fun `automatic configuration requires enabled switch and unchanged target`() {
        assertTrue(
            isAssistantConfigurationCurrent(
                autoConfigEnabled = true,
                expectedTarget = PowerAssistantTarget.GEMINI,
                currentTarget = PowerAssistantTarget.GEMINI,
            ),
        )
        assertFalse(
            isAssistantConfigurationCurrent(
                autoConfigEnabled = false,
                expectedTarget = PowerAssistantTarget.GEMINI,
                currentTarget = PowerAssistantTarget.GEMINI,
            ),
        )
        assertFalse(
            isAssistantConfigurationCurrent(
                autoConfigEnabled = true,
                expectedTarget = PowerAssistantTarget.GEMINI,
                currentTarget = PowerAssistantTarget.ETA,
            ),
        )
    }

    @Test
    fun `preference changes configure managed targets and restore OEM`() {
        assertEquals(
            AssistantSelectionAction.CONFIGURE_MANAGED,
            assistantSelectionAction(true, PowerAssistantTarget.GEMINI),
        )
        assertEquals(
            AssistantSelectionAction.CONFIGURE_MANAGED,
            assistantSelectionAction(true, PowerAssistantTarget.ETA),
        )
        assertEquals(
            AssistantSelectionAction.NONE,
            assistantSelectionAction(false, PowerAssistantTarget.GEMINI),
        )
        assertEquals(
            AssistantSelectionAction.RESTORE_OEM,
            assistantSelectionAction(false, PowerAssistantTarget.OEM),
        )
    }

    @Test
    fun `configuration coordinator coalesces overlapping switches into a trailing resync`() {
        val coordinator = AssistantConfigurationCoordinator()

        assertTrue(coordinator.tryBegin(0))
        // 并发请求同一用户不会并行执行，但会标记结束后需要追平最新选择
        assertFalse(coordinator.tryBegin(0))
        assertFalse(coordinator.tryBegin(0))
        // 其他用户互不阻塞
        assertTrue(coordinator.tryBegin(10))
        assertFalse(coordinator.finish(10))

        assertTrue(coordinator.finish(0))
        assertTrue(coordinator.tryBegin(0))
        assertFalse(coordinator.finish(0))
    }

    @Test
    fun `assistant control protocol validates sender uid, order, version, and target`() {
        assertEquals(PowerAssistantTarget.ETA, AssistantControlProtocol.parseTarget("eta"))
        assertEquals(PowerAssistantTarget.GEMINI, AssistantControlProtocol.parseTarget("gemini"))
        assertEquals(PowerAssistantTarget.OEM, AssistantControlProtocol.parseTarget("oem"))
        assertNull(AssistantControlProtocol.parseTarget("unknown"))
        assertNull(AssistantControlProtocol.parseTarget(null))

        assertTrue(
            AssistantControlProtocol.isRequestValid(
                action = AssistantControlProtocol.ACTION_SYNC_SELECTION,
                ordered = true,
                protocolVersion = AssistantControlProtocol.VERSION,
                senderUid = 10444,
                appUid = 10444,
                target = PowerAssistantTarget.GEMINI,
            ),
        )
        assertFalse(
            AssistantControlProtocol.isRequestValid(
                action = "wrong.action",
                ordered = true,
                protocolVersion = AssistantControlProtocol.VERSION,
                senderUid = 10444,
                appUid = 10444,
                target = PowerAssistantTarget.GEMINI,
            ),
        )
        assertFalse(
            AssistantControlProtocol.isRequestValid(
                action = AssistantControlProtocol.ACTION_SYNC_SELECTION,
                ordered = false,
                protocolVersion = AssistantControlProtocol.VERSION,
                senderUid = 10444,
                appUid = 10444,
                target = PowerAssistantTarget.GEMINI,
            ),
        )
        assertFalse(
            AssistantControlProtocol.isRequestValid(
                action = AssistantControlProtocol.ACTION_SYNC_SELECTION,
                ordered = true,
                protocolVersion = AssistantControlProtocol.VERSION + 1,
                senderUid = 10444,
                appUid = 10444,
                target = PowerAssistantTarget.GEMINI,
            ),
        )
        assertFalse(
            AssistantControlProtocol.isRequestValid(
                action = AssistantControlProtocol.ACTION_SYNC_SELECTION,
                ordered = true,
                protocolVersion = AssistantControlProtocol.VERSION,
                senderUid = 10001,
                appUid = 10444,
                target = PowerAssistantTarget.GEMINI,
            ),
        )
        assertFalse(
            AssistantControlProtocol.isRequestValid(
                action = AssistantControlProtocol.ACTION_SYNC_SELECTION,
                ordered = true,
                protocolVersion = AssistantControlProtocol.VERSION,
                senderUid = -1,
                appUid = -1,
                target = PowerAssistantTarget.GEMINI,
            ),
        )
        assertFalse(
            AssistantControlProtocol.isRequestValid(
                action = AssistantControlProtocol.ACTION_SYNC_SELECTION,
                ordered = true,
                protocolVersion = AssistantControlProtocol.VERSION,
                senderUid = 10444,
                appUid = 10444,
                target = null,
            ),
        )
    }
}
