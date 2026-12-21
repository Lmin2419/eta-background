package io.github.mangi.eta.agent.device.adb

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.device.AgentNotificationHistoryService
import io.github.mangi.eta.agent.device.LocalNetworkPermission
import io.github.mangi.eta.agent.device.ShellGrants
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import java.io.Closeable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 内置无线调试（31.1c，2026122102）：不装 Shizuku，PANG 自己和本机 adbd 配对、连上、以 shell 身份一键补齐权限。
 *
 * 第一次：打开「无线调试」→「使用配对码配对设备」→ 在 PANG 的通知里输 6 位码。之后再补就不用码了；
 * 第一次补齐时拿到了 WRITE_SECURE_SETTINGS，以后无线调试关着也能自己临时打开、用完关回去。
 * 只补 [ShellGrants] 里那几项系统设置类权限；shell 不是 Root，不能跑后台虚拟屏引擎。
 */
internal object WirelessAdb {
    enum class Phase { IDLE, SEARCHING, CODE_NEEDED, PAIRING, CONNECTING, DONE, FAILED }

    enum class Problem {
        DEVELOPER_OPTIONS_OFF,
        NO_WIFI,
        LOCAL_NETWORK_DENIED,
        WRONG_CODE,
        PAIRING_TIMEOUT,
        WIRELESS_DEBUGGING_OFF,
        PORT_NOT_FOUND,
        NOT_PAIRED,
        TIMEOUT,
        FAILED,
    }

    data class State(
        val phase: Phase = Phase.IDLE,
        val paired: Boolean = false,
        val pairingPort: Int? = null,
        val problem: Problem? = null,
        val results: List<ShellGrants.Result> = emptyList(),
    ) {
        val busy: Boolean get() = phase == Phase.PAIRING || phase == Phase.CONNECTING
    }

    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()
    private val lock = Mutex()

    fun refresh(context: Context): State {
        mutableState.update { it.copy(paired = Prefs.builtinAdbPaired()) }
        return mutableState.value
    }

    internal fun update(transform: (State) -> State) = mutableState.update(transform)

    /** 「已配对的设备」列表里显示的名字。 */
    fun deviceName(): String = "PANG@" + (Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android")

    fun developerOptionsOn(context: Context): Boolean =
        runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 }
            .getOrDefault(true)

    fun onWifi(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
    }.getOrDefault(true)

    /** 开始前就能看出来的拦路项；null 表示可以开始。 */
    fun precheck(context: Context): Problem? = when {
        !developerOptionsOn(context) -> Problem.DEVELOPER_OPTIONS_OFF
        !onWifi(context) -> Problem.NO_WIFI
        LocalNetworkPermission.accessState(context) == LocalNetworkPermission.AccessState.DENIED -> Problem.LOCAL_NETWORK_DENIED
        else -> null
    }

    /** 用配对码配对；成功后记下「已配对」。在后台线程跑。 */
    suspend fun pair(context: Context, port: Int, code: String): Problem? = withContext(Dispatchers.IO) {
        lock.withLock {
            mutableState.update { it.copy(phase = Phase.PAIRING, problem = null) }
            val key = AdbKeyStore.loadOrCreate(context).first
            val outcome = AdbPairingClient(key, deviceName()).pair(LOOPBACK, port, code.trim())
            AndroidAgentLogger.info("Wireless ADB pairing: ${outcome.javaClass.simpleName}")
            when (outcome) {
                is AdbPairingClient.Outcome.Paired -> {
                    Prefs.setBuiltinAdbPaired(true)
                    mutableState.update { it.copy(paired = true, pairingPort = null) }
                    null
                }
                is AdbPairingClient.Outcome.Failed -> {
                    AndroidAgentLogger.warn("Wireless ADB pairing failed: ${outcome.failure} ${outcome.detail}")
                    val problem = when (outcome.failure) {
                        AdbPairingClient.Failure.WRONG_CODE -> Problem.WRONG_CODE
                        AdbPairingClient.Failure.UNREACHABLE -> Problem.PAIRING_TIMEOUT
                        AdbPairingClient.Failure.PROTOCOL -> Problem.FAILED
                    }
                    mutableState.update { it.copy(phase = Phase.FAILED, problem = problem, pairingPort = null) }
                    problem
                }
            }
        }
    }

