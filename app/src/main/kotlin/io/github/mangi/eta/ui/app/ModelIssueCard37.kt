package io.github.mangi.eta.ui.app

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.ModelIssue37
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.coui.EtaCouiDialog
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

internal val LocalReviewModelFailure37 = staticCompositionLocalOf<(String) -> Boolean> { { false } }
internal val LocalModelSettings37 = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun ModelIssueCard37(id: String, text: String, modifier: Modifier, retry: (() -> Unit)?) {
    val needsReview = LocalReviewModelFailure37.current(id)
    val issue = ModelIssue37.fromNotice(text)
    val detail = remember(text) { ModelIssue37.diagnostic(text) }
    val settings = LocalModelSettings37.current
    val context = LocalContext.current
    val title = issue?.let { stringResource(it.textId) } ?: stringResource(R.string.failure_previous_unsure)
    var expanded by remember(text) { mutableStateOf(false) }
    Column(modifier.padding(vertical = 8.dp)) {
        Text(title, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
        EtaButton(stringResource(R.string.conversation_recovery_details), { expanded = true }, Modifier.padding(top = 8.dp))
    }
    EtaCouiDialog(show = expanded, title = title, message = detail ?: stringResource(R.string.failure_no_details),
        onDismissRequest = { expanded = false }, closeText = if (detail == null) stringResource(R.string.action_close) else null) {
        if (detail != null) EtaButton(stringResource(R.string.conversation_recovery_copy), {
            context.getSystemService(ClipboardManager::class.java)
                ?.setPrimaryClip(ClipData.newPlainText(title, detail))
            expanded = false
        })
        if (issue?.configure == true && settings != null) {
            EtaButton(stringResource(R.string.conversation_recovery_config), { expanded = false; settings() })
        } else if (retry != null) {
            EtaButton(stringResource(if (needsReview) R.string.conversation_recovery_continue else R.string.action_retry), { expanded = false; retry() })
        }
    }
}
