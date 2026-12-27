package io.github.mangi.eta.agent.device

import android.content.Context
import android.widget.Toast
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaToastCenter

/** 只处理 input 返回的拒绝信息。缺退出码、连接断开、超时、动作结果不明时都不能重发。 */
internal object InputPermission {
    const val CODE = "INPUT_PERMISSION_DENIED"

    fun denied(exitCode: Int, output: String): Boolean {
        if (exitCode < 0) return false
        return output.lineSequence().any { line ->
            val error = line.lowercase()
            "permission denied" in error || "permission denial" in error ||
                "securityexception" in error && "inject" in error ||
                "inject_events" in error && listOf("requires", "not granted", "denied").any(error::contains)
        }
    }

    fun explain(context: Context?): String {
        if (context == null) return CODE
        val text = context.getString(R.string.device_simulated_touch_denied)
        context.mainExecutor.execute { EtaToastCenter.show(context, text, Toast.LENGTH_LONG) }
        return text
    }
}
