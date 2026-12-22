package io.github.mangi.eta.ui.components

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** Preference keys stay stable when the displayed text or locale changes. */
@Composable
internal fun EtaFirstVisitTip(key: String, @StringRes message: Int) {
    val context = LocalContext.current
    var shown by remember(key) { mutableLongStateOf(0L) }
    // 提示只说这一页的事：离开时一起收走，不留在下一页上。
    DisposableEffect(key) { onDispose { if (shown != 0L) EtaToastCenter.dismiss(shown) } }
    LaunchedEffect(key) {
        val seen = context.getSharedPreferences("screen_tips", Context.MODE_PRIVATE)
        if (!seen.getBoolean(key, false)) {
            shown = EtaToastCenter.showTip(context, message)
            seen.edit().putBoolean(key, true).apply()
        }
    }
}
