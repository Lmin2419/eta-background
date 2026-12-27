package io.github.mangi.eta.core.compat

import android.os.Build
import android.webkit.WebView

internal object LegacyWebView {
    // Chromium 80 added optional chaining and nullish coalescing. A missing
    // provider is also a user-recoverable error, not a blank browser window.
    fun unavailable(): Boolean {
        if (Build.VERSION.SDK_INT >= 33) return false
        return !supports(runCatching { WebView.getCurrentWebViewPackage()?.versionName }.getOrNull())
    }

    internal fun supports(version: String?): Boolean =
        (version?.substringBefore('.')?.toIntOrNull() ?: 0) >= 80
}
