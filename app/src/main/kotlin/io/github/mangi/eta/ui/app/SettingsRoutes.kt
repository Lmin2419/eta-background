package io.github.mangi.eta.ui.app

import io.github.mangi.eta.ui.AssistantSettingsScreen
import io.github.mangi.eta.ui.LocalDiagnosticsScreen
import io.github.mangi.eta.ui.TaskEvidenceStorageScreen
import io.github.mangi.eta.ui.screens.poker.PokerRoute
import io.github.mangi.eta.ui.screens.settings.IslandCalibrationScreen
import android.content.Context
import io.github.mangi.eta.ui.AppearanceSettingsScreen
import io.github.mangi.eta.ui.navigation.AgentNavigator
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.screens.backup.DataBackupScreen
import io.github.mangi.eta.ui.screens.terminal.LinuxEnvironmentScreen
import io.github.mangi.eta.ui.screens.terminal.LinuxFilesScreen
import io.github.mangi.eta.ui.screens.terminal.SharedFoldersScreen
import io.github.mangi.eta.ui.voice.SpeechOssScreen
import io.github.mangi.eta.ui.voice.SpeechRecognitionScreen
import io.github.mangi.eta.ui.voice.SpeechSettingsScreen
import io.github.mangi.eta.ui.voice.SpeechSynthesisScreen
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection

/** 连接助手、语音、外观、诊断和备份设置到各自的下一页。 */
internal fun NavEntryBuilder.settingsEntries(
    swipeDismiss: NavSwipeDirection?,
    context: Context,
    navigator: AgentNavigator,
    agentState: AgentAppState,
    pushRoute: (AppRoute) -> Unit,
    popRoute: () -> Unit,
) {
    entry<AppRoute.AssistantSettings>(swipeDismiss = swipeDismiss) {
        AssistantSettingsScreen(context, { route -> pushRoute(route) }, popRoute)
    }
    entry<AppRoute.SpeechSettings>(swipeDismiss = swipeDismiss) {
        SpeechSettingsScreen(
            onBack = popRoute,
            onNavigate = { route -> pushRoute(route) },
        )
    }
    entry<AppRoute.SpeechRecognition>(swipeDismiss = swipeDismiss) {
        SpeechRecognitionScreen(
            onBack = popRoute,
            onOpenOss = { pushRoute(AppRoute.SpeechOss) },
        )
    }
    entry<AppRoute.SpeechSynthesis>(swipeDismiss = swipeDismiss) {
        SpeechSynthesisScreen(onBack = popRoute)
    }
    entry<AppRoute.SpeechOss>(swipeDismiss = swipeDismiss) {
        SpeechOssScreen(onBack = popRoute)
    }
    entry<AppRoute.AppearanceSettings>(swipeDismiss = swipeDismiss) {
        AppearanceSettingsScreen(onBack = popRoute, onCalibrateIsland = { navigator.push(AppRoute.IslandCalibration) })
    }
    entry<AppRoute.Poker>(swipeDismiss = swipeDismiss) {
        PokerRoute(onPermissions = { navigator.push(AppRoute.Permissions) }, onBack = popRoute)
    }
    entry<AppRoute.IslandCalibration>(swipeDismiss = swipeDismiss) {
        IslandCalibrationScreen(onBack = popRoute)
    }
    entry<AppRoute.EvidenceStorage>(swipeDismiss = swipeDismiss) {
        TaskEvidenceStorageScreen(onBack = popRoute)
    }
    entry<AppRoute.LocalDiagnostics>(swipeDismiss = swipeDismiss) {
        LocalDiagnosticsScreen(onBack = popRoute)
    }
    entry<AppRoute.DataBackup>(swipeDismiss = swipeDismiss) {
        DataBackupScreen(
            context = context,
            onBack = popRoute,
            onReviewDevice = { pushRoute(AppRoute.Permissions) },
            onExport = agentState::exportBackup,
            onImport = agentState::importBackup,
            onImportChats = agentState::importChats,
        )
    }
}

/** 注册 Linux 环境及其共享目录和文件页。 */
internal fun NavEntryBuilder.linuxEntries(
    swipeDismiss: NavSwipeDirection?,
    context: Context,
    pushRoute: (AppRoute) -> Unit,
    popRoute: () -> Unit,
) {
    entry<AppRoute.LinuxEnvironment>(swipeDismiss = swipeDismiss) {
        LinuxEnvironmentScreen(
            context = context,
            onNavigate = { route -> pushRoute(route) },
            onBack = popRoute,
        )
    }
    entry<AppRoute.SharedFolders>(swipeDismiss = swipeDismiss) {
        SharedFoldersScreen(
            context = context,
            onBack = popRoute,
        )
    }
    entry<AppRoute.LinuxFiles>(swipeDismiss = swipeDismiss) { route ->
        LinuxFilesScreen(
            context = context,
            distribution = route.distribution,
            onBack = popRoute,
            onOpenEnvironment = { pushRoute(AppRoute.LinuxEnvironment) },
        )
    }
}
