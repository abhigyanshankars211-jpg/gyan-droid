package com.mobilerun.portal.gyan.agent

import android.content.Context
import java.io.Closeable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/** On-device generative provider. Returns null when no verified model/runtime is available. */
class LocalLlmProvider(
    context: Context,
    private val executor: Executor = Executor { command -> Thread(command, "gyan-local-llm").start() },
) : AgentProvider, Closeable {
    override val providerName: String = "Gyan Droid On-device LLM"
    private val modelManager = LocalModelManager(context)
    private val runtime = LocalLlmRuntime()
    @Volatile private var loaded = false

    override fun plan(request: AgentRequest): CompletableFuture<AgentPlan?> =
        CompletableFuture.supplyAsync({
            try {
                if (!modelManager.isDownloaded) return@supplyAsync null
                synchronized(this) {
                    if (!loaded) {
                        runtime.load(modelManager.modelFile.absolutePath, 2048)
                        loaded = true
                    }
                }
                val prompt = "You are Gyan AI, a helpful Android assistant. Reply in the same language as the user. Never claim to have performed a device action.\n\nUser: " + request.userText + "\nAssistant:"
                val answer = runtime.generate(prompt, 192).trim()
                if (answer.isBlank()) null else AgentPlan(reply = answer)
            } catch (_: Exception) {
                null
            }
        }, executor)

    override fun close() {
        synchronized(this) { runtime.close(); loaded = false }
    }
}
