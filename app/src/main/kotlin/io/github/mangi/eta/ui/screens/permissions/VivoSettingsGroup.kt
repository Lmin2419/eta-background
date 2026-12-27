package io.github.mangi.eta.ui.screens.permissions

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.VendorSettings
import io.github.mangi.eta.agent.device.VendorSettings.VivoSwitch
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaButtonSize
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

/** 和「还差几项」分开记。打开系统设置只给路线提示，不代表用户已经打开开关。 */
@Composable
internal fun VivoSettingsGroup() {
    if (!remember { VendorSettings.isVivo() }) return
    val context = LocalContext.current
    var confirmed by remember(context) { mutableStateOf(VendorSettings.confirmed(context)) }
    var hint by remember { mutableStateOf<Pair<VivoSwitch, String>?>(null) }
    EtaListGroup(title = stringResource(R.string.vivo_title)) {
        Text(stringResource(R.string.vivo_count, confirmed.size, VivoSwitch.entries.size),
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        Text(stringResource(R.string.vivo_unknown), Modifier.padding(horizontal = 16.dp),
            style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        VivoSwitch.entries.forEachIndexed { index, item ->
            if (index > 0) EtaPreferenceDivider(hasLeading = false)
            val checked = item in confirmed
            EtaPreference(title = stringResource(item.title), summary = stringResource(item.reason), bottomAction = {
                hint?.takeIf { it.first == item }?.let { (_, text) ->
                    Text(text, Modifier.padding(bottom = 8.dp),
                        style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EtaButton(stringResource(R.string.vivo_go), {
                        val result = VendorSettings.open(context, item)
                        val tip = VendorSettings.hint(context, item, result)
                        hint = item to tip
                        EtaToastCenter.show(context, tip, Toast.LENGTH_LONG,
                            leavingApp = result != VendorSettings.Destination.UNAVAILABLE)
                    }, Modifier.testTag("vivo_open_${item.name}"), kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
                    EtaButton(stringResource(if (checked) R.string.vivo_reset else R.string.vivo_confirm), {
                        VendorSettings.confirm(context, item, !checked)
                        confirmed = VendorSettings.confirmed(context)
                        hint = null
                    }, Modifier.testTag("vivo_confirm_${item.name}"), kind = EtaButtonKind.Ghost, size = EtaButtonSize.Small)
                }
            })
        }
    }
}
