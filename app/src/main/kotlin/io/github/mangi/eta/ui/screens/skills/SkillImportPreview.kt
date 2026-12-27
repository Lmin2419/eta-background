package io.github.mangi.eta.ui.screens.skills

import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.agent.skill.SkillTransferSource
import kotlinx.coroutines.CancellationException
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.skill.SkillArchiveInspectionResult
import io.github.mangi.eta.agent.skill.SkillRuntime
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.MiuixDialogActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable
internal fun SkillImportPreview(value: String, onDismiss: () -> Unit, onConfirm: (String, String) -> Unit) {
    val app = LocalContext.current.applicationContext
    var result by remember(value) { mutableStateOf<SkillArchiveInspectionResult?>(null) }
    var canonicalSource by remember(value) { mutableStateOf<String?>(null) }
    var unreadable by remember(value) { mutableStateOf(false) }
    LaunchedEffect(value) {
        try {
            val (source, inspection) = withContext(Dispatchers.IO) {
                val job = currentCoroutineContext()
                val source = SkillTransferSource.forPreview(app, value)
                source to SkillRuntime.createPackageInstaller(app).inspectLocalZip(
                    openStream = { SkillTransferSource.open(app, Uri.parse(source)) },
                    isCancelled = { !job.isActive },
                )
            }
            canonicalSource = source
            result = inspection
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            unreadable = true
        }
    }
    val success = result as? SkillArchiveInspectionResult.Success
    val candidate = success?.candidates?.singleOrNull()
    val summary = when (val checked = result) {
        null -> stringResource(if (unreadable) R.string.skill_transfer_invalid else R.string.skills_checking_package)
        is SkillArchiveInspectionResult.Failure -> checked.error.message
        is SkillArchiveInspectionResult.Success -> listOfNotNull(candidate?.name, candidate?.description)
            .filter(String::isNotBlank).joinToString("\n").take(800)
    }
    EtaSheet(show = true, title = stringResource(R.string.skill_package_preview), summary = summary,
        onDismissRequest = onDismiss, scrollContent = true) {
        if (!unreadable && result !is SkillArchiveInspectionResult.Failure) {
            MiuixDialogActions(confirmText = stringResource(R.string.skill_package_install), confirmEnabled = success?.archiveSha256 != null,
                onCancel = onDismiss, onConfirm = { canonicalSource?.let { source -> success?.archiveSha256?.let { onConfirm(source, it) } } })
        }
    }
}
