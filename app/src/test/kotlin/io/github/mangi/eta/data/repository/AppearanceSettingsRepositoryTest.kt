package io.github.mangi.eta.data.repository

import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = EtaApp::class, sdk = [36])
class AppearanceSettingsRepositoryTest {
    @Test
    fun appearanceRoundTripPreservesExistingSettingsFields() = runBlocking {
        val before = SettingsDataStore.settings()
        val providerId = "provider-${UUID.randomUUID()}"
        val modelId = "model-${UUID.randomUUID()}"
        val appearance = AppearanceSettings(
            themeMode = AppearanceThemeMode.DARK,
            monetEnabled = true,
            runtimeGlowEnabled = false,
            runtimeGlowIntensity = io.github.mangi.eta.data.model.AppearanceGlowIntensity.STANDARD,
            runtimeGlowStyle = io.github.mangi.eta.data.model.AppearanceGlowStyle.FULL,
            runtimeGlowShape = io.github.mangi.eta.data.model.AppearanceGlowShape.TOP_BAR,
            taskCompletionAlertsEnabled = false,
            accentColor = AppearanceAccentColor.CUSTOM,
            customAccentArgb = 0xFF8E44AD,
            // 四套主题已收成一套：只有经典能存回来（见 retiredPresetsReadBackAsClassic）。
            themePreset = io.github.mangi.eta.data.model.AppearanceThemePreset.CLASSIC,
            glowPalette = io.github.mangi.eta.data.model.AppearanceGlowPalette.OCEAN,
            interfaceScale = 0.9f,
        )

        try {
            SettingsDataStore.updateSettings {
                it.copy(
                    selectedProviderId = providerId,
                    selectedModelId = modelId,
                    memoryEnabled = false,
                )
            }
            AppearanceSettingsRepository.update(appearance)

            assertEquals(appearance, AppearanceSettingsRepository.settingsFlow().first())
            val after = SettingsDataStore.settings()
            assertEquals(providerId, after.selectedProviderId)
            assertEquals(modelId, after.selectedModelId)
            assertEquals(false, after.memoryEnabled)
        } finally {
            SettingsDataStore.updateSettings { before }
        }
    }

    @Test
    fun retiredPresetsReadBackAsClassic() = runBlocking {
        val before = AppearanceSettingsRepository.settings()
        try {
            AppearanceSettingsRepository.update { it.copy(themePreset = io.github.mangi.eta.data.model.AppearanceThemePreset.MULBERRY) }
            assertEquals(io.github.mangi.eta.data.model.AppearanceThemePreset.CLASSIC, AppearanceSettingsRepository.settings().themePreset)
        } finally {
            AppearanceSettingsRepository.update(before)
        }
    }

    @Test
    fun transformUpdatesDoNotOverwriteEarlierAppearanceChanges() = runBlocking {
        val before = AppearanceSettingsRepository.settings()
        try {
            AppearanceSettingsRepository.update { it.copy(monetEnabled = true) }
            AppearanceSettingsRepository.update { it.copy(blurEnabled = false) }

            val actual = AppearanceSettingsRepository.settings()
            assertEquals(true, actual.monetEnabled)
            assertEquals(false, actual.blurEnabled)
        } finally {
            AppearanceSettingsRepository.update(before)
        }
    }
}
