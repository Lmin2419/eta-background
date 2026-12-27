package io.github.mangi.eta.core.compat

import android.net.Uri
import android.os.Process
import android.app.Activity
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.core.content.IntentCompat

/** On R, the notification authority is an immutable, private capability.
 * Never dispatch on resume, dismissal failure or restoration after process death. */
internal class UnlockActionActivity : Activity() {
    private var consumed = false

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        AppLanguage.configuration(base)?.let(::applyOverrideConfiguration)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null || Build.VERSION.SDK_INT >= 31) return finish()
        val target = IntentCompat.getParcelableExtra(intent, TARGET, PendingIntent::class.java)
        if (target == null || target.creatorUid != Process.myUid()) return finish()
        val lock = getSystemService(KeyguardManager::class.java) ?: return finish()
        fun dispatch() {
            if (consumed || isFinishing || isDestroyed) return
            consumed = true
            if (!lock.isDeviceLocked && !lock.isKeyguardLocked) {
                try { target.send() } catch (_: PendingIntent.CanceledException) { /* Task already gone. */ }
            }
            finish()
        }
        if (!lock.isDeviceLocked && !lock.isKeyguardLocked) return dispatch()
        setShowWhenLocked(true)
        try {
            lock.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = dispatch()
                override fun onDismissCancelled() = finish()
                override fun onDismissError() = finish()
            })
        } catch (_: RuntimeException) { finish() }
    }

    companion object {
        private const val TARGET = "private_action"
        fun protect(context: Context, key: String, target: PendingIntent): PendingIntent {
            if (Build.VERSION.SDK_INT >= 31) return target
            val gate = Intent(context, UnlockActionActivity::class.java)
                .setData(Uri.Builder().scheme("pang-unlock").authority("action").appendPath(key).build())
                .putExtra(TARGET, target)
            return PendingIntent.getActivity(context, 0, gate, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
