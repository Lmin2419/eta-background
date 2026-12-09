package io.github.mangi.eta.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.os.Bundle
import androidx.room.Room
import io.github.mangi.eta.agent.voice.EtaVoiceAssistActivity
import io.github.mangi.eta.data.db.ConversationEntity
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.LauncherConversation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LauncherChatShortcutsTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test fun newChatAndVoiceWorkEvenBeforeAnyConversationExists() {
        val activity = ComponentName(context, MainActivity::class.java)
        val info = context.packageManager.getActivityInfo(activity, android.content.pm.PackageManager.GET_META_DATA)
        val xml = info.loadXmlMetaData(context.packageManager, "android.app.shortcuts")!!
        val actions = mutableListOf<String>()
        xml.use {
            while (it.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (it.eventType == org.xmlpull.v1.XmlPullParser.START_TAG && it.name == "intent") {
                    val ns = "http://schemas.android.com/apk/res/android"
                    assertEquals(context.packageName, it.getAttributeValue(ns, "targetPackage"))
                    assertEquals(LauncherShortcutActivity::class.java.name, it.getAttributeValue(ns, "targetClass"))
                    actions += it.getAttributeValue(ns, "action")
                }
            }
        }
        assertEquals(listOf(MainActivity.ACTION_NEW_CHAT, Intent.ACTION_ASSIST), actions)
        fun launch(action: String): Intent {
            val controller = Robolectric.buildActivity(LauncherShortcutActivity::class.java, Intent(action)).create()
            assertTrue(controller.get().isFinishing)
            return shadowOf(context).nextStartedActivity.also { controller.destroy() }
        }
        val newChat = launch(actions[0])
        assertEquals(ComponentName(context, MainActivity::class.java), newChat.component)
        assertEquals(0, newChat.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val request = MainActivityLaunchRequests.restore(null, newChat)
        assertTrue(request.newChat)
        assertFalse(request.accept(Intent(MainActivity.ACTION_OPEN_TERMINAL)).newChat)
        val saved = Bundle().also { request.copy(newChat = false).saveTo(it) }
        assertFalse(MainActivityLaunchRequests.restore(saved, newChat).newChat)
        val voice = launch(actions[1])
        assertEquals(ComponentName(context, EtaVoiceAssistActivity::class.java), voice.component)
        assertEquals(Intent.ACTION_ASSIST, voice.action)
    }

    @Test fun launcherQuotaLeavesRoomForPrimaryActionsAndReconcilesRecentItems() {
        val manager = context.getSystemService(ShortcutManager::class.java)!!
        val launcher = ComponentName(context, MainActivity::class.java)
        shadowOf(manager).setManifestShortcuts(listOf("new_chat", "voice").map {
            ShortcutInfo.Builder(context, it).setActivity(launcher).setShortLabel(it)
                .setIntent(Intent(Intent.ACTION_VIEW)).build()
        })
        shadowOf(manager).setMaxShortcutCountPerActivity(4)
        val rows = listOf(LauncherConversation("a", "First"), LauncherConversation("b", "Second"),
            LauncherConversation("c", "Third"))
        LauncherChatShortcuts.publish(context, manager, rows)
        fun menu() = manager.dynamicShortcuts.sortedBy { it.rank }
        assertEquals(listOf("First", "Second"), menu().map { it.shortLabel.toString() })
        assertEquals("a", MainActivityLaunchRequests.restore(null, menu()[0].intent).conversationId)
        assertEquals(setOf(MainActivity.EXTRA_CONVERSATION_ID), menu()[0].intent?.extras?.keySet())
        shadowOf(manager).setMaxShortcutCountPerActivity(5)
        LauncherChatShortcuts.publish(context, manager, rows.reversed())
        assertEquals(listOf("Third", "Second", "First"), menu().map { it.shortLabel.toString() })
        LauncherChatShortcuts.publish(context, manager, listOf(rows[0].copy(title = "Renamed")))
        assertEquals(listOf("Renamed"), menu().map { it.shortLabel.toString() })
    }

    @Test fun databaseEmitsMostRecentlyUpdatedActiveChatsAndRemovesArchivedOrDeletedOnes() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, EtaDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao = db.conversationDao()
            dao.insertConversations((1..5).map { i -> ConversationEntity(id = "c$i", title = "Title $i",
                thinkingEnabled = false, createdAt = 0L, updatedAt = i.toLong()) })
            suspend fun ids() = dao.recentLauncherConversations().first().map { it.id }
            assertEquals(listOf("c5", "c4", "c3"), ids())
            dao.updatePinnedAt("c1", 1)
            assertEquals(listOf("c1", "c5", "c4"), ids())
            assertEquals(listOf("c5", "c4"), dao.recentWidgetConversations().first().map { it.id })
            dao.updatePinnedAt("c1", null)
            dao.updateArchivedAt("c5", 100)
            dao.deleteConversation("c4")
            assertEquals(listOf("c3", "c2", "c1"), ids())
        } finally {
            db.close()
        }
    }
}
