package com.mobilerun.portal.gyan.agent

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Downloads the optional Qwen3 GGUF into app-private storage; inference needs llama.cpp separately. */
class LocalModelManager(context: Context) {
    private val modelDir = File(context.applicationContext.filesDir, "models")
    val modelFile: File get() = File(modelDir, MODEL_FILENAME)
    val isDownloaded: Boolean get() = modelFile.isFile && modelFile.length() == MODEL_SIZE_BYTES

    fun download(onProgress: (Int) -> Unit = {}): File {
        if (!modelDir.exists() && !modelDir.mkdirs()) throw IllegalStateException("Cannot create private model directory")
        if (isDownloaded && sha256(modelFile) == MODEL_SHA256) return modelFile

        val partial = File(modelDir, "$MODEL_FILENAME.part")
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "GyanDroid/1.0")
            instanceFollowRedirects = true
        }
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) throw IllegalStateException("Model download failed: HTTP " + connection.responseCode)
            val expectedLength = connection.contentLengthLong
            connection.inputStream.use { input ->
                FileOutputStream(partial).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var received = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        received += count
                        if (expectedLength > 0L) onProgress(((received * 100) / expectedLength).toInt().coerceIn(0, 99))
                    }
                    output.fd.sync()
                }
            }
        } finally {
            connection.disconnect()
        }

        if (partial.length() != MODEL_SIZE_BYTES) {
            partial.delete()
            throw IllegalStateException("Downloaded model size did not match expected size")
        }
        if (sha256(partial) != MODEL_SHA256) {
            partial.delete()
            throw IllegalStateException("Model SHA-256 verification failed")
        }
        if (modelFile.exists() && !modelFile.delete()) {
            partial.delete()
            throw IllegalStateException("Cannot replace old model file")
        }
        if (!partial.renameTo(modelFile)) {
            partial.delete()
            throw IllegalStateException("Cannot finalize model download")
        }
        onProgress(100)
        return modelFile
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val MODEL_FILENAME = "Qwen3-1.7B-Q4_K_M.gguf"
        const val MODEL_SIZE_BYTES = 1_282_439_552L
        const val MODEL_SHA256 = "b7a7dfc98e59b4ceb2abaa822c683ec9c2471ff4c54db7536eaa5008c38432af"
        const val MODEL_URL = "https://huggingface.co/tauqir02/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf"
    }
}
