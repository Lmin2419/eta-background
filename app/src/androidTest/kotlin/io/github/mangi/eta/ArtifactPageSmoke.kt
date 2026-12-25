package io.github.mangi.eta

import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import io.github.mangi.eta.ui.artifact.ArtifactWebActivity
import java.io.File
import kotlin.math.abs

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
        <h2 style="background:#ff36c6;color:#111;width:65%;min-height:42px;padding:8px;margin:0 0 12px">Monday</h2>
        <p style="background:#27dcca;color:#111;width:65%;min-height:42px;padding:8px;margin:0 0 12px">12 appointments</p>
        <p id="state">Loading</p>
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
    // The accessibility tree can expose the HTML while its pixels are still black,
    // or report new orientation before the compositor finishes rotation. These
    // two synthetic bands exist nowhere in the native header.
    data class PaintProof(val width: Int, val height: Int, val first: Rect, val second: Rect)
    fun visiblePaint(bitmap: Bitmap, landscape: Boolean): PaintProof? {
        if ((bitmap.width > bitmap.height) != landscape || bitmap.width == bitmap.height) return null
        val sample = if (bitmap.config == Bitmap.Config.HARDWARE)
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null else bitmap
        try {
            val stride = maxOf(2, minOf(sample.width, sample.height) / 200)
            fun band(red: Int, green: Int, blue: Int): Rect? {
                var left = sample.width
                var right = -1
                var top = sample.height
                var bottom = -1
                var hits = 0
                for (y in 0 until sample.height step stride) for (x in 0 until sample.width step stride) {
                    val pixel = sample.getPixel(x, y)
                    if (abs(Color.red(pixel) - red) <= 18 &&
                        abs(Color.green(pixel) - green) <= 18 &&
                        abs(Color.blue(pixel) - blue) <= 18) {
                        left = minOf(left, x)
                        right = maxOf(right, x)
                        top = minOf(top, y)
                        bottom = maxOf(bottom, y)
                        hits++
                    }
                }
                if (hits == 0 || right - left < sample.width / 5 || bottom - top < stride * 3) return null
                val gridArea = ((right - left) / stride + 1) * ((bottom - top) / stride + 1)
                // A sparse or tilted/partly clipped surface is not a full painted band.
                if (hits * 10 < gridArea * 7) return null
                return Rect(left, top, right, bottom)
            }
            val first = band(255, 54, 198) ?: return null
            val second = band(39, 220, 202) ?: return null
            if (first.bottom >= second.top || abs(first.left - second.left) > stride * 2 ||
                abs(first.right - second.right) > stride * 2 || first.left <= stride ||
                first.right >= sample.width - stride || first.top <= stride ||
                second.bottom >= sample.height - stride) return null
            return PaintProof(sample.width, sample.height, first, second)
        } finally {
            if (sample !== bitmap) sample.recycle()
        }
    }
    var settledPaint: PaintProof? = null
    fun captureSettled(label: String, landscape: Boolean) {
        shot(label)
        // Check the exact PNG saved as acceptance evidence, not an earlier frame.
        val saved = requireNotNull(BitmapFactory.decodeFile(File(targetContext.filesDir, "$label.png").path))
        try {
            val savedPaint = visiblePaint(saved, landscape)
            check(savedPaint != null && savedPaint == settledPaint) {
                "Saved LocalWeb frame did not match the stable painted document"
            }
        } finally {
            saved.recycle()
        }
    }
    fun await(landscape: Boolean): String {
        val until = SystemClock.uptimeMillis() + 20_000
        var previous: Triple<String, Rect, PaintProof>? = null
        var stable = 0
        while (SystemClock.uptimeMillis() < until) {
            var current: Triple<String, Rect, PaintProof>? = null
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
                    if (id != null && listOf(title, version, save, close, "Monday", "12 appointments").all { label ->
                            labels.any { label in it }
                        }) {
                        val screenshot = ui.takeScreenshot()
                        if (screenshot != null) try {
                            val paint = visiblePaint(screenshot, landscape)
                            if (paint != null) current = Triple(id, frame, paint)
                        } finally {
                            screenshot.recycle()
                        }
                    }
                }
            }
            stable = if (current == null) 0 else if (current == previous) stable + 1 else 1
            previous = current
            if (current != null && stable >= 4) {
                settledPaint = current.third
                return current.first
            }
            SystemClock.sleep(160)
        }
        shot("failed-ready-LocalWeb")
        error("Synthetic preview, native header or stable painted local document missing")
    }
    runOnMainSync { host.startActivity(preview) }
    val opened = await(false)
    captureSettled("page-900-LocalWeb", false)
    try {
        rotate(1)
        check(await(true) == opened) { "Web document reloaded during rotation" }
        captureSettled("page-901-LocalWebLandscape", true)
    } finally {
        rotate(0)
    }
    check(await(false) == opened) { "Web document reloaded after rotation" }
    sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
}
