package io.github.mangi.eta.agent.device

import android.content.Context
import io.github.mangi.eta.agent.device.adb.WirelessAdbService
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 「一键全部开启」（33 号方案第 5 节）：有 Root 就用 Root，没有就用配对过的无线调试，再没有就用已经连上的 Shizuku。
 * 开哪些见 [ShellGrants]。跑在 App 自己的作用域里，中途离开页面也会跑完。
 */
internal object OneTapGrants {
    enum class Channel { ROOT, WIRELESS_ADB, SHIZUKU }

    /** Root 和 Shizuku 这两条路的进度；无线调试的进度在 `WirelessAdb.state`（它有自己的前台服务和通知）。 */
    data class State(
        val running: Boolean = false,
        val results: List<ShellGrants.Result> = emptyList(),
        /** 跑过至少一次；跑过却没有结果，说明通道半路断了。 */
        val attempted: Boolean = false,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()

    fun channel(root: Boolean, adbPaired: Boolean, shizukuReady: Boolean): Channel? = when {
        root -> Channel.ROOT
        adbPaired -> Channel.WIRELESS_ADB
        shizukuReady -> Channel.SHIZUKU
        else -> null
    }

    /** 开始。已经在跑时不重复开始；返回 false 表示没能开始。 */
    fun start(context: Context, channel: Channel): Boolean {
        if (channel == Channel.WIRELESS_ADB) return WirelessAdbService.start(context, WirelessAdbService.ACTION_GRANT)
        synchronized(this) {
            if (mutableState.value.running) return true
            mutableState.value = State(running = true, attempted = true)
        }
        val app = context.applicationContext
        scope.launch {
            val results = runCatching { if (channel == Channel.ROOT) runWithRoot(app) else ShizukuAccess.grantAll(app) }
                .onFailure { AndroidAgentLogger.warn("One-tap grants failed: ${it.javaClass.simpleName}") }
                .getOrDefault(emptyList())
            mutableState.value = State(results = results, attempted = true)
        }
        return true
    }

    private fun runWithRoot(context: Context): List<ShellGrants.Result> =
        BoundedRootCommandExecutor(AndroidAgentLogger).use { root ->
            ShellGrants.run(ShellGrants.stepsFor(context)) { command ->
                val r = root.execute(command, timeoutMillis = STEP_TIMEOUT_MS)
                ShellGrants.ShellOutput(r.exitCode, r.stdout, r.stderr.ifBlank { r.errorCode })
            }
        }.also { results ->
            AndroidAgentLogger.info("Root grants: " + results.joinToString { "${it.id}=${if (it.ok) "ok" else "fail"}" })
        }

    private const val STEP_TIMEOUT_MS = 15_000L
}
