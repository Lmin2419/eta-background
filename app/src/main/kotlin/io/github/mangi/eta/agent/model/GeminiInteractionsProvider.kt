package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.runtime.AgentRunController
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

internal object GeminiInteractionsProvider : AgentProviderClient {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override val id: String = "gemini_interactions"
    override val capabilities = ProviderCapabilities(
        endpoint = EndpointKind.GEMINI_INTERACTIONS,
        toolResultImages = false,
    )

    override fun complete(
        request: ProviderRequest,
        runController: AgentRunController,
        onEvent: (ProviderEvent) -> Unit,
    ): ProviderResponse {
        val config = request.effectiveConfig
        val headers = Headers.Builder()
            .apply {
                if (config.apiKey.isNotBlank()) add("x-goog-api-key", config.apiKey)
                ProviderRequestHeaders.mergeInto(this, config.baseUrl, config.customHeaders, request.sessionId)
                set("Content-Type", "application/json; charset=utf-8")
                set("Accept", "text/event-stream")
            }.build()
        val httpRequest = Request.Builder().url(ProviderUrls.geminiInteractionsUrl(config.baseUrl))
            .headers(headers)
            .post(GeminiInteractionsRequest.build(config, request.messages, request.effectiveTools, request.purpose)
                .toString().toRequestBody(jsonMediaType))
            .build()
        runController.throwIfCancelled()
        onEvent(ProviderEvent.RequestStarted)
        return AuthorizedProviderHttp.executeStreaming(
            AgentHttpClient.modelClient(request.purpose), httpRequest, runController, onEvent,
        ) { response, report ->
            if (!response.isSuccessful) throw AgentModelFailure.http(
                response.code, response.peekBody(16_384).string(), retryAfter = response.header("Retry-After"), includeParameterDetails = true,
            )
            val assistant = GeminiInteractionsStream(
                onEvent = report,
                origin = ProtocolCompat.replayOrigin(EndpointKind.GEMINI_INTERACTIONS, config),
            ).read(response.body.byteStream(), runController)
            report(ProviderEvent.Completed(assistant.rawStopReason.ifBlank { null }))
            ProviderResponse(assistant)
        }
    }
}
