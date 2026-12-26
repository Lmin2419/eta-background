package io.github.mangi.eta.core.compat

import android.app.Application
import android.view.KeyEvent
import android.view.View
import io.github.mangi.eta.data.repository.LanguageSettingsRepository
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class)
class PlatformWindow42Test {
    private val app = RuntimeEnvironment.getApplication()

    @Test fun languagesAreAvailableWithoutFrameworkLocaleManager() {
        val repository = LanguageSettingsRepository(app)
        assertEquals(setOf("en", "zh-Hans", "zh-Hant"), repository.supportedLocales.map { it.toLanguageTag() }.toSet())
        try {
            for (language in repository.supportedLocales) {
                repository.selectLocale(language)
                assertEquals(language, LanguageSettingsRepository(app).selectedLocale())
                assertEquals(language, AppLanguage.wrap(app).resources.configuration.locales[0])
            }
        } finally { repository.selectLocale(null) }
        assertNull(repository.selectedLocale())
    }

    @Test fun handledOnBackUpAndRemovedOnClose() {
        val target = View(app)
        var events = 0
        val close = requireNotNull(target.installOverlayBack { events++ })
        fun back(action: Int) = target.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_BACK))
        assertTrue(back(KeyEvent.ACTION_DOWN))
        assertEquals(0, events)
        assertTrue(back(KeyEvent.ACTION_UP))
        assertEquals(1, events)
        close.close()
        back(KeyEvent.ACTION_DOWN)
        back(KeyEvent.ACTION_UP)
        assertEquals(1, events)
    }

    @Test fun missingWebProviderAndOldVersionsFailWithAnExplicitBoundary() {
        assertFalse(LegacyWebView.supports(null))
        assertFalse(LegacyWebView.supports("79.0"))
        assertTrue(LegacyWebView.supports("80.0.0"))
        assertTrue(LegacyWebView.supports("130.0.6478.1"))
    }
}
