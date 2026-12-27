package io.github.mangi.eta.ui.app

import io.github.mangi.eta.ui.screens.desktop.DesktopSchedulesScreen
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.screens.desktop.DesktopBridgeSettingsScreen
import io.github.mangi.eta.ui.screens.desktop.DesktopChatScreen
import io.github.mangi.eta.ui.screens.desktop.DesktopSessionsScreen
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection

/** 注册桌面会话、定时任务和桥接设置，保留子会话的父会话与模式。 */
internal fun NavEntryBuilder.desktopEntries(
    swipeDismiss: NavSwipeDirection?,
    selectConversation: (String) -> Unit,
    openTasks: () -> Unit,
    pushRoute: (AppRoute) -> Unit,
    popRoute: () -> Unit,
) {
    entry<AppRoute.DesktopSessions>(swipeDismiss = swipeDismiss) {
        DesktopSessionsScreen(
            onBack = popRoute,
            onOpenSession = { sessionId -> pushRoute(AppRoute.DesktopChat(sessionId)) },
            onOpenSettings = { pushRoute(AppRoute.DesktopBridgeSettings) },
            onOpenSchedules = { pushRoute(AppRoute.DesktopSchedules) },
        )
    }
    entry<AppRoute.DesktopSchedules>(swipeDismiss = swipeDismiss) {
        DesktopSchedulesScreen(
            onBack = popRoute,
            onOpenSession = { sessionId -> pushRoute(AppRoute.DesktopChat(sessionId)) },
            onOpenSettings = { pushRoute(AppRoute.DesktopBridgeSettings) },
        )
    }
    entry<AppRoute.DesktopChat>(swipeDismiss = swipeDismiss) { route ->
        DesktopChatScreen(
            sessionId = route.sessionId,
            onOpenSettings = { pushRoute(AppRoute.DesktopBridgeSettings) },
            onBack = popRoute,
            parentId = route.parentId,
            mode = route.mode,
            onOpenSubagent = { child -> pushRoute(AppRoute.DesktopChat(child.id, route.sessionId, child.mode)) },
            onOpenConversation = selectConversation,
            onOpenDesktopSession = { id -> pushRoute(AppRoute.DesktopChat(id)) },
            onOpenTasks = openTasks,
        )
    }
    entry<AppRoute.DesktopBridgeSettings>(swipeDismiss = swipeDismiss) {
        DesktopBridgeSettingsScreen(onBack = popRoute, onOpenIndicators = { pushRoute(AppRoute.AppearanceSettings) })
    }
}
