package com.mobilerun.portal.gyan.bridge

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.io.Closeable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.atomic.AtomicLong

/**
 * Authenticated client for the Mobilerun Portal local WebSocket JSON-RPC API.
 *
 * The caller must obtain the token through the Portal's trusted local setup flow.
 * Never log the token or the generated WebSocket URL.
 */
class PortalDeviceBridge(
    endpoint: String = "ws://127.0.0.1:8081/",
    private val authToken: String,
    private val requestTimeoutMs: Long = 10_000L,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
) : Closeable {

    enum class ConnectionState { DISCONNECTED, CONNECTING, CONNECTED, CLOSED }

    private val ids = AtomicLong(0)
    private val pending = ConcurrentHashMap<String, CompletableFuture<JSONObject>>()
    private val timeoutExecutor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var socket: WebSocket? = null
    @Volatile var connectionState: ConnectionState = ConnectionState.DISCONNECTED
        private set

    private val requestUrl = endpoint.toHttpUrl().newBuilder()
        .addQueryParameter("token", authToken)
        .build()

    @Synchronized
    fun connect(): CompletableFuture<Unit> {
        if (connectionState == ConnectionState.CONNECTED) {
            return CompletableFuture.completedFuture(Unit)
        }
        if (connectionState == ConnectionState.CLOSED) {
            return failedFuture(IllegalStateException("Bridge is closed"))
        }
        connectionState = ConnectionState.CONNECTING
        val result = CompletableFuture<Unit>()
        val request = Request.Builder().url(requestUrl).build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                connectionState = ConnectionState.CONNECTED
                result.complete(Unit)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleTextFrame(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                // Binary frames are reserved for transfer payloads. They are not JSON-RPC replies.
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                connectionState = ConnectionState.DISCONNECTED
                failPending("Portal connection closed ($code)")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                connectionState = ConnectionState.DISCONNECTED
                result.completeExceptionally(t)
                failPending("Portal connection failed: ${t.javaClass.simpleName}")
            }
        })
        return result
    }

    /**
     * Sends one JSON-RPC-style method. Restrict methods at the caller's action-policy layer;
     * this transport deliberately does not decide whether an action is safe to execute.
     */
    fun call(method: String, params: JSONObject = JSONObject()): CompletableFuture<JSONObject> {
        if (connectionState != ConnectionState.CONNECTED) {
            return failedFuture(IllegalStateException("Portal is not connected"))
        }
        require(method.isNotBlank()) { "Method must not be blank" }

        val id = ids.incrementAndGet().toString()
        val future = CompletableFuture<JSONObject>()
        pending[id] = future

        val payload = JSONObject()
            .put("id", id)
            .put("method", method)
            .put("params", params)

        if (socket?.send(payload.toString()) != true) {
            pending.remove(id)
            future.completeExceptionally(IllegalStateException("Could not send Portal request"))
            return future
        }

        timeoutExecutor.schedule({
            val expired = pending.remove(id)
            if (expired != null) {
                expired.completeExceptionally(BridgeTimeoutException(method, requestTimeoutMs))
            }
        }, requestTimeoutMs, TimeUnit.MILLISECONDS)
        return future
    }

    private fun handleTextFrame(text: String) {
        val message = try {
            JSONObject(text)
        } catch (_: Exception) {
            return // Ignore unsolicited non-JSON frames; do not crash the reader callback.
        }

        val id = message.opt("id")?.toString() ?: return
        val future = pending.remove(id) ?: return // Unsolicited device events are not RPC replies.
        if (message.optString("status") == "success") {
            future.complete(message)
        } else {
            future.completeExceptionally(
                PortalRequestException(message.optString("error", "Portal request failed"))
            )
        }
    }

    private fun failPending(reason: String) {
        val exception = IllegalStateException(reason)
        pending.values.forEach { it.completeExceptionally(exception) }
        pending.clear()
    }

    @Synchronized
    override fun close() {
        if (connectionState == ConnectionState.CLOSED) return
        connectionState = ConnectionState.CLOSED
        failPending("Bridge closed")
        socket?.close(1000, "Gyan Droid bridge closed")
        socket = null
        timeoutExecutor.shutdownNow()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }
}

private fun <T> failedFuture(error: Throwable): CompletableFuture<T> =
    CompletableFuture<T>().also { it.completeExceptionally(error) }

class BridgeTimeoutException(method: String, timeoutMs: Long) :
    RuntimeException("Portal method '$method' timed out after ${timeoutMs}ms")

class PortalRequestException(message: String) : RuntimeException(message)
