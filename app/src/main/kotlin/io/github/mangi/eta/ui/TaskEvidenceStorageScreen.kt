package io.github.mangi.eta.ui

import android.text.format.Formatter
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AppStorage
import io.github.mangi.eta.agent.runtime.StorageCategory
import io.github.mangi.eta.core.StorageUsage
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun TaskEvidenceStorageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { AppStorage(context.applicationContext) }
    val evidenceRevision by store.evidenceChanges.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    var clearing by remember { mutableStateOf<StorageCategory?>(null) }
    var failed by remember { mutableStateOf<StorageCategory?>(null) }
    val scope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val usages by produceState<Map<StorageCategory, StorageUsage?>>(emptyMap(), store, evidenceRevision, refresh) {
        value = withContext(Dispatchers.IO) {
            StorageCategory.entries.associateWith {
                try { store.usage(it) } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { null }
            }
        }
    }

    StorageCleanupContent(usages, clearing, failed, onBack, onRetry = { refresh++ }) { category ->
        if (clearing != null) return@StorageCleanupContent
        clearing = category
        failed = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { store.clear(category) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                failed = category
            } finally {
                refresh++
                clearing = null
            }
        }
    }
}

private val StorageCategory.title: Int get() = when (this) {
    StorageCategory.EVIDENCE -> R.string.task_evidence_files
    StorageCategory.IMAGE_CACHE -> R.string.storage_image_cache
    StorageCategory.GENERATED -> R.string.storage_generated
    StorageCategory.LOGS -> R.string.storage_logs
    StorageCategory.CRASHES -> R.string.storage_crashes
}

private val StorageCategory.confirmation: Int get() = when (this) {
    StorageCategory.EVIDENCE -> R.string.task_evidence_clear_confirm
    StorageCategory.IMAGE_CACHE -> R.string.storage_cache_confirm
    StorageCategory.GENERATED -> R.string.storage_generated_confirm
    StorageCategory.LOGS -> R.string.storage_logs_confirm
    StorageCategory.CRASHES -> R.string.storage_crashes_confirm
}

@Composable
internal fun StorageCleanupContent(
    usages: Map<StorageCategory, StorageUsage?>,
    clearing: StorageCategory?,
    failed: StorageCategory?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onClear: (StorageCategory) -> Unit,
) {
    val context = LocalContext.current
    var selected by rememberSaveable { mutableStateOf<StorageCategory?>(null) }
    MiuixScaffoldPage(title = stringResource(R.string.task_evidence_storage), onBack = onBack, overlay = {
        selected?.let { category ->
            EtaWindowDialog(show = true,
                title = stringResource(R.string.storage_clear_category, stringResource(category.title)),
                summary = stringResource(category.confirmation), onDismissRequest = { selected = null }) {
                MiuixDialogActions(confirmText = stringResource(R.string.storage_apply), destructive = true,
                    onCancel = { selected = null }, onConfirm = { selected = null; onClear(category) })
            }
        }
    }) {
        item(key = "usage") {
            val sizes = StorageCategory.entries.mapNotNull { usages[it]?.bytes }
            val complete = sizes.size == StorageCategory.entries.size
            val largest = usages.maxByOrNull { it.value?.bytes ?: 0L }
            val title = when {
                complete -> Formatter.formatShortFileSize(context, sizes.sum())
                usages.values.any { it == null } -> stringResource(R.string.layout_incomplete)
                else -> stringResource(R.string.storage_calculating)
            }
            // 只强调占用最多的一类，对应下方的说明。其余空间合为一段。
            val leading = sizes.maxOrNull() ?: 0L
            val portions = if (complete) listOf(leading, sizes.sum() - leading) else emptyList()
            DataHeadline(title, portions,
                note = if (complete && largest != null && sizes.sum() > 0)
                    stringResource(R.string.layout_largest, stringResource(largest.key.title)) else null)
        }
        item {
            EtaListGroup {
                StorageCategory.entries.forEachIndexed { index, category ->
                    if (index > 0) EtaPreferenceDivider()
                    val usage = usages[category]
                    val readFailed = category in usages && usage == null
                    val canClear = usage != null && (usage.items > 0 || usage.bytes > 0)
                    val status = when {
                        category == clearing -> stringResource(R.string.storage_clearing)
                        readFailed -> stringResource(R.string.storage_read_failed)
                        usage == null -> stringResource(R.string.storage_calculating)
                        else -> stringResource(R.string.task_evidence_usage, usage.items,
                            Formatter.formatShortFileSize(context, usage.bytes))
                    }
                    val detail = when {
                        failed == category -> stringResource(R.string.storage_clear_failed)
                        category == StorageCategory.IMAGE_CACHE -> stringResource(R.string.storage_cache_detail)
                        else -> null
                    }
                    EtaPreference(
                        title = stringResource(category.title),
                        summary = listOfNotNull(status, detail).joinToString("\n"),
                        endActions = {
                            if (canClear && clearing == null) Text(stringResource(R.string.imagegen_action_clear),
                                style = MiuixTheme.textStyles.body2, color = EtaTheme.colors.textSecondary)
                        },
                        onClickLabel = stringResource(if (readFailed) R.string.action_retry else R.string.imagegen_action_clear),
                        onClick = when {
                            clearing != null -> null
                            readFailed -> onRetry
                            canClear -> ({ selected = category })
                            else -> null
                        },
                    )
                }
            }
        }
    }
}
