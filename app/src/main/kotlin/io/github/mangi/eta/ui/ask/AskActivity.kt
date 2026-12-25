package io.github.mangi.eta.ui.ask

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.ui.MainActivity
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.theme.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Text

internal fun quotedText(text: CharSequence?): String =
    text?.take(12_000)?.toString()?.filterNot { it.isISOControl() && it !in "\n\t" ||
        it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }?.trim().orEmpty()

internal fun allowedShare(scheme: String?, authority: String?, length: Int, granted: Boolean, own: String): Boolean =
    granted && scheme == "content" && length in 1..2048 && !authority.isNullOrBlank() &&
        authority.all { it.isLetterOrDigit() || it in "_-." } &&
        !authority.equals(own, ignoreCase = true) && !authority.startsWith("$own.", ignoreCase = true)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
class AskActivity : ComponentActivity() {
    private var current: AgentRunController? = null

    private var shared = arrayListOf<Uri>()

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
                        checkUriPermission(it, android.os.Process.myPid(), android.os.Process.myUid(),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED
                }.take(16))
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
        if (input == null || input.first.isBlank() && shared.isEmpty()) { finish(); return }
        setContent {
            EtaTheme(if (isSystemInDarkTheme()) darkEtaColors() else lightEtaColors()) {
                AskPanel(input.first, input.second)
            }
        }
    }

    override fun onDestroy() {
        current?.cancel()
        super.onDestroy()
    }

    @Composable
    private fun AskPanel(selection: String, editable: Boolean) {
        val colors = EtaTheme.colors
        var question by rememberSaveable { mutableStateOf("") }
        var answer by rememberSaveable { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var replace by rememberSaveable { mutableStateOf(false) }
        var failed by rememberSaveable { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        fun submit(command: String, rewrite: Boolean) {
            if (busy || command.isBlank()) return
            val controller = AgentRunController()
            current = controller
            busy = true
            replace = false
            failed = false
            answer = ""
            scope.launch {
                try {
                    val reply = withContext(Dispatchers.IO) {
                        AgentModelClient.complete(
                            config = AgentModelClient.loadConfig(),
                            prompt = command + "\n" + JSONObject().put("quotation", selection),
                            extraSystemContext = getString(R.string.ask_policy),
                            toolExecutor = { AgentModelClient.ToolResult("{}") },
                            toolFilter = { JSONArray() }, maxRounds = 1, runController = controller,
                        ).content
                    }
                    answer = reply.take(24_000)
                    failed = answer.isBlank()
                    replace = rewrite && !failed && editable && answer.length == reply.length
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failed = true
                } finally {
                    busy = false
                    current = null
                }
            }
        }
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
            .background(colors.surfaceRaised, EtaShapes.radiusLg).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.ask_pang), style = EtaTheme.type.rowTitle, color = colors.textPrimary)
            if (shared.isNotEmpty()) {
                Text(pluralStringResource(R.plurals.ask_files, shared.size, shared.size), color = colors.textSecondary)
            }
            if (selection.isNotEmpty()) Text(selection, maxLines = 5, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                style = EtaTheme.type.footnote, color = colors.textSecondary)
            BasicTextField(question, { question = quotedText(it).take(1000).let { clean ->
                if (it.endsWith(' ') && clean.length < 1000) "$clean " else clean
            } }, Modifier.fillMaxWidth().background(colors.surfaceSunken, EtaShapes.radiusMd).padding(12.dp),
                textStyle = EtaTheme.type.rowTitle.copy(color = colors.textPrimary), maxLines = 4,
                decorationBox = { editor -> Box {
                    if (question.isEmpty()) Text(stringResource(R.string.ask_task), color = colors.textSecondary)
                    editor()
                } })
            if (shared.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.ask_explain, R.string.ask_translate, R.string.ask_summarize, R.string.ask_rewrite).forEach {
                    val title = stringResource(it)
                    EtaButton(title, { submit(title, it == R.string.ask_rewrite) }, enabled = !busy)
                }
                if (question.isNotBlank()) EtaButton(stringResource(R.string.ask_pang), { submit(question, false) }, enabled = !busy)
            }
            if (busy) Text(stringResource(R.string.ask_busy), color = colors.textSecondary)
            if (failed) Text(stringResource(R.string.ask_error), color = colors.textPrimary)
            else if (answer.isNotEmpty()) Text(answer, color = colors.textPrimary)
            if (replace) EtaButton(stringResource(R.string.ask_replace), {
                setResult(Activity.RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, answer))
                finish()
            })
            EtaButton(stringResource(if (shared.isEmpty()) R.string.ask_chat else R.string.ask_continue), {
                val draft = Intent(this@AskActivity, MainActivity::class.java)
                    .setAction(if (shared.isNotEmpty()) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND)
                    .setType(when {
                        shared.isEmpty() -> "text/plain"
                        shared.size == 1 && intent.type?.startsWith("image/", ignoreCase = true) == true -> "image/*"
                        else -> "*/*"
                    })
                    .putExtra(Intent.EXTRA_TEXT, listOf(selection, question, answer)
                        .filter { it.isNotBlank() }.joinToString("\n\n"))
                if (shared.isNotEmpty()) {
                    draft.putParcelableArrayListExtra(Intent.EXTRA_STREAM, shared)
                    val clips = android.content.ClipData.newRawUri("shared", shared.first())
                    shared.drop(1).forEach { clips.addItem(android.content.ClipData.Item(it)) }
                    draft.clipData = clips
                    draft.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(draft)
                finish()
            }, enabled = !busy)
            EtaButton(stringResource(R.string.action_cancel), { finish() })
        }
    }
}
