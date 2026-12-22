package io.github.mangi.eta.agent.voice

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.etaPressScale
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** 输入条上面的建议，和首页的建议胶囊同一个样子：细边、图标加一行字。 */
@Composable
internal fun EtaAssistantSuggestions(onSuggestionClick: (String) -> Unit, modifier: Modifier = Modifier) {
    val items = listOf(
        Triple(EtaSymbols.Article, R.string.voice_suggestion_summary, R.string.voice_suggestion_summary_prompt),
        Triple(EtaSymbols.TouchApp, R.string.voice_suggestion_help, R.string.voice_suggestion_help_prompt),
        Triple(EtaSymbols.Search, R.string.voice_suggestion_highlights, R.string.voice_suggestion_highlights_prompt),
    )
    val colors = EtaTheme.colors
    LazyRow(modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(items.size) { index ->
            val (icon, label, prompt) = items[index]
            val text = stringResource(prompt)
            val source = remember { MutableInteractionSource() }
            Row(Modifier.heightIn(min = 44.dp)
                .etaPressScale(source, pressedScale = 0.96f)
                .clip(EtaTheme.shapes.radiusFull)
                .border(0.75.dp, colors.outline, EtaTheme.shapes.radiusFull)
                .clickable(source, indication = null, role = Role.Button, onClickLabel = text) { onSuggestionClick(text) }
                .padding(start = 12.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                Text(stringResource(label), style = EtaTheme.type.subhead, color = colors.textPrimary, maxLines = 1)
            }
        }
    }
}
