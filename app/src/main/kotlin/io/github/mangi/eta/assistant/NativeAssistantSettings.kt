package io.github.mangi.eta.assistant

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.AtomicFile
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.device.DeviceToolContract
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.device.adb.AdbGrantRunner
import io.github.mangi.eta.agent.device.adb.WirelessAdb
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

internal class NativeAssistantBackupFile(context: Context) : AssistantBackupStore {
    private val file = AtomicFile(File(context.filesDir, "native_assistant_backup.json"))

    override fun load(): AssistantBackup? = try {
        val json = JSONObject(readAssistantAtomic(file).toString(Charsets.UTF_8))
        require(json.getInt("version") == 1)
        val attempted = json.getJSONArray("attempted")
        AssistantBackup(assistantSnapshotFromJson(json.getJSONObject("original")),
            json.getBoolean("roleAttempted"),
            (0 until attempted.length()).map { AssistantSetting.valueOf(attempted.getString(it)) }.toSet(),
            json.tick("appliedAt"), json.tick("confirmedAt"),
            profile = json.optJSONObject("profile")?.let {
                AssistantProfile(it.getString("name"), it.getString("longPress"), it.nullableString("recognizer"))
            } ?: AssistantProfile.STANDARD,
            device = if (json.isNull("device") || !json.has("device")) null else json.getString("device"))
    } catch (_: FileNotFoundException) {
        if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()) {
            throw AssistantSetupFailure("BACKUP_UNAVAILABLE")
        }
        null
    } catch (_: Exception) {
        throw AssistantSetupFailure("BACKUP_UNAVAILABLE")
    }

    override fun save(backup: AssistantBackup) {
        val json = JSONObject().put("version", 1).put("original", backup.original.toJson())
            .put("roleAttempted", backup.roleAttempted)
            .put("attempted", JSONArray(backup.attempted.map { it.name }))
            .put("appliedAt", backup.appliedAt?.toJson() ?: JSONObject.NULL)
            .put("confirmedAt", backup.confirmedAt?.toJson() ?: JSONObject.NULL)
            .put("profile", JSONObject().put("name", backup.profile.name).put("longPress", backup.profile.longPress)
                .put("recognizer", backup.profile.recognizer ?: JSONObject.NULL))
            .put("device", backup.device ?: JSONObject.NULL)
        writeAtomic(file, json)
    }

    override fun clear() {
        file.delete()
        if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()) {
            throw AssistantSetupFailure("BACKUP_UNAVAILABLE")
        }
    }
}

/** Visible-window evidence only; it does not claim to identify a physical power-key press. */
internal object NativeAssistantWakeEvidence {
    fun recordVisible(context: Context) {
        if (PowerProbe.testing) {
            PowerProbe.reached(WakeStage.VISIBLE)
            return
        }
        recordActualWake(context)
    }

    fun recordActualWake(context: Context) {
        if (!File(context.filesDir, "native_assistant_backup.json").exists()) return
        runCatching { writeAtomic(file(context), tick(context).toJson()) }
    }

    fun read(context: Context): AssistantTick? = runCatching {
        val json = JSONObject(readAssistantAtomic(file(context)).toString(Charsets.UTF_8))
        AssistantTick(json.getInt("boot"), json.getLong("elapsed"))
    }.getOrNull()

    private fun file(context: Context) = AtomicFile(File(context.filesDir, "native_assistant_wake.json"))

    fun tick(context: Context): AssistantTick = AssistantTick(
        runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1),
        SystemClock.elapsedRealtime(),
    )
}

/**
 * 实际长按成功过一次，这份确认现在还算不算数。设置读回来没变（调用前已核对）就一直算，不必每次重启手机都再按一遍；
 * 只有 HyperOS 例外：系统开机时会把长按通道改回去，所以只认这次开机里的确认。ColorOS 的确认要晚于那次按键适配。
 */
internal fun wakeStillConfirmed(
    confirmed: AssistantTick, currentBoot: Int, needsHyper: Boolean, needsOplus: Boolean, oplusApplied: AssistantTick?,
): Boolean = confirmed.boot >= 0 && (!needsHyper || confirmed.boot == currentBoot) &&
    (!needsOplus || (oplusApplied != null && (confirmed.follows(oplusApplied) || confirmed.boot > oplusApplied.boot)))

internal fun AssistantTick.toJson() = JSONObject().put("boot", boot).put("elapsed", elapsed)
internal fun JSONObject.tick(key: String): AssistantTick? = if (isNull(key)) null else getJSONObject(key).let {
    AssistantTick(it.getInt("boot"), it.getLong("elapsed"))
}

