package io.github.mangi.eta.agent.voice

import android.view.View
import android.view.ViewTreeObserver

/** One real overlay draw. A cancelled pre-draw or an old detached window is never a wake. */
internal fun View.afterAssistantDraw(ready: () -> Unit) {
    val target = this
    val observer = viewTreeObserver
    val once = object : ViewTreeObserver.OnDrawListener {
        private var queued = false

        override fun onDraw() {
            if (queued) return
            queued = true
            // OnDraw runs inside traversal. Only after traversal can we mutate the listener
            // list, update the IME or start recognition without delaying the first draw.
            target.post {
                val tree = if (observer.isAlive) observer else target.viewTreeObserver
                if (tree.isAlive) tree.removeOnDrawListener(this)
                if (target.isAttachedToWindow && target.isShown && target.windowVisibility == View.VISIBLE) ready()
            }
        }
    }
    observer.addOnDrawListener(once)
}
