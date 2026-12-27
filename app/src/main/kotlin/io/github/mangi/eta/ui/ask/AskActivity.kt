package io.github.mangi.eta.ui.ask

import android.content.ClipData
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import io.github.mangi.eta.core.compat.AppLanguage
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.core.content.IntentCompat
import androidx.lifecycle.ViewModelProvider
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AgentConversationIdentity
import io.github.mangi.eta.ui.MainActivity
import io.github.mangi.eta.ui.theme.*

internal fun quotedText(text: CharSequence?): String =
    text?.take(12_000)?.toString()?.filterNot { it.isISOControl() && it !in "\n\t" ||
        it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }?.trim().orEmpty()

internal fun allowedShare(scheme: String?, authority: String?, length: Int, granted: Boolean, own: String): Boolean =
    granted && scheme == "content" && length in 1..2048 && !authority.isNullOrBlank() &&
        authority.all { it.isLetterOrDigit() || it in "_-." } &&
        !authority.equals(own, ignoreCase = true) && !authority.startsWith("$own.", ignoreCase = true)

class AskActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        AppLanguage.configuration(base)?.let(::applyOverrideConfiguration)
    }

    private var shared = arrayListOf<Uri>()
    private var unreadable = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)
        val input = runCatching {
            if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
                val items = if (intent.action == Intent.ACTION_SEND_MULTIPLE)
                    IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                else listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
                val clips = intent.clipData
                val count = clips?.itemCount ?: 0
                require(count <= 16 && items.size <= 16)
                val all = items + (0 until count).mapNotNull { clips?.getItemAt(it)?.uri }
                shared = ArrayList(all.distinct().filter {
                    allowedShare(it.scheme, it.authority, it.toString().length,
                        intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0, packageName) &&
                        checkUriPermission(it, Process.myPid(), Process.myUid(),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED
                }.take(16))
                unreadable = all.distinct().size != shared.size ||
                    (intent.hasExtra(Intent.EXTRA_STREAM) && items.isEmpty())
                val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
                    ?: if (count > 0) clips?.getItemAt(0)?.text else null
                return@runCatching quotedText(text) to false
            }
            require(intent.action == Intent.ACTION_PROCESS_TEXT && intent.type == "text/plain")
            val raw = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            val mayReplace = !intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true) &&
                raw != null && raw.length <= 12_000
            quotedText(raw) to mayReplace
        }.getOrNull()
        val sharing = intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE
        val selection = input?.first.orEmpty()
        if (input == null || selection.isBlank() && shared.isEmpty()) {
            if (!sharing) { finish(); return }
            unreadable = true
        }
        val session = ViewModelProvider(this)[AskSession::class.java]
        setFinishOnTouchOutside(false)
        setContent {
            EtaTheme(if (isSystemInDarkTheme()) darkEtaColors() else lightEtaColors()) {
                val reply by session.reply.collectAsState()
                val policy = stringResource(R.string.ask_policy)
                AskCard(selection, shared.size, unreadable, intent.sourceBounds, reply,
                    session.opening, session.ready, session.openError,
                    ask = { command, rewrite -> session.submit(command, selection, rewrite && input?.second == true, policy) },
                    prepare = { session.prepare(applicationContext, selection, shared) },
                    finishCard = { exit, question ->
                        when (exit) {
                            AskExit.Cancel -> finish()
                            AskExit.Replace -> {
                                if (reply?.replace == true) setResult(Activity.RESULT_OK,
                                    Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, reply?.body))
                                finish()
                            }
                            AskExit.Chat -> {
                                try {
                                    startActivity(chatIntent(selection, question, reply))
                                    finish()
                                } catch (_: RuntimeException) {
                                    session.launchFailed(shared.isNotEmpty())
                                }
                            }
                        }
                    })
            }
        }
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    private fun chatIntent(selection: String, question: String, reply: AskReply?): Intent {
        val target = Intent(this, MainActivity::class.java)
        if (reply?.complete == true) {
            return target.setAction(MainActivity.ACTION_OPEN_ARCHIVED_CONVERSATION)
                .putExtra(MainActivity.EXTRA_HANDOFF_SOURCE, AgentConversationIdentity.ASK_CARD_SOURCE)
                .putExtra(MainActivity.EXTRA_CONVERSATION_KEY, reply.thread)
        }
        target.setAction(if (shared.isNotEmpty()) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND)
            .setType(when {
                shared.isEmpty() -> "text/plain"
                shared.size == 1 && intent.type?.startsWith("image/", ignoreCase = true) == true -> "image/*"
                else -> "*/*"
            })
            .putExtra(Intent.EXTRA_TEXT, listOf(selection, question).filter { it.isNotBlank() }.joinToString("\n\n"))
        if (shared.isNotEmpty()) {
            target.putParcelableArrayListExtra(Intent.EXTRA_STREAM, shared)
            val clips = ClipData.newRawUri("shared", shared.first())
            shared.drop(1).forEach { clips.addItem(ClipData.Item(it)) }
            target.clipData = clips
            target.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return target
    }
}
