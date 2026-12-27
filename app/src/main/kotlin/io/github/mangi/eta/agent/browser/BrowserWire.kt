package io.github.mangi.eta.agent.browser

import androidx.core.net.toUri
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

internal data class BrowserTarget(
    val ref: String?,
    val snapshotId: String?,
    val selector: String?,
    val x: Int?,
    val y: Int?,
)

internal class BrowserFailure(
    val code: String,
    override val message: String,
    val status: String = "error",
) : RuntimeException(message)

/** 无窗口状态的边界层，负责把工具参数和脚本回执转换为会话使用的数据。 */
internal object BrowserWire {
    fun targetFrom(args: JSONObject, allowCoordinates: Boolean = true): BrowserTarget {
        val ref = args.optString("ref").trim().takeIf(String::isNotBlank)
        val snapshotId = args.optString("snapshot_id").trim().takeIf(String::isNotBlank)
        val selector = validatedSelector(args, required = false)
        val hasX = args.has("coordinate_x") && !args.isNull("coordinate_x")
        val hasY = args.has("coordinate_y") && !args.isNull("coordinate_y")
        if (hasX != hasY) {
            throw BrowserFailure("INVALID_ARGUMENT", "coordinate_x 与 coordinate_y 必须同时提供")
        }
        if (ref == null && selector == null && (!allowCoordinates || !hasX)) {
            throw BrowserFailure(
                "INVALID_ARGUMENT",
                if (allowCoordinates) "需要 ref、selector 或 coordinate_x/coordinate_y" else "需要 ref 或 selector",
            )
        }
        val x = if (hasX) coordinateFrom(args, "coordinate_x") else null
        val y = if (hasY) coordinateFrom(args, "coordinate_y") else null
        return BrowserTarget(
            ref = ref,
            snapshotId = snapshotId,
            selector = selector,
            x = x,
            y = y,
        )
    }

    fun coordinateFrom(args: JSONObject, name: String): Int {
        val value = (args.opt(name) as? Number)?.toDouble()
        if (value == null || value != value.toInt().toDouble()) {
            throw JSONException("$name 必须是整数坐标")
        }
        return value.toInt()
    }

    fun validatedSelector(args: JSONObject, required: Boolean): String? {
        val selector = args.optString("selector").trim()
        if (selector.isBlank()) {
            if (required) throw BrowserFailure("INVALID_ARGUMENT", "缺少 CSS selector")
            return null
        }
        return selector
    }

    fun parseSubFrameRef(ref: String?): Pair<String, String>? {
        if (ref == null || ':' !in ref) return null
        val frameId = ref.substringBefore(':').trim()
        val localRef = ref.substringAfter(':').trim()
        return if (frameId.isNotBlank() && localRef.isNotBlank()) frameId to localRef else null
    }

    fun parseNormalizedRect(rect: JSONObject?, vw: Float, vh: Float): BrowserNormalizedRect? {
        if (rect == null) return null
        val w = rect.optDouble("width", 0.0).toFloat()
        val h = rect.optDouble("height", 0.0).toFloat()
        if (w <= 0f || h <= 0f) return null
        return BrowserNormalizedRect(
            x = (rect.optDouble("x", 0.0).toFloat() / vw).coerceIn(0f, 1f),
            y = (rect.optDouble("y", 0.0).toFloat() / vh).coerceIn(0f, 1f),
            width = (w / vw).coerceIn(0f, 1f),
            height = (h / vh).coerceIn(0f, 1f),
        )
    }

    fun defaultActionLabel(action: String, args: JSONObject): String = when (action) {
        "navigate" -> {
            val host = hostOf(args.optString("url"))
            if (host.isNotBlank()) "打开 $host" else "打开网页"
        }
        "snapshot" -> "扫描页面元素"
        "get_readable" -> "提取正文"
        "get_text" -> "读取文本"
        "find_elements" -> "查找元素"
        "click" -> "点击网页"
        "fill", "type" -> "输入内容"
        "select_option" -> "选择下拉项"
        "set_checked" -> "切换勾选项"
        "press_key" -> "按键 ${args.optString("key")}".trim()
        "scroll" -> if (args.optString("direction", "down") == "up") "向上滚动" else "向下滚动"
        "swipe" -> "滑动页面"
        "screenshot" -> if (args.optBoolean("annotate", false)) "标注截图" else "截取画面"
        "wait_for", "wait_for_selector" -> "等待页面就绪"
        "handle_dialog" -> "处理网页弹窗"
        "set_viewport_mode" -> if (args.optString("mode", "desktop") == "desktop") "切换桌面视图" else "切换移动视图"
        "batch" -> "连续操作网页"
        "get_responses" -> "读取网页数据"
        "go_back" -> "后退"
        "go_forward" -> "前进"
        "reload" -> "刷新页面"
        else -> "浏览网页"
    }

    fun decodeEvaluation(raw: String): JSONObject {
        val outer = runCatching { JSONTokener(raw).nextValue() }.getOrNull()
        val decoded = when (outer) {
            is String -> outer
            null, JSONObject.NULL -> throw BrowserFailure("SCRIPT_FAILED", "网页没有返回可读结果")
            else -> outer.toString()
        }
        val envelope = runCatching { JSONObject(decoded) }
            .getOrElse { throw BrowserFailure("SCRIPT_FAILED", "网页结果格式无效") }
        if (!envelope.optBoolean("ok", false)) {
            val code = envelope.optString("code").ifBlank { envelope.optString("error") }
            val explicitMessage = envelope.optString("message").takeIf(String::isNotBlank)
            val message = explicitMessage ?: when {
                code.contains("TARGET_NOT_FOUND") ||
                    code.contains("TARGET_NOT_VISIBLE") ||
                    code.contains("TARGET_OCCLUDED") -> "目标网页元素不可见或被其他内容遮挡"
                code.contains("TARGET_DISABLED") -> "目标网页元素当前不可操作"
                code.contains("TARGET_NOT_EDITABLE") -> "目标网页元素不可输入"
                code.contains("STALE_SNAPSHOT") || code.contains("STALE_ELEMENT") -> "网页元素快照已过期，请先重新 snapshot"
                code.contains("not a valid selector", ignoreCase = true) -> "CSS selector 无效"
                else -> "网页元素操作失败"
            }
            val failureCode = when {
                code in setOf(
                    "STALE_SNAPSHOT", "STALE_ELEMENT", "TARGET_OCCLUDED",
                    "TARGET_NOT_FOUND", "TARGET_DISABLED", "TARGET_NOT_EDITABLE",
                    "UNSUPPORTED_ELEMENT", "SELECTION_REVERTED", "STATE_UNCHANGED",
                ) -> code
                else -> "SCRIPT_FAILED"
            }
            throw BrowserFailure(failureCode, message)
        }
        val value = envelope.opt("value")
        if (value == null || value === JSONObject.NULL) return JSONObject()
        if (value is JSONObject) return value
        if (value is JSONArray) return JSONObject().put("items", value)
        return JSONObject().put("value", value)
    }

    fun safeTitle(value: String): String =
        value.filterNot(Char::isISOControl)
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(160)

    fun sameDocumentUrl(left: String, right: String): Boolean =
        left.substringBefore('#') == right.substringBefore('#')

    fun hostOf(url: String): String =
        runCatching { url.toUri().host.orEmpty() }.getOrDefault("")
}
