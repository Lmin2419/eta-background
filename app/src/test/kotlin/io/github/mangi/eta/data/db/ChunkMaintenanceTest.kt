package io.github.mangi.eta.data.db

import android.app.Application
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ChunkMaintenanceTest {
    @get:Rule val isolated = TestDatabaseRule()

    @Test fun boundedDeleteSeeksByRowId() {
        val db = EtaDatabase.get(RuntimeEnvironment.getApplication()).openHelper.writableDatabase
        val plan = db.query("EXPLAIN QUERY PLAN " + ChunkMaintenance.deleteSql, arrayOf(0L, 32L)).use { rows ->
            buildList { while (rows.moveToNext()) add(rows.getString(3)) }
        }
        Assert.assertTrue(plan.toString(), plan.any {
            it.contains("agent_text_chunks") && it.contains("INTEGER PRIMARY KEY") &&
                it.contains("rowid>") && it.contains("rowid<")
        })
        Assert.assertFalse(plan.toString(), plan.any { it.contains("MULTI-INDEX OR") })
    }

    @Test fun timeSliceResumesBeyondFirstBatchAndStopsAfterLastOwner() = runBlocking {
        val dao = EtaDatabase.get(RuntimeEnvironment.getApplication()).runtimeRunDao()
        repeat(70) { dao.insertTextChunk(AgentTextChunkEntity("runtime_results", "lost", "content", it, "x")) }
        val sql = EtaDatabase.get(RuntimeEnvironment.getApplication()).openHelper.writableDatabase
        var cursor = 0L
        var now = 0L
        val remaining = mutableListOf<Int>()
        do {
            var writes = 0
            val more = ChunkMaintenance.runSlice(sql, cursor, clock = { now }, pause = { now += 401 }) {
                writes++
                cursor = it
            }
            Assert.assertEquals(1, writes)
            remaining.add(dao.textChunks("runtime_results", "lost", "content", 100, 0).size)
            Assert.assertEquals(cursor != 0L, more)
            check(remaining.size <= 4)
        } while (more)
        Assert.assertEquals(listOf(38, 6, 0, 0), remaining)
    }

    @Test fun cancelledSliceSavesTheLastCompletedPage() = runBlocking {
        val db = EtaDatabase.get(RuntimeEnvironment.getApplication())
        val dao = db.runtimeRunDao()
        repeat(70) { dao.insertTextChunk(AgentTextChunkEntity("runtime_results", "lost", "content", it, "x")) }
        var saved = 0L
        val sql = db.openHelper.writableDatabase
        try {
            ChunkMaintenance.runSlice(sql, 0, clock = { 0L },
                pause = { throw kotlinx.coroutines.CancellationException("test") }) { saved = it }
            Assert.fail("Cancellation must propagate")
        } catch (_: kotlinx.coroutines.CancellationException) {
            Assert.assertTrue(saved > 0L)
            Assert.assertEquals(38, dao.textChunks("runtime_results", "lost", "content", 100, 0).size)
        }
    }

    @Test fun pendingAndUnknownOwnersSurvive() = runBlocking {
        val db = EtaDatabase.get(RuntimeEnvironment.getApplication())
        val dao = db.runtimeRunDao()
        val text = "界".repeat(50000)
        dao.upsertRuntimeResult(RuntimeResultEntity("kept","a","b","",false,true,text,null,"","",createdAt=1))
        repeat(70) { dao.insertTextChunk(AgentTextChunkEntity("runtime_results","gone","content",it,"x")) }
        dao.insertTextChunk(AgentTextChunkEntity("future","gone","content",0,"x"))
        var position = 0L
        var pages = 0
        while (true) {
            position = ChunkMaintenance.sweep(db.openHelper.writableDatabase,position) ?: break
            pages++
        }
        Assert.assertTrue(pages >= 3)
        Assert.assertEquals(text,dao.runtimeResult("kept")?.content)
        Assert.assertTrue(dao.textChunks("runtime_results","gone","content",1,0).isEmpty())
        Assert.assertEquals(1,dao.textChunks("future","gone","content",1,0).size)
    }
}