    /** 连上本机 adbd，一项项补齐。在后台线程跑；无线调试关着且有 WRITE_SECURE_SETTINGS 时临时打开、用完关回去。 */
    suspend fun grantAll(context: Context): AdbGrantRunner.Outcome = withContext(Dispatchers.IO) {
        lock.withLock {
            mutableState.update { it.copy(phase = Phase.CONNECTING, problem = null) }
            val app = context.applicationContext
            val key = AdbKeyStore.loadOrCreate(app).first
            val runner = AdbGrantRunner(
                findPort = { timeout -> AdbMdns.find(app, AdbMdns.CONNECT, timeout) },
                open = { port -> AdbShellSession(AdbConnection.connect(LOOPBACK, port, key)) },
                wirelessSwitch = WirelessDebuggingSwitch.from(app),
            )
            val outcome = runner.run(steps(app))
            when (outcome) {
                is AdbGrantRunner.Outcome.Done -> {
                    AndroidAgentLogger.info("Wireless ADB grants: " + outcome.results.joinToString { "${it.id}=${if (it.ok) "ok" else "fail"}" })
                    mutableState.update { it.copy(phase = Phase.DONE, results = outcome.results, problem = null) }
                }
                is AdbGrantRunner.Outcome.Failed -> {
                    AndroidAgentLogger.warn("Wireless ADB grants failed: ${outcome.problem} ${outcome.detail}")
                    if (outcome.problem == Problem.NOT_PAIRED) Prefs.setBuiltinAdbPaired(false)
                    mutableState.update {
                        it.copy(phase = Phase.FAILED, problem = outcome.problem, paired = Prefs.builtinAdbPaired())
                    }
                }
            }
            outcome
        }
    }

    /**
     * 连上本机 adbd，用同一条连接跑完 [block]（一次配置只找一次端口、握一次手）。规则同 [grantAll]：
     * 无线调试关着且有 WRITE_SECURE_SETTINGS 时临时打开、用完关回去。没配对过直接返回 NOT_PAIRED。
     * [block] 抛出的非 ADB 异常照常往外抛。在后台线程跑。
     * [keepWirelessOn]：临时打开的无线调试用完不关（31.1d 免 Root 后台屏：引擎是 adbd 的子进程，
     * USB 调试也关着时关掉无线调试会让系统停掉 adbd，连带停掉引擎）。
     */
    suspend fun <T> withShell(
        context: Context,
        keepWirelessOn: Boolean = false,
        block: (AdbGrantRunner.ShellSession) -> T,
    ): AdbGrantRunner.Opened<T> =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val app = context.applicationContext
                if (!Prefs.builtinAdbPaired()) return@withLock AdbGrantRunner.Opened.Failed(Problem.NOT_PAIRED)
                val key = AdbKeyStore.loadOrCreate(app).first
                val outcome = AdbGrantRunner(
                    findPort = { timeout -> AdbMdns.find(app, AdbMdns.CONNECT, timeout) },
                    open = { port -> AdbShellSession(AdbConnection.connect(LOOPBACK, port, key)) },
                    wirelessSwitch = WirelessDebuggingSwitch.from(app),
                ).use(keepWirelessOn, block)
                if (outcome is AdbGrantRunner.Opened.Failed) {
                    AndroidAgentLogger.warn("Wireless ADB session failed: ${outcome.problem} ${outcome.detail}")
                    if (outcome.problem == Problem.NOT_PAIRED) {
                        Prefs.setBuiltinAdbPaired(false)
                        mutableState.update { it.copy(paired = false) }
                    }
                }
                outcome
            }
        }

    fun steps(context: Context): List<ShellGrants.Step> = ShellGrants.steps(
        packageName = context.packageName,
        accessibilityComponent = ComponentName(context, AgentAccessibilityService::class.java).flattenToString(),
        notificationListener = ComponentName(context, AgentNotificationHistoryService::class.java).flattenToString(),
        enabledServices = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull(),
    )

    private const val LOOPBACK = "127.0.0.1"

    private class AdbShellSession(private val connection: AdbConnection) : AdbGrantRunner.ShellSession {
        override fun run(command: String, stdin: ByteArray?, timeoutMs: Int): ShellGrants.ShellOutput {
            val r = connection.shell(command, timeoutMs, stdin)
            return ShellGrants.ShellOutput(r.exitCode, r.stdout, r.stderr)
        }
        override fun close() = connection.close()
    }

    /** `adb_wifi_enabled`：有 WRITE_SECURE_SETTINGS 才能改（第一次补齐时拿到）。 */
    private class WirelessDebuggingSwitch(private val context: Context) : AdbGrantRunner.WirelessSwitch {
        override fun isOn(): Boolean = runCatching { Settings.Global.getInt(context.contentResolver, ADB_WIFI_ENABLED, 0) == 1 }.getOrDefault(false)
        override fun set(on: Boolean): Boolean =
            runCatching { Settings.Global.putInt(context.contentResolver, ADB_WIFI_ENABLED, if (on) 1 else 0) }.getOrDefault(false)

        companion object {
            const val ADB_WIFI_ENABLED = "adb_wifi_enabled"
            fun from(context: Context): WirelessDebuggingSwitch? =
                if (context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED) {
                    WirelessDebuggingSwitch(context)
                } else null
        }
    }
}

