package io.github.mangi.eta.ui.app

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.RetryWindows
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text

/** Replaying the chat history never arms a new timer or a new attempt. */
@Composable
internal fun RetryCountdown37(id: String, modifier: Modifier = Modifier, progress: String = "", archived: @Composable () -> Unit) {
    val seconds by produceState(0, id, progress) {
        while (true) {
            val left = RetryWindows.live(id)?.remainingMs ?: 0L
            value = ((left + 999) / 1000).toInt()
            if (left <= 0) break
            delay((left - 1) % 1000 + 1)
        }
    }
    if (seconds == 0) {
        archived()
    } else {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.conversation_recovery_countdown, seconds) + progress, Modifier.weight(1f),
                style = EtaTheme.type.tabular(EtaTheme.type.footnote), color = EtaTheme.colors.textSecondary)
            EtaButton(stringResource(R.string.conversation_recovery_now), { RetryWindows.live(id)?.now() })
        }
    }
}
