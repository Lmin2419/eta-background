package io.github.mangi.eta.agent.accessibility

import android.os.SystemClock

/** Android R 的配额按服务计。系统拒绝时只补等一次，其他错误不重放。 */
internal class DisplayCaptureDelay(
    sdk: Int,
    private val now: () -> Long = SystemClock::elapsedRealtime,
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    private val interval = if (sdk == 30) 1_001L else 334L
    private var next = 0L

    @Synchronized
    fun capture(limited: () -> Boolean) {
        repeat(2) {
            val remaining = next - now()
            if (remaining > 0L) sleep(remaining)
            next = now() + interval
            if (!limited()) return
            next = now() + interval
        }
    }
}
