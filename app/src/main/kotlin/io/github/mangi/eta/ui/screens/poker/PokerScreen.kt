package io.github.mangi.eta.ui.screens.poker

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.poker.PokerMove
import io.github.mangi.eta.agent.poker.PokerPhase
import io.github.mangi.eta.agent.poker.PokerSession
import io.github.mangi.eta.agent.poker.PokerState
import io.github.mangi.eta.agent.poker.PokerStyle
import io.github.mangi.eta.agent.poker.PokerTrouble
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDefaults
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupFooter
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaSegmented
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.theme.EtaShapes

/** 德州扑克：开始、打法三档、这一场的战绩和每一步用时、开局前要准备什么。 */
@Composable
internal fun PokerRoute(onPermissions: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val state by remember { PokerSession.state }.collectAsStateWithLifecycle()
    var installed by remember { mutableStateOf(PokerSession.installed(context)) }
    LaunchedEffect(Unit) { PokerSession.init(context) }
    // 去下载页装好回来，这里要跟着变。
    LifecycleResumeEffect(Unit) {
        installed = PokerSession.installed(context)
        onPauseOrDispose { }
    }
    PokerScreen(state, installed,
        onStart = { PokerSession.start(context) }, onStop = PokerSession::stop,
        onStyle = { PokerSession.choose(context, it) }, onDownload = { openDownload(context) },
        onPermissions = onPermissions, onBack = onBack)
}

@Composable
internal fun PokerScreen(
    state: PokerState, installed: Boolean,
    onStart: () -> Unit, onStop: () -> Unit, onStyle: (PokerStyle) -> Unit,
    onDownload: () -> Unit, onPermissions: () -> Unit, onBack: () -> Unit,
) {
    val running = state.phase != PokerPhase.IDLE
    val side = Modifier.fillMaxWidth().padding(horizontal = EtaPreferenceDefaults.SidePadding)
    MiuixScaffoldPage(title = stringResource(R.string.poker_title), onBack = onBack) {
        item(key = "play") {
            EtaPreferenceGroup(modifier = side.padding(top = 8.dp, bottom = 12.dp)) {
                EtaPreference(
                    title = when (state.phase) {
                        PokerPhase.IDLE -> stringResource(if (state.trouble == null) R.string.poker_ready else R.string.poker_stopped)
                        PokerPhase.OPENING -> stringResource(R.string.poker_opening)
                        PokerPhase.PLAYING -> stringResource(R.string.poker_playing)
                    },
                    summary = state.trouble?.let { trouble ->
                        listOf(stringResource(troubleText(trouble)), state.detail).filter { it.isNotBlank() }.joinToString("\n")
                    } ?: stringResource(R.string.poker_idle),
                )
            }
            EtaButton(
                text = stringResource(if (running) R.string.poker_stop else R.string.poker_start),
                onClick = if (running) onStop else onStart,
                modifier = side.padding(bottom = EtaPreferenceDefaults.GroupSpacing),
                kind = if (running) EtaButtonKind.Tonal else EtaButtonKind.Primary,
            )
        }
        if (state.score.hands > 0 || state.picture != null) item(key = "record") { PokerRecord(state) }
        item(key = "style") {
            EtaPreferenceGroupTitle(stringResource(R.string.poker_style))
            EtaSegmented(
                items = listOf(stringResource(R.string.poker_style_steady), stringResource(R.string.poker_style_balanced), stringResource(R.string.poker_style_aggressive)),
                selectedIndex = state.style.ordinal,
                onSelectedIndexChange = { onStyle(PokerStyle.entries[it]) },
                modifier = side,
            )
            EtaPreferenceGroupFooter(stringResource(when (state.style) {
                PokerStyle.STEADY -> R.string.poker_style_steady_note
                PokerStyle.BALANCED -> R.string.poker_style_balanced_note
                PokerStyle.AGGRESSIVE -> R.string.poker_style_aggressive_note
            }) + "\n" + stringResource(R.string.poker_style_live))
        }
        item(key = "prepare") {
            EtaPreferenceGroupTitle(stringResource(R.string.poker_prepare))
            EtaPreferenceGroup(modifier = side) {
                if (installed) EtaPreference(title = stringResource(R.string.poker_game), summary = stringResource(R.string.poker_game_installed))
                else EtaArrowPreference(title = stringResource(R.string.poker_game), summary = stringResource(R.string.poker_game_download), onClick = onDownload)
                EtaArrowPreference(title = stringResource(R.string.poker_background), summary = stringResource(R.string.poker_background_note), onClick = onPermissions)
            }
            EtaPreferenceGroupFooter(stringResource(R.string.poker_offline_note))
        }
    }
}

