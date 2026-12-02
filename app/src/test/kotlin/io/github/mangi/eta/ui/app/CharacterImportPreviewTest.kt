package io.github.mangi.eta.ui.app

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.ViewModelProvider
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.robolectric.Robolectric
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.roleplay.CharacterShareLink
import io.github.mangi.eta.agent.roleplay.CharacterCardCodec
import io.github.mangi.eta.agent.roleplay.CharacterCardFormat
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.repository.CharacterRepository
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.screens.characters.CharacterSharePreference
import io.github.mangi.eta.ui.screens.characters.CharacterLibraryScreen
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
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
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CharacterImportPreviewTest {
    private val app = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store = CharacterLibraryStore(app, scope)
    private val source get() = File(app.cacheDir, "picked-card")
    private val json = """{"name":"林舟","creator":"南山","description":"一位喜欢记录城市声音的旅行者。","group_only_greetings":["大家好。"]}"""

    @Before fun setUp() {
        DeviceModeScreens.initEnvironment()
        EtaDatabase.closeForTests()
        app.deleteDatabase("eta.db")
        CharacterRepository.initialize(app)
    }

    @After fun tearDown() {
        scope.cancel()
        EtaDatabase.closeForTests()
    }

    private fun waitUntil(condition: () -> Boolean) {
        val start = System.nanoTime()
        while (!condition()) {
            check(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(20)) { "Timed out waiting for character library" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    private fun pick(bytes: ByteArray) {
        source.writeBytes(bytes)
        store.previewImport(Uri.fromFile(source))
        waitUntil { !store.readingImport }
    }

    @Test fun pastedLinksRequireReviewAndConfirmation() {
        val link = checkNotNull(CharacterShareLink.encode(CharacterCardCodec.decodeJson(json)))
        store.previewLink(link)
        waitUntil { !store.readingImport }
        assertEquals("南山", checkNotNull(store.importPreview).card.creator)
        store.discardImport()
        assertTrue(runBlocking { CharacterRepository.list() }.isEmpty())
        val incomplete = link.dropLast(link.length / 3)
        store.editLinkDraft(incomplete)
        store.previewLink(incomplete)
        waitUntil { !store.readingImport }
        assertNull(store.importPreview)
        assertNotNull(store.linkError)
        assertNull(store.notice)
        assertEquals(incomplete, store.linkDraft)
        store.editLinkDraft(checkNotNull(store.linkDraft) + link.removePrefix(incomplete))
        assertNull(store.linkError)
        store.previewLink(link)
        waitUntil { !store.readingImport }
        store.confirmImport(checkNotNull(store.importPreview))
        waitUntil { store.importedCharacterId != null }
        assertEquals("林舟", runBlocking { CharacterRepository.list().single() }.card.name)
    }

    @Test fun reCreatingActivityKeepsDraftAndLeavingLibraryDropsIt() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val visible = mutableStateOf(true)
        val draft = "etax://character/v1#unfinished"
        fun storeOf(activity: ComponentActivity) = ViewModelProvider(activity)[CharacterLibraryViewModel::class.java].store
        fun panelOf(activity: ComponentActivity): Stage3TestPanel {
            val library = storeOf(activity)
            return Stage3TestPanel(activity, blur = false) {
                if (visible.value) CharacterLibraryScreen(library, onNavigate = {}, onBack = {})
            }.also { it.advance(40) }
        }
        val old = panelOf(host.get())
        var restored: Stage3TestPanel? = null
        try {
            val title = app.getString(R.string.role_link_import)
            old.click(old.nodes().first { title in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
            old.advance(30)
            val editor = old.nodes().last { it.config.contains(SemanticsActions.SetText) }
            assertTrue(editor.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(draft)))
            old.advance(4)
            val retained = storeOf(host.get())
            assertEquals(draft, retained.linkDraft)
            host.recreate()
            assertSame(retained, storeOf(host.get()))
            val current = panelOf(host.get())
            restored = current
            assertTrue(current.nodes().any { it.config.getOrNull(SemanticsProperties.EditableText)?.text == draft })
            visible.value = false
            current.advance(12)
            assertNull(retained.linkDraft)
            visible.value = true
            current.advance(15)
            assertTrue(current.nodes().none { it.config.getOrNull(SemanticsProperties.EditableText)?.text == draft })
        } finally {
            restored?.close()
            old.close()
            host.pause().stop().destroy()
        }
    }

    @Test fun shareActionOpensAndroidChooserWithReviewedTextCard() {
        val card = CharacterCardCodec.decodeJson(json)
        DeviceModeScreens.capture("role-link-share", deviceMode = false, act = { panel ->
            val title = app.getString(R.string.role_link_share)
            val node = panel.nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == title } }
            panel.click(node)
            var chooser: Intent? = null
            waitUntil {
                chooser = shadowOf(app).nextStartedActivity
                chooser != null
            }
            val intent = checkNotNull(chooser)
            assertEquals(Intent.ACTION_CHOOSER, intent.action)
            val send = checkNotNull(intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java))
            assertEquals(Intent.ACTION_SEND, send.action)
            assertEquals("text/plain", send.type)
            val link = checkNotNull(send.getStringExtra(Intent.EXTRA_TEXT))
            assertEquals(card.description, CharacterShareLink.decode(link).description)
        }) { CharacterSharePreference(card, true) }
    }

    @Test fun linkEntryCanBeOpenedInLightDarkAndLargeText() {
        for ((suffix, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f))) {
            val title = app.getString(R.string.role_link_import)
            val shot = DeviceModeScreens.capture("role-link-$suffix", dark, scale, deviceMode = false, act = { panel ->
                panel.click(panel.nodes().first { title in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
                panel.advance(35)
                val text = panel.nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
                assertTrue(title in text)
                assertTrue(app.getString(R.string.role_link_preview) in text)
            }) { CharacterLibraryScreen(store, onNavigate = {}, onBack = {}) }
            assertEquals(PixelCopy.SUCCESS, shot.result)
        }
    }

    @Test fun cancelAndInvalidReplacementLeaveLibraryEmpty() {
        pick(json.toByteArray())
        val first = checkNotNull(store.importPreview)
        store.discardImport()
        store.confirmImport(first)
        waitUntil { !store.busy }
        assertNull(store.importPreview)
        pick(json.toByteArray())
        val second = checkNotNull(store.importPreview)
        pick("invalid".toByteArray())
        assertNull(store.importPreview)
        assertNotNull(store.notice)
        store.confirmImport(second)
        waitUntil { !store.busy }
        assertNull(store.importedCharacterId)
        assertTrue(runBlocking { CharacterRepository.list() }.isEmpty())
    }

    @Test fun pngConfirmationUsesReviewedBytesOnceAndKeepsSameNamedCard() {
        val existing = runBlocking { CharacterRepository.create(CharacterCardCodec.create("林舟")) }
        val png = ByteArrayOutputStream().also {
            runBlocking { CharacterRepository.export(existing.id, CharacterCardFormat.PNG, it) }
        }.toByteArray()
        pick(png)
        val reviewed = checkNotNull(store.importPreview)
        assertEquals(CharacterCardFormat.PNG, reviewed.format)
        assertEquals(listOf(existing.id), runBlocking { CharacterRepository.list() }.map { it.id })
        assertFalse(File(app.filesDir, "roleplay").walk().any { it.isFile })
        source.writeText("""{"name":"另一个角色"}""")
        store.confirmImport(reviewed)
        store.confirmImport(reviewed)
        waitUntil { store.importedCharacterId != null && !store.busy }
        val saved = checkNotNull(runBlocking { CharacterRepository.get(checkNotNull(store.importedCharacterId)) })
        assertNotEquals(existing.id, saved.id)
        assertEquals("林舟", saved.card.name)
        assertArrayEquals(png, CharacterRepository.avatarBytes(saved.avatarPath))
        assertEquals(2, runBlocking { CharacterRepository.list() }.size)
    }

    @Test fun dialogCancelThenImportOpensOnlyTheConfirmedCharacter() {
        val routes = mutableListOf<AppRoute>()
        pick(json.toByteArray())
        DeviceModeScreens.capture("card-import-confirmed", deviceMode = false, act = { panel ->
            fun clickLabel(label: String) {
                val node = panel.nodes().first { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
                }
                panel.click(node)
            }
            clickLabel(app.getString(R.string.action_cancel))
            panel.advance(30)
            assertNull(store.importPreview)
            assertTrue(routes.isEmpty())
            assertTrue(runBlocking { CharacterRepository.list() }.isEmpty())
            pick(json.toByteArray())
            panel.advance(45)
            source.writeText("""{"name":"改名后"}""")
            clickLabel(app.getString(R.string.action_import))
            waitUntil { !store.busy }
            panel.advance(30)
            val profile = runBlocking { CharacterRepository.list().single() }
            assertEquals("林舟", profile.card.name)
            assertEquals(listOf(AppRoute.CharacterDetail(profile.id)), routes)
            assertNull(store.importedCharacterId)
        }) {
            CharacterLibraryScreen(store, onNavigate = { routes.add(it) }, onBack = {})
        }
    }

    @Test fun libraryShowsReviewedFileWithAccessibleActions() {
        for ((suffix, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f))) {
            pick(json.toByteArray())
            val shot = DeviceModeScreens.capture("card-import-$suffix", dark, scale, deviceMode = false, act = { panel ->
                val labels = panel.nodes().flatMap { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text to node.boundsInRoot }
                }
                for (text in listOf(app.getString(R.string.card_import_preview), "林舟", app.getString(R.string.action_cancel), app.getString(R.string.action_import))) {
                    assertTrue("Missing visible $text in $suffix", labels.any { (label, bounds) -> label == text && bounds.height > 0f })
                }
                assertTrue(labels.any { (label, _) -> "JSON" in label && "南山" in label })
            }) {
                CharacterLibraryScreen(store, onNavigate = {}, onBack = {})
            }
            assertEquals(PixelCopy.SUCCESS, shot.result)
            assertTrue(shot.ink > 300)
        }
    }
}
