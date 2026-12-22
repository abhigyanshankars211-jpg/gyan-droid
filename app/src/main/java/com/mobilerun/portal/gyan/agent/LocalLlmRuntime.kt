package com.mobilerun.portal.gyan.agent

import java.io.Closeable

/** JNI wrapper around the pinned llama.cpp CPU runtime. Native work must run off the UI thread. */
class LocalLlmRuntime : Closeable {
    private var handle: Long = 0L
    @Synchronized fun load(modelPath: String, contextSize: Int = 2048) {
        if (handle != 0L) return
        check(modelPath.isNotBlank()) { "Model path is empty" }
        val loaded = nativeCreate(modelPath, contextSize)
        check(loaded != 0L) { "llama.cpp could not load the GGUF model" }
        handle = loaded
    }
    @Synchronized fun generate(prompt: String, maxTokens: Int = 192): String {
        check(handle != 0L) { "Local model is not loaded" }
        require(prompt.isNotBlank()) { "Prompt is empty" }
        return nativeGenerate(handle, prompt, maxTokens)
    }
    @Synchronized override fun close() {
        if (handle != 0L) { nativeDestroy(handle); handle = 0L }
    }
    private external fun nativeCreate(modelPath: String, contextSize: Int): Long
    private external fun nativeGenerate(handle: Long, prompt: String, maxTokens: Int): String
    private external fun nativeDestroy(handle: Long)
    companion object {
        init { System.loadLibrary("gyan_llm") }
    }
}
