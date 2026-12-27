package io.github.mangi.eta.assistant

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.device.adb.AdbGrantRunner
import io.github.mangi.eta.agent.device.adb.WirelessAdb
import io.github.mangi.eta.agent.voice.EtaAssistantOverlayService
import io.github.mangi.eta.agent.voice.EtaVoiceInteractionSession
import io.github.mangi.eta.config.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal suspend fun <T> powerChannel(app: Context, wirelessOnly: Boolean = false, block: (AssistantChannel) -> T): T {
    if (!wirelessOnly && RootAccess.isGranted) return block(RootAssistantChannel)
    if (Prefs.builtinAdbPaired()) {
        val opened = WirelessAdb.withShell(app) { block(AdbAssistantChannel(it)) }
        if (opened is AdbGrantRunner.Opened.Ok) return opened.value
    }
    throw AssistantSetupFailure("ROOT_OR_ADB_REQUIRED")
}

internal enum class WakeStage { SESSION, SERVICE, BLOCKED, VISIBLE }
internal enum class VoiceCheck { READY, NOT_DEFAULT, DENIED, TIMEOUT, COMMAND, NO_SESSION, NO_SERVICE, NO_OVERLAY, BLOCKED, NO_FRAME }
internal fun checkOverlayStage(overlayGranted: Boolean, stage: WakeStage?): VoiceCheck {
    if (!overlayGranted) return VoiceCheck.NO_OVERLAY
    return when (stage) {
        WakeStage.VISIBLE -> VoiceCheck.READY
        WakeStage.BLOCKED -> VoiceCheck.BLOCKED
        WakeStage.SERVICE -> VoiceCheck.NO_FRAME
        WakeStage.SESSION -> VoiceCheck.NO_SERVICE
        null -> VoiceCheck.NO_SESSION
    }
}

internal enum class PowerFinding { APP, OTHER, MENU, NOTHING, OK, LOST, UNREADABLE, NO_PRESS, MULTIPLE, SHORT, CALL }
internal data class PowerReadback(val assistant: Boolean, val voice: Boolean, val longPress: String, val overlay: Boolean) {
    companion object {
        fun from(snapshot: AssistantSnapshot, pkg: String, overlay: Boolean): PowerReadback {
            val service = "$pkg/io.github.mangi.eta.agent.voice.EtaVoiceInteractionService"
            return PowerReadback(snapshot.holders == listOf(pkg) && snapshot.settings[AssistantSetting.ASSISTANT] == service,
                snapshot.settings[AssistantSetting.VOICE] == service,
                snapshot.settings[AssistantSetting.LONG_PRESS]?.toIntOrNull()?.toString() ?: "—", overlay)
        }
    }
}

internal data class PowerReport(
    val running: Boolean = false, val settings: PowerReadback? = null, val direct: VoiceCheck? = null,
    val finding: PowerFinding? = null, val held: Long? = null, val components: List<String> = emptyList(),
    val visible: Boolean = false,
)

/** Only the two power transitions and activity identities cross the shell boundary. No log files. */
internal object PowerSample {
    val show = """
        response=$(timeout 3 cmd voiceinteraction show 2>&1)
        rc=$?
        case "${'$'}rc:${'$'}response" in
          124:*|137:*|143:*) echo TIMEOUT;;
          *denied*|*Denied*|*SecurityException*|*Permission*) echo DENIED;;
          0:*[Ee]rror*|0:*fail*) echo COMMAND;;
          0:*) echo SENT;;
          *) echo COMMAND;;
        esac
    """.trimIndent()

