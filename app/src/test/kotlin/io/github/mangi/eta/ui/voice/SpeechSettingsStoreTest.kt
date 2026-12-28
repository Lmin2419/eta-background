package io.github.mangi.eta.ui.voice

import android.os.Looper
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.testing.awaitFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SpeechSettingsStoreTest {
    /** 改完马上退出又进来：新页面要读到刚改的值，不能抢在上一页写完之前读。 */
    @Test fun reopeningRightAfterLeavingShowsTheLastChange() {
        val app = RuntimeEnvironment.getApplication()
        SettingsDataStore.init(app)
        ProviderRepository.init(app)
        fun page(use: (SpeechSettingsStore) -> Unit) {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            val store = SpeechSettingsStore(app, scope)
            assertTrue("settings never loaded", awaitFor(30_000, { store.loaded }) { shadowOf(Looper.getMainLooper()).idle() })
            use(store)
            scope.cancel()
            store.flush()
        }
        var expected = false
        repeat(40) { round ->
            page { store ->
                assertEquals("round $round", expected, store.settings.refineTranscript)
                expected = !expected
                store.edit(store.settings.copy(refineTranscript = expected))
            }
        }
    }
}
