package io.github.mangi.eta.ui.screens.characters

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.agent.roleplay.CharacterShareLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.roleplay.CharacterCard
import io.github.mangi.eta.ui.components.EtaArrowPreference

@Composable
internal fun CharacterSharePreference(card: CharacterCard, enabled: Boolean) {
    val context = LocalContext.current
    val shareScope = rememberCoroutineScope()
    var sharing by remember(card) { mutableStateOf(false) }
    EtaArrowPreference(
        title = stringResource(R.string.role_link_share),
        summary = stringResource(R.string.role_link_share_summary),
        enabled = enabled && !sharing,
        onClick = {
            if (!sharing) shareScope.launch {
                sharing = true
                try {
                    val link = withContext(Dispatchers.Default) { CharacterShareLink.encode(card) }
                    if (link == null) {
                        Toast.makeText(context, R.string.role_link_large, Toast.LENGTH_LONG).show()
                    } else {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
                        context.startActivity(Intent.createChooser(send, context.getString(R.string.role_link_share)))
                    }
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, R.string.character_error_export, Toast.LENGTH_LONG).show()
                } finally {
                    sharing = false
                }
            }
        },
    )
}
