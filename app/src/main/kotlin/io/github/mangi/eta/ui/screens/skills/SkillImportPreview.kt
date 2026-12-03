package io.github.mangi.eta.ui.screens.skills

import android.content.ContentResolver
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
internal fun SkillImportPreview(value: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val app = LocalContext.current.applicationContext
    var result by remember(value) { mutableStateOf<SkillArchiveInspectionResult?>(null) }
    LaunchedEffect(value) {
        result = withContext(Dispatchers.IO) {
            val job = currentCoroutineContext()
            val uri = Uri.parse(value)
            SkillRuntime.createPackageInstaller(app).inspectLocalZip(openStream = {
                if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw java.io.IOException()
                app.contentResolver.openInputStream(uri) ?: throw java.io.IOException()
            }, isCancelled = { !job.isActive })
        }
    }
    val success = result as? SkillArchiveInspectionResult.Success
    val candidate = success?.candidates?.singleOrNull()
    val summary = when (val checked = result) {
        null -> stringResource(R.string.skills_checking_package)
        is SkillArchiveInspectionResult.Failure -> checked.error.message
        is SkillArchiveInspectionResult.Success -> listOfNotNull(candidate?.name, candidate?.description)
            .filter(String::isNotBlank).joinToString("\n").take(800)
    }
    EtaWindowDialog(show = true, title = stringResource(R.string.skill_package_preview), summary = summary,
        onDismissRequest = onDismiss) {
        if (result !is SkillArchiveInspectionResult.Failure) {
            MiuixDialogActions(confirmText = stringResource(R.string.skill_package_install), confirmEnabled = success?.archiveSha256 != null,
                onCancel = onDismiss, onConfirm = { success?.archiveSha256?.let(onConfirm) })
        }
    }
}
