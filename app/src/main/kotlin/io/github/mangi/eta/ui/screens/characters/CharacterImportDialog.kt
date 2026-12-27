package io.github.mangi.eta.ui.screens.characters

import io.github.mangi.eta.ui.components.EtaSheet
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.roleplay.CharacterCompatibilityIssue
import io.github.mangi.eta.agent.roleplay.CharacterCompatibilityNote
import io.github.mangi.eta.data.repository.PreparedCharacterImport
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.coui.EtaCouiDialog
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun compatibilityText(note: CharacterCompatibilityNote): String = when (note.issue) {
    CharacterCompatibilityIssue.Macros -> stringResource(R.string.card_note_macros)
    CharacterCompatibilityIssue.Html -> stringResource(R.string.card_note_html)
    CharacterCompatibilityIssue.Regex -> stringResource(R.string.card_note_regex)
    CharacterCompatibilityIssue.Script -> stringResource(R.string.card_note_script)
    CharacterCompatibilityIssue.Depth -> stringResource(R.string.card_note_depth)
    CharacterCompatibilityIssue.Worldbook -> stringResource(R.string.card_note_worldbook, note.count)
    CharacterCompatibilityIssue.Assets -> stringResource(R.string.card_note_assets)
    CharacterCompatibilityIssue.GroupGreetings -> stringResource(R.string.card_note_group_greetings)
}

@Composable
internal fun CharacterImportDialog(preview: PreparedCharacterImport, sameName: Boolean, busy: Boolean,
    onCancel: () -> Unit, onImport: () -> Unit) {
    val card = preview.card
    var readingDescription by rememberSaveable(preview) { mutableStateOf(false) }
    if (readingDescription) {
        CharacterReaderDialog(stringResource(R.string.character_section_description), card.description) { readingDescription = false }
        return
    }
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val bodyHeight = with(LocalDensity.current) { (windowHeight * 0.42f).toDp().coerceAtMost(320.dp) }
    EtaSheet(show = true, title = stringResource(R.string.card_import_preview), summary = null,
        onDismissRequest = onCancel, closeText = stringResource(R.string.action_cancel), allowDismiss = !busy) {
        Column(Modifier.fillMaxWidth().heightIn(max = bodyHeight).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(card.name, style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
            val format = preview.format.name
            Text(if (card.creator.isBlank()) format else stringResource(R.string.card_import_byline, format, card.creator.previewExcerpt(128)),
                style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
            if (card.description.isNotBlank()) {
                Text(card.description.previewExcerpt(480), style = EtaTheme.type.subhead, color = EtaTheme.colors.textPrimary)
                if (card.description.length > 480) {
                    EtaButton(stringResource(R.string.character_greeting_read_full), onClick = { readingDescription = true })
                }
            }
            if (sameName) Text(stringResource(R.string.card_import_same_name), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
            if (preview.warnings.isNotEmpty()) {
                Text(stringResource(R.string.character_detail_compatibility_title), style = EtaTheme.type.subhead, color = EtaTheme.colors.textPrimary)
                for (note in preview.warnings) Text(compatibilityText(note), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
            }
        }
        MiuixDialogActions(confirmText = stringResource(R.string.action_import), onCancel = onCancel, onConfirm = onImport,
            cancelEnabled = !busy, confirmEnabled = !busy)
    }
}

private fun String.previewExcerpt(limit: Int): String {
    if (length <= limit) return this
    val end = if (this[limit - 1].isHighSurrogate()) limit - 1 else limit
    return substring(0, end) + "…"
}
