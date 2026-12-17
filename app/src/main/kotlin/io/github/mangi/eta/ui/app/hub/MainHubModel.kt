package io.github.mangi.eta.ui.app.hub

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp

/**
 * 16 号方案：主页（「没有打开对话」时的首页）上的标签。对话页、设置等仍是整页路由。
 * 30 号方案（2026121802）：「我」取消，设置从侧栏齿轮进；新增「项目」。
 */
internal enum class HubTab { Chat, Projects, Tasks, Desktop, Scheduled, Terminal, Characters, Skills, Memory, Images }

/**
 * 30 号第 1 节第 3 条：底栏第一个固定「对话」，后三格可换，默认「项目 · 电脑 · 任务」。null 表示这一格空着（底部 1–4 格）。
 * 存在 SharedPreferences「eta_hub」的 [PREF_KEY]。旧版两格的存值（[LEGACY_PREF_KEY]）不再读：改版后一律从新默认开始。
 */
internal object HubBar {
    const val PREF_KEY = "bar_slots3"
    const val LEGACY_PREF_KEY = "bar_slots"
    const val SLOTS = 3

    /** 三格能放的页面（浏览器是单独的窗口，放不进底部）。 */
    val choices = listOf(HubTab.Projects, HubTab.Desktop, HubTab.Tasks, HubTab.Scheduled, HubTab.Terminal,
        HubTab.Characters, HubTab.Skills, HubTab.Memory, HubTab.Images)

    fun defaults(): List<HubTab?> = listOf(HubTab.Projects, HubTab.Desktop, HubTab.Tasks)

    /** 读存的值；没存过或坏了用默认值。同一页出现两次时只留第一次。 */
    fun decode(stored: String?): List<HubTab?> {
        val parts = stored?.split(',') ?: return defaults()
        if (parts.size != SLOTS) return defaults()
        val seen = HashSet<HubTab>()
        return parts.map { part -> choices.firstOrNull { it.name == part }?.takeIf { seen.add(it) } }
    }

    fun encode(slots: List<HubTab?>): String = slots.joinToString(",") { it?.name ?: "-" }

    /** 底部从左到右的标签。 */
    fun tabs(slots: List<HubTab?>): List<HubTab> = listOf(HubTab.Chat) + slots.filterNotNull().distinct()

    /** 把 [choice] 放到第 [index] 格；别的格已经是它时两格互换，同一项不会出现两次。 */
    fun pick(slots: List<HubTab?>, index: Int, choice: HubTab?): List<HubTab?> {
        val out = slots.toMutableList()
        val other = out.indices.firstOrNull { it != index && choice != null && out[it] == choice }
        if (other != null) out[other] = out[index]
        out[index] = choice
        return out
    }

    /** 侧栏「更多」长按「固定到底栏」：放进第一个空格，没有空格就换掉最后一格；已经在底栏上不动。 */
    fun pin(slots: List<HubTab?>, choice: HubTab): List<HubTab?> {
        if (choice in slots) return slots
        val empty = slots.indexOfFirst { it == null }
        return pick(slots, if (empty >= 0) empty else slots.lastIndex, choice)
    }
}

/**
 * 在主页标签里显示的页面（电脑、任务等原来的整页）：不显示返回键，底部给底栏让出 [bottomInset]。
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
