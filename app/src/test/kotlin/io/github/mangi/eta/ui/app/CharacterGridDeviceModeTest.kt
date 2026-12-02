package io.github.mangi.eta.ui.app

import android.app.Application
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.roleplay.CharacterCardCodec
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.repository.CharacterRepository
import io.github.mangi.eta.ui.screens.characters.CharacterLibraryScreen
import io.github.mangi.eta.ui.screens.characters.characterGridColumns
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w840dp-h1000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CharacterGridDeviceModeTest {
    @Before fun init() = DeviceModeScreens.initEnvironment()

    @Test fun columnsRespectCardWidthSpacingAndTextSize() {
        assertEquals(1, characterGridColumns(331.dp, 1f))
        assertEquals(2, characterGridColumns(332.dp, 1f))
        assertEquals(3, characterGridColumns(504.dp, 1f))
        assertEquals(4, characterGridColumns(1000.dp, 1f))
        assertEquals(2, characterGridColumns(768.dp, 2f))
        assertEquals(1, characterGridColumns(379.dp, 2f))
    }

    @Test fun tabletRowsKeepEqualSlotsAtNormalAndLargeText() {
        val app = RuntimeEnvironment.getApplication()
        EtaDatabase.closeForTests()
        app.deleteDatabase("eta.db")
        CharacterRepository.initialize(app)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            val names = listOf("林舟", "南山", "风禾", "青川", "常安")
            runBlocking { names.forEach { CharacterRepository.create(CharacterCardCodec.create(it)) } }
            val store = CharacterLibraryStore(app, scope)
            store.loadLibrary()
            val start = System.nanoTime()
            while (store.characters.size != names.size) {
                check(System.nanoTime() - start < 20_000_000_000L)
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(5)
            }
            for ((suffix, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f))) {
                val shot = DeviceModeScreens.capture("role-grid-$suffix", dark, scale, deviceMode = false, act = { panel ->
                    val positions = panel.nodes().filter { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text in names }
                    }.map { it.boundsInRoot }.filter { it.height > 0f }.distinctBy { it.left to it.top }
                    val top = positions.minOf { it.top }
                    val firstRow = positions.filter { kotlin.math.abs(it.top - top) < 3f }
                    assertEquals("first row $suffix: $positions", if (scale == 1f) 4 else 2, firstRow.size)
                    if (scale == 1f) {
                        val next = positions.first { it.top > top + 3f }
                        assertEquals(firstRow.minOf { it.left }, next.left, 2f)
                    }
                }) {
                    CharacterLibraryScreen(store, onNavigate = {}, onBack = {})
                }
                assertEquals(PixelCopy.SUCCESS, shot.result)
            }
        } finally {
            scope.cancel()
            EtaDatabase.closeForTests()
        }
    }
}