    // Some builds timestamp evdev in wall time. Convert that to uptime for the wake comparison.
    // Filter before reading back. Never keep activity extras, event messages or window titles.
    // The power menu and some vendor assistants are plain windows, not activities, and the user may
    // close them long before the 12 seconds are up: watch the focused window all the way through.
    // mCurrentFocus moved from "windows" to "displays" in Android 10. AOSP titles its menu ActionsDialog.
    val listen = """
        if getevent -pl 2>/dev/null | grep -q KEY_POWER; then echo INPUT; fi
        (
          stop=$(($(date +%s) + 12))
          last=
          while [ "$(date +%s)" -lt "${'$'}stop" ]; do
            now=$(timeout 2 dumpsys window displays 2>/dev/null | sed -nE 's/^.*mCurrentFocus=Window\{([0-9a-f]+) u[0-9]+ (.*)\}.*$/\1 \2/p' | head -n 1)
            if [ -n "${'$'}now" ] && [ "${'$'}now" != "${'$'}last" ]; then
              last=${'$'}now
              if echo "${'$'}now" | grep -qiE 'actionsdialog|global.?actions|power.?menu|shutdown'; then echo MENU; else
                owner=$(timeout 2 dumpsys window windows 2>/dev/null | sed -nE "/Window #[0-9]+ Window\{${'$'}{now%% *} /,/package=/s/^.*package=([A-Za-z0-9_.]+).*$/\1/p" | head -n 1)
                [ -z "${'$'}owner" ] || echo "W $(date +%s).999 ${'$'}owner"
              fi
            fi
            sleep 0.5
          done
        ) &
        timeout 12 getevent -lt 2>/dev/null | sed -nE 's/^\[[ ]*([0-9.]+)\].*EV_KEY[ ]+KEY_POWER[ ]+(DOWN|UP)[ ]*$/K \1 \2/p' | head -n 8
        logcat -b events -v time -v monotonic -v usec -d -t 500 wm_create_activity:I wm_new_intent:I am_create_activity:I wm_resume_activity:I '*:S' 2>/dev/null |
          sed -nE 's/^[ (]*([0-9]+\.[0-9]+).*: \[[0-9]+,[-0-9]+,([-0-9]+,)?([A-Za-z0-9_.]+\/[A-Za-z0-9_.$]+)[],].*$/A \1 \3/p' | tail -n 36
        wait
        echo END
    """.trimIndent()

    private val key = Regex("""K ([0-9]+\.[0-9]+) (DOWN|UP)""")
    private val activity = Regex("""A ([0-9]+\.[0-9]+) ([A-Za-z0-9_.]{1,150}/[A-Za-z0-9_.$]{1,200})""")
    private val window = Regex("""W ([0-9]+\.[0-9]+) ([A-Za-z0-9_]{1,60}(?:\.[A-Za-z0-9_]{1,60}){1,12})""")
    private fun millis(s: String, wallOffset: Long): Long {
        val ms = (s.toDoubleOrNull()?.times(1000))?.toLong() ?: return -1
        return if (ms >= 1_000_000_000_000L) ms - wallOffset else ms
    }

    fun finish(report: PowerReport, sample: String, self: String, visibleAt: Long?, call: Boolean,
               wallOffset: Long = 0L): PowerReport {
        fun stop(f: PowerFinding) = report.copy(running = false, finding = f)
        val lines = sample.lines().map { it.trim() }
        if (call) return stop(PowerFinding.CALL)
        if ("END" !in lines) return stop(PowerFinding.LOST)
        val keys = lines.mapNotNull { key.matchEntire(it)?.groupValues }
        if (keys.isEmpty()) return stop(if ("INPUT" in lines) PowerFinding.NO_PRESS else PowerFinding.UNREADABLE)
        if (keys.size > 2) return stop(PowerFinding.MULTIPLE)
        if (keys.map { it[2] } != listOf("DOWN", "UP")) return stop(PowerFinding.SHORT)
        val down = millis(keys[0][1], wallOffset)
        val up = millis(keys[1][1], wallOffset)
        val duration = up - down
        if (duration !in 400..11999) return stop(PowerFinding.SHORT)
        val reaction = down..up + 1800
        val opened = lines.mapNotNull { activity.matchEntire(it)?.groupValues }
            .filter { millis(it[1], wallOffset) in reaction }.map { it[2] }
        // Sampled a few times a second, in whole seconds: allow for that on both sides.
        val focused = lines.mapNotNull { window.matchEntire(it)?.groupValues }
            .filter { millis(it[1], wallOffset) in down..up + 4000 }.map { it[2] }
            .filter { pkg -> opened.none { it.substringBefore('/') == pkg } }
        val targets = (opened + focused).filter { it.substringBefore('/') != self }.distinct().take(12)
        val visible = visibleAt != null && visibleAt in reaction
        val result = when {
            visible -> PowerFinding.OK
            "MENU" in lines -> PowerFinding.MENU
            targets.isNotEmpty() -> PowerFinding.OTHER
            report.direct != VoiceCheck.READY -> PowerFinding.APP
            else -> PowerFinding.NOTHING
        }
        return stop(result).copy(held = duration, components = targets, visible = visible)
    }
}