/** Readers in :voice must not let AtomicFile.openRead delete another process's in-flight .new. */
internal fun readAssistantAtomic(file: AtomicFile): ByteArray {
    val legacy = File(file.baseFile.path + ".bak")
    return (if (legacy.exists()) legacy else file.baseFile).readBytes()
}

internal fun writeAtomic(file: AtomicFile, json: JSONObject) {
    val bytes = json.toString().toByteArray(Charsets.UTF_8)
    val stream = file.startWrite()
    try {
        stream.write(bytes)
        file.finishWrite(stream)
        // AtomicFile logs rename failures instead of throwing. Never mutate system settings after
        // merely assuming the original-value journal was committed successfully.
        if (!file.baseFile.readBytes().contentEquals(bytes)) throw AssistantSetupFailure("BACKUP_UNAVAILABLE")
    } catch (failure: Exception) {
        file.failWrite(stream)
        throw AssistantSetupFailure("BACKUP_UNAVAILABLE")
    }
}

/**
 * 跑 app_process 小工具的通道：Root（su），或内置无线调试（shell 身份）。shell 有改默认助手角色、
 * 安全/全局/系统设置的权限，够用；只有 ColorOS 的策略接口要系统身份（uid 1000），那一步仍要 Root。
 */
internal interface AssistantChannel {
    val viaAdb: Boolean
    /** 把 [input] 交给 [command] 的标准输入，返回标准输出；拿不到可信结果就抛 [AssistantSetupFailure]。 */
    fun run(command: String, input: ByteArray, asSystem: Boolean): String
}

internal object RootAssistantChannel : AssistantChannel {
    override val viaAdb = false
    override fun run(command: String, input: ByteArray, asSystem: Boolean): String {
        // Binder records the helper's identity when the process starts. Dropping UID after the
        // first transaction cannot satisfy this firmware's vendor-policy permission check.
        val full = if (asSystem) "su 1000 -c ${DeviceToolContract.quote(command)}" else command
        val result = BoundedRootCommandExecutor(AndroidAgentLogger).use {
            it.execute(full, timeoutMillis = 30_000, maxOutputBytes = 16 * 1024, input = input)
        }
        if (!result.ok || result.truncated) throw AssistantSetupFailure(when {
            result.timedOut -> "COMMAND_TIMEOUT"
            result.errorCode in setOf("ROOT_REQUIRED", "ROOT_UNAVAILABLE") -> result.errorCode
            else -> "COMMAND_RESULT_UNKNOWN"
        })
        return result.stdout
    }
}

/** 内置无线调试：一次配置用同一条 ADB 连接（见 [io.github.mangi.eta.agent.device.adb.WirelessAdb.withShell]）。 */
internal class AdbAssistantChannel(
    private val session: io.github.mangi.eta.agent.device.adb.AdbGrantRunner.ShellSession,
) : AssistantChannel {
    override val viaAdb = true
    override fun run(command: String, input: ByteArray, asSystem: Boolean): String {
        if (asSystem) throw AssistantSetupFailure("COLOROS_ROOT_REQUIRED")
        val result = try {
            session.run(command, input, timeoutMs = 30_000)
        } catch (e: io.github.mangi.eta.agent.device.adb.AdbException) {
            throw AssistantSetupFailure(
                if (e.kind == io.github.mangi.eta.agent.device.adb.AdbException.Kind.TIMEOUT) "COMMAND_TIMEOUT" else "COMMAND_RESULT_UNKNOWN")
        }
        // 小工具自己的期限到了会以 124 退出；其他非 0 都当结果不确定。
        if (result.exitCode == 124) throw AssistantSetupFailure("COMMAND_TIMEOUT")
        if (result.exitCode != 0 || result.stdout.length > 16 * 1024) throw AssistantSetupFailure("COMMAND_RESULT_UNKNOWN")
        return result.stdout
    }
}

