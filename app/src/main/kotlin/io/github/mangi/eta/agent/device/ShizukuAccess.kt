package io.github.mangi.eta.agent.device

import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
import android.provider.Settings
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

/** Shizuku 降级通道的状态（31.1）。 */
internal enum class ShizukuStatus {
    /** 设置里没打开降级通道：不碰 Shizuku。 */
    OFF,
    /** 没装 Shizuku。 */
    NOT_INSTALLED,
    /** 装了，但服务没在跑（重启后要在 Shizuku 里用无线调试重新启动）。 */
    NOT_RUNNING,
    /** Shizuku 太旧（11 以前），不支持。 */
    UNSUPPORTED,
    /** 在跑，还没允许 PANG 使用。 */
    NO_PERMISSION,
    /** 可以用。 */
    READY,
}

/**
 * Shizuku 降级通道（31 号方案 31.1，2026122101）：没有 Root 时，借 Shizuku 的 ADB shell 身份一键补齐权限。
 *
 * 只在设置里打开开关后才会去碰 Shizuku；关着时 provider 收到 binder 也不用。shell 身份能改系统设置、
 * 授予 shell 能授予的权限，**不能**跑后台虚拟屏引擎（引擎要 Root）。
 */
internal object ShizukuAccess {
    const val MANAGER_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE = 0x31B
    private val mutableStatus = MutableStateFlow(ShizukuStatus.OFF)
    val status: StateFlow<ShizukuStatus> = mutableStatus.asStateFlow()
    @Volatile private var listening = false
    @Volatile private var appContext: Context? = null

    private val binderReceived = Shizuku.OnBinderReceivedListener { appContext?.let(::refresh) }
    private val binderDead = Shizuku.OnBinderDeadListener { appContext?.let(::refresh) }
    private val permissionResult = Shizuku.OnRequestPermissionResultListener { code, _ ->
        if (code == REQUEST_CODE) appContext?.let(::refresh)
    }

    fun enabled(): Boolean = Prefs.shizukuChannelEnabled()

    fun refresh(context: Context): ShizukuStatus {
        appContext = context.applicationContext
        val next = if (!enabled()) ShizukuStatus.OFF else {
            listen()
            probe(context)
        }
        mutableStatus.value = next
        return next
    }

    /** 打开或关上开关。 */
    fun setEnabled(context: Context, enabled: Boolean): Boolean {
        val written = Prefs.setShizukuChannelEnabled(enabled)
        if (!enabled) unlisten()
        refresh(context)
        return written
    }

    /** 在跑、还没给权限时弹 Shizuku 的授权框；结果经监听回来后自动刷新状态。 */
    fun requestPermission(context: Context) {
        if (refresh(context) != ShizukuStatus.NO_PERMISSION) return
        runCatching { Shizuku.requestPermission(REQUEST_CODE) }
            .onFailure { AndroidAgentLogger.warn("Shizuku permission request failed: ${it.javaClass.simpleName}") }
    }

    fun installed(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(MANAGER_PACKAGE, 0)
        true
    }.getOrDefault(false)

    /** 一键补齐。只在 [ShizukuStatus.READY] 时跑；在后台线程调用（每条命令最多等 15 秒）。 */
    fun grantAll(context: Context): List<ShellGrants.Result> {
        if (refresh(context) != ShizukuStatus.READY) return emptyList()
        val results = ShellGrants.run(ShellGrants.stepsFor(context), ::runShell)
        AndroidAgentLogger.info("Shizuku grants: " + results.joinToString { "${it.id}=${if (it.ok) "ok" else "fail"}" })
        return results
    }

