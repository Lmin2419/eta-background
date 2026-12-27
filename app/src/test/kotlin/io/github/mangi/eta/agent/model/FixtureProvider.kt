package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.runtime.AgentRunController

internal fun fixtureProvider(
    block: (ProviderRequest, (ProviderEvent) -> Unit) -> ProviderResponse,
): AgentProviderClient = object : AgentProviderClient {
    override val id = "fixture"
    override val capabilities = ProviderCapabilities(EndpointKind.CHAT_COMPLETIONS, toolResultImages = true)
    override fun complete(
        request: ProviderRequest,
        runController: AgentRunController,
        onEvent: (ProviderEvent) -> Unit,
    ): ProviderResponse = block(request, onEvent)
}