internal class PowerProbeRun(
    private val channel: AssistantChannel, private val pkg: String, private val settings: () -> PowerReadback,
    private val direct: (AssistantChannel) -> VoiceCheck, private val inCall: () -> Boolean,
    private val visibleAt: () -> Long?,
    private val wallOffset: () -> Long = { 0L },
) {
    fun run(publish: (PowerReport) -> Unit): PowerReport {
        var report = PowerReport(running = true)
        try {
            val read = settings()
            report = report.copy(settings = read)
            publish(report)
            if (inCall()) return report.copy(running = false, finding = PowerFinding.CALL)
            val check = if (read.voice && read.assistant) direct(channel) else VoiceCheck.NOT_DEFAULT
            report = report.copy(direct = check)
            publish(report)
            val sample = channel.run(PowerSample.listen, ByteArray(0), false)
            return PowerSample.finish(report, sample, pkg, visibleAt(), inCall(), wallOffset())
        } catch (_: Exception) {
            return report.copy(running = false, finding = PowerFinding.LOST)
        }
    }
}

// The session and the overlay run in the UI process. A diagnostic invocation must not start
// recording, ask for screen content or count as proof of a physical press.
internal object PowerProbe {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val current = MutableStateFlow(PowerReport())
    val state = current.asStateFlow()
    @Volatile private var stage: WakeStage? = null
    @Volatile private var visibleAt: Long? = null
    @Volatile private var call = false
    @Volatile var testing = false
        private set

    fun reached(value: WakeStage) {
        if (!testing) return
        stage = value
        if (value == WakeStage.VISIBLE) visibleAt = SystemClock.uptimeMillis()
    }

    private fun check(app: Context, channel: AssistantChannel): VoiceCheck {
        val deadline = SystemClock.elapsedRealtime() + 3000
        val response = channel.run(PowerSample.show, ByteArray(0), false).trim()
        when (response) {
            "DENIED" -> return VoiceCheck.DENIED
            "TIMEOUT" -> return VoiceCheck.TIMEOUT
            "SENT" -> Unit
            else -> return VoiceCheck.COMMAND
        }
        while (stage != WakeStage.VISIBLE && stage != WakeStage.BLOCKED && SystemClock.elapsedRealtime() < deadline) {
            Thread.sleep(40)
        }
        return checkOverlayStage(Settings.canDrawOverlays(app), stage)
    }

    private fun closeProbe(app: Context) {
        if (stage != null) {
            EtaAssistantOverlayService.dismiss(app)
            EtaVoiceInteractionSession.requestHideForForegroundOperation(app)
        }
        stage = null
        visibleAt = null
    }

    fun start(context: Context) {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT < 31 || current.value.running) return
        current.value = PowerReport(running = true)
        scope.launch {
            val audio = app.getSystemService(AudioManager::class.java)
            val listener = AudioManager.OnModeChangedListener { mode -> if (mode > AudioManager.MODE_NORMAL) call = true }
            call = audio.mode > AudioManager.MODE_NORMAL
            try {
                audio.addOnModeChangedListener(app.mainExecutor, listener)
                val result = powerChannel(app) { channel ->
                    NativeAssistantSettings.exclusive {
                        val probe = PowerProbeRun(channel, app.packageName, {
                            PowerReadback.from(NativeAssistantRootDevice(app, channel).read(), app.packageName, Settings.canDrawOverlays(app))
                        }, {
                            testing = true
                            val status = check(app, it)
                            closeProbe(app)
                            Thread.sleep(400)
                            status
                        }, { call }, { visibleAt }, { System.currentTimeMillis() - SystemClock.uptimeMillis() })
                        probe.run {
                            if (it.direct != null) testing = true
                            current.value = it
                        }
                    }
                }
                current.value = result ?: current.value.copy(running = false, finding = PowerFinding.LOST)
                if (result?.finding == PowerFinding.OK) {
                    NativeAssistantWakeEvidence.recordActualWake(app)
                    NativeAssistantSettings.confirmWake(app, requestRoot = false)
                }
            } catch (_: Exception) {
                current.value = current.value.copy(running = false, finding = PowerFinding.LOST)
            } finally {
                audio.removeOnModeChangedListener(listener)
                closeProbe(app)
                testing = false
            }
        }
    }
}
