package io.github.mangi.eta

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme

internal val motionScenes37_2 = listOf(
    Scene("digits37", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { p ->
        Row {
            val style = EtaTheme.type.headline
            val ink = EtaTheme.colors.textPrimary
            RollingDigit('4', '4', style, ink, p)
            RollingDigit('8', '9', style, ink, p)
            RollingDigit('%', '%', style, ink, p)
        }
    },
    Scene("mic37", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { p ->
        Row {
            ActionStroke(StrokeKind.MicSend, EtaTheme.colors.textPrimary, Modifier.size(48.dp), null, p)
            ActionStroke(StrokeKind.Expand, EtaTheme.colors.textPrimary, Modifier.size(48.dp), null, p)
            ActionStroke(StrokeKind.Disclose, EtaTheme.colors.textPrimary, Modifier.size(48.dp), null, p)
        }
    },
    Scene("panel37", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { p -> motionScenes3.first().sample(p) },
    Scene("progress37", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { p ->
        Column(Modifier.width(176.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            ProgressInk(Modifier.size(42.dp), true, { .24f + p() * .56f }, { (p() - 1f) * 96f })
            ProgressInk(Modifier, false, p, { 0f })
        }
    },
    Scene("loading37", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { p ->
        Column {
            EtaSkeleton(Modifier.width(128.dp), visible = false, lines = 1)
            LoadingRows(Modifier.width(210.dp), 2, p)
        }
    },
    Scene("segment37", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { p ->
        EtaSegmented(listOf("1", "2", "3"), 0, {}, Modifier.width(208.dp), replay = p)
    },
)
