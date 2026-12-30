package app.pixelmark.hylo.core.network.demo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.atomic.AtomicBoolean

/**
 * WebSocket factory routing `demo.hylo.invalid` connections to an in-process [DemoGatewayWebSocket]
 * speaking `hermes-gateway-v1`, failing closed for non-demo hosts while [demoState] is active, and
 * delegating to [realFactory] otherwise.
 */
class DemoAwareWebSocketFactory(
    private val realFactory: WebSocket.Factory,
    private val demoState: DemoModeState,
    private val demoGatewayBackend: DemoGatewayBackend,
    private val scope: CoroutineScope,
) : WebSocket.Factory {

    override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket {
        val host = request.url.host
        if (host.equals(DemoModeConstants.DEMO_HOST, ignoreCase = true)) {
            return DemoGatewayWebSocket(
                originalRequest = request,
                listener = listener,
                backend = demoGatewayBackend,
                scope = scope,
            ).also { it.start() }
        }
        if (demoState.isActive) {
            val blocked = NoOpBlockedWebSocket(request)
            scope.launch {
                listener.onFailure(
                    blocked,
                    DemoOfflineBlockedException("Blocked WebSocket to $host in offline demo mode."),
                    null,
                )
            }
            return blocked
        }
        return realFactory.newWebSocket(request, listener)
    }
}

private class NoOpBlockedWebSocket(
    private val originalRequest: Request,
) : WebSocket {
    override fun request(): Request = originalRequest
    override fun queueSize(): Long = 0L
    override fun send(text: String): Boolean = false
    override fun send(bytes: ByteString): Boolean = false
    override fun close(code: Int, reason: String?): Boolean = true
    override fun cancel() = Unit
}

private class DemoGatewayWebSocket(
    private val originalRequest: Request,
    private val listener: WebSocketListener,
    private val backend: DemoGatewayBackend,
    private val scope: CoroutineScope,
) : WebSocket {
    private val closed = AtomicBoolean(false)

    fun start() {
        val syntheticUpgradeResponse = Response.Builder()
            .request(originalRequest)
            .protocol(Protocol.HTTP_1_1)
            .code(101)
            .message("Switching Protocols")
            .build()
        scope.launch {
            if (closed.get()) return@launch
            listener.onOpen(this@DemoGatewayWebSocket, syntheticUpgradeResponse)
            if (!closed.get()) {
                listener.onMessage(this@DemoGatewayWebSocket, backend.buildGatewayReadyJson())
            }
        }
    }

    override fun request(): Request = originalRequest

    override fun queueSize(): Long = 0L

    override fun send(text: String): Boolean {
        if (closed.get()) return false
        scope.launch {
            if (closed.get()) return@launch
            val replyJson = backend.handleRpcFrame(
                rawJson = text,
                emitEvent = { eventJson ->
                    if (!closed.get()) {
                        listener.onMessage(this@DemoGatewayWebSocket, eventJson)
                    }
                },
                streamScope = scope,
            )
            if (replyJson != null && !closed.get()) {
                listener.onMessage(this@DemoGatewayWebSocket, replyJson)
            }
        }
        return true
    }

    override fun send(bytes: ByteString): Boolean = !closed.get()

    override fun close(code: Int, reason: String?): Boolean {
        if (closed.compareAndSet(false, true)) {
            scope.launch {
                listener.onClosed(this@DemoGatewayWebSocket, code, reason ?: "closed")
            }
        }
        return true
    }

    override fun cancel() {
        closed.set(true)
    }
}
