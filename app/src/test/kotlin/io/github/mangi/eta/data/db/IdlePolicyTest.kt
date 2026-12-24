package io.github.mangi.eta.data.db

import java.io.File
import org.junit.Test

class IdlePolicyTest {
    @Test fun noUnboundedWakeLockInKotlin() {
        val root = File("src/main/kotlin/io/github/mangi/eta")
        check(root.isDirectory)
        val files = root.walkTopDown().filter { it.extension == "kt" && "newWakeLock(" in it.readText() }.toList()
        check(files.isNotEmpty())
        for (file in files) {
            file.readText().split("newWakeLock(").drop(1).forEach {
                val acquire = Regex("""\bacquire\s*\(([^)]*)\)""").find(it)
                check(!acquire?.groupValues?.get(1).isNullOrBlank()) { file.name }
            }
        }
    }

    @Test fun maintenanceDoesNotPollOrSchedulePeriodicWakeups() {
        val src = File("src/main/kotlin/io/github/mangi/eta/data/db/ChunkMaintenance.kt").readText()
        check("setRequiresCharging(true)" in src && "setRequiresDeviceIdle(true)" in src)
        check("setPeriodic(" !in src && "newWakeLock(" !in src)
    }
}
