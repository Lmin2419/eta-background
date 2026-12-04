package io.github.mangi.eta.ui.app.hub

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp

/**
 * 16 号方案：主页（「没有打开对话」时的首页）上的标签。对话页、设置等仍是整页路由。
 * 17.0 起底部导航可以自定义：「对话」「我」固定，中间两格从 [HubBar.choices] 里选。
 */
internal enum class HubTab { Chat, Tasks, Desktop, Scheduled, Terminal, Characters, Skills, Memory, Images, Me }

/**
 * 17.0 底部导航：左「对话」、右「我」固定，中间两格可换，null 表示这一格不显示（底部 2–4 格）。
 * 用户没改过时按是否配对过电脑给默认值；改过就按存的来（存在 SharedPreferences「eta_hub」的 [PREF_KEY]）。
 */
internal object HubBar {
    const val PREF_KEY = "bar_slots"

    /** 中间两格能放的页面（浏览器是单独的窗口，放不进底部）。 */
    val choices = listOf(HubTab.Tasks, HubTab.Desktop, HubTab.Scheduled, HubTab.Terminal,
        HubTab.Characters, HubTab.Skills, HubTab.Memory, HubTab.Images)

    /**
     * 默认只放（配对过电脑才有的）电脑。「任务」从 2026120401 起不再默认占底栏：里面的常用、已完成平时用得少，
     * 放在「我」里；正在跑的任务有胶囊和通知，不靠底栏找。
     */
    fun defaults(desktopPaired: Boolean): List<HubTab?> = listOf(if (desktopPaired) HubTab.Desktop else null, null)

    /** 只做一次的迁移标记（见 [dropTasksOnce]）。 */
    const val TASKS_MOVED_KEY = "bar_tasks_moved_2026120401"

    /**
     * 2026120401：以前存下来的底栏里有「任务」的，一次性拿掉；拿掉后两格都空就返回 null（回到默认）。
     * 只在升级后第一次打开时做，之后用户自己再把「任务」加回底栏就照存的来。
     */
    fun dropTasksOnce(stored: String?): String? {
        val parts = stored?.split(',')?.takeIf { it.size == 2 && HubTab.Tasks.name in it } ?: return stored
        val moved = parts.map { if (it == HubTab.Tasks.name) "-" else it }
        return if (moved.all { it == "-" }) null else moved.joinToString(",")
    }

    /** 读存的值；没存过或坏了用默认值。两格一样时只留第一格。 */
    fun decode(stored: String?, desktopPaired: Boolean): List<HubTab?> {
        val parts = stored?.split(',') ?: return defaults(desktopPaired)
        if (parts.size != 2) return defaults(desktopPaired)
        val slots = parts.map { part -> choices.firstOrNull { it.name == part } }
        return if (slots[0] != null && slots[0] == slots[1]) listOf(slots[0], null) else slots
    }

    fun encode(slots: List<HubTab?>): String = slots.joinToString(",") { it?.name ?: "-" }

    /** 底部从左到右的标签。 */
    fun tabs(slots: List<HubTab?>): List<HubTab> = listOf(HubTab.Chat) + slots.filterNotNull().distinct() + HubTab.Me

    /** 把 [choice] 放到第 [index] 格（0 或 1）；另一格已经是它时两格互换，同一项不会出现两次。 */
    fun pick(slots: List<HubTab?>, index: Int, choice: HubTab?): List<HubTab?> {
        val out = slots.toMutableList()
        val other = 1 - index
        if (choice != null && out[other] == choice) out[other] = out[index]
        out[index] = choice
        return out
    }
}

/**
 * 在主页标签里显示的页面（电脑、任务等原来的整页）：不显示返回键，底部给浮动的玻璃导航让出 [bottomInset]。
 * 为 null 时是普通整页。
 */
internal val LocalHubTabPage = staticCompositionLocalOf<HubTabPage?> { null }

internal data class HubTabPage(val bottomInset: Dp)

/** 打开 App 时进哪里（用户定的：进主页；半小时内重新打开回到上次的对话）。 */
internal object HubLaunch {
    const val RESUME_WINDOW_MS = 30 * 60 * 1000L

    /** 冷启动：上次离开不到半小时、并且当时停在对话页，就回到对话页；否则进主页。 */
    fun showHubOnColdStart(lastLeftAtMs: Long, leftInChat: Boolean, nowMs: Long): Boolean =
        !(leftInChat && lastLeftAtMs > 0 && nowMs - lastLeftAtMs in 0 until RESUME_WINDOW_MS)

    /** 从后台回到前台：离开超过半小时就回主页（正在输出、或不在对话页时不打扰）。 */
    fun returnToHubOnResume(lastLeftAtMs: Long, nowMs: Long, inChat: Boolean, streaming: Boolean): Boolean =
        inChat && !streaming && lastLeftAtMs > 0 && nowMs - lastLeftAtMs >= RESUME_WINDOW_MS

    /** 主页上按返回：不在「对话」标签先回「对话」标签，已经在就退到后台。 */
    fun backTarget(tab: HubTab): HubTab? = if (tab == HubTab.Chat) null else HubTab.Chat
}
