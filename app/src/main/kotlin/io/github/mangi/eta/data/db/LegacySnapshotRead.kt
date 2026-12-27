package io.github.mangi.eta.data.db

import android.os.Looper
import android.os.StrictMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** Synchronous fixture adapter. Production AgentAppViewModel supplies the async snapshot explicitly. */
internal object LegacySnapshotRead {
    fun <T> await(read: suspend () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            StrictMode.noteSlowCall("Use loadAsync on the UI thread")
        }
        return runBlocking(Dispatchers.IO) { read() }
    }
}
