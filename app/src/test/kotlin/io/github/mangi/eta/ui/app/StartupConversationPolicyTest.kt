package io.github.mangi.eta.ui.app

import android.os.Bundle
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.model.Settings
import io.github.mangi.eta.data.model.StartupConversationMode
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 28.3：启动时进入新对话 / 上次对话，以及后台被杀后恢复现场（跟上游 c2c3a306）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartupConversationPolicyTest {

    @Test
    fun defaultKeepsTheOldResumeLastBehaviour() {
        assertEquals(StartupConversationMode.RESUME_LAST, Settings().startupConversationMode)
        assertEquals(StartupConversationMode.RESUME_LAST, StartupConversationMode.fromPersistedValue(null))
        assertEquals(StartupConversationMode.RESUME_LAST, StartupConversationMode.fromPersistedValue("unknown_future_mode"))
        assertEquals(
            StartupConversationMode.NEW_CONVERSATION,
            StartupConversationMode.fromPersistedValue(StartupConversationMode.NEW_CONVERSATION.persistedValue),
        )
    }

    @Test
    fun freshLaunchFollowsConfiguredStartupConversationMode() {
        assertEquals(
            AgentConversationStore.InitialSelection.Blank,
            resolveStartupConversationSelection(null, StartupConversationMode.NEW_CONVERSATION),
        )
        assertEquals(
            AgentConversationStore.InitialSelection.Persisted,
            resolveStartupConversationSelection(null, StartupConversationMode.RESUME_LAST),
        )
    }

    @Test
    fun processDeathRestorationPreservesActiveConversationOrBlankDraft() {
        val activeSession = Bundle().apply {
            putString(AgentAppViewModel.KEY_SELECTED_CONVERSATION_ID, "conv-active")
        }
        StartupConversationMode.entries.forEach { mode ->
            assertEquals(
                AgentConversationStore.InitialSelection.Specific("conv-active"),
                resolveStartupConversationSelection(activeSession, mode),
            )
        }
        val blankSession = Bundle().apply {
            putString(AgentAppViewModel.KEY_SELECTED_CONVERSATION_ID, null)
        }
        assertEquals(
            AgentConversationStore.InitialSelection.Blank,
            resolveStartupConversationSelection(blankSession, StartupConversationMode.RESUME_LAST),
        )
    }

    @Test
    fun killedBeforeTheFirstLoadFinishedFallsBackToTheSetting() {
        // 还没加载完就被系统收走：快照只标了「未决」，恢复时按设置走，不当成空对话。
        val unresolved = Bundle().apply { putBoolean(AgentAppViewModel.KEY_UNRESOLVED, true) }
        assertEquals(
            AgentConversationStore.InitialSelection.Persisted,
            resolveStartupConversationSelection(unresolved, StartupConversationMode.RESUME_LAST),
        )
        assertEquals(
            AgentConversationStore.InitialSelection.Blank,
            resolveStartupConversationSelection(unresolved, StartupConversationMode.NEW_CONVERSATION),
        )
    }

    @Test
    fun startupConversationModeRoundTripsWithoutClobberingOtherSettings() = runBlocking {
        SettingsDataStore.init(RuntimeEnvironment.getApplication())
        val before = SettingsDataStore.settings()
        try {
            SettingsDataStore.updateSettings {
                it.copy(selectedProviderId = "provider-keep", selectedModelId = "model-keep", memoryEnabled = false)
            }
            RuntimeConfigRepository.setStartupConversationMode(StartupConversationMode.NEW_CONVERSATION)

            assertEquals(StartupConversationMode.NEW_CONVERSATION, RuntimeConfigRepository.startupConversationModeFlow().first())
            assertEquals(StartupConversationMode.NEW_CONVERSATION, RuntimeConfigRepository.cachedStartupConversationMode())
            val after = SettingsDataStore.settings()
            assertEquals("provider-keep", after.selectedProviderId)
            assertEquals("model-keep", after.selectedModelId)
            assertEquals(false, after.memoryEnabled)
        } finally {
            SettingsDataStore.updateSettings { before }
        }
    }
}
