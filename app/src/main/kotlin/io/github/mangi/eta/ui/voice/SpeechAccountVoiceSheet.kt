package io.github.mangi.eta.ui.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.provider.AccountVoice
import io.github.mangi.eta.data.provider.AccountVoiceCategory
import io.github.mangi.eta.data.provider.SpeechModelCatalog
import io.github.mangi.eta.ui.components.EtaCheckmarkRow
import io.github.mangi.eta.ui.components.EtaSearchField
import io.github.mangi.eta.ui.components.EtaSegmented
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.EtaSheetTextAction
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.ListEmptyState
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator

/** 从账号拉取的音色（复刻、设计、系统）：搜索、按类别筛选，点一行即选用。 */
@Composable
internal fun SpeechAccountVoiceSheet(store: SpeechSettingsStore) {
    val currentVoice = SpeechModelCatalog.voiceFor(store.settings, store.settings.tts)
    EtaSheet(
        show = store.showAccountVoiceSheet,
        title = stringResource(R.string.speech_account_voices_title),
        onDismissRequest = store::dismissAccountVoices,
        insideMargin = DpSize(0.dp, 0.dp),
    ) {
        SpeechAccountVoiceSheetContent(
            voices = store.accountVoices,
            loading = store.accountVoicesLoading,
            error = store.accountVoicesError,
            selectedVoiceId = currentVoice,
            onRefresh = store::refreshAccountVoices,
            onSelect = { voice -> store.selectAccountVoice(voice.id) },
        )
    }
}

@Composable
private fun SpeechAccountVoiceSheetContent(
    voices: List<AccountVoice>,
    loading: Boolean,
    error: String?,
    selectedVoiceId: String,
    onRefresh: () -> Unit,
    onSelect: (AccountVoice) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<AccountVoiceCategory?>(null) }

    val availableCategories = remember(voices) {
        voices.mapTo(LinkedHashSet()) { it.category }.toList()
    }
    val activeCategory = selectedCategory?.takeIf { it in availableCategories }
    val filtered = remember(voices, query, activeCategory) {
        val needle = query.trim().lowercase()
        voices.filter { voice ->
            val matchesCategory = activeCategory == null || voice.category == activeCategory
            val matchesQuery = needle.isEmpty() ||
                voice.name.lowercase().contains(needle) ||
                voice.id.lowercase().contains(needle) ||
                voice.description.lowercase().contains(needle) ||
                voice.language.lowercase().contains(needle)
            matchesCategory && matchesQuery
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
    ) {
        when {
            loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    InfiniteProgressIndicator(size = 24.dp)
                }
            }
            error != null -> ListEmptyState(
                title = error,
                icon = EtaSymbols.Error,
                action = {
                    EtaSheetTextAction(
                        text = stringResource(R.string.speech_account_voices_retry),
                        onClick = onRefresh,
                        prominent = true,
                    )
                },
            )
            voices.isEmpty() -> ListEmptyState(
                title = stringResource(R.string.speech_account_voices_empty),
                icon = EtaSymbols.Search,
                action = {
                    EtaSheetTextAction(
                        text = stringResource(R.string.speech_account_voices_refresh),
                        onClick = onRefresh,
                    )
                },
            )
            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EtaSearchField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = stringResource(R.string.speech_account_voices_search_hint),
                        modifier = Modifier.weight(1f),
                    )
                    EtaSheetTextAction(
                        text = stringResource(R.string.speech_account_voices_refresh),
                        onClick = onRefresh,
                    )
                }
                if (availableCategories.size > 1) {
                    val labels = listOf(stringResource(R.string.speech_account_voice_cat_all)) +
                        availableCategories.map { it.label() }
                    EtaSegmented(
                        items = labels,
                        selectedIndex = activeCategory?.let { availableCategories.indexOf(it) + 1 } ?: 0,
                        onSelectedIndexChange = { index ->
                            selectedCategory = availableCategories.getOrNull(index - 1)
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                if (filtered.isEmpty()) {
                    ListEmptyState(
                        title = stringResource(R.string.speech_account_voices_no_match),
                        icon = EtaSymbols.Search,
                        action = {
                            EtaSheetTextAction(
                                text = stringResource(R.string.eta_clear_search),
                                onClick = {
                                    query = ""
                                    selectedCategory = null
                                },
                            )
                        },
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                    ) {
                        items(filtered, key = { it.id }) { voice ->
                            val summary = buildString {
                                append(voice.category.label())
                                if (voice.language.isNotEmpty()) {
                                    append(" · ")
                                    append(voice.language)
                                }
                                if (voice.name != voice.id) {
                                    append(" · ")
                                    append(voice.id)
                                }
                                if (voice.description.isNotEmpty()) {
                                    append("\n")
                                    append(voice.description)
                                }
                            }
                            EtaCheckmarkRow(
                                title = voice.name,
                                summary = summary,
                                selected = voice.id == selectedVoiceId,
                                onClick = { onSelect(voice) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountVoiceCategory.label(): String = stringResource(
    when (this) {
        AccountVoiceCategory.CLONED -> R.string.speech_account_voice_cat_cloned
        AccountVoiceCategory.DESIGNED -> R.string.speech_account_voice_cat_designed
        AccountVoiceCategory.SYSTEM -> R.string.speech_account_voice_cat_system
        AccountVoiceCategory.OTHER -> R.string.speech_account_voice_cat_other
    },
)