/** 左边是 PANG 看到的牌桌，右边是战绩；太窄就上下排。 */
@Composable
private fun PokerRecord(state: PokerState) {
    EtaPreferenceGroupTitle(stringResource(R.string.poker_record))
    EtaPreferenceGroup {
        BoxWithConstraints {
            val picture = state.picture
            if (picture == null) PokerNumbers(state)
            else if (maxWidth < 300.dp) Column {
                PokerPicture(picture, Modifier.padding(start = 16.dp, top = 16.dp).width(132.dp))
                PokerNumbers(state)
            } else Row {
                PokerPicture(picture, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 16.dp).width(148.dp))
                PokerNumbers(state, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PokerPicture(picture: Bitmap, modifier: Modifier) = Image(
    picture.asImageBitmap(), stringResource(R.string.poker_picture),
    modifier.aspectRatio(picture.width / picture.height.toFloat()).clip(EtaShapes.radiusSm),
)

@Composable
private fun PokerNumbers(state: PokerState, modifier: Modifier = Modifier) {
    val score = state.score
    Column(modifier) {
        if (state.picture != null && (score.hands == 0 || state.trouble != null)) EtaPreference(title = stringResource(R.string.poker_picture),
            summary = stringResource(if (state.trouble == null) R.string.poker_picture_live else R.string.poker_picture_last))
        if (score.hands == 0) return@Column
        EtaPreference(title = stringResource(R.string.poker_hands), summary = stringResource(R.string.poker_hands_value, score.hands, score.decisions))
        val from = score.startStack
        val now = score.stack
        if (from != null && now != null)
            EtaPreference(title = stringResource(R.string.poker_chips), summary = stringResource(R.string.poker_chips_value, from, now))
        val step = score.last ?: return@Column
        val cards = step.table.hole.joinToString(" ") + if (step.table.board.isEmpty()) "" else " | " + step.table.board.joinToString(" ")
        EtaPreference(title = stringResource(R.string.poker_last), summary = stringResource(R.string.poker_last_value,
            cards, (step.decision.winRate * 100).toInt(), stringResource(moveText(step.decision.move))))
        EtaPreference(title = stringResource(R.string.poker_speed), summary = stringResource(R.string.poker_speed_value,
            score.averageMs, score.slowestMs, step.lookMs, step.readMs, step.thinkMs, step.tapMs))
    }
}

private fun moveText(move: PokerMove) = when (move) {
    PokerMove.FOLD -> R.string.poker_move_fold
    PokerMove.CHECK -> R.string.poker_move_check
    PokerMove.CALL -> R.string.poker_move_call
    PokerMove.RAISE -> R.string.poker_move_raise
    PokerMove.ALL_IN -> R.string.poker_move_all_in
}

private fun troubleText(trouble: PokerTrouble) = when (trouble) {
    PokerTrouble.NOT_INSTALLED -> R.string.poker_trouble_not_installed
    PokerTrouble.NO_BACKGROUND -> R.string.poker_trouble_background
    PokerTrouble.NETWORK -> R.string.poker_trouble_network
    PokerTrouble.BUSY -> R.string.poker_trouble_busy
    PokerTrouble.TAKEN_OVER -> R.string.poker_trouble_taken_over
    PokerTrouble.NO_PICTURE -> R.string.poker_trouble_picture
    PokerTrouble.LOST -> R.string.poker_trouble_lost
}

private fun openDownload(context: Context) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, "https://sourceforge.net/projects/pokerth/files/pokerth/2.1.12/".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** 一张带黑桃的牌。自己画的，和侧栏其它图标同样的线宽。 */
internal val PokerIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder("Poker", 24.dp, 24.dp, 960f, 960f).apply {
        group(translationY = 960f) {
            addPath(PathParser().parsePathString("M280-80q-33 0-56.5-23.5T200-160v-640q0-33 23.5-56.5T280-880h400q33 0 56.5 23.5T760-800v640q0 33-23.5 56.5T680-80H280Zm0-80h400v-640H280v640Z" +
                "M480-650q-120 110-120 198 0 34 23 57t56 23q13 0 24-4l-21 76h76l-21-76q11 4 24 4 33 0 56-23t23-57q0-88-120-198Z").toNodes(), fill = SolidColor(Color.Black))
        }
    }.build()
}
