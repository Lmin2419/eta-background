package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.agent.remote.DesktopModel
import io.github.mangi.eta.agent.remote.DesktopModelCatalog
import io.github.mangi.eta.agent.remote.DesktopModelGroup
import io.github.mangi.eta.agent.remote.DesktopSessionState
import io.github.mangi.eta.data.model.ProviderSourceTypes
import org.junit.Assert.assertEquals
import org.junit.Test

/** 28.4：电脑端模型列表里的火山方舟、智谱、腾讯混元也认得出来，显示各自的图标。 */
class DesktopProviderInferenceTest {
    @Test
    fun newDomesticProvidersAreRecognizedFromDesktopGroupIds() {
        val ids = listOf("volcengine", "doubao", "ark", "zhipu", "bigmodel", "zai", "hunyuan", "tencent", "kimi", "somewhere")
        val catalog = DesktopModelCatalog(
            default = null,
            groups = ids.map { DesktopModelGroup(it, it, listOf(DesktopModel("m", "m", emptyList(), null))) },
        )
        val picker = DesktopChatProjector.modelPicker(catalog, DesktopSessionState("s"))
        val byId = picker.providerGroups.associate { it.providerId to it.providerSourceType }
        assertEquals(ProviderSourceTypes.VOLCENGINE, byId["volcengine"])
        assertEquals(ProviderSourceTypes.VOLCENGINE, byId["doubao"])
        assertEquals(ProviderSourceTypes.VOLCENGINE, byId["ark"])
        assertEquals(ProviderSourceTypes.ZHIPU, byId["zhipu"])
        assertEquals(ProviderSourceTypes.ZHIPU, byId["bigmodel"])
        assertEquals(ProviderSourceTypes.ZHIPU, byId["zai"])
        assertEquals(ProviderSourceTypes.HUNYUAN, byId["hunyuan"])
        assertEquals(ProviderSourceTypes.HUNYUAN, byId["tencent"])
        assertEquals(ProviderSourceTypes.MOONSHOT, byId["kimi"])
        assertEquals(ProviderSourceTypes.CUSTOM, byId["somewhere"])
    }
}
