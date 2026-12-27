package io.github.mangi.eta.ui.screens.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text

/** 切换目录、查询或会话后不能沿用上一次的倒计时。 */
@Composable
internal fun DesktopWait(request: Any, onCancel: () -> Unit) {
    var delayed by remember(request) { mutableStateOf(false) }
    LaunchedEffect(request) {
        delay(10_000)
        delayed = true
    }
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (delayed) {
            Text(stringResource(R.string.desktop_loading), style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)
            EtaButton(stringResource(R.string.action_cancel), onCancel, kind = EtaButtonKind.Ghost)
        } else {
            InfiniteProgressIndicator()
        }
    }
}