/**
 * 补齐的流程本身（和安卓解耦，方便测）：找连接端口 → 找不到且能开就临时打开无线调试 → 连上跑命令 → 关回去。
 */
internal class AdbGrantRunner(
    private val findPort: suspend (timeoutMs: Long) -> Int?,
    private val open: (port: Int) -> ShellSession,
    private val wirelessSwitch: WirelessSwitch?,
) {
    interface ShellSession : Closeable {
        /** [stdin] 不为空时先把它交给命令的标准输入再关掉。 */
        fun run(command: String, stdin: ByteArray? = null, timeoutMs: Int = 15_000): ShellGrants.ShellOutput
    }

    interface WirelessSwitch {
        fun isOn(): Boolean
        fun set(on: Boolean): Boolean
    }

    sealed interface Outcome {
        data class Done(val results: List<ShellGrants.Result>) : Outcome
        data class Failed(val problem: WirelessAdb.Problem, val detail: String = "") : Outcome
    }

    sealed interface Opened<out T> {
        data class Ok<T>(val value: T) : Opened<T>
        data class Failed(val problem: WirelessAdb.Problem, val detail: String = "") : Opened<Nothing>
    }

    suspend fun run(steps: List<ShellGrants.Step>): Outcome =
        when (val opened = use { session -> ShellGrants.run(steps) { session.run(it) } }) {
            is Opened.Ok -> Outcome.Done(opened.value)
            is Opened.Failed -> Outcome.Failed(opened.problem, opened.detail)
        }

    /** 找端口（必要时临时开无线调试）→ 连上 → 跑 [block] → 关连接、把无线调试关回去（[keepWirelessOn] 时不关）。 */
    suspend fun <T> use(keepWirelessOn: Boolean = false, block: (ShellSession) -> T): Opened<T> {
        var turnedOn = false
        try {
            var port = findPort(QUICK_LOOK_MS)
            if (port == null) {
                val switch = wirelessSwitch
                when {
                    switch == null -> return Opened.Failed(WirelessAdb.Problem.WIRELESS_DEBUGGING_OFF)
                    switch.isOn() -> {
                        port = findPort(SLOW_LOOK_MS) ?: return Opened.Failed(WirelessAdb.Problem.PORT_NOT_FOUND)
                    }
                    else -> {
                        if (!switch.set(true)) return Opened.Failed(WirelessAdb.Problem.WIRELESS_DEBUGGING_OFF)
                        turnedOn = true
                        port = findPort(SLOW_LOOK_MS) ?: return Opened.Failed(WirelessAdb.Problem.WIRELESS_DEBUGGING_OFF)
                    }
                }
            }
            return open(port).use { session -> Opened.Ok(block(session)) }
        } catch (e: AdbException) {
            val problem = when (e.kind) {
                AdbException.Kind.NOT_PAIRED -> WirelessAdb.Problem.NOT_PAIRED
                AdbException.Kind.UNREACHABLE -> WirelessAdb.Problem.WIRELESS_DEBUGGING_OFF
                AdbException.Kind.TIMEOUT -> WirelessAdb.Problem.TIMEOUT
                AdbException.Kind.PROTOCOL -> WirelessAdb.Problem.FAILED
            }
            return Opened.Failed(problem, e.message.orEmpty())
        } finally {
            if (turnedOn && !keepWirelessOn) wirelessSwitch?.set(false)
        }
    }

    companion object {
        const val QUICK_LOOK_MS = 4_000L
        const val SLOW_LOOK_MS = 15_000L
    }
}
