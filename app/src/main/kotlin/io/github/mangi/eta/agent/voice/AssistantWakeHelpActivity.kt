package io.github.mangi.eta.agent.voice

import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.os.Bundle
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.OverlayPermissionSettings

/** Shown only when the voice session cannot display its overlay. Never bypass keyguard. */
class AssistantWakeHelpActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(io.github.mangi.eta.core.compat.AppLanguage.wrap(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val permission = intent.getBooleanExtra(PERMISSION, false)
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.native_assistant_title)
            .setMessage(if (permission) R.string.native_assistant_overlay_required else R.string.power_wake_interrupted)
            .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
            .setOnCancelListener { finish() }
        if (permission && !getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            dialog.setPositiveButton(R.string.native_assistant_overlay) { _, _ ->
                if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) OverlayPermissionSettings.open(this)
                finish()
            }
        }
        dialog.show()
    }

    companion object {
        internal const val PERMISSION = "permission"
    }
}
