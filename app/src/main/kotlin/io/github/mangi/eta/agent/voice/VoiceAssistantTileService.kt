package io.github.mangi.eta.agent.voice

import io.github.mangi.eta.core.compat.AppLanguage
import android.content.Context
import android.content.Intent
import android.service.quicksettings.TileService
import androidx.core.service.quicksettings.PendingIntentActivityWrapper
import androidx.core.service.quicksettings.TileServiceCompat

/** User-added Quick Settings shortcut to the same voice assistant as the system Assist entry. */
class VoiceAssistantTileService : TileService() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun(::launchAssistant) else launchAssistant()
    }

    private fun launchAssistant() {
        TileServiceCompat.startActivityAndCollapse(this, assistantLaunch(this))
    }

    internal companion object {
        fun assistantLaunch(context: Context): PendingIntentActivityWrapper {
            val intent = Intent(context, EtaVoiceAssistActivity::class.java)
                .setAction(Intent.ACTION_ASSIST)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return PendingIntentActivityWrapper(context, 0, intent, 0, false)
        }
    }
}
