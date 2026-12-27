package io.github.mangi.eta.ui.app

import androidx.compose.runtime.LaunchedEffect
import io.github.mangi.eta.agent.roleplay.RoleplayBinding
import io.github.mangi.eta.ui.navigation.AgentNavigator
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.screens.characters.CharacterDetailScreen
import io.github.mangi.eta.ui.screens.characters.CharacterEditorScreen
import io.github.mangi.eta.ui.screens.characters.CharacterLibraryScreen
import io.github.mangi.eta.ui.screens.characters.CharacterMemoryScreen
import io.github.mangi.eta.ui.screens.characters.CharacterPersonaScreen
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.nav.transition.NavTransition

/** 注册角色库各页，仅在当前页处理加载和跳转。 */
internal fun NavEntryBuilder.characterEntries(
    swipeDismiss: NavSwipeDirection?,
    portraitTransition: NavTransition?,
    navigator: AgentNavigator,
    characterStore: CharacterLibraryStore,
    pushRoute: (AppRoute) -> Unit,
    popRoute: () -> Unit,
    startStory: (RoleplayBinding, String) -> Unit,
) {
    entry<AppRoute.Characters>(swipeDismiss = swipeDismiss) {
        LaunchedEffect(navigator.current() == AppRoute.Characters) {
            if (navigator.current() == AppRoute.Characters) characterStore.loadLibrary()
        }
        CharacterLibraryScreen(characterStore, { if (navigator.current() == AppRoute.Characters) pushRoute(it) }, popRoute, routeSource = true)
    }
    entry<AppRoute.CharacterDetail>(transition = portraitTransition, swipeDismiss = swipeDismiss) { route ->
        LaunchedEffect(route.characterId, navigator.current() == route) {
            if (navigator.current() == route) characterStore.loadDetail(route.characterId)
        }
        CharacterDetailScreen(route.characterId, characterStore, { if (navigator.current() == route) pushRoute(it) }, popRoute) { binding, greeting ->
            if (navigator.current() == route) {
                startStory(binding, greeting)
            }
        }
    }
    entry<AppRoute.CharacterEditor>(swipeDismiss = swipeDismiss) { route ->
        LaunchedEffect(route.characterId, navigator.current() == route) {
            if (navigator.current() == route) characterStore.loadEditor(route.characterId)
        }
        CharacterEditorScreen(route.characterId, characterStore, popRoute) { id ->
            if (navigator.current() == route) navigator.replace(AppRoute.CharacterDetail(id))
        }
    }
    entry<AppRoute.CharacterPersona>(swipeDismiss = swipeDismiss) {
        LaunchedEffect(navigator.current() == AppRoute.CharacterPersona) {
            if (navigator.current() == AppRoute.CharacterPersona) characterStore.loadPersona()
        }
        CharacterPersonaScreen(characterStore) {
            if (navigator.current() == AppRoute.CharacterPersona) popRoute()
        }
    }
    entry<AppRoute.CharacterMemory>(swipeDismiss = swipeDismiss) { route ->
        LaunchedEffect(route.characterId, navigator.current() == route) {
            if (navigator.current() == route) characterStore.loadMemory(route.characterId)
        }
        CharacterMemoryScreen(route.characterId, characterStore, popRoute)
    }
}
