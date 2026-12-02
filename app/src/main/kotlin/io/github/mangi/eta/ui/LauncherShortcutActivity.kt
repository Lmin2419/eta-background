package io.github.mangi.eta.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import io.github.mangi.eta.agent.voice.EtaVoiceAssistActivity

/** Static shortcuts start a fresh task. Keep that task separate from the user's open conversation. */
class LauncherShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val target = when (intent.action) {
            MainActivity.ACTION_NEW_CHAT -> MainActivity::class.java
            Intent.ACTION_ASSIST -> EtaVoiceAssistActivity::class.java
            else -> null
        }
        if (target != null && savedInstanceState == null) {
            startActivity(Intent(this, target).setAction(intent.action)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        finish()
    }
}
