package io.github.mangi.eta.ui.components

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext

/** Preference keys stay stable when the displayed text or locale changes. */
@Composable
internal fun EtaFirstVisitTip(key: String, @StringRes message: Int) {
    val context = LocalContext.current
    LaunchedEffect(key) {
        val seen = context.getSharedPreferences("screen_tips", Context.MODE_PRIVATE)
        if (!seen.getBoolean(key, false)) {
            EtaToastCenter.show(context, message, android.widget.Toast.LENGTH_LONG)
            seen.edit().putBoolean(key, true).apply()
        }
    }
}
