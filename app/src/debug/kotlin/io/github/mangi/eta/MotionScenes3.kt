package io.github.mangi.eta

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.components.coui.EtaMenuPanel
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme

internal val motionScenes3 = listOf(
    Scene("panel", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { p ->
        SampleGroup { 0f }
        EtaMenuPanel(true, Rect(20f, 8f, 68f, 10f), false, true, {}, replay = p) {
            EtaMenuItem(stringResource(R.string.eta_move_to_group), {}, icon = EtaSymbols.Folder)
            EtaMenuItem(stringResource(R.string.action_rename), {}, icon = EtaSymbols.Edit)
        }
    },
    Scene("lift", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { p -> SampleGroup(p) },
)

@Composable
private fun SampleGroup(progress: () -> Float) {
    val colors = EtaTheme.colors
    Box(Modifier.fillMaxSize().background(colors.groupedCanvas).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center) {
        EtaArrowPreference(
            title = stringResource(R.string.eta_group_count, stringResource(R.string.eta_new_group), 6),
            summary = stringResource(R.string.eta_group_collapsed),
            modifier = Modifier.graphicsLayer {
                val p = progress().coerceIn(0f, 1f)
                listLift(p)
                translationY = -12.dp.toPx() * p
            }.background(colors.surfaceRaised),
        )
    }
}
