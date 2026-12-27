package io.github.mangi.eta.agent.model

import io.github.mangi.eta.core.AppStrings
import org.json.JSONException
import org.json.JSONObject
import io.github.mangi.eta.agent.runtime.AgentRunController
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

/** 只处理 SSE 分帧；各协议自行解释事件并在终态返回 false，不等待服务端关闭连接。 */
internal fun readProviderSse(
    stream: InputStream,
    runController: AgentRunController,
    dispatchPartialFrameAtEof: Boolean = true,
    onEvent: (event: String, data: String) -> Boolean,
) {
    var event = ""
    val dataLines = mutableListOf<String>()

    fun dispatch(): Boolean {
        val name = event
        val payload = dataLines.joinToString("\n")
        event = ""
        dataLines.clear()
        if (payload.isBlank()) return true
        runController.throwIfCancelled()
        return onEvent(name, payload)
    }

    BufferedReader(InputStreamReader(stream, Charsets.UTF_8.newDecoder())).use { reader ->
        while (true) {
            runController.throwIfCancelled()
            val line = reader.readLine()
            if (line == null) {
                if (dispatchPartialFrameAtEof) dispatch()
                break
            }
            when {
                line.isEmpty() -> if (!dispatch()) break
                line.startsWith("event:") -> event = line.removePrefix("event:").trim()
                line.startsWith("data:") -> dataLines += line.removePrefix("data:").removePrefix(" ")
            }
        }
    }
}

/** Only classify malformed *provider* JSON. Exceptions from local callbacks must still escape. */
internal fun decodeProviderFrame(payload: String): JSONObject = try {
    JSONObject(payload)
} catch (_: JSONException) {
    throw AgentModelFailure(
        "INVALID_PROVIDER_FRAME", false,
        AppStrings.get(io.github.mangi.eta.R.string.conversation_recovery_bad_frame,
            "服务返回的数据不完整，请检查模型接口再重试。"),
    )
}
