package io.github.mangi.eta.ui.screens.projects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.project.ProjectInstructionLoader
import io.github.mangi.eta.agent.project.ProjectWorkingDirResolver
import io.github.mangi.eta.agent.terminal.TerminalExecutionContext
import io.github.mangi.eta.data.model.Project
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaButtonSize
import io.github.mangi.eta.ui.components.EtaMonospace
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/**
 * 在项目（分组）里新建、还没发消息时的空白页（28.13，取自上游 c092c8f0，换成我们的组件）。
 * 标出项目名和绑定的目录；绑了目录再给「文件」「终端」两个入口，以及检测到的 AGENTS.md。
 */
@Composable
internal fun ProjectEmptyChatState(
    project: Project,
    onEditProject: () -> Unit,
    onOpenWorkspaceFiles: () -> Unit,
    onOpenTerminal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = EtaTheme.colors
    val workingDirLabel = project.displayWorkingDirLabel()
    var guideFile by remember(project.id, project.workingDirKind, project.workingDirPath) { mutableStateOf<String?>(null) }
    LaunchedEffect(project.id, project.workingDirKind, project.workingDirPath) {
        if (!project.hasWorkingDirectory) { guideFile = null; return@LaunchedEffect }
        guideFile = withContext(Dispatchers.IO) {
            try {
                val resolved = ProjectWorkingDirResolver.resolve(project, TerminalExecutionContext.capture(context))
                ProjectInstructionLoader.detectGuideFileName(resolved?.readableHostDir, resolved?.androidCwd)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }
    Column(modifier.fillMaxWidth().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // 苹果「内容不可用」的样子：大号次要色符号，不垫底。
        Icon(EtaSymbols.Folder, null, Modifier.size(48.dp), tint = colors.textTertiary)
        Spacer(Modifier.height(12.dp))
        Text(project.name, style = EtaTheme.type.headline, color = colors.textPrimary, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        if (workingDirLabel == null) {
            Text(stringResource(R.string.project_empty_topic_hint), style = EtaTheme.type.subhead, color = colors.textSecondary,
                textAlign = TextAlign.Center)
        } else {
            Text(workingDirLabel, style = EtaTheme.type.footnote.copy(fontFamily = EtaMonospace), color = colors.textSecondary,
                maxLines = 1, overflow = TextOverflow.MiddleEllipsis, textAlign = TextAlign.Center)
            guideFile?.let {
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.project_hub_guide_detected, it), style = EtaTheme.type.footnote, color = colors.accent,
                    maxLines = 1)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (workingDirLabel != null) {
                EtaButton(stringResource(R.string.project_hub_open_files), onOpenWorkspaceFiles, minHeight = 44.dp,
                    kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
                EtaButton(stringResource(R.string.project_hub_open_terminal), onOpenTerminal, minHeight = 44.dp,
                    kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
            }
            EtaButton(stringResource(R.string.project_edit), onEditProject, minHeight = 44.dp,
                kind = EtaButtonKind.Ghost, size = EtaButtonSize.Small)
        }
    }
}
