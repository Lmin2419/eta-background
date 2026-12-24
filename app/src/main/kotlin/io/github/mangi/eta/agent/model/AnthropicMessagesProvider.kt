package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.runtime.AgentRunController
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

internal object AnthropicMessagesProvider : AgentProviderClient {
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    override val id: String = "anthropic_messages"

    override val capabilities: ProviderCapabilities =
        ProviderCapabilities(
            endpoint = EndpointKind.ANTHROPIC_MESSAGES,
            toolResultImages = true,
        )

    override fun complete(
        request: ProviderRequest,
        runController: AgentRunController,
        onEvent: (ProviderEvent) -> Unit,
    ): ProviderResponse {
        val config = request.effectiveConfig
        val headers = Headers.Builder()
            .add("Content-Type", "application/json; charset=utf-8")
            .add("Accept", "text/event-stream")
            .add("anthropic-version", config.anthropicVersion)
            .apply {
                if (config.apiKey.isNotBlank()) {
                    add("x-api-key", config.apiKey)
                }
                ProviderRequestHeaders.mergeInto(this, config.baseUrl, config.customHeaders, request.sessionId)
            }
            .build()
        val bodyJson = buildRequestJson(
            config = config,
            messages = request.messages,
            tools = request.effectiveTools,
            purpose = request.purpose,
            toolResultImages = request.toolResultImages,
        )
        val httpRequest = Request.Builder()
            .url(ProviderUrls.anthropicMessagesUrl(config.baseUrl))
            .headers(headers)
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        runController.throwIfCancelled()
        onEvent(ProviderEvent.RequestStarted)
        return AuthorizedProviderHttp.executeStreaming(
            AgentHttpClient.modelClient(request.purpose), httpRequest, runController, onEvent,
        ) { response, report ->
            if (!response.isSuccessful) {
                val errorBody = response.peekBody(16_384).string()
                throw AgentModelFailure.http(response.code, errorBody, retryAfter = response.header("Retry-After"))
            }
            val compat = ProtocolCompat.anthropic(config)
            val assistant = AnthropicMessagesStream.read(
                stream = response.body.byteStream(),
                runController = runController,
                origin = ProtocolCompat.replayOrigin(EndpointKind.ANTHROPIC_MESSAGES, config),
                requireThinkingSignature = compat.requiresThinkingSignatureOnToolTurn,
                onEvent = report,
            )
            report(ProviderEvent.Completed(assistant.rawStopReason.ifBlank { null }))
            ProviderResponse(assistant)
        }
    }

    internal fun buildRequestJson(
        config: AgentModelClient.ModelConfig,
        messages: List<AgentMessage>,
        tools: List<AgentToolDefinition> = emptyList(),
        purpose: ProviderRequestPurpose = ProviderRequestPurpose.CHAT,
        toolResultImages: Map<String, List<AgentModelClient.ModelImage>> = emptyMap(),
    ): JSONObject = AnthropicMessagesRequest.build(
        config = config,
        messages = messages,
        tools = tools,
        purpose = purpose,
        toolResultImages = toolResultImages,
    )
}
