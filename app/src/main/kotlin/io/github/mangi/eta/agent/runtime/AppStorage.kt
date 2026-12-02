package io.github.mangi.eta.agent.runtime

import android.content.Context
import io.github.mangi.eta.agent.imagegen.GeneratedImageStore
import io.github.mangi.eta.core.StorageUsage

internal enum class StorageCategory { EVIDENCE, IMAGE_CACHE, GENERATED, LOGS, CRASHES }

/** Each owner measures and clears its own data under the same locks it uses to write. */
internal class AppStorage(private val context: Context) {
    private val evidence = TaskEvidenceStore.get(context)
    private val crashes = LocalCrashLog(context)
    val evidenceChanges get() = evidence.changes

    fun usage(category: StorageCategory): StorageUsage = when (category) {
        StorageCategory.EVIDENCE -> evidence.usage()
        StorageCategory.IMAGE_CACHE -> AgentRuntimeImageTransfer.staleUsage(context)
        StorageCategory.GENERATED -> GeneratedImageStore.storageUsage(context)
        StorageCategory.LOGS -> RuntimeDiagnostics.storageUsage(context)
        StorageCategory.CRASHES -> crashes.storageUsage()
    }

    fun clear(category: StorageCategory) {
        when (category) {
            StorageCategory.EVIDENCE -> evidence.clear()
            StorageCategory.IMAGE_CACHE -> AgentRuntimeImageTransfer.clearStale(context)
            StorageCategory.GENERATED -> GeneratedImageStore.clearAll(context, requireComplete = true)
            StorageCategory.LOGS -> RuntimeDiagnostics.clearStoredLogs(context)
            StorageCategory.CRASHES -> crashes.clear()
        }
    }
}
