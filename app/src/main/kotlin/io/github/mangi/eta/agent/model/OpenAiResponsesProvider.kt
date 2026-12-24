package io.github.mangi.eta.agent.model

import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.model.OpenAiEndpointMode
import java.io.InputStream
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

internal object OpenAiResponsesProvider : AgentProviderClient {
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    override val id: String = "openai_responses"

    override val capabilities = ProviderCapabilities(
        endpoint = EndpointKind.RESPONSES,
        toolResultImages = true,
    )

    override fun complete(
        request: ProviderRequest,
        runController: AgentRunController,
        onEvent: (ProviderEvent) -> Unit,
    ): ProviderResponse {
        val config = request.effectiveConfig
        val httpRequest = buildHttpRequest(request)
        runController.throwIfCancelled()
        onEvent(ProviderEvent.RequestStarted)
        return AuthorizedProviderHttp.executeStreaming(
            client = AgentHttpClient.modelClient(request.purpose),
            providerId = config.providerId,
            authMode = config.authMode,
            request = httpRequest,
            controller = runController,
            onEvent = onEvent,
        ) { response, report ->
            if (!response.isSuccessful) {
                throw AgentModelFailure.http(response.code, response.peekBody(16_384).string(), retryAfter = response.header("Retry-After"))
            }
            val assistant = readStreamingResponse(
                stream = response.body.byteStream(),
                runController = runController,
                onEvent = report,
                origin = ProtocolCompat.replayOrigin(EndpointKind.RESPONSES, config),
            )
            report(ProviderEvent.Completed(assistant.rawStopReason.ifBlank { null }))
            ProviderResponse(assistant)
        }
    }

    internal fun buildHttpRequest(request: ProviderRequest): Request {
        val config = request.effectiveConfig
        require(config.openAiEndpointMode == OpenAiEndpointMode.RESPONSES) {
            AppStrings.get(R.string.provider_err_not_responses_api, "当前 Provider 未配置为 Responses API")
        }
        val body = buildRequestJson(
            config = config,
            messages = request.messages,
            tools = request.effectiveTools,
            purpose = request.purpose,
            sessionId = request.sessionId,
            toolResultImages = request.toolResultImages,
        )
            .toString()
            .toRequestBody(JSON_MEDIA_TYPE)
        val headers = Headers.Builder()
            .add("Content-Type", "application/json; charset=utf-8")
            .add("Accept", "text/event-stream")
            .apply {
                if (config.apiKey.isNotBlank()) add("Authorization", "Bearer ${config.apiKey}")
            }
            .also {
                ProviderRequestHeaders.mergeInto(
                    it, config.baseUrl, config.customHeaders, request.sessionId, config.authMode, config.model,
                )
            }
            .build()
        return Request.Builder()
            .url(ProviderUrls.openAiResponsesUrl(config.baseUrl))
            .headers(headers)
            .post(body)
            .build()
    }

    internal fun buildRequestJson(
        config: AgentModelClient.ModelConfig,
        messages: List<AgentMessage>,
        tools: List<AgentToolDefinition> = emptyList(),
        purpose: ProviderRequestPurpose = ProviderRequestPurpose.CHAT,
        sessionId: String = "",
        toolResultImages: Map<String, List<AgentModelClient.ModelImage>> = emptyMap(),
    ): JSONObject = ResponsesRequestBuilder.build(
        config = config,
        messages = messages,
        tools = tools,
        purpose = purpose,
        sessionId = sessionId,
        toolResultImages = toolResultImages,
    )

    internal fun readStreamingResponse(
        stream: InputStream?,
        runController: AgentRunController,
        onEvent: (ProviderEvent) -> Unit,
        origin: ProviderReplayOrigin = ProviderReplayOrigin.of(EndpointKind.RESPONSES),
    ): AgentMessage.Assistant = OpenAiResponsesStream.read(
        stream = stream,
        runController = runController,
        origin = origin,
        onEvent = onEvent,
    )
}
