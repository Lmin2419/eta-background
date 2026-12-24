package io.github.mangi.eta

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.overlay.CapsuleHeader
import io.github.mangi.eta.agent.overlay.CapsuleOpenedHeight
import io.github.mangi.eta.agent.overlay.CapsuleRing
import io.github.mangi.eta.agent.overlay.capsuleSurface
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaMotion

/** 真正的标题、状态环、说明和箭头。切换的各个阶段只改变绘制层。 */
internal val motionScenes2 = listOf(
    Scene("capsule-switch", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { read ->
        val ink = Modifier.graphicsLayer {
            val amount = (1f - read()).coerceIn(0f, 1f)
            translationX = 5.dp.toPx() * amount
            alpha = 1f - .68f * amount
        }
        Box(Modifier.width(270.dp).capsuleSurface(true)) {
            CapsuleHeader(
                ring = { Box(ink) { CapsuleRing(TaskVisualStatus.Attention, null, painterResource(R.drawable.ic_notification)) } },
                text = stringResource(R.string.overlay_attention_prompt),
                title = stringResource(R.string.overlay_open_conversation_short),
                trailing = null, attention = true, progress = { 1f }, description = "",
                opened = remember { CapsuleOpenedHeight() }, titleModifier = ink, onClick = {},
            )
        }
    },
)
