package io.github.mangi.eta.ui.app.hub

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp

/**
 * 16 号方案：底部四个空间。对话页、设置等仍是整页路由；这四个是主页（「没有打开对话」时的首页）上的标签。
 */
internal enum class HubTab { Chat, Tasks, Desktop, Me }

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
