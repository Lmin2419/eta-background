package io.github.mangi.eta.agent.voice

/** 仍以用户设定为基准。客户端可以早点收尾，系统/云服务也可能自行结束。 */
internal class VoicePause(private val base: Int) {
    private var lastHeard: Long? = null
    private var words = ""

    fun update(now: Long, level: Float, preview: String) {
        if (level >= .09f || preview.isNotBlank() && words != preview) lastHeard = now
        if (preview.isNotBlank()) words = preview
    }

    fun complete(now: Long): Boolean = base > 0 && lastHeard?.let { now - it >= duration(words) } == true

    fun duration(text: String): Int {
        val tail = text.trimEnd().lowercase()
        val factor = when {
            tail.endsWith("。") || tail.endsWith("？") || tail.endsWith("！") ||
                tail.endsWith(".") || tail.endsWith("?") || tail.endsWith("!") -> .6
            listOf("，", "、", ",", "然后", "然後", "还有", "還有", "因为", "因為", " and", " or", " because", " to")
                .any { tail.endsWith(it) } -> 1.5
            else -> 1.0
        }
        return if (base == 0) 0 else (base * factor).toInt().coerceIn(350, 10_000)
    }
}
