package io.github.mangi.eta.core

import android.service.voice.VoiceInteractionSession

internal object AssistantContextFlags {
    // Protocol constant. forSdk also models a different OS in pure tests.
    // API 37 introduced SHOW_WITH_ASSIST_STRUCTURE_SCREEN_CONTENT (1 shl 8).
    private const val STRUCTURE_SCREEN_CONTENT = 1 shl 8

    fun forSdk(sdk: Int): Int =
        VoiceInteractionSession.SHOW_WITH_ASSIST or
            VoiceInteractionSession.SHOW_WITH_SCREENSHOT or
            if (sdk >= 37) STRUCTURE_SCREEN_CONTENT else 0
}