/** 名字沿用旧的「Root」；现在通过 [channel] 跑，Root 或内置无线调试都行。 */
internal class NativeAssistantRootDevice(
    private val context: Context,
    private val channel: AssistantChannel = RootAssistantChannel,
) : AssistantSetupDevice {
    private val userId = DeviceToolContract.appUserId(context)

    override fun read(): AssistantSnapshot = assistantSnapshotFromJson(call(JSONObject().put("operation", "read")))

    override fun changeRole(expected: List<String>, target: List<String>) {
        call(JSONObject().put("operation", "role").put("expected", JSONArray(expected)).put("target", JSONArray(target)))
    }

    override fun changeSetting(setting: AssistantSetting, expected: String?, target: String?) {
        call(JSONObject().put("operation", "setting").put("setting", setting.name)
            .put("expected", expected ?: JSONObject.NULL).put("target", target ?: JSONObject.NULL))
    }

    internal fun call(request: JSONObject, asSystem: Boolean = false): JSONObject {
        request.put("version", 1).put("user", userId)
        val launcher = "CLASSPATH=${DeviceToolContract.quote(context.applicationInfo.sourceDir)} " +
            "app_process /system/bin io.github.mangi.eta.assistant.NativeAssistantRootMain"
        val stdout = channel.run(launcher, request.toString().toByteArray(Charsets.UTF_8), asSystem)
        val reply = stdout.lineSequence().lastOrNull { it.startsWith(NativeAssistantRootMain.MARKER) }
            ?.removePrefix(NativeAssistantRootMain.MARKER)
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: throw AssistantSetupFailure("COMMAND_RESULT_UNKNOWN")
        if (!reply.optBoolean("ok")) throw AssistantSetupFailure(reply.optString("code", "NATIVE_ROUTE_UNAVAILABLE"))
        return reply
    }
}

internal data class NativeAssistantUiState(
    val busy: Boolean = false,
    val status: String = "OFF",
    val backupExists: Boolean = false,
    val configured: Boolean = false,
    val canEnable: Boolean = true,
    val error: String? = null,
    /** 用户的选择（自动 / 指定）、按机型识别的结果、实际采用的适配。 */
    val choice: PowerKeyAdapter = PowerKeyAdapter.AUTO,
    val detected: PowerKeyAdapter = PowerKeyAdapter.GENERIC,
    val adapter: PowerKeyAdapter = PowerKeyAdapter.GENERIC,
    /** 配置被系统改掉了，可以「重新应用」。 */
    val canReapply: Boolean = false,
    /** 这次检查清掉了从别的手机带过来的备份。 */
    val foreignCleared: Boolean = false,
    /** 动手时走哪条：root / adb（内置无线调试）/ none。 */
    val route: String = "none",
    /** 状态是按本地记录估的，没有真正读系统设置（只配对了无线调试、还没点「检查」时）。 */
    val estimated: Boolean = false,
)

/** App-owned work survives closing the settings dialog; at most one transaction runs. */
internal object NativeAssistantSettings {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val working = AtomicBoolean(false)
    internal fun <T> exclusive(action: () -> T): T? {
        if (!working.compareAndSet(false, true)) return null
        return try { action() } finally { working.set(false) }
    }
    private val mutableState = MutableStateFlow(NativeAssistantUiState())
    val state = mutableState.asStateFlow()

    /** 打开面板、回到页面时的自动检查。 */
    fun refresh(context: Context) = run(context, "refresh")
    /** 「检查当前状态」：用 Root 或内置无线调试真正读一遍系统设置。 */
    fun check(context: Context) = run(context, "check")
    fun enable(context: Context) = run(context, "enable")
    fun restore(context: Context) = run(context, "restore")
    fun confirmWake(context: Context, requestRoot: Boolean = true) = run(context, "confirm", requestRoot)
    /** 系统把配置改回去了（HyperOS 重启后常见）：恢复原配置再重新配置一次。 */
    fun reapply(context: Context) = run(context, "reapply")

    /** 换适配方式只在没有配置时生效；配置过的要先恢复原配置（备份按当时的方式恢复）。 */
    fun setAdapter(context: Context, choice: PowerKeyAdapter) {
        PowerKeyAdapterSettings.setChoice(context.applicationContext, choice)
        refresh(context)
    }

