package io.github.mangi.eta

import android.app.UiAutomation
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import io.github.mangi.eta.ui.artifact.ArtifactWebActivity

/** Runs last, inside the blank Actions AVD. Only synthetic local content is observed. */
internal fun SmokeDriver.artifactPageSmoke(
    ui: UiAutomation,
    host: android.app.Activity,
    rotate: (Int) -> Unit,
    shot: (String) -> Unit,
) {
    val fixture = """
        <!doctype html><html><head><title>Weekly report</title></head>
        <body style="font:18px sans-serif;padding:20px">
        <h2>Monday</h2><p>12 appointments</p><p id="state">Loading</p>
        <script>
        const policy = document.querySelector('meta[http-equiv="Content-Security-Policy"]').content;
        const rules = ['connect-src', 'frame-src', 'form-action', 'object-src', 'worker-src'];
        const local = rules.every(function(k) { return policy.includes(k + " 'none'"); });
        alert("Local sample");
        const dismissed = !confirm("Continue?") && prompt("Notes") === null;
        if (local && dismissed) {
            document.getElementById("state").textContent = "VIEW38-" + Date.now();
        }
        </script></body></html>
    """.trimIndent()
    val preview = ArtifactWebActivity.prepare(targetContext, fixture, version = 2, dark = true)
    val marker = Regex("VIEW38-[0-9]+")
    val title = "Weekly report"
    val version = host.getString(R.string.artifact_version, 2)
    val save = host.getString(R.string.artifact_save)
    val close = host.getString(R.string.artifact_close)
    fun await(landscape: Boolean): String {
        val until = SystemClock.uptimeMillis() + 20_000
        while (SystemClock.uptimeMillis() < until) {
            val root = ui.rootInActiveWindow
            if (root != null && root.packageName?.toString() == targetContext.packageName) {
                val frame = Rect().also(root::getBoundsInScreen)
                if ((frame.width() > frame.height()) == landscape) {
                    val labels = mutableListOf<String>()
                    fun collect(node: AccessibilityNodeInfo) {
                        if (node.isVisibleToUser) {
                            node.text?.toString()?.let { labels += it }
                            node.contentDescription?.toString()?.let { labels += it }
                        }
                        for (i in 0 until node.childCount) node.getChild(i)?.let(::collect)
                    }
                    collect(root)
                    val id = labels.firstNotNullOfOrNull { marker.find(it)?.value }
                    if (id != null && listOf(title, version, save, close).all { label ->
                            labels.any { label in it }
                        }) return id
                }
            }
            SystemClock.sleep(160)
        }
        shot("failed-ready-LocalWeb")
        error("Synthetic preview or native header missing")
    }
    runOnMainSync { host.startActivity(preview) }
    val opened = await(false)
    shot("page-900-LocalWeb")
    try {
        rotate(1)
        check(await(true) == opened) { "Web document reloaded during rotation" }
        shot("page-901-LocalWebLandscape")
    } finally {
        rotate(0)
    }
    check(await(false) == opened) { "Web document reloaded after rotation" }
    sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
}
