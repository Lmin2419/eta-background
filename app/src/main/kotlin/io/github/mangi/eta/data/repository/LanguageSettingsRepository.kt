package io.github.mangi.eta.data.repository

import android.os.Build
import io.github.mangi.eta.core.compat.AppLanguage
import android.app.LocaleConfig
import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import io.github.mangi.eta.R
import org.xmlpull.v1.XmlPullParser
import java.util.Locale

class LanguageSettingsRepository(context: Context) {
    private val app = context.applicationContext
    private val appLanguage = AppLanguage

    val supportedLocales: List<Locale> = (if (Build.VERSION.SDK_INT >= 33)
        LocaleConfig(app).supportedLocales else null)
        ?.let { locales -> List(locales.size()) { locales[it] } }
        ?: context.resources.getXml(R.xml.locales_config).use { xml ->
            buildList {
                while (xml.next() != XmlPullParser.END_DOCUMENT) {
                    if (xml.eventType == XmlPullParser.START_TAG && xml.name == "locale") {
                        xml.getAttributeValue("http://schemas.android.com/apk/res/android", "name")
                            ?.let { add(Locale.forLanguageTag(it)) }
                    }
                }
            }
        }

    fun selectedLocale(): Locale? = if (Build.VERSION.SDK_INT < 33) appLanguage.selected(app)
        else app.getSystemService(LocaleManager::class.java)?.applicationLocales?.takeIf { !it.isEmpty }?.get(0)

    fun selectLocale(locale: Locale?) {
        require(locale == null || locale in supportedLocales)
        if (Build.VERSION.SDK_INT < 33) return appLanguage.store(app, locale)
        val localeManager = app.getSystemService(LocaleManager::class.java) ?: return
        val locales = if (locale == null) LocaleList.getEmptyLocaleList() else LocaleList(locale)
        // 系统统一保存应用语言并分发配置变更，避免与系统设置形成两份偏好。
        if (localeManager.applicationLocales != locales) {
            localeManager.applicationLocales = locales
        }
    }
}
