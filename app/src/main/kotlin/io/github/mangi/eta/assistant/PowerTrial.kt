package io.github.mangi.eta.assistant

import android.content.Context
import android.os.Build
import androidx.work.*
import io.github.mangi.eta.agent.device.RootAccess
import java.util.concurrent.TimeUnit

internal fun trialNeedsRestore(expected: AssistantTick, applied: AssistantTick?, confirmed: AssistantTick?) =
    applied == expected && (confirmed == null || (confirmed.boot <= expected.boot && !confirmed.follows(expected)))

internal fun schedulePowerTrial(app: Context, applied: AssistantTick, preserveBase: Boolean) {
    val data = Data.Builder().putInt("boot", applied.boot).putLong("elapsed", applied.elapsed)
        .putBoolean("preserveBase", preserveBase).build()
    val request = OneTimeWorkRequest.Builder(PowerTrialWorker::class.java)
        .setInitialDelay(5, TimeUnit.MINUTES).setInputData(data).build()
    // Wait on the existing setup IO worker for durable scheduling, not on a UI or receiver thread.
    WorkManager.getInstance(app).enqueue(request).result.get(5, TimeUnit.SECONDS)
}

class PowerTrialWorker(app: Context, params: WorkerParameters) : Worker(app, params) {
    override fun doWork(): Result {
        val app = applicationContext
        val expected = AssistantTick(inputData.getInt("boot", -1), inputData.getLong("elapsed", -1))
        val restored = runCatching {
            NativeAssistantSettings.exclusive {
                val base = NativeAssistantBackupFile(app).load() ?: return@exclusive true
                val store = OplusPowerBackupFile(app)
                val route = store.load() ?: return@exclusive true
                if (!trialNeedsRestore(expected, route.appliedAt, base.confirmedAt)) return@exclusive true
                if (base.device != PowerKeyAdapterSettings.deviceId() ||
                    !OplusPowerContract.sameDevice(route.original.fingerprint, Build.DEVICE, Build.MODEL)) return@exclusive true
                RootAccess.awaitOrRetryIfPreviouslyGranted(app)
                if (!RootAccess.isGranted) return@exclusive false
                OplusPowerRoute(OplusPowerRootDevice(app), store) { NativeAssistantWakeEvidence.tick(app) }.restore()
                if (!inputData.getBoolean("preserveBase", true)) {
                    NativeAssistantSetup(app.packageName, base.original.userId, NativeAssistantRootDevice(app),
                        NativeAssistantBackupFile(app), deviceId = PowerKeyAdapterSettings.deviceId()) { NativeAssistantWakeEvidence.tick(app) }.restore()
                }
                true
            }
        }.getOrElse { return Result.failure() }
        if (restored == true) {
            NativeAssistantSettings.refresh(app)
            return Result.success()
        }
        return if (runAttemptCount < 2) Result.retry() else Result.failure()
    }
}
