package io.github.mangi.eta.agent.remote

import io.github.mangi.eta.R

/** 通知、横幅和定时页共用短说明。只在用户打开详情后给出脱敏诊断。 */
internal data class DesktopConnectionIssue(val label: Int, val diagnostic: String?) {
    companion object {
        fun from(state: DesktopBridgeClient.State): DesktopConnectionIssue? {
            val raw = when (state) {
                is DesktopBridgeClient.State.Connecting -> state.lastError ?: return null
                is DesktopBridgeClient.State.Unauthorized -> state.message
                else -> return null
            }
            val detail = raw.trim().takeUnless { it.isEmpty() || it.equals("null", true) }?.let(::safeDesktopError)
            val label = if (state is DesktopBridgeClient.State.Unauthorized) R.string.failure_computer_refused
                else R.string.failure_computer_lost
            return DesktopConnectionIssue(label, detail)
        }
    }
}
