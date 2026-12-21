package io.github.mangi.eta.agent.remote

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 提醒哪些会话：只提醒在手机上发过消息（或手动打开提醒）的会话，或者全部会话。 */
internal enum class DesktopReminderScope { Watched, All }

/**
 * 电脑同步在手机上的偏好，和 PANG 本机任务的通知、流光设置完全分开。
 *
 * 常驻通知默认静默、低优先级，不显示流光和流体云：电脑上的任务可能一直在跑，
 * 不应该像本机任务那样持续占据屏幕。每一项都可以在「设置 → 电脑」里打开。
 */
internal data class DesktopLinkPrefs(
    /** 手机端总开关：关闭时不连接电脑，也不保留常驻通知。 */
    val enabled: Boolean = true,
    /** 常驻通知低优先级（折叠显示，不弹出）。 */
    val ongoingLowPriority: Boolean = true,
    /** 电脑有任务运行时显示 PANG 的屏幕流光。 */
    val glow: Boolean = false,
    /** 电脑有任务运行时把常驻通知提升为流体云 / 实时活动。和 [capsule] 二选一，见 [progressSurface]。 */
    val fluidCloud: Boolean = false,
    /** 电脑有任务运行时在屏幕顶部显示 PANG 自己的悬浮胶囊（2026122105）。 */
    val capsule: Boolean = false,
    /** 电脑任务的流光样式（[io.github.mangi.eta.data.model.AppearanceGlowShape] 的存储值）；空表示跟手机任务一样。 */
    val glowShape: String? = null,
    /** 提醒通知响铃和振动；关闭时静默提醒。 */
    val reminderSound: Boolean = false,
    val remindCompleted: Boolean = true,
    val remindApproval: Boolean = true,
    val remindQuestion: Boolean = true,
    val remindError: Boolean = true,
    val reminderScope: DesktopReminderScope = DesktopReminderScope.Watched,
    /** 在手机上发过消息或手动打开提醒的会话。 */
    val watched: Set<String> = emptySet(),
    /** 手动关闭提醒的会话（优先于 [reminderScope]）。 */
    val muted: Set<String> = emptySet(),
    /**
     * 会话列表里相对默认状态切换过的分组（工作区 id，或「最近」「其他」的固定键）。
     * 默认「最近」展开、工作区收起；会话很少不显示「最近」时工作区默认展开。
     */
    val toggledGroups: Set<String> = emptySet(),
) {
    fun reminds(sessionId: String): Boolean = when {
        sessionId in muted -> false
        reminderScope == DesktopReminderScope.All -> true
        else -> sessionId in watched
    }
}

/**
 * 电脑任务的进度显示在哪（外观 › 运行提示，2026122105）：悬浮胶囊、系统实况（流体云）、只在常驻通知里。
 * 没有「自动」：电脑上的任务可能一直在跑，默认不占屏幕。
 */
internal enum class DesktopProgressSurface { CAPSULE, SYSTEM, NOTIFICATION }

internal val DesktopLinkPrefs.progressSurface: DesktopProgressSurface get() = when {
    capsule -> DesktopProgressSurface.CAPSULE
    fluidCloud -> DesktopProgressSurface.SYSTEM
    else -> DesktopProgressSurface.NOTIFICATION
}

internal fun DesktopLinkPrefs.withProgressSurface(surface: DesktopProgressSurface): DesktopLinkPrefs = when (surface) {
    DesktopProgressSurface.CAPSULE -> copy(capsule = true, fluidCloud = false)
    DesktopProgressSurface.SYSTEM -> copy(capsule = false, fluidCloud = true)
    DesktopProgressSurface.NOTIFICATION -> copy(capsule = false, fluidCloud = false)
}

internal object DesktopLinkSettings {
    private const val FILE = "desktop_link"
    private const val MAX_WATCHED = 200

