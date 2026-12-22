package io.github.mangi.eta.agent.tool

import android.content.Context
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.device.DeviceToolContract
import io.github.mangi.eta.agent.device.adb.AdbGrantRunner
import io.github.mangi.eta.agent.device.adb.WirelessAdb
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AgentLogger
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/**
 * 没有 Root、但配对过内置无线调试时，用 shell 身份直接切系统开关，不用一屏一屏去点（22 号方案第 2 期「能不点就不点」）。
 *
 * 只收固定的几个开关和 [SystemStateControls.command] 里写死的命令，不接受模型给的命令或设置键。
 * 不收 Wi-Fi 和飞行模式：它们会断开无线调试自己的连接。没连上时什么都没改，交回让它改用界面。
 */
internal object ShellSwitches {
    val targets = setOf("bluetooth", "location", "nfc", "battery_saver", "auto_rotate", "auto_brightness", "dark_mode")

    fun available(): Boolean = Prefs.builtinAdbPaired()

    fun allows(tool: String, arguments: JSONObject): Boolean =
        tool == TOOL && arguments.optString("target").lowercase() in targets

    /** 读原状态、切换、读回，共用同一条连接。 */
    fun set(
        context: Context,
        logger: AgentLogger?,
        args: JSONObject,
        open: ((AdbGrantRunner.ShellSession) -> String) -> AdbGrantRunner.Opened<String> = { block ->
            runBlocking { WirelessAdb.withShell(context, block = block) }
        },
    ): String {
        val opened = runCatching {
            open { session ->
                DeviceStateMutations(context, logger) { command ->
                    val output = session.run(command)
                    BoundedRootCommandExecutor.Result(output.exitCode, output.stdout, output.stderr, timedOut = false, truncated = false)
                }.setDeviceState(args)
            }
        }.getOrElse {
            return DeviceToolContract.failure("STATE_CHANGE_UNCONFIRMED", "切换途中连接断了，结果没有确认；先读一次状态再决定").toString()
        }
        return when (opened) {
            is AdbGrantRunner.Opened.Ok -> opened.value
            is AdbGrantRunner.Opened.Failed -> DeviceToolContract.failure("SHELL_UNAVAILABLE",
                "内置无线调试没连上（${opened.problem}），开关没有改动；改用系统设置界面来切换").toString()
        }
    }

    const val TOOL = "set_device_state"
}
