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
)