    private var prefs: SharedPreferences? = null
    private val _state = MutableStateFlow(DesktopLinkPrefs())
    val state: StateFlow<DesktopLinkPrefs> = _state.asStateFlow()

    /** 读入已保存的偏好（只读一次）；返回可观察的偏好，界面可直接收集。 */
    @Synchronized
    fun init(context: Context): StateFlow<DesktopLinkPrefs> {
        if (prefs == null) {
            val store = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            prefs = store
            _state.value = read(store)
        }
        return state
    }

    fun update(transform: (DesktopLinkPrefs) -> DesktopLinkPrefs) {
        _state.update(transform)
        prefs?.let { write(it, _state.value) }
    }

    /** 手机给这个会话发过消息：之后它的完成、审批、提问都会提醒。 */
    fun markWatched(sessionId: String) {
        val current = _state.value
        if (sessionId in current.watched && sessionId !in current.muted) return
        update { it.copy(watched = (it.watched - sessionId + sessionId).toList().takeLast(MAX_WATCHED).toSet(), muted = it.muted - sessionId) }
    }

    fun setSessionReminders(sessionId: String, on: Boolean) = update {
        if (on) it.copy(watched = it.watched + sessionId, muted = it.muted - sessionId)
        else it.copy(watched = it.watched - sessionId, muted = (it.muted + sessionId).toList().takeLast(MAX_WATCHED).toSet())
    }

    fun toggleGroup(key: String) = update {
        it.copy(toggledGroups = if (key in it.toggledGroups) it.toggledGroups - key else it.toggledGroups + key)
    }

    private fun read(store: SharedPreferences): DesktopLinkPrefs {
        val defaults = DesktopLinkPrefs()
        return DesktopLinkPrefs(
            enabled = store.getBoolean("enabled", defaults.enabled),
            ongoingLowPriority = store.getBoolean("ongoing_low", defaults.ongoingLowPriority),
            glow = store.getBoolean("glow", defaults.glow),
            fluidCloud = store.getBoolean("fluid_cloud", defaults.fluidCloud),
            capsule = store.getBoolean("capsule", defaults.capsule),
            glowShape = store.getString("glow_shape", null),
            reminderSound = store.getBoolean("reminder_sound", defaults.reminderSound),
            remindCompleted = store.getBoolean("remind_completed", defaults.remindCompleted),
            remindApproval = store.getBoolean("remind_approval", defaults.remindApproval),
            remindQuestion = store.getBoolean("remind_question", defaults.remindQuestion),
            remindError = store.getBoolean("remind_error", defaults.remindError),
            reminderScope = if (store.getString("scope", null) == "all") DesktopReminderScope.All else DesktopReminderScope.Watched,
            watched = store.getStringSet("watched", null)?.toSet().orEmpty(),
            muted = store.getStringSet("muted", null)?.toSet().orEmpty(),
            toggledGroups = store.getStringSet("toggled_groups", null)?.toSet().orEmpty(),
        )
    }

    private fun write(store: SharedPreferences, value: DesktopLinkPrefs) {
        store.edit()
            .putBoolean("enabled", value.enabled)
            .putBoolean("ongoing_low", value.ongoingLowPriority)
            .putBoolean("glow", value.glow)
            .putBoolean("fluid_cloud", value.fluidCloud)
            .putBoolean("capsule", value.capsule)
            .putString("glow_shape", value.glowShape)
            .putBoolean("reminder_sound", value.reminderSound)
            .putBoolean("remind_completed", value.remindCompleted)
            .putBoolean("remind_approval", value.remindApproval)
            .putBoolean("remind_question", value.remindQuestion)
            .putBoolean("remind_error", value.remindError)
            .putString("scope", if (value.reminderScope == DesktopReminderScope.All) "all" else "watched")
            .putStringSet("watched", HashSet(value.watched))
            .putStringSet("muted", HashSet(value.muted))
            .putStringSet("toggled_groups", HashSet(value.toggledGroups))
            .apply()
    }
}
