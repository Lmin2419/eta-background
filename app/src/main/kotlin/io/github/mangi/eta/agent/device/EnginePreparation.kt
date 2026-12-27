package io.github.mangi.eta.agent.device

import android.content.Context
import io.github.mangi.eta.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The worker publishes transitions so a visible status row need not poll the engine. */
internal object EnginePreparation {
    private val pending = MutableStateFlow(false)
    val preparing = pending.asStateFlow()

    @JvmStatic
    fun publish(preparing: Boolean) {
        pending.value = preparing
    }

    @JvmStatic
    fun hint(context: Context?, code: String?): String? {
        val id = when (code) {
            "NO_SU" -> R.string.engine_no_su
            "ROOT_DENIED" -> R.string.engine_root_denied
            "ROOT_MANAGER_UNAVAILABLE" -> R.string.engine_manager_unavailable
            "AUTH_TIMEOUT" -> R.string.engine_authorization_timeout
            "PREPARE_TIMEOUT", "VERIFY_TIMEOUT" -> R.string.engine_verification_timeout
            "STOP_TIMEOUT" -> R.string.engine_stop_timeout
            "REPLACE_TIMEOUT" -> R.string.engine_replace_timeout
            "START_TIMEOUT" -> R.string.engine_launch_timeout
            "HANDSHAKE_TIMEOUT" -> R.string.engine_handshake_timeout
            "ROLLBACK_TIMEOUT", "RESTORE_TIMEOUT" -> R.string.engine_restore_timeout
            "INSTALL_INTERRUPTED" -> R.string.engine_interrupted
            "STORAGE_FAILED" -> R.string.engine_storage_failed
            else -> return null
        }
        return context?.getString(id)
    }
}
