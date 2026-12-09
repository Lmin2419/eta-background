package io.github.mangi.eta.ui.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.glance.appwidget.updateAll
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.agent.runtime.TaskNotificationState
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

internal data class WidgetTasks(val count: Int, val conversationId: String?, val title: String,
    val paused: Boolean, val currentStep: Int?, val totalSteps: Int?,
    val recent: List<io.github.mangi.eta.data.db.LauncherConversation> = emptyList())

internal fun widgetTasks(cards: List<TaskNotificationState>): WidgetTasks {
    val active = cards.filterNot { it.completed }
    val task = active.firstOrNull { !it.conversationId.isNullOrBlank() } ?: active.firstOrNull()
    return WidgetTasks(active.size, task?.conversationId, task?.title.orEmpty().lineSequence().first().take(80),
        task?.paused == true, task?.plan?.current, task?.plan?.total)
}

internal fun widgetLaunch(context: Context, conversationId: String? = null): Intent =
    Intent(context, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (conversationId == null) {
            action = MainActivity.ACTION_NEW_CHAT
            putExtra(MainActivity.EXTRA_COMPOSE_REPLY, true)
        } else {
            action = MainActivity.ACTION_OPEN_CONVERSATION_ID
            // PendingIntent identity must change when another task takes this spot.
            data = Uri.Builder().scheme("eta-widget").authority("conversation").appendPath(conversationId).build()
            putExtra(MainActivity.EXTRA_CONVERSATION_ID, conversationId)
        }
    }

internal object ChatWidgetUpdates {
    private val installationRevision = MutableStateFlow(0L)
    fun installationChanged() = installationRevision.update { it + 1 }

    fun states(context: Context) = combine(
        AgentExecutionService.taskSnapshots.map(::widgetTasks).distinctUntilChanged(),
        AppearanceSettingsRepository.settingsFlow().map { widgetStyle(context, it) }.distinctUntilChanged(),
        io.github.mangi.eta.data.db.EtaDatabase.get(context).conversationDao().recentWidgetConversations().distinctUntilChanged(),
    ) { tasks, style, recent -> tasks.copy(recent = recent) to style }

    suspend fun observe(context: Context) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        installationRevision.map {
            manager.getAppWidgetIds(ComponentName(context, ChatWidgetReceiver::class.java)).isNotEmpty()
        }.distinctUntilChanged().collectLatest { installed ->
            if (installed) states(context).collect {
                try {
                    ChatWidget().updateAll(context)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    AndroidAgentLogger.warn("Launcher widget refresh unavailable")
                }
            }
        }
    }
}
