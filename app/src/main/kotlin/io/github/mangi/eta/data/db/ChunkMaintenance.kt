package io.github.mangi.eta.data.db

import android.database.sqlite.SQLiteException
import android.os.Build
import android.util.Log
import io.github.mangi.eta.core.compat.AppLanguage
import android.app.job.*
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.mangi.eta.agent.runtime.StartupGuard
import kotlinx.coroutines.*

/** No retention deadline for pending runs. Only collect chunks with provably missing owners. */
internal object ChunkMaintenance {
    private const val ID = 36001
    private const val BATCH = 32
    private val owners = mapOf("runtime_results" to "run_id", "runtime_archive_runs" to "archive_run_id",
        "runtime_inflight_runs" to "run_id")
    private val stale = owners.entries.joinToString(" OR ") { (table, pk) ->
        "(owner_table = '$table' AND NOT EXISTS (SELECT 1 FROM $table WHERE $pk = agent_text_chunks.owner_id))"
    }

    fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (jobs.getPendingJob(ID) != null) return
        jobs.schedule(JobInfo.Builder(ID, ComponentName(context, OrphanChunkJob::class.java))
            .setRequiresCharging(true).setRequiresDeviceIdle(true).setMinimumLatency(60_000L).build())
    }

    // Otherwise SQLite can use MULTI-INDEX OR on owner_table and rescan every
    // owner's chunks for each page. Keep the three parent primary-key lookups.
    internal val deleteSql = "DELETE FROM agent_text_chunks NOT INDEXED " +
        "WHERE rowid > ? AND rowid <= ? AND ($stale)"

    // Return true only when the idle job still has work. No periodic scan at EOF.
    suspend fun runSlice(
        db: SupportSQLiteDatabase,
        start: Long,
        clock: () -> Long = SystemClock::elapsedRealtime,
        pause: suspend () -> Unit = { delay(8) },
        save: (Long) -> Unit,
    ): Boolean {
        var cursor = start
        val deadline = clock() + 400L
        try {
            while (clock() < deadline) {
                currentCoroutineContext().ensureActive()
                val page = sweep(db, cursor)
                cursor = page ?: 0L
                if (page == null) return false
                pause()
            }
            return true
        } finally {
            save(cursor)
        }
    }

    fun sweep(db: SupportSQLiteDatabase, cursor: Long): Long? {
        // Bound the scan, not just the number of deleted rows. No payload crosses the cursor.
        val end = db.query("SELECT max(rowid) FROM (SELECT rowid FROM agent_text_chunks " +
            "WHERE rowid > ? ORDER BY rowid LIMIT $BATCH)", arrayOf(cursor)).use {
            if (!it.moveToFirst() || it.isNull(0)) return null
            it.getLong(0)
        }
        db.execSQL(deleteSql, arrayOf(cursor, end))
        return end
    }
}

internal class OrphanChunkJob : JobService() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    private var work: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        if (StartupGuard.safeMode) return false
        work = CoroutineScope(Dispatchers.IO).launch {
            var more = false
            try {
                val prefs = getSharedPreferences("chunk-maintenance", MODE_PRIVATE)
                val db = EtaDatabase.get(applicationContext).openHelper.writableDatabase
                more = ChunkMaintenance.runSlice(db, prefs.getLong("cursor", 0L)) { cursor ->
                    prefs.edit { putLong("cursor", cursor) }
                }
            } catch (_: SQLiteException) {
                Log.w("EtaMaintenance", "Storage unavailable")
            } finally {
                val owner = coroutineContext.job
                withContext(Dispatchers.Main) {
                    if (work === owner) {
                        work = null
                        jobFinished(params, more)
                    }
                }
            }
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        work = null
        return Build.VERSION.SDK_INT < 31 || params.stopReason == JobParameters.STOP_REASON_CONSTRAINT_CHARGING ||
            params.stopReason == JobParameters.STOP_REASON_CONSTRAINT_DEVICE_IDLE
    }
}
