package io.github.mangi.eta.ui.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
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
import io.github.mangi.eta.agent.roleplay.CharacterCardPng
import io.github.mangi.eta.agent.roleplay.CharacterQr
import io.github.mangi.eta.agent.roleplay.CharacterShareLink
import io.github.mangi.eta.agent.roleplay.CharacterCardCodec
import io.github.mangi.eta.agent.roleplay.CharacterCardFormat
import io.github.mangi.eta.data.db.TestDatabaseRule
import io.github.mangi.eta.data.repository.CharacterRepository
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.screens.characters.CharacterImportDialog
import io.github.mangi.eta.ui.screens.characters.CharacterDetailScreen
import io.github.mangi.eta.ui.screens.characters.characterTextBlock
import io.github.mangi.eta.ui.screens.characters.CharacterQrPreference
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
import org.junit.Rule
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
    @get:Rule val isolatedDatabase = TestDatabaseRule()
    private val app = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store = CharacterLibraryStore(app, scope)
    private val source get() = File(app.cacheDir, "picked-card")
    private val json = """{"name":"林舟","creator":"南山","description":"一位喜欢记录城市声音的旅行者。","group_only_greetings":["大家好。"]}"""

    @Before fun setUp() {
        DeviceModeScreens.initEnvironment()
        CharacterRepository.initialize(app)
    }

    @After fun tearDown() {
        scope.cancel()
    }

    private fun waitUntil(target: String = "character library", condition: () -> Boolean) {
        val start = System.nanoTime()
        while (!condition()) {
            check(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(20)) { "Timed out waiting for $target" }
            // Progress delayed Compose callbacks as well as work already on the main queue.
            // IO still runs on real workers. Keep the original deadline and yield to them.
            shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            Thread.yield()
        }
    }

    private fun pick(bytes: ByteArray) {
        source.writeBytes(bytes)
        store.previewImport(Uri.fromFile(source))
        waitUntil { !store.readingImport }
    }

    private fun Bitmap.encoded(format: Bitmap.CompressFormat): ByteArray =
        ByteArrayOutputStream().use { output ->
            check(compress(format, 95, output))
            output.toByteArray()
        }

    private fun Stage3TestPanel.clickWhenEnabled(resource: Int, pane: String? = null) {
        val label = app.getString(resource)
        waitUntil(label) {
            advance(2)
            val target = nodes().filter { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                    label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            }.mapNotNull { node ->
                generateSequence(node) { it.parent }.firstOrNull { SemanticsActions.OnClick in it.config }
            }.firstOrNull { action -> SemanticsProperties.Disabled !in action.config &&
                (pane == null || generateSequence(action) { it.parent }.any { it.config.getOrNull(SemanticsProperties.PaneTitle) == pane })
            }
            if (target != null) click(target)
            target != null
        }
    }

    // Each Robolectric test has a different data directory. Run the manifest provider's attach
    // lifecycle for that directory, as Android does when it starts a new process.
    private fun attachShareProvider() {
        val authority = "${app.packageName}.fileprovider"
        val info = checkNotNull(app.packageManager.resolveContentProvider(authority, android.content.pm.PackageManager.GET_META_DATA))
        val provider = io.github.mangi.eta.agent.imagegen.EtaFileProvider()
        provider.attachInfo(app, info)
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(authority, provider)
    }

    @Test fun qrShareImageCanBePreviewedThenConfirmedFromTheFilePicker() {
        attachShareProvider()
        val card = CharacterCardCodec.decodeJson(json)
        val shot = DeviceModeScreens.capture("role-qr-share", deviceMode = false, act = { panel ->
            panel.clickWhenEnabled(R.string.role_qr_title)
            val description = app.getString(R.string.role_qr_image, card.name)
            waitUntil {
                panel.advance(2)
                panel.nodes().any { description in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            }
            panel.clickWhenEnabled(R.string.role_qr_send)
            var chooser: Intent? = null
            waitUntil {
                panel.advance(2)
                chooser = shadowOf(app).nextStartedActivity
                chooser != null
            }
            val intent = checkNotNull(chooser)
            assertEquals(Intent.ACTION_CHOOSER, intent.action)
            val send = checkNotNull(intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java))
            assertEquals(Intent.ACTION_SEND, send.action)
            assertEquals("image/png", send.type)
            val uri = checkNotNull(send.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
            assertEquals("content", uri.scheme)
            assertEquals(uri, send.clipData?.getItemAt(0)?.uri)
            assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals(0, send.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            store.previewImport(uri)
            waitUntil { !store.readingImport }
            val reviewed = checkNotNull(store.importPreview)
            assertEquals(card.description, reviewed.card.description)
            assertNull(reviewed.originalPng)
            assertTrue(runBlocking { CharacterRepository.list() }.isEmpty())
            store.confirmImport(reviewed)
            waitUntil { store.importedCharacterId != null }
            assertEquals(card.name, runBlocking { CharacterRepository.list().single() }.card.name)
        }) { CharacterQrPreference(card, true) { fail("Unexpected file fallback") } }
        assertEquals(PixelCopy.SUCCESS, shot.result)
    }

    // Sharing a link launches a chooser. Keep it out of the file-export case's Activity.
    @Test fun qrCapacityOffersAFullLinkOrAFileAtLargeFont() = verifyQrCapacity(3000)

    @Test fun oversizedQrExportsAFileAtLargeFont() = verifyQrCapacity(14000)

    private fun verifyQrCapacity(length: Int) {
        val card = CharacterCardCodec.create("云").withEdits(description = "a".repeat(length))
        var exports = 0
        val shot = DeviceModeScreens.capture("role-qr-fallback-$length", fontScale = 2f, deviceMode = false, act = { panel ->
            panel.clickWhenEnabled(R.string.role_qr_title)
            if (length == 3000) {
                // 200% 字号加长按钮文字时，面板标题改到按钮下面一行，不被挤成单字。
                val title = app.getString(R.string.role_qr_title)
                var heading: androidx.compose.ui.semantics.SemanticsNode? = null
                waitUntil {
                    panel.advance(2)
                    heading = panel.nodes().firstOrNull { node -> SemanticsProperties.Heading in node.config &&
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == title } }
                    // 面板第一帧还没量好宽度，等标题排好再量。
                    (heading?.boundsInRoot?.width ?: 0f) > 0f
                }
                val root = generateSequence(heading!!) { it.parent }.last().boundsInRoot.width
                assertTrue("sheet title squeezed to ${heading!!.boundsInRoot.width} of $root",
                    heading!!.boundsInRoot.width >= root * 0.3f)
                panel.clickWhenEnabled(R.string.role_link_share)
                val chooser = checkNotNull(shadowOf(app).nextStartedActivity)
                val send = checkNotNull(chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java))
                assertEquals(card.description, CharacterShareLink.decode(checkNotNull(send.getStringExtra(Intent.EXTRA_TEXT))).description)
                assertEquals(0, exports)
            } else {
                panel.clickWhenEnabled(R.string.character_action_export_json)
                assertEquals(1, exports)
            }
        }) { CharacterQrPreference(card, true) { exports++ } }
        assertEquals(PixelCopy.SUCCESS, shot.result)
        shot.bitmap.recycle()
    }

    @Test fun originalRoleImagesRoundTripAcrossDensePatternsInPngAndJpeg() {
        for (name in listOf("山雀", "短屏测试", "城市向导", "旅行者", "图书管理员", "小林", "云", "小蓝")) {
            for ((index, description) in listOf("测试角色在南站记录迁徙。", "观察街区鸟类。".repeat(13)).withIndex()) {
                val card = CharacterCardCodec.create(name).withEdits(description = description, creator = if (index == 0) "" else "林")
                val link = checkNotNull(CharacterShareLink.encode(card))
                val bitmap = checkNotNull(CharacterQr.render(link))
                for (format in listOf(Bitmap.CompressFormat.PNG, Bitmap.CompressFormat.JPEG)) {
                    assertEquals("$name $index $format", link, CharacterQr.read(bitmap.encoded(format)))
                }
            }
        }
    }

    @Test fun displayedRoleCodeCanBeImportedFromACompleteScreenshot() {
        val card = CharacterCardCodec.create("山雀").withEdits(description = "测试角色在南站记录迁徙。")
        val shot = DeviceModeScreens.capture("role-qr-complete-screen", deviceMode = false, act = { panel ->
            panel.clickWhenEnabled(R.string.role_qr_title)
            val label = app.getString(R.string.role_qr_image, card.name)
            waitUntil {
                panel.advance(2)
                panel.nodes().any { label in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            }
        }) { CharacterQrPreference(card, true) {} }
        assertEquals(PixelCopy.SUCCESS, shot.result)
        pick(shot.bitmap.encoded(Bitmap.CompressFormat.PNG))
        assertEquals(card.name, checkNotNull(store.importPreview).card.name)
    }

    @Test fun screenshotsFromEarlierVersionsImportWithoutCropping() {
        for ((file, name) in listOf("legacy-role-screen.png" to "山雀", "large-font-role-screen.png" to "城市向导")) {
            val bytes = checkNotNull(javaClass.getResourceAsStream("/role-qr/$file")).use { it.readBytes() }
            pick(bytes)
            val reviewed = checkNotNull(store.importPreview)
            assertEquals(name, reviewed.card.name)
            assertNull(reviewed.originalPng)
            store.discardImport()
        }
        assertTrue(runBlocking { CharacterRepository.list() }.isEmpty())
    }

    @Test fun jpegScreenshotAndPngMetadataAreDistinguishedFromUnrelatedImages() {
        val card = CharacterCardCodec.decodeJson(json)
        val link = checkNotNull(CharacterShareLink.encode(card))
        val qr = checkNotNull(CharacterQr.render(link))
        val screenshot = Bitmap.createBitmap(2304, 2048, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(screenshot)
        canvas.drawColor(Color.WHITE)
        pick(screenshot.encoded(Bitmap.CompressFormat.JPEG))
        assertNull(store.importPreview)
        assertEquals(app.getString(R.string.role_qr_missing), store.notice)
        canvas.drawBitmap(qr, null, Rect(344, 224, 1944, 1824), null)
        pick(screenshot.encoded(Bitmap.CompressFormat.JPEG))
        assertEquals(card.creator, checkNotNull(store.importPreview).card.creator)
        val embedded = CharacterCardPng.write(qr.encoded(Bitmap.CompressFormat.PNG), CharacterCardCodec.create("文件角色"))
        pick(embedded)
        assertEquals("文件角色", checkNotNull(store.importPreview).card.name)
        assertArrayEquals(embedded, checkNotNull(store.importPreview).originalPng)
        pick(checkNotNull(CharacterQr.render("https://example.invalid")).encoded(Bitmap.CompressFormat.PNG))
        assertNull(store.importPreview)
        assertEquals(app.getString(R.string.role_qr_foreign), store.notice)
        pick(qr.encoded(Bitmap.CompressFormat.PNG))
        assertEquals(card.name, checkNotNull(store.importPreview).card.name)
    }

    @Test fun importedCardsStartWithTheirOwnDefaultGreeting() {
        val data = """{"name":"乙","first_mes":"默认","alternate_greetings":["第二条"]}"""
        for (useLink in listOf(false, true)) {
            store.greetingIndex = 1
            if (useLink) store.previewLink(checkNotNull(CharacterShareLink.encode(CharacterCardCodec.decodeJson(data))))
            else pick(data.toByteArray())
            waitUntil { !store.readingImport }
            store.confirmImport(checkNotNull(store.importPreview))
            waitUntil { store.importedCharacterId != null && !store.busy }
            val id = checkNotNull(store.importedCharacterId)
            store.loadDetail(id)
            waitUntil { !store.busy }
            for ((index, expected) in listOf("默认", "第二条").withIndex()) {
                if (index == 1) store.greetingIndex = index
                var greeting: String? = null
                store.startConversation(id) { _, text -> greeting = text }
                waitUntil { greeting != null }
                assertEquals(expected, greeting)
            }
        }
    }

    @Test fun maximumLengthLinkSurvivesPastingWithWhitespace() {
        val data = """{"name":"乙"}"""
        val padded = data + " ".repeat(12 * 1024 - data.toByteArray().size)
        val prefix = "etax://character/v1#"
        val link = prefix + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(padded.toByteArray())
        assertEquals(CharacterShareLink.MAX_LENGTH, link.length)
        store.editLinkDraft("  $link  ")
        assertEquals(link, store.linkDraft)
        store.previewLink(checkNotNull(store.linkDraft))
        waitUntil { !store.readingImport }
        assertEquals("乙", checkNotNull(store.importPreview).card.name)
        store.editLinkDraft(" $link!! ")
        assertTrue(checkNotNull(store.linkDraft).length > CharacterShareLink.MAX_LENGTH)
        store.previewLink(prefix + "x x")
        waitUntil { !store.readingImport }
        assertNull(store.importPreview)
        assertNotNull(store.linkError)
    }

    @Test fun oversizedTextLinkOffersExportAndKeepsTheProfileOnCancel() {
        val card = CharacterCardCodec.create("长卡").withEdits(description = "山".repeat(4200))
        var exports = 0
        DeviceModeScreens.capture("role-link-export-fallback", deviceMode = false, act = { panel ->
            panel.clickWhenEnabled(R.string.role_link_share)
            panel.clickWhenEnabled(R.string.action_close)
            assertEquals(0, exports)
            panel.clickWhenEnabled(R.string.role_link_share)
            panel.clickWhenEnabled(R.string.character_action_export_json)
            assertEquals(1, exports)
        }) { CharacterSharePreference(card, true) { exports++ } }
    }

    @Test fun anotherShareKeepsTheEarlierQrAttachmentReadable() {
        attachShareProvider()
        val readIntent = { name: String ->
            val card = CharacterCardCodec.create(name)
            val qr = checkNotNull(CharacterQr.render(checkNotNull(CharacterShareLink.encode(card))))
            val file = io.github.mangi.eta.ui.screens.characters.writeCharacterQr(app, qr)
            val intent = io.github.mangi.eta.ui.screens.characters.characterQrShareIntent(app, file)
            checkNotNull(intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        }
        val first = readIntent("一")
        val second = readIntent("二")
        assertNotEquals(first, second)
        for ((uri, name) in listOf(first to "一", second to "二")) {
            val prepared = app.contentResolver.openInputStream(uri)!!.use(CharacterRepository::prepareImport)
            assertEquals(name, prepared.card.name)
        }
    }

    @Test fun fullImportDescriptionCanBeReadAndClosedBeforeDeciding() {
        val description = "甲".repeat(2047) + "🙂" + "文字 ".repeat(900) + "末尾凭据"
        val blocks = (0..description.lastIndex / 2048).map { characterTextBlock(description, it) }
        assertEquals(description, blocks.joinToString(""))
        assertTrue(blocks.none { it.first().isLowSurrogate() || it.last().isHighSurrogate() })
        val card = CharacterCardCodec.create("长文角色").withEdits(description = description)
        pick(CharacterCardCodec.encodeJson(card).toByteArray())
        val preview = checkNotNull(store.importPreview)
        val shot = DeviceModeScreens.capture("role-read-full-before-import", fontScale = 2f, deviceMode = false, act = { panel ->
            panel.clickWhenEnabled(R.string.character_greeting_read_full)
            panel.advance(20)
            val reader = panel.nodes().single { SemanticsActions.ScrollToIndex in it.config }
            assertTrue(reader.config[SemanticsActions.ScrollToIndex].action!!.invoke(blocks.lastIndex))
            panel.advance(25)
            assertTrue(panel.nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.endsWith("末尾凭据") }
            })
            panel.clickWhenEnabled(R.string.action_back, app.getString(R.string.character_section_description))
            panel.advance(15)
            assertTrue(panel.nodes().any { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                .any { it.text == app.getString(R.string.card_import_preview) } })
            assertTrue(runBlocking { CharacterRepository.list() }.isEmpty())
            panel.clickWhenEnabled(R.string.action_cancel)
            assertNull(store.importPreview)
        }) { CharacterImportDialog(preview, false, false, store::discardImport, { fail("Read should not import") }) }
        assertEquals(PixelCopy.SUCCESS, shot.result)
    }

    @Test fun detailReaderRestoresTheCurrentRoleField() {
        val description = "需要保留的描述" + "一段文字".repeat(120)
        val card = CharacterCardCodec.create("角色").withEdits(description = description)
        val id = runBlocking { CharacterRepository.create(card) }.id
        store.loadDetail(id)
        waitUntil { !store.busy }
        val visible = mutableStateOf(true)
        DeviceModeScreens.capture("role-detail-restored-reader", deviceMode = false, act = { panel ->
            panel.click(panel.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == description } })
            fun readerOpen() = panel.nodes().count { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == description } } > 1
            waitUntil { panel.advance(1); readerOpen() }
            visible.value = false
            panel.advance(12)
            assertFalse(readerOpen())
            visible.value = true
            panel.advance(25)
            assertTrue(readerOpen())
            panel.clickWhenEnabled(R.string.action_back, app.getString(R.string.character_section_description))
            panel.advance(15)
            assertFalse(readerOpen())
        }) {
            val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
            if (visible.value) holder.SaveableStateProvider(id) {
                CharacterDetailScreen(id, store, onBack = {}, onNavigate = {}, onStart = { _, _ -> })
            }
        }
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
            old.click(old.nodes().first { app.getString(R.string.eta_more) in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
            old.advance(25)
            old.click(old.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == title } })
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
        }) { CharacterSharePreference(card, true) {} }
    }

    @Test fun linkEntryCanBeOpenedInLightDarkAndLargeText() {
        for ((suffix, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f))) {
            val title = app.getString(R.string.role_link_import)
            val shot = DeviceModeScreens.capture("role-link-$suffix", dark, scale, deviceMode = false, act = { panel ->
                panel.click(panel.nodes().first { app.getString(R.string.eta_more) in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
            panel.advance(25)
            panel.click(panel.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == title } })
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