    /**
     * 换机（系统换机工具、云备份）会把 filesDir 里的备份一起搬过来，但那些原值属于旧手机，
     * 在这台手机上从没生效过，拿来「恢复」只会写错。识别出来就作废，返回是否清过。
     */
    internal fun discardForeignBackups(app: Context, deviceId: String): Boolean {
        var cleared = false
        fun drop(vararg names: String) {
            names.forEach { name -> File(app.filesDir, name).delete(); File(app.filesDir, "$name.bak").delete() }
            cleared = true
        }
        val oplus = runCatching { OplusPowerBackupFile(app).load() }.getOrNull()
        val oplusForeign = oplus != null && !OplusPowerContract.sameDevice(oplus.original.fingerprint, Build.DEVICE, Build.MODEL)
        if (oplusForeign) drop(OplusPowerBackupFile.FILE_NAME, "native_oplus_power_event.json")
        val hyper = runCatching { HyperPowerBackupFile(app).load() }.getOrNull()
        if (hyper?.device != null && hyper.device != deviceId) drop(HyperPowerBackupFile.FILE_NAME)
        val base = runCatching { NativeAssistantBackupFile(app).load() }.getOrNull()
        // 旧备份没记手机；和它一起建的 ColorOS 备份是别的手机的，它也是。
        if (base != null && ((base.device != null && base.device != deviceId) || (base.device == null && oplusForeign))) {
            drop("native_assistant_backup.json", "native_assistant_wake.json")
        }
        return cleared
    }

    private fun run(context: Context, action: String, requestRoot: Boolean = true) {
        if (!working.compareAndSet(false, true)) return
        val app = context.applicationContext
        mutableState.value = mutableState.value.copy(busy = true, error = null)
        scope.launch {
            try {
                // 自动检查（打开面板、回到页面）不去连 ADB：那可能要临时开关无线调试。只有 Root 时照旧核对。
                if ((action == "restore" || action == "reapply") && PowerWatch.enabled(app) &&
                    !PowerWatch.setEnabled(app, false)) {
                    mutableState.value = mutableState.value.copy(busy = false, error = "COMMAND_RESULT_UNKNOWN")
                    return@launch
                }
                val explicit = action != "refresh"
                if (explicit && requestRoot) RootAccess.request(app).join()
                val adbPaired = Prefs.builtinAdbPaired()
                // 有 su 但还没授权的手机也算 Root 这条（点「开启」时会申请）。
                val route = when {
                    RootAccess.isGranted -> "root"
                    adbPaired -> "adb"
                    RootAccess.state.value.suPresent -> "root"
                    else -> "none"
                }
                mutableState.value = when {
                    RootAccess.isGranted -> transact(app, action, RootAssistantChannel, route)
                    explicit && adbPaired -> when (val opened = WirelessAdb.withShell(app) { session ->
                        transact(app, action, AdbAssistantChannel(session), route)
                    }) {
                        is AdbGrantRunner.Opened.Ok -> opened.value
                        is AdbGrantRunner.Opened.Failed -> transact(app, action, null, route, "ADB_" + opened.problem.name)
                    }
                    else -> transact(app, action, null, route)
                }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                // 别让面板一直停在「正在处理」。
                AndroidAgentLogger.warn("Native assistant $action failed: ${error.javaClass.simpleName}")
                mutableState.value = mutableState.value.copy(busy = false,
                    error = (error as? AssistantSetupFailure)?.code ?: "NATIVE_ROUTE_UNAVAILABLE")
            } finally {
                working.set(false)
            }
        }
    }

