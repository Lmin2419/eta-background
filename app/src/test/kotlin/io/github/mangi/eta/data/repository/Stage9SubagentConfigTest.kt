package io.github.mangi.eta.data.repository

import android.app.Application
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.model.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 28.9（上游 c623e39e）去掉了预设角色：子智能体只剩一个「子任务模型」和两项上限。
 * 这里守住旧设置的兼容和上限的取值范围；模型路由（派生沿用主模型）在 SubagentTest 里测。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class Stage9SubagentConfigTest {
    @get:org.junit.Rule val settingsStore = io.github.mangi.eta.data.repository.Stage9SettingsStoreRule()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val primary = AgentModelClient.ModelConfig(baseUrl = "https://example.invalid", apiKey = "", model = "primary",
        modelDisplayName = "Primary", systemPrompt = "", terminalTools = false, browserTools = true,
        subagentTools = true, autoCompactionEnabled = false)
    @Before fun init() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        SettingsDataStore.init(context); Prefs.initLocal(context); ProviderRepository.init(context)
        ProviderRepository.addProvider(OpenAiCompatibleProviderSetting(id = "stage9", name = "Fixture",
            baseUrl = "https://example.invalid/v1", models = listOf("worker").map { name ->
                Model(id = name, modelId = name, displayName = name, reasoning = true,
                    reasoningCapabilities = ModelReasoningCapabilities(supportedEfforts = listOf(ReasoningEffort.LOW, ReasoningEffort.HIGH),
                        defaultEffort = ReasoningEffort.LOW, canDisable = true))
            } + Model(id = "disabled", modelId = "disabled", displayName = "Disabled", isEnabled = false)))
        SettingsDataStore.setSubagentSettings(SubagentSettings())
    }

    @Test fun oldSettingsWithRoleModelsStillReadAndFallBackToDefaultLimits() = runBlocking {
        // 2026121407 之前保存的设置里有 profiles（每个角色一套模型）；升级后忽略它，只留全局子任务模型。
        SettingsDataStore.setSubagentSettings(json.decodeFromString<SubagentSettings>(
            """{"modelId":"worker","reasoningEffort":"high","profiles":{"explore":{"modelId":"disabled"}}}"""))
        val saved = SettingsDataStore.subagentSettings()
        assertEquals("worker", saved.modelId)
        assertEquals("high", saved.reasoningEffort)
        assertEquals(SubagentSettings.DEFAULT_MAX_CONCURRENT, saved.effectiveMaxConcurrent)
        assertEquals(SubagentSettings.DEFAULT_MAX_STEPS, saved.effectiveMaxSteps)
        assertNull(json.encodeToJsonElement(saved).jsonObject["profiles"])
    }

    @Test fun limitsAreClampedToTheSupportedRange() {
        val low = SubagentSettings(maxConcurrent = 0, maxSteps = 1)
        assertEquals(SubagentSettings.MIN_MAX_CONCURRENT, low.effectiveMaxConcurrent)
        assertEquals(SubagentSettings.MIN_MAX_STEPS, low.effectiveMaxSteps)
        val high = SubagentSettings(maxConcurrent = 99, maxSteps = 999)
        assertEquals(SubagentSettings.MAX_MAX_CONCURRENT, high.effectiveMaxConcurrent)
        assertEquals(SubagentSettings.MAX_MAX_STEPS, high.effectiveMaxSteps)
        assertTrue(SubagentSettings.CONCURRENT_CHOICES.all { it in SubagentSettings.MIN_MAX_CONCURRENT..SubagentSettings.MAX_MAX_CONCURRENT })
        assertTrue(SubagentSettings.MAX_STEPS_CHOICES.all { it in SubagentSettings.MIN_MAX_STEPS..SubagentSettings.MAX_MAX_STEPS })
    }

    @Test fun workerModelKeepsParentToolSwitchesAndDisabledModelFallsBackToPrimary() = runBlocking {
        SettingsDataStore.setSubagentSettings(SubagentSettings(modelId = "worker", reasoningEffort = "high"))
        val worker = RuntimeConfigRepository.subagentRuntimeConfig(primary)
        assertEquals("worker", worker.model)
        assertEquals(ReasoningEffort.HIGH, worker.reasoningEffort)
        assertEquals(primary.browserTools, worker.browserTools)
        assertEquals(primary.terminalTools, worker.terminalTools)
        // 派生（fork）始终沿用主模型，才能复用父对话的前缀缓存。
        assertEquals("primary", RuntimeConfigRepository.subagentRuntimeConfig(primary, forked = true).model)
        SettingsDataStore.setSubagentSettings(SubagentSettings(modelId = "disabled"))
        assertEquals("primary", RuntimeConfigRepository.subagentRuntimeConfig(primary).model)
    }
}
