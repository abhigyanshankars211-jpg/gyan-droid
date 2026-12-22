package com.mobilerun.portal.gyan.agent

import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/**
 * Offline fallback backed by the conservative phrase interpreter.
 * This is a deterministic local provider, not a generative local LLM.
 */
class LocalInterpreterProvider(
    private val interpreter: LocalCommandInterpreter = LocalCommandInterpreter(),
    private val executor: Executor = Executor { command -> Thread(command, "gyan-local-agent").start() },
) : AgentProvider {
    override val providerName: String = "Gyan Droid Offline Commands"

    override fun plan(request: AgentRequest): CompletableFuture<AgentPlan?> =
        CompletableFuture.supplyAsync({ interpreter.parse(request.userText) }, executor)
}
