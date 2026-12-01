package io.github.mangi.eta.agent.voice

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService

/** User-added Quick Settings shortcut to the same voice assistant as the system Assist entry. */
class VoiceAssistantTileService : TileService() {
    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun(::launchAssistant) else launchAssistant()
    }

    @Suppress("DEPRECATION")
    private fun launchAssistant() {
        val intent = assistantIntent(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            startActivityAndCollapse(intent)
        }
    }

    internal companion object {
        fun assistantIntent(context: Context): Intent = Intent(context, EtaVoiceAssistActivity::class.java)
            .setAction(Intent.ACTION_ASSIST)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
