package io.github.mangi.eta.ui.navigation

/** Selection provenance survives folding. Explicit search or workbench returns retain precedence. */
internal enum class PaneReturn {
    Current, Conversations, Tasks;

    fun showHistory(compact: Boolean, taskTab: Boolean, forgetReturn: Boolean) =
        compact && !taskTab && !forgetReturn && this == Conversations
}
