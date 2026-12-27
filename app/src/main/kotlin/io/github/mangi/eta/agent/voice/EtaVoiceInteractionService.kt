package io.github.mangi.eta.agent.voice

import android.app.KeyguardManager
import io.github.mangi.eta.assistant.NativeAssistantWakeEvidence
import io.github.mangi.eta.assistant.PowerWatch
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.compat.AppLanguage
import java.io.FileDescriptor
import java.io.PrintWriter
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.voice.VoiceInteractionService
import io.github.mangi.eta.assistant.OplusPowerWake
import io.github.mangi.eta.core.AssistantContextFlags

class EtaVoiceInteractionService : VoiceInteractionService() {
    // ActivityManager's DUMP-only inspection. Expose only consent and recent visibility,
    // never the timestamp, arguments or screen content. Respect existing wake confirmation.
    override fun dump(fd: FileDescriptor, writer: PrintWriter, args: Array<out String>?) {
        if (args?.singleOrNull() != "pang-recent") {
            super.dump(fd, writer, args)
            return
        }
        if (!PowerWatch.permitted(this)) {
            writer.println("PANG_SHORTCUT=OFF")
            return
        }
        writer.println("PANG_SHORTCUT=ON")
        val evidence = NativeAssistantWakeEvidence
        val now = evidence.tick(this)
        val visible = evidence.read(this)
        val recent = visible != null && now.boot >= 0 && visible.boot == now.boot &&
            now.elapsed - visible.elapsed in 0L..1_000L
        writer.println(if (recent) "PANG_RECENT=1" else "PANG_RECENT=0")
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onReady() {
        super.onReady()
        activeService = this
        if (Build.VERSION.SDK_INT >= 37) {
            try {
                setInvocationEffectEnabled(true)
            } catch (_: SecurityException) {
                // The role may have switched while this optional SystemUI effect was being enabled.
                AndroidAgentLogger.warn("Assistant invocation effect unavailable")
            }
        }
        val pending = pendingPowerDeadline
        pendingPowerDeadline = 0
        if (pending > SystemClock.uptimeMillis() && OplusPowerWake.armed(this)) showPowerSession(this)
    }

    override fun onShutdown() {
        if (activeService === this) activeService = null
        pendingPowerDeadline = 0
        super.onShutdown()
    }

    override fun onLaunchVoiceAssistFromKeyguard() {
        if (Build.VERSION.SDK_INT >= 37 && getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            // Re-enter through the active assistant session, not a background Activity launch.
            showSession(Bundle(), 0)
            return
        }
        startActivity(
            Intent(this, EtaVoiceAssistActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun showEtaSession() {
        showSession(Bundle(), AssistantContextFlags.forSdk(Build.VERSION.SDK_INT))
    }

    companion object {
        @Volatile
        private var activeService: EtaVoiceInteractionService? = null
        private var pendingPowerDeadline = 0L

        internal fun requestPowerSession(context: Context) {
            if (activeService != null) {
                showPowerSession(context)
                return
            }
            // Allow an already-binding voice service to finish. Never rebind the system assistant,
            // replay a stale request, launch the OEM UI, or repair configuration from this callback.
            val deadline = SystemClock.uptimeMillis() + 1500L
            pendingPowerDeadline = deadline
            val app = context.applicationContext
            Handler(Looper.getMainLooper()).postDelayed({
                if (pendingPowerDeadline == deadline) {
                    pendingPowerDeadline = 0
                    OplusPowerWake.record(app, "ASSISTANT_SERVICE_NOT_READY")
                }
            }, 1500L)
        }

        private fun showPowerSession(context: Context) {
            val ok = runCatching { requestSession() }.getOrDefault(false)
            OplusPowerWake.record(context, if (ok) "SESSION_REQUESTED" else "ASSISTANT_SERVICE_NOT_READY")
        }

        internal fun requestSession(): Boolean {
            val service = activeService ?: return false
            service.showEtaSession()
            return true
        }
    }
}

open class EtaVoiceAssistActivity : Activity() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        AppLanguage.configuration(base)?.let(::applyOverrideConfiguration)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!EtaVoiceInteractionService.requestSession()) {
            EtaAssistantOverlayService.show(this, null)
        }
        finish()
    }
}
