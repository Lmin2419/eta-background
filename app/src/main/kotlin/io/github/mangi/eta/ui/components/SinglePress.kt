package io.github.mangi.eta.ui.components

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/** One control, one clock. Do not share across windows or delay the first press. */
internal class RepeatPressGate {
    private var previous: Long? = null

    fun accept(now: Long): Boolean {
        val last = previous
        if (last != null && now - last in 0L until RepeatWindowMs) return false
        previous = now
        return true
    }

    private companion object {
        const val RepeatWindowMs = 220L
    }
}

@Composable
internal fun rememberSinglePress(onClick: () -> Unit): () -> Unit {
    val action = rememberUpdatedState(onClick)
    return remember {
        val gate = RepeatPressGate()
        val invoke: () -> Unit = {
            if (gate.accept(SystemClock.uptimeMillis())) action.value()
        }
        invoke
    }
}
