package io.github.mangi.eta.ui.widget

import io.github.mangi.eta.agent.voice.EtaVoiceAssistActivity
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.LauncherConversation
import io.github.mangi.eta.ui.app.hub.Onboarding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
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
import io.github.mangi.eta.ui.model.toTaskVisualStatus
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.ProviderCredentialRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

internal data class WidgetTasks(val count: Int, val conversationId: String?, val title: String,
    val paused: Boolean, val currentStep: Int?, val totalSteps: Int?,
    val recent: List<LauncherConversation> = emptyList(),
    val finished: TaskVisualStatus? = null,
    val needsSetup: Boolean = false)

internal fun widgetTasks(cards: List<TaskNotificationState>): WidgetTasks {
    val active = cards.filterNot { it.completed }
    val task = active.firstOrNull { it.toTaskVisualStatus() == TaskVisualStatus.Attention && !it.conversationId.isNullOrBlank() }
        ?: active.firstOrNull { !it.conversationId.isNullOrBlank() } ?: active.firstOrNull()
        ?: cards.maxByOrNull { it.completedAtElapsedMs ?: 0L }
    val attention = task?.toTaskVisualStatus() == TaskVisualStatus.Attention
    return WidgetTasks(active.size, task?.conversationId, task?.title.orEmpty().lineSequence().first().take(80),
        task?.paused == true || attention, task?.plan?.current, task?.plan?.total,
        finished = task?.takeIf { it.completed }?.toTaskVisualStatus())
}

internal fun widgetVoiceLaunch(context: Context): Intent =
    Intent(context, EtaVoiceAssistActivity::class.java)
        .setAction(Intent.ACTION_ASSIST)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

// Limit the query at the database rather than fetching previews, archives or pinned conversations.
// recentWidgetConversations limits results to two and recentLauncherConversations sorts by pins.
private fun widgetHistory(context: Context): Flow<List<LauncherConversation>> {
    val db = EtaDatabase.get(context)
    return db.invalidationTracker.createFlow("conversations").map {
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            db.openHelper.readableDatabase.query(
                "SELECT id, substr(title, 1, 80) FROM conversations " +
                    "WHERE deleted_at IS NULL AND archived_at IS NULL ORDER BY updated_at DESC, id LIMIT 3"
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(LauncherConversation(cursor.getString(0), cursor.getString(1).orEmpty()))
                    }
                }
            }
        }
    }.distinctUntilChanged()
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

internal fun Flow<List<TaskNotificationState>>.widgetChanges() =
    map(::widgetTasks).distinctUntilChanged()

internal object ChatWidgetUpdates {
    // A Glance session may remain alive after an update. Share the projected state (not full
    // conversation or provider objects) across sizes, without per-instance DB observers.
    private val current = MutableStateFlow<Pair<WidgetTasks, WidgetStyle>?>(null)
    val snapshot: StateFlow<Pair<WidgetTasks, WidgetStyle>?> = current
    private val installationRevision = MutableStateFlow(0L)
    fun installationChanged() = installationRevision.update { it + 1 }

    fun states(context: Context) = combine(
        AgentExecutionService.taskSnapshots.widgetChanges(),
        AppearanceSettingsRepository.settingsFlow().map { widgetStyle(context, it) }.distinctUntilChanged(),
        widgetHistory(context),
        ProviderRepository.providersFlow().map { providers ->
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                Onboarding.modelReady(providers) { provider ->
                    runCatching {
                        ProviderCredentialRepository.account(provider.id, provider.authMode) != null
                    }.getOrDefault(false)
                }
            }
        }.distinctUntilChanged(),
    ) { tasks, style, recent, ready ->
        tasks.copy(recent = recent, needsSetup = !ready && tasks.count == 0 && tasks.finished == null) to style
    }.distinctUntilChanged()

    suspend fun observe(context: Context) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        installationRevision.map {
            manager.getAppWidgetIds(ComponentName(context, ChatWidgetReceiver::class.java)).isNotEmpty()
        }.distinctUntilChanged().collectLatest { installed ->
            if (!installed) {
                current.value = null
                return@collectLatest
            }
            states(context).collect {
                current.value = it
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
