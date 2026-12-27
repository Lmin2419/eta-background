package io.github.mangi.eta.ui.app

import io.github.mangi.eta.ui.navigation.AgentNavigator
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.pages.providers.CommunityCatalogProviderScreen
import io.github.mangi.eta.ui.pages.providers.CommunityCatalogScreen
import io.github.mangi.eta.ui.pages.providers.ModelProviderDetailScreen
import io.github.mangi.eta.ui.pages.providers.ModelProviderListScreen
import io.github.mangi.eta.ui.screens.mcp.McpServerCallsScreen
import io.github.mangi.eta.ui.screens.mcp.McpServerDetailScreen
import io.github.mangi.eta.ui.screens.mcp.McpServerHostScreen
import io.github.mangi.eta.ui.screens.mcp.McpServersScreen
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection

/** 注册模型服务商、社区目录和 MCP 服务的列表、详情和新建入口。 */
internal fun NavEntryBuilder.providerEntries(
    swipeDismiss: NavSwipeDirection?,
    navigator: AgentNavigator,
    communityCatalogStore: CommunityCatalogStore,
    pushRoute: (AppRoute) -> Unit,
    popRoute: () -> Unit,
) {
    entry<AppRoute.ModelProviders>(swipeDismiss = swipeDismiss) {
        ModelProviderListScreen(
            onNavigate = { route -> pushRoute(route) },
            onBack = popRoute
        )
    }
    entry<AppRoute.CommunityCatalog>(swipeDismiss = swipeDismiss) {
        CommunityCatalogScreen(
            store = communityCatalogStore,
            onNavigate = { route -> pushRoute(route) },
            onBack = popRoute,
        )
    }
    entry<AppRoute.CommunityCatalogProvider>(swipeDismiss = swipeDismiss) { route ->
        CommunityCatalogProviderScreen(
            catalogId = route.catalogId,
            store = communityCatalogStore,
            onImported = { providerId -> navigator.replace(AppRoute.ModelProviderDetail(providerId)) },
            onBack = popRoute,
        )
    }
    entry<AppRoute.McpServers>(swipeDismiss = swipeDismiss) {
        McpServersScreen(
            onNavigate = { route -> pushRoute(route) },
            onBack = popRoute,
        )
    }
    entry<AppRoute.McpServerHost>(swipeDismiss = swipeDismiss) {
        McpServerHostScreen(
            onNavigate = { route -> pushRoute(route) },
            onBack = popRoute,
        )
    }
    entry<AppRoute.McpServerCalls>(swipeDismiss = swipeDismiss) {
        McpServerCallsScreen(onBack = popRoute)
    }
    entry<AppRoute.McpServerDetail>(swipeDismiss = swipeDismiss) { route ->
        McpServerDetailScreen(
            serverId = route.serverId,
            onBack = popRoute,
        )
    }
    entry<AppRoute.ModelProviderDetail>(swipeDismiss = swipeDismiss) { route ->
        ModelProviderDetailScreen(
            providerId = route.providerId,
            onBack = popRoute
        )
    }
    entry<AppRoute.ModelProviderNew>(swipeDismiss = swipeDismiss) { route ->
        ModelProviderDetailScreen(
            newType = route.providerType,
            onBack = popRoute
        )
    }
}
