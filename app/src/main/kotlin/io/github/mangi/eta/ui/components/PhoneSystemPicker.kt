package io.github.mangi.eta.ui.components

import android.content.SharedPreferences
import androidx.compose.runtime.Stable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** 现在按哪种手机来。PANG 先按认出来的选好，用户改了记下来，页面当场换成那一套。 */
@Composable
internal fun rememberPhoneSystem(): PhoneSystemChoice {
    val context = LocalContext.current
    val choice = remember(context) { PhoneSystemChoice(HarmonyContainer.active(context), HarmonyContainer::choose) }
    DisposableEffect(context, choice) {
        val prefs = Prefs.localAgentPreferences()
        val observer = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == Prefs.Keys.PHONE_SYSTEM) choice.refresh(HarmonyContainer.active(context))
        }
        prefs?.registerOnSharedPreferenceChangeListener(observer)
        onDispose { prefs?.unregisterOnSharedPreferenceChangeListener(observer) }
    }
    return choice
}

@Stable
internal class PhoneSystemChoice(initial: Boolean, private val save: (Boolean) -> Unit) {
    var harmony by mutableStateOf(initial)
        private set

    fun refresh(current: Boolean) {
        harmony = current
    }

    fun choose(next: Boolean) {
        save(next)
        harmony = next
    }
}

/** 选项等宽等高，说明可以换行。勾始终预留位置，切换时文字不挪动。 */
@Composable
internal fun PhoneSystemOptions(harmony: Boolean, modifier: Modifier = Modifier, onSelect: (Boolean) -> Unit) {
    Column(modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup()) {
        for (system in listOf(false, true)) {
            val selected = system == harmony
            Row(
                Modifier.weight(1f).fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(system) })
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(if (system) R.string.phone_system_harmony else R.string.phone_system_android),
                        style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary)
                    Text(stringResource(if (system) R.string.phone_system_harmony_note else R.string.phone_system_android_note),
                        style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                }
                Box(Modifier.size(22.dp)) {
                    if (selected) Icon(EtaSymbols.Check, null, tint = EtaTheme.colors.accent)
                }
            }
        }
    }
}

/** 单独放在页面上（权限页、上手引导）时自己带一张卡片；设置的分组里已经有卡片，直接用 [PhoneSystemPicker]。 */
@Composable
internal fun PhoneSystemCard(choice: PhoneSystemChoice) {
    EtaCard(Modifier.fillMaxWidth().padding(horizontal = EtaPreferenceDefaults.SidePadding, vertical = 5.dp), insideMargin = PaddingValues(vertical = 4.dp)) {
        PhoneSystemPicker(choice)
    }
}

@Composable
internal fun PhoneSystemPicker(choice: PhoneSystemChoice, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var confirmAndroid by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(EtaPreferenceDefaults.IconTextGap)) {
            EtaPreferenceIcon(EtaSymbols.Smartphone)
            Text(stringResource(R.string.phone_system_title), Modifier.semantics { heading() },
                style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
        }
        // 选项和标题文字左边对齐，不缩到图标下面。
        PhoneSystemOptions(choice.harmony, Modifier.padding(start = EtaPreferenceDefaults.IconSize + EtaPreferenceDefaults.IconTextGap)) { harmony ->
            if (!harmony && choice.harmony && HarmonyContainer.detection(context) == HarmonyContainer.Detection.YES) {
                confirmAndroid = true
            } else choice.choose(harmony)
        }
    }
    if (confirmAndroid) {
        EtaWindowDialog(show = true, title = stringResource(R.string.task_island_switch),
            summary = stringResource(R.string.task_island_confirm), onDismissRequest = { confirmAndroid = false }) {
            MiuixDialogActions(
                confirmText = stringResource(R.string.phone_system_android),
                onCancel = { confirmAndroid = false },
                onConfirm = { confirmAndroid = false; choice.choose(false) },
            )
        }
    }
}
