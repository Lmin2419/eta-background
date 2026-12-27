package io.github.mangi.eta.core.compat

import android.content.res.Resources
import java.util.WeakHashMap
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale
import androidx.core.content.edit

internal object AppLanguage {
    private const val KEY = "locale"
    private fun prefs(context: Context) = context.getSharedPreferences("legacy_language", Context.MODE_PRIVATE)
    fun selected(context: Context): Locale? =
        prefs(context).getString(KEY, null)?.let(Locale::forLanguageTag)

    fun store(context: Context, locale: Locale?) {
        prefs(context).edit { putString(KEY, locale?.toLanguageTag()) }
        // A service may already be attached when the next notification is requested.
        val locales = if (locale == null) Resources.getSystem().configuration.locales
            else LocaleList(locale)
        synchronized(active) {
            for (ctx in active.keys.toList()) {
                val resources = ctx.resources
                @Suppress("DEPRECATION")
                resources.updateConfiguration(Configuration(resources.configuration).apply { setLocales(locales) }, resources.displayMetrics)
            }
        }
    }

    private val active = WeakHashMap<Context, Unit>()

    fun configuration(context: Context): Configuration? =
        if (Build.VERSION.SDK_INT >= 33) null
        else selected(context)?.let { locale -> Configuration().apply { setLocale(locale) } }

    fun wrap(context: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return context
        val scoped = context.createConfigurationContext(configuration(context) ?: Configuration())
        synchronized(active) { active[scoped] = Unit }
        return scoped
    }

    fun migrate(context: Context) {
        if (Build.VERSION.SDK_INT < 33) return
        val locale = selected(context) ?: return
        val manager = context.getSystemService(LocaleManager::class.java) ?: return
        if (manager.applicationLocales.isEmpty) manager.applicationLocales = LocaleList(locale)
        prefs(context).edit { remove(KEY) }
    }
}
