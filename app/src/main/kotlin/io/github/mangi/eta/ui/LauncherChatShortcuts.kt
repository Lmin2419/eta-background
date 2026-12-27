package io.github.mangi.eta.ui

import android.database.sqlite.SQLiteException
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import io.github.mangi.eta.R
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.LauncherConversation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update

internal object LauncherChatShortcuts {
    private const val PREFIX = "launcher.chat.recent."
    private val foreground = MutableStateFlow(0L)

    fun onForeground() = foreground.update { it + 1 }

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun observe(context: Context) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        foreground.filter { it > 0 }.flatMapLatest {
            EtaDatabase.get(context).conversationDao().recentLauncherConversations().distinctUntilChanged().catch { failure ->
                if (failure !is SQLiteException) throw failure
                AndroidAgentLogger.warn("Launcher shortcuts could not read recent conversations")
            }
        }.collect { rows ->
            try {
                publish(context, manager, rows)
            } catch (_: IllegalStateException) {
                // A locked user cannot update shortcuts. Reconcile on the next foreground event.
            }
        }
    }

    internal fun publish(context: Context, manager: ShortcutManager, rows: List<LauncherConversation>) {
        val activity = ComponentName(context, MainActivity::class.java)
        val current = manager.dynamicShortcuts.filter { it.activity == activity }
        val owned = current.filter { it.id.startsWith(PREFIX) }
        val fixedCount = manager.manifestShortcuts.count { it.activity == activity }
        val occupied = current.size - owned.size + fixedCount
        val capacity = (manager.maxShortcutCountPerActivity - occupied).coerceIn(0, 3)
        val desired = entries(context, rows, capacity)
        val ids = desired.mapTo(mutableSetOf()) { it.id }
        val obsolete = owned.map { it.id }.filterNot(ids::contains)
        if (obsolete.isNotEmpty()) manager.removeDynamicShortcuts(obsolete)
        val changed = desired.filter { next ->
            val previous = owned.firstOrNull { it.id == next.id }
            previous == null || previous.rank != next.rank || previous.shortLabel.toString() != next.shortLabel.toString()
        }
        if (changed.isNotEmpty()) manager.addDynamicShortcuts(changed)
    }

    internal fun entries(context: Context, rows: List<LauncherConversation>, capacity: Int): List<ShortcutInfo> {
        val launcher = ComponentName(context, MainActivity::class.java)
        return rows.take(capacity).mapIndexed { rank, row ->
            val title = row.title.lineSequence().map(String::trim).firstOrNull(String::isNotEmpty)
                ?: context.getString(R.string.desktop_untitled)
            val intent = Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_CONVERSATION_ID)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_CONVERSATION_ID, row.id)
            ShortcutInfo.Builder(context, PREFIX + row.id)
                .setActivity(launcher)
                .setShortLabel(title)
                .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
                .setRank(rank)
                .setIntent(intent)
                .build()
        }
    }
}
