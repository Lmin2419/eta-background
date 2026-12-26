package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

/** 现在按哪种手机来。PANG 先按认出来的选好，用户改了记下来，页面当场换成那一套。 */
@Composable
internal fun rememberPhoneSystem(): PhoneSystemChoice {
    val context = LocalContext.current
    return remember(context) { PhoneSystemChoice(HarmonyContainer.active(context)) { HarmonyContainer.choose(it) } }
}

@androidx.compose.runtime.Stable
internal class PhoneSystemChoice(initial: Boolean, private val save: (Boolean) -> Unit) {
    var harmony by mutableStateOf(initial)
        private set

    fun choose(next: Boolean) {
        save(next)
        harmony = next
    }
}

/** 「安卓 / 鸿蒙」：放在权限页和上手引导的最上面，下面的内容都跟着它走。 */
@Composable
internal fun PhoneSystemPicker(choice: PhoneSystemChoice, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EtaSegmented(
            listOf(stringResource(R.string.phone_system_android), stringResource(R.string.phone_system_harmony)),
            selectedIndex = if (choice.harmony) 1 else 0,
            onSelectedIndexChange = { choice.choose(it == 1) },
        )
        Text(stringResource(if (choice.harmony) R.string.phone_system_harmony_note else R.string.phone_system_android_note),
            Modifier.padding(horizontal = 4.dp), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
    }
}