    /**
     * 自愈（31.1）：拿到过 WRITE_SECURE_SETTINGS（一键全部开启授予过一次就一直有，重启也在）、无障碍却被系统
     * 关掉了（三星省电、更新后常见），就自己写回去。不需要 Root、无线调试或 Shizuku 正开着。
     */
    fun healAccessibility(context: Context): Boolean {
        val resolver = context.contentResolver
        val component = accessibilityComponent(context)
        fun services() = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        fun enabled(list: String?): Boolean =
            ShellGrants.appendService(list, component) == list?.trim() &&
                Settings.Secure.getInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
        // 读不出列表就不能安全地追加，避免误删其他无障碍服务。
        val current = try {
            val list = services()
            if (enabled(list)) return false
            list
        } catch (_: RuntimeException) {
            return false
        }
        val restored = context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED &&
            runCatching {
                Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    ShellGrants.appendService(current, component)) &&
                    Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1) && enabled(services())
            }.getOrDefault(false)
        if (restored) AndroidAgentLogger.info("Accessibility service re-enabled with WRITE_SECURE_SETTINGS")
        else runCatching { AccessibilityRecoveryNotice.lost(context) }
        return restored
    }

    private fun accessibilityComponent(context: Context): String =
        ComponentName(context, AgentAccessibilityService::class.java).flattenToString()

    private fun probe(context: Context): ShizukuStatus {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        return when {
            !alive && !installed(context) -> ShizukuStatus.NOT_INSTALLED
            !alive -> ShizukuStatus.NOT_RUNNING
            runCatching { Shizuku.isPreV11() }.getOrDefault(true) -> ShizukuStatus.UNSUPPORTED
            runCatching { Shizuku.checkSelfPermission() }.getOrDefault(PackageManager.PERMISSION_DENIED) ==
                PackageManager.PERMISSION_GRANTED -> ShizukuStatus.READY
            else -> ShizukuStatus.NO_PERMISSION
        }
    }

    private fun listen() {
        if (listening) return
        synchronized(this) {
            if (listening) return
            runCatching {
                Shizuku.addBinderReceivedListenerSticky(binderReceived)
                Shizuku.addBinderDeadListener(binderDead)
                Shizuku.addRequestPermissionResultListener(permissionResult)
                listening = true
            }
        }
    }

    private fun unlisten() {
        synchronized(this) {
            if (!listening) return
            runCatching {
                Shizuku.removeBinderReceivedListener(binderReceived)
                Shizuku.removeBinderDeadListener(binderDead)
                Shizuku.removeRequestPermissionResultListener(permissionResult)
            }
            listening = false
        }
    }

    /**
     * 经 Shizuku 用 shell 身份跑一条命令。Shizuku 13 的 API 把 `newProcess` 设成了私有，
     * 这里直接用它公开的 AIDL 接口（同一个服务端方法），不走反射。
     */
    private fun runShell(command: String): ShellGrants.ShellOutput {
        val binder = Shizuku.getBinder() ?: return ShellGrants.ShellOutput(-1, stderr = "no binder")
        val service = moe.shizuku.server.IShizukuService.Stub.asInterface(binder)
        val process = service.newProcess(arrayOf("sh", "-c", command), null, null)
        runCatching { process.outputStream?.close() }
        val out = StreamReader(process.inputStream).also(Thread::start)
        val err = StreamReader(process.errorStream).also(Thread::start)
        val exited = runCatching { process.waitForTimeout(15, TimeUnit.SECONDS.name) }.getOrDefault(false)
        if (!exited) runCatching { process.destroy() }
        out.join(2_000)
        err.join(2_000)
        val code = if (exited) runCatching { process.exitValue() }.getOrDefault(-1) else -1
        return ShellGrants.ShellOutput(code, out.text, if (exited) err.text else err.text.ifBlank { "timeout" })
    }

    private class StreamReader(private val fd: ParcelFileDescriptor?) : Thread("shizuku-shell") {
        @Volatile var text: String = ""
        init { isDaemon = true }
        override fun run() {
            val source = fd ?: return
            text = runCatching {
                ParcelFileDescriptor.AutoCloseInputStream(source).use { it.readBytes().decodeToString().take(4_000) }
            }.getOrDefault("")
        }
    }
}
