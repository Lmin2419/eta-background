package io.github.mangi.eta.agent.voice

import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService

class EtaVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(io.github.mangi.eta.core.compat.AppLanguage.wrap(base))
    }

    override fun onNewSession(args: Bundle): VoiceInteractionSession =
        EtaVoiceInteractionSession(this)
}
