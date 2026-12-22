package com.mobilerun.portal.gyan.agent

import java.util.concurrent.CompletableFuture

data class AgentRequest(
    val userText: String,
    val deviceContext: String? = null,
)

data class AgentPlan(
    val reply: String,
    val command: DeviceCommand? = null,
)

/** Implementations must return null when unavailable so the next provider can be tried. */
interface AgentProvider {
    val providerName: String
    fun plan(request: AgentRequest): CompletableFuture<AgentPlan?>
}

/**
 * Hybrid provider chain. Put the preferred cloud provider first and an on-device provider
 * second. A provider error or null result automatically falls through to the next provider.
 */
class HybridAgentEngine(
    private val providers: List<AgentProvider>,
) {
    fun plan(request: AgentRequest): CompletableFuture<AgentPlan> {
        val result = CompletableFuture<AgentPlan>()
        tryProvider(0, request, result, mutableListOf())
        return result
    }

    private fun tryProvider(
        index: Int,
        request: AgentRequest,
        result: CompletableFuture<AgentPlan>,
        failures: MutableList<String>,
    ) {
        if (index >= providers.size) {
            result.complete(
                AgentPlan(
                    reply = if (failures.isEmpty()) {
                        "AI providers are not configured yet."
                    } else {
                        "AI providers are currently unavailable. Please try again."
                    }
                )
            )
            return
        }

        val provider = providers[index]
        val attempt = try {
            provider.plan(request)
        } catch (error: Throwable) {
            failures.add(provider.providerName)
            tryProvider(index + 1, request, result, failures)
            return
        }

        attempt.whenComplete { plan, error ->
            if (error == null && plan != null) {
                result.complete(plan)
            } else {
                failures.add(provider.providerName)
                tryProvider(index + 1, request, result, failures)
            }
        }
    }
}
