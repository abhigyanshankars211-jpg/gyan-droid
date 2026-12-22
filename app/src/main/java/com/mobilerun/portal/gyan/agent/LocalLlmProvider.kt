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
    private var runtime: LocalLlmRuntime? = null
    @Volatile private var loaded = false

    override fun plan(request: AgentRequest): CompletableFuture<AgentPlan?> =
        CompletableFuture.supplyAsync({
            try {
                if (!modelManager.isDownloaded) return@supplyAsync null
                synchronized(this) {
                    if (!loaded) {
                        val engine = runtime ?: LocalLlmRuntime().also { runtime = it }
                        engine.load(modelManager.modelFile.absolutePath, 2048)
                        loaded = true
                    }
                }
                val answer = runtime?.generate(request.userText.take(2500), 192)?.trim().orEmpty()
                if (answer.isBlank()) null else AgentPlan(reply = answer)
            } catch (_: Throwable) {
                null
            }
        }, executor)

    override fun close() {
        synchronized(this) { runtime?.close(); runtime = null; loaded = false }
    }
}
