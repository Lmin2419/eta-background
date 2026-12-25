package io.github.mangi.eta.ui.ask

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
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

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
class AskActivity : ComponentActivity() {
    private var current: AgentRunController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)
        val input = runCatching {
            require(intent.action == Intent.ACTION_PROCESS_TEXT && intent.type == "text/plain")
            val raw = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            val mayReplace = !intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true) &&
                raw != null && raw.length <= 12_000
            quotedText(raw) to mayReplace
        }.getOrNull()
        if (input == null || input.first.isBlank()) { finish(); return }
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
        val scope = rememberCoroutineScope()
        fun submit(command: String, rewrite: Boolean) {
            if (busy || command.isBlank()) return
            val controller = AgentRunController()
            current = controller
            busy = true
            replace = false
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
                        ).content.take(24_000)
                    }
                    answer = reply.ifBlank { getString(R.string.ask_error) }
                    replace = rewrite && reply.isNotBlank() && editable
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    answer = getString(R.string.ask_error)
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
            Text(selection, maxLines = 5, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                style = EtaTheme.type.footnote, color = colors.textSecondary)
            BasicTextField(question, { question = quotedText(it).take(1000).let { clean ->
                if (it.endsWith(' ') && clean.length < 1000) "$clean " else clean
            } }, Modifier.fillMaxWidth().background(colors.surfaceSunken, EtaShapes.radiusMd).padding(12.dp),
                textStyle = EtaTheme.type.rowTitle.copy(color = colors.textPrimary), maxLines = 4,
                decorationBox = { editor -> Box {
                    if (question.isEmpty()) Text(stringResource(R.string.ask_task), color = colors.textSecondary)
                    editor()
                } })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.ask_explain, R.string.ask_translate, R.string.ask_summarize, R.string.ask_rewrite).forEach {
                    val title = stringResource(it)
                    EtaButton(title, { submit(title, it == R.string.ask_rewrite) }, enabled = !busy)
                }
                if (question.isNotBlank()) EtaButton(stringResource(R.string.ask_pang), { submit(question, false) }, enabled = !busy)
            }
            if (busy) Text(stringResource(R.string.ask_busy), color = colors.textSecondary)
            if (answer.isNotEmpty()) Text(answer, color = colors.textPrimary)
            if (replace) EtaButton(stringResource(R.string.ask_replace), {
                setResult(Activity.RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, answer))
                finish()
            })
            EtaButton(stringResource(R.string.ask_chat), {
                startActivity(Intent(this@AskActivity, MainActivity::class.java).setAction(Intent.ACTION_SEND)
                    .setType("text/plain").putExtra(Intent.EXTRA_TEXT, listOf(selection, question, answer)
                        .filter { it.isNotBlank() }.joinToString("\n\n")))
                finish()
            }, enabled = !busy)
            EtaButton(stringResource(R.string.action_cancel), { finish() })
        }
    }
}
