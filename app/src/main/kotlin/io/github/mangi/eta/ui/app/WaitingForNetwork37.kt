package io.github.mangi.eta.ui.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import java.net.URI
import top.yukonga.miuix.kmp.basic.Text

internal object OfflineTurn37 {
    const val PREFIX = "offline37-"

    // Local model servers must keep working without an Android default network.
    fun requiresNetwork(url: String?): Boolean {
        val host = runCatching { URI(url ?: return false).host?.lowercase() }.getOrNull() ?: return false
        return !host.startsWith("127.") && host !in setOf("localhost", "[::1]", "::1", "0.0.0.0")
    }

    fun disconnected(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        manager.activeNetwork == null
    }.getOrDefault(false)

    fun marker(user: UserMessageUi, label: String) = SystemNoticeMessageUi(
        id = PREFIX + user.id, code = SystemNoticeCode.Marker, detail = label,
    )

    /** An unsent turn stays out of provider history. Only its paired, visible confirmation may submit it. */
    fun pending(messages: List<AgentChatMessageUi>, id: String): UserMessageUi? {
        val at = messages.indexOfFirst { it.id == id && it is SystemNoticeMessageUi && it.code == SystemNoticeCode.Marker }
        if (at <= 0) return null
        return (messages[at - 1] as? UserMessageUi)?.takeIf { PREFIX + it.id == id }
    }
}

internal val LocalSendWaiting37 = staticCompositionLocalOf<((String) -> Unit)?> { null }

@Composable
internal fun WaitingForNetwork37(id: String, modifier: Modifier) {
    val context = LocalContext.current
    val send = LocalSendWaiting37.current
    var offline by remember(id) { mutableStateOf(OfflineTurn37.disconnected(context)) }
    DisposableEffect(context, id) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { offline = false }
            override fun onLost(network: Network) { offline = OfflineTurn37.disconnected(context) }
        }
        val registered = runCatching { manager?.registerDefaultNetworkCallback(callback) }.isSuccess
        offline = OfflineTurn37.disconnected(context)
        onDispose {
            if (registered) runCatching { manager?.unregisterNetworkCallback(callback) }
        }
    }
    Column(modifier) {
        Text(stringResource(if (offline) R.string.conversation_recovery_wait_net else R.string.conversation_recovery_send_question))
        if (send != null) EtaButton(stringResource(R.string.conversation_recovery_send), { send(id) }, enabled = !offline)
    }
}

internal val LocalContinueInterrupted37 = staticCompositionLocalOf<((String) -> Unit)?> { null }

@Composable
internal fun ContinueInterrupted37(id: String) {
    val review = LocalContinueInterrupted37.current ?: return
    EtaButton(stringResource(R.string.conversation_recovery_continue), { review(id) })
}
