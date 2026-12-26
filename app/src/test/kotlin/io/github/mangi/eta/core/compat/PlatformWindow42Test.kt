package io.github.mangi.eta.core.compat

import android.app.Application
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import io.github.mangi.eta.data.repository.LanguageSettingsRepository
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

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

    @Test fun overlayBackFollowsFocusIntoComposeContent() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        try {
            val overlay = ComposeView(host.get()).apply {
                setContent { Box(Modifier.fillMaxSize().focusable()) }
            }
            host.get().setContentView(overlay)
            overlay.measure(View.MeasureSpec.EXACTLY or 400, View.MeasureSpec.EXACTLY or 400)
            overlay.layout(0, 0, 400, 400)
            var events = 0
            val registration = requireNotNull(overlay.installOverlayBack { events++ })
            assertTrue(overlay.requestFocus())
            assertNotSame(overlay, overlay.findFocus())
            // API 30 的 ViewRootImpl 在焦点路径未处理按键时，转交给窗口的未处理按键监听。
            fun back(action: Int, flags: Int = 0) {
                val event = KeyEvent.changeFlags(KeyEvent(action, KeyEvent.KEYCODE_BACK), flags)
                if (!overlay.dispatchKeyEvent(event)) {
                    ReflectionHelpers.callInstanceMethod<View?>(
                        overlay, "dispatchUnhandledKeyEvent", ReflectionHelpers.ClassParameter.from(KeyEvent::class.java, event),
                    )
                }
            }
            back(KeyEvent.ACTION_DOWN)
            back(KeyEvent.ACTION_UP, KeyEvent.FLAG_CANCELED)
            assertEquals(0, events)
            back(KeyEvent.ACTION_DOWN)
            assertEquals(0, events)
            back(KeyEvent.ACTION_UP)
            assertEquals(1, events)
            registration.close()
            back(KeyEvent.ACTION_DOWN)
            back(KeyEvent.ACTION_UP)
            assertEquals(1, events)
        } finally { host.pause().stop().destroy() }
    }

    @Test fun missingWebProviderAndOldVersionsFailWithAnExplicitBoundary() {
        assertFalse(LegacyWebView.supports(null))
        assertFalse(LegacyWebView.supports("79.0"))
        assertTrue(LegacyWebView.supports("80.0.0"))
        assertTrue(LegacyWebView.supports("130.0.6478.1"))
    }
}
