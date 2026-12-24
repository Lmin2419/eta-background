package io.github.mangi.eta.data.db

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** Synchronous fixture adapter. Production AgentAppViewModel supplies the async snapshot explicitly. */
internal object LegacySnapshotRead {
    fun <T> await(read: suspend () -> T): T {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            android.os.StrictMode.noteSlowCall("Use loadAsync on the UI thread")
        }
        return runBlocking(Dispatchers.IO) { read() }
    }
}