    /**
     * 一次检查或配置。[channel] 为空时不碰系统设置：只按本地备份和「PANG 是不是默认助手」估一个状态，
     * 要动手（开启、恢复、确认）就报 [presetFailure] 或「需要 Root 或无线调试」。
     */
    private fun transact(
        app: Context,
        action: String,
        channel: AssistantChannel?,
        route: String,
        presetFailure: String? = null,
    ): NativeAssistantUiState {
        val choice = PowerKeyAdapterSettings.choice(app)
        val detected = PowerKeyAdapterSettings.detected()
        val adapter = PowerKeyVendor.resolve(choice, detected)
        val deviceId = PowerKeyAdapterSettings.deviceId()
        val foreignCleared = runCatching { discardForeignBackups(app, deviceId) }.getOrDefault(false)
        val via = channel ?: RootAssistantChannel
        val store = NativeAssistantBackupFile(app)
        val device = NativeAssistantRootDevice(app, via)
        val oplusStore = OplusPowerBackupFile(app)
        val oplusDevice = OplusPowerRootDevice(app, via)
        val oplus = OplusPowerRoute(oplusDevice, oplusStore) { NativeAssistantWakeEvidence.tick(app) }
        // Candidate only. No configuration is applied before firmware evidence is verified.
        val needsOplus = (adapter == PowerKeyAdapter.COLOROS && OplusPowerContract.isCandidate(Build.MODEL, Build.VERSION.SDK_INT)) ||
            OplusPowerBackupFile.exists(app)
        // ColorOS 那条要系统身份，无线调试（shell）读写不了。
        val oplusReachable = channel != null && !channel.viaAdb
        val hyperStore = HyperPowerBackupFile(app)
        val hyperDevice = HyperPowerRootDevice(app, via)
        val hyper = HyperPowerRoute(hyperDevice, hyperStore, deviceId) { NativeAssistantWakeEvidence.tick(app) }
        val needsHyper = adapter == PowerKeyAdapter.HYPEROS || HyperPowerBackupFile.exists(app)
        val profile = if (adapter == PowerKeyAdapter.HYPEROS) AssistantProfile.hyper(PowerKeyAdapterSettings.xiaomiRecognizer(app))
            else AssistantProfile.STANDARD
        val setup = NativeAssistantSetup(app.packageName, DeviceToolContract.appUserId(app), device, store, profile, deviceId) {
            NativeAssistantWakeEvidence.tick(app)
        }
        fun restoreAll() {
            PowerLearning.restore(app, via)
            if (HyperPowerBackupFile.exists(app)) hyper.restore()
            if (OplusPowerBackupFile.exists(app)) {
                if (!oplusReachable) throw AssistantSetupFailure("COLOROS_ROOT_REQUIRED")
                oplus.restore()
            }
            setup.restore()
        }
        fun enableAll() {
            if (needsOplus) {
                if (!oplusReachable) throw AssistantSetupFailure("COLOROS_ROOT_REQUIRED")
                val probe = oplusDevice.read()
                if (!probe.supported) throw AssistantSetupFailure("COLOROS_FIRMWARE_UNSUPPORTED")
                if (probe.gate !in setOf(null, "", "0")) throw AssistantSetupFailure("COLOROS_POLICY_OWNED")
            }
            val existing = store.load()
            val upgrading = needsOplus && existing?.appliedAt != null && setup.configured(device.read())
            if (!upgrading) setup.enable()
            // Only undo our newly created AOSP setup after the OEM rollback completed.
            // Keep a pre-existing setup and its original backup when upgrading it.
            if (needsOplus) {
                try {
                    oplus.enable()
                    if (OplusPowerContract.isTrial(Build.MODEL, Build.VERSION.SDK_INT)) {
                        try {
                            schedulePowerTrial(app, checkNotNull(oplusStore.load()?.appliedAt), upgrading)
                        } catch (error: Exception) {
                            oplus.restore()
                            throw error
                        }
                    }
                } catch (failure: Exception) {
                    if (!upgrading && oplusStore.load() == null) runCatching { setup.restore() }
                    throw failure
                }
            }
            if (needsHyper) {
                try {
                    hyper.enable()
                } catch (failure: Exception) {
                    if (hyperStore.load() == null) runCatching { setup.restore() }
                    throw failure
                }
            }
        }
        var failure: String? = presetFailure
        if (failure == null && action !in setOf("refresh", "check")) try {
            if (channel == null) throw AssistantSetupFailure("ROOT_OR_ADB_REQUIRED")
            // Connected != proven active hook, but a connected framework prevents a clean test.
            if (action in setOf("enable", "reapply", "confirm") && EtaApp.serviceInstance != null) {
                throw AssistantSetupFailure("FRAMEWORK_CONNECTED")
            }
            if (action in setOf("enable", "reapply") && !Settings.canDrawOverlays(app)) throw AssistantSetupFailure("OVERLAY_REQUIRED")
            when (action) {
                "enable" -> enableAll()
                "restore" -> restoreAll()
                "reapply" -> {
                    restoreAll()
                    enableAll()
                }
                "confirm" -> {
                    val visible = NativeAssistantWakeEvidence.read(app)
                    if (needsHyper && !hyper.configured(hyperDevice.read())) throw AssistantSetupFailure("HYPEROS_REVERTED")
                    if (needsOplus) {
                        if (!oplusReachable) throw AssistantSetupFailure("COLOROS_ROOT_REQUIRED")
                        if (!oplus.configured(oplusDevice.read())) throw AssistantSetupFailure("CONFIGURATION_CHANGED")
                        val applied = oplusStore.load()?.appliedAt ?: throw AssistantSetupFailure("NOT_CONFIGURED")
                        if (visible == null || !OplusPowerWake.sawPress(app, applied, visible) || (!visible.follows(applied) && visible.boot <= applied.boot)) {
                            throw AssistantSetupFailure("WAKE_NOT_SEEN")
                        }
                    }
                    setup.confirmWake(visible)
                }
            }
        } catch (error: Exception) {
            failure = (error as? AssistantSetupFailure)?.code ?: "NATIVE_ROUTE_UNAVAILABLE"
        }
        if (action == "confirm" && failure == "WAKE_NOT_SEEN" && needsOplus && oplusReachable &&
            OplusPowerContract.isTrial(Build.MODEL, Build.VERSION.SDK_INT) && store.load()?.confirmedAt == null) {
            runCatching { restoreAll() }.onFailure { failure = "RESTORE_INCOMPLETE" }
        }
        return try {
            val backup = store.load()
            val snapshot = channel?.let { device.read() }
            val oplusBackup = oplusStore.load()
            val oplusSnapshot = if (needsOplus && oplusReachable) oplusDevice.read() else null
            val hyperBackup = hyperStore.load()
            val hyperSnapshot = if (needsHyper && channel != null) hyperDevice.read() else null
            val anyBackup = backup != null || oplusBackup != null || hyperBackup != null
            // 没有通道时只能估：配置完成过、PANG 现在还是默认助手、厂商那一步也完成过。
            val estimated = channel == null && backup?.appliedAt != null && assistantRoleHeld(app) &&
                (oplusBackup == null || oplusBackup.appliedAt != null) && (hyperBackup == null || hyperBackup.appliedAt != null) &&
                (!needsOplus || oplusBackup != null) && (!needsHyper || hyperBackup != null)
            val baseConfigured = backup?.appliedAt != null && (snapshot?.let(setup::configured) ?: estimated)
            val configured = baseConfigured && (estimated || ((!needsOplus || oplusSnapshot?.let(oplus::configured) == true) &&
                (!needsHyper || hyperSnapshot?.let(hyper::configured) == true)))
            val confirmed = configured && backup.confirmedAt?.let {
                wakeStillConfirmed(it, NativeAssistantWakeEvidence.tick(app).boot, needsHyper, needsOplus, oplusBackup?.appliedAt)
            } == true
            val status = when {
                !anyBackup -> "OFF"
                snapshot == null && !estimated -> "UNVERIFIED"
                backup?.appliedAt == null -> "RESTORE_FIRST"
                needsOplus && !estimated && !oplusReachable -> "COLOROS_ROOT_REQUIRED"
                needsOplus && !estimated && oplusSnapshot?.supported != true -> "COLOROS_FIRMWARE_UNSUPPORTED"
                needsOplus && baseConfigured && oplusBackup == null -> "COLOROS_ADAPTER_REQUIRED"
                oplusBackup != null && oplusBackup.appliedAt == null -> "RESTORE_FIRST"
                hyperBackup != null && hyperBackup.appliedAt == null -> "RESTORE_FIRST"
                needsHyper && hyperBackup == null -> "CONFIGURATION_CHANGED"
                hyperSnapshot != null && hyper.reverted(hyperSnapshot) -> "HYPEROS_REVERTED"
                !configured -> "CONFIGURATION_CHANGED"
                EtaApp.serviceInstance != null -> "FRAMEWORK_CONNECTED"
                confirmed -> "CONFIRMED_BY_USER"
                else -> "AWAITING_KEY_TEST"
            }
            NativeAssistantUiState(
                status = status,
                backupExists = anyBackup, configured = configured,
                canEnable = !anyBackup ||
                    (baseConfigured && needsOplus && oplusBackup == null && oplusSnapshot?.supported == true),
                error = failure ?: if (configured && needsOplus) OplusPowerWake.lastFailure(app) else null,
                choice = choice, detected = detected, adapter = adapter,
                canReapply = status in setOf("HYPEROS_REVERTED", "CONFIGURATION_CHANGED") && backup?.appliedAt != null,
                foreignCleared = foreignCleared,
                route = route,
                estimated = estimated,
            )
        } catch (error: Exception) {
            mutableState.value.copy(busy = false, configured = false,
                canEnable = false, canReapply = false, choice = choice, detected = detected, adapter = adapter,
                backupExists = File(app.filesDir, "native_assistant_backup.json").exists() || OplusPowerBackupFile.exists(app) ||
                    HyperPowerBackupFile.exists(app),
                status = "CHECK_UNAVAILABLE", error = failure ?: (error as? AssistantSetupFailure)?.code ?: "NATIVE_ROUTE_UNAVAILABLE",
                route = route, estimated = false)
        }
    }

    /** 不要特权：PANG 自己是不是默认数字助理。 */
    private fun assistantRoleHeld(app: Context): Boolean = runCatching {
        app.getSystemService(android.app.role.RoleManager::class.java).isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT)
    }.getOrDefault(false)
}
