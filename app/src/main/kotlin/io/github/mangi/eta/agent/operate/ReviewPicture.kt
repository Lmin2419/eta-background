package io.github.mangi.eta.agent.operate

import android.graphics.Rect
import io.github.mangi.eta.agent.safety.ProtectedAppDefaults
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Base64
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import io.github.mangi.eta.agent.model.AgentModelClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/** A review frame never contains the source image. Keep layout and colours even for a canvas. */
internal object ReviewPicture {
    private val permissionApps = setOf("com.android.permissioncontroller", "com.google.android.permissioncontroller",
        "com.android.packageinstaller", "com.google.android.packageinstaller")
    private val credential = Regex("password|passcode|密码|密碼|口令|pin.?code", RegexOption.IGNORE_CASE)
    private val coords = Regex("-?[0-9]+")
    private val publicLabels = setOf("设置", "搜索", "返回", "确定")

    fun allowed(pkg: String, nodes: JSONArray, extra: Set<String>): Boolean {
        fun restricted(app: String) = app in permissionApps || app in extra ||
            ProtectedAppDefaults.apps.any { it.packageName == app }
        if (pkg.isBlank() || restricted(pkg)) return false
        for (i in 0 until nodes.length()) {
            val n = nodes.optJSONObject(i) ?: return false
            if (n.optBoolean("password") || restricted(n.optString("package")) || restricted(n.optString("pkg"))) return false
            if (n.optBoolean("editable") && listOf("text", "hint", "desc", "view_id").any {
                    credential.containsMatchIn(n.optString(it))
                }) return false
        }
        return true
    }

    fun make(nodes: JSONArray, image: AgentModelClient.ModelImage?, screen: JSONObject?): JSONObject {
        val labels = JSONArray()
        repeat(nodes.length()) { i ->
            val n = nodes.optJSONObject(i) ?: return@repeat
            val word = n.optString("text").ifBlank { n.optString("desc") }.trim()
            if (!n.optBoolean("editable") && word in publicLabels) labels.put(word)
        }
        val detail = JSONObject().put("labels", labels)
        if (image == null || image.reference.length > 5_000_000) return detail
        val source = ScreenPicture.decode(image, 360) ?: return detail
        try {
            val w = screen?.optInt("width")?.takeIf { it > 0 } ?: source.width
            val h = screen?.optInt("height")?.takeIf { it > 0 } ?: source.height
            detail.put("width", w).put("height", h)
            val scale = 360f / maxOf(source.width, source.height)
            val width = (source.width * scale).roundToInt().coerceAtLeast(1)
            val height = (source.height * scale).roundToInt().coerceAtLeast(1)
            // Never save legible unindexed text, avatars, or a raw keyboard. Apply a coarse
            // mosaic to the entire surface, then cover text/input regions with solid fills.
            val grid = source.scale(maxOf(1, width / 12), maxOf(1, height / 12))
            val canvasImage = createBitmap(width, height)
            try {
                val canvas = Canvas(canvasImage)
                val paint = Paint().apply { color = Color.rgb(116, 124, 136); isFilterBitmap = false }
                canvas.drawBitmap(grid, null, Rect(0, 0, width, height), paint)
                canvas.drawRect(0f, 0f, width.toFloat(), height * .05f, paint)
                repeat(nodes.length()) { i ->
                    val node = nodes.optJSONObject(i) ?: return@repeat
                    if (!node.optBoolean("editable") && node.optString("text").isBlank() &&
                        node.optString("desc").isBlank()) return@repeat
                    val box = coords.findAll(node.optString("bounds").take(96)).take(4)
                        .mapNotNull { it.value.toIntOrNull() }.toList()
                    if (box.size == 4) {
                        val sx = width.toFloat() / w
                        val sy = height.toFloat() / h
                        canvas.drawRect(box[0] * sx - 2f, box[1] * sy - 2f, box[2] * sx + 2f, box[3] * sy + 2f, paint)
                    }
                }
                ByteArrayOutputStream().use { out ->
                    if (canvasImage.compress(Bitmap.CompressFormat.JPEG, 70, out) && out.size() <= 24_000) {
                        detail.put("jpeg", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
                    }
                }
            } finally {
                if (grid !== source) grid.recycle()
                canvasImage.recycle()
            }
        } finally { source.recycle() }
        return detail
    }
}
