package io.github.mangi.eta.ui.screens.mcp

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.McpAuthorizationType
import io.github.mangi.eta.data.model.McpServerSetting
import io.github.mangi.eta.data.repository.McpServerRepository
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 上游 4.0.2 远程 MCP 的 OAuth 授权，按我们的设置页样式搬进来：
 * 详情页「认证方式」下拉 + 授权状态 + 去授权 + 高级选项；列表里没授权的服务器写「需要授权」。
 * 截图在 build/reports/device-mode/mcp-oauth-*.png。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class McpOAuthScreensTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private fun seedOAuthServer(): McpServerSetting {
        DeviceModeScreens.initEnvironment()
        McpServerRepository.init(app)
        return runBlocking {
            McpServerRepository.add(
                McpServerSetting(
                    id = "",
                    name = "团队知识库",
                    url = "https://mcp.example.invalid/mcp",
                    authorizationType = McpAuthorizationType.OAUTH,
                ),
            )
        }
    }

    private fun Stage3TestPanel.hasText(text: String) = nodes().any { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
    }

    /** 详情页的授权状态在 IO 线程读完凭据后才稳定；慢机器（CI）上先多走几帧再断言。 */
    private fun Stage3TestPanel.awaitText(text: String): Boolean {
        repeat(120) {
            if (hasText(text)) return true
            Thread.sleep(10)
            advance()
        }
        return hasText(text)
    }

    private fun Stage3TestPanel.clickText(text: String) = click(
        nodes().last { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } ||
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == text }
        },
    )

    @Test
    fun detailScreenShowsAuthorizationRows() {
        val server = seedOAuthServer()
        val shot = DeviceModeScreens.capture("mcp-oauth-detail", deviceMode = false, act = { panel ->
            assertTrue(panel.awaitText(app.getString(R.string.mcp_auth_method)))
            assertTrue(panel.awaitText(app.getString(R.string.mcp_auth_mode_oauth)))
            assertTrue(panel.awaitText(app.getString(R.string.mcp_oauth_status_unauthorized)))
            assertTrue(panel.hasText(app.getString(R.string.mcp_oauth_action_authorize)))
            assertTrue(panel.hasText(app.getString(R.string.mcp_oauth_advanced_options)))
            // 还没授权时不该出现「清除授权」。
            assertTrue(!panel.hasText(app.getString(R.string.mcp_oauth_action_clear)))
        }) {
            DeviceModeScreens.SettingsProviders { McpServerDetailScreen(serverId = server.id, onBack = {}) }
        }
        assertTrue(shot.ink > 300)
    }

    @Test
    fun listMarksServersThatStillNeedAuthorization() {
        seedOAuthServer()
        val shot = DeviceModeScreens.capture("mcp-oauth-list", deviceMode = false, act = { panel ->
            assertTrue(panel.awaitText("团队知识库"))
            assertTrue(panel.awaitText(app.getString(R.string.mcp_server_row_summary_reauth)))
        }) {
            DeviceModeScreens.SettingsProviders { McpServersScreen(onNavigate = {}, onBack = {}) }
        }
        assertTrue(shot.ink > 300)
    }

    @Test
    fun addFormOffersThreeSignInMethods() {
        DeviceModeScreens.initEnvironment()
        McpServerRepository.init(app)
        DeviceModeScreens.capture("mcp-oauth-add", deviceMode = false, act = { panel ->
            panel.clickText(app.getString(R.string.mcp_add_server))
            panel.advance(30)
            panel.clickText(app.getString(R.string.mcp_auth_mode_oauth))
            panel.advance(20)
            assertTrue(panel.hasText(app.getString(R.string.mcp_auth_mode_none)))
            assertTrue(panel.hasText(app.getString(R.string.mcp_auth_mode_bearer)))
            assertTrue(panel.hasText(app.getString(R.string.mcp_oauth_add_hint)))
            assertTrue(panel.hasText(app.getString(R.string.mcp_oauth_authorize_and_add)))
        }) {
            DeviceModeScreens.SettingsProviders { McpServersScreen(onNavigate = {}, onBack = {}) }
        }
    }
}
