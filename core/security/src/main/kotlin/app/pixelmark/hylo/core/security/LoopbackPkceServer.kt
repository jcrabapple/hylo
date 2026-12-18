package app.pixelmark.hylo.core.security

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

open class LoopbackPkceException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

class PkceStateMismatchException(
    message: String = "OAuth callback state did not match expected PKCE session state",
) : LoopbackPkceException(message)

class LoopbackPkceTimeoutException(
    message: String = "Timed out waiting for native PKCE callback",
) : LoopbackPkceException(message)

class LoopbackPkceClosedException(
    message: String = "Loopback PKCE listener closed before authorization completed",
    cause: Throwable? = null,
) : LoopbackPkceException(message, cause)

sealed interface LoopbackCallbackResult {
    data class Authorized(
        val code: String,
        val codeVerifier: String,
        val redirectUri: String,
    ) : LoopbackCallbackResult {
        override fun toString(): String =
            "Authorized(code=[REDACTED], codeVerifier=[REDACTED], redirectUri=$redirectUri)"
    }

    data class OAuthError(
        val error: String,
        val errorDescription: String? = null,
    ) : LoopbackCallbackResult
}

/**
 * Active single-use RFC 8252 loopback callback listener bound strictly to `127.0.0.1:<port>` (`D8`).
 */
class LoopbackPkceSession internal constructor(
    private val serverSocket: ServerSocket,
    val challenge: PkceChallenge,
    private val timeoutMs: Long,
    private val ioDispatcher: CoroutineDispatcher,
    private val clientReadTimeoutMs: Int = DEFAULT_CLIENT_READ_TIMEOUT_MS,
) : Closeable {

    private val closed = AtomicBoolean(false)

    val port: Int = serverSocket.localPort

    /** Canonical RFC 8252 IP-literal redirect URI required by Hermes Gateway `/auth/native/authorize`. */
    val redirectUri: String = "http://127.0.0.1:$port$CALLBACK_PATH"

    val isClosed: Boolean
        get() = closed.get() || serverSocket.isClosed

    fun buildAuthorizeUrl(
        baseUrl: String,
        provider: String,
    ): String = PkceChallengeGenerator.buildNativeAuthorizeUrl(
        baseUrl = baseUrl,
        provider = provider,
        redirectUri = redirectUri,
        challenge = challenge,
    )

    suspend fun awaitCallback(): LoopbackCallbackResult = coroutineScope {
        val sessionJob = currentCoroutineContext().job
        val cancelWatcher = launch(Dispatchers.Unconfined) {
            try {
                awaitCancellation()
            } finally {
                close()
            }
        }
        try {
            withContext(ioDispatcher) {
                coroutineScope {
                    val resultDeferred = CompletableDeferred<LoopbackCallbackResult>()
                    val clientSlots = Semaphore(MAX_CONCURRENT_CLIENTS)
                    val activeSockets = ConcurrentHashMap.newKeySet<Socket>()
                    val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)

                    try {
                        while (isActive && !closed.get() && !resultDeferred.isCompleted) {
                            val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime())
                            if (remainingMs <= 0L) {
                                close()
                                throw LoopbackPkceTimeoutException()
                            }
                            serverSocket.soTimeout = remainingMs.coerceIn(1L, MAX_SO_TIMEOUT_MS).toInt()

                            val clientSocket = try {
                                serverSocket.accept()
                            } catch (_: SocketTimeoutException) {
                                if (resultDeferred.isCompleted) break
                                if (deadlineNanos - System.nanoTime() <= 0L) {
                                    close()
                                    throw LoopbackPkceTimeoutException()
                                }
                                continue
                            } catch (e: SocketException) {
                                if (resultDeferred.isCompleted) break
                                sessionJob.ensureActive()
                                if (closed.get()) {
                                    throw LoopbackPkceClosedException(cause = e)
                                }
                                throw e
                            }

                            val postAcceptRemainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime())
                            if (postAcceptRemainingMs <= 0L) {
                                runCatching { clientSocket.close() }
                                if (resultDeferred.isCompleted) break
                                close()
                                throw LoopbackPkceTimeoutException()
                            }

                            if (!clientSlots.tryAcquire()) {
                                runCatching { clientSocket.close() }
                                continue
                            }

                            val effectiveReadTimeoutMs = minOf(
                                clientReadTimeoutMs.toLong(),
                                postAcceptRemainingMs,
                            ).coerceIn(1L, MAX_SO_TIMEOUT_MS).toInt()

                            activeSockets.add(clientSocket)
                            launch(ioDispatcher) {
                                try {
                                    val outcome = try {
                                        handleClientConnection(clientSocket, effectiveReadTimeoutMs)
                                    } catch (_: IOException) {
                                        // Ignore speculative browser TCP preconnects, stalled probes, or aborts.
                                        null
                                    }
                                    if (outcome != null && resultDeferred.complete(outcome)) {
                                        close()
                                    }
                                } finally {
                                    activeSockets.remove(clientSocket)
                                    runCatching { clientSocket.close() }
                                    clientSlots.release()
                                }
                            }
                        }

                        if (resultDeferred.isCompleted) {
                            resultDeferred.await()
                        } else {
                            sessionJob.ensureActive()
                            throw LoopbackPkceClosedException()
                        }
                    } finally {
                        activeSockets.forEach { sock -> runCatching { sock.close() } }
                        activeSockets.clear()
                    }
                }
            }
        } finally {
            cancelWatcher.cancel()
            close()
        }
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            runCatching { serverSocket.close() }
        }
    }

    private fun handleClientConnection(
        socket: Socket,
        readTimeoutMs: Int,
    ): LoopbackCallbackResult? {
        socket.soTimeout = readTimeoutMs
        val input = BufferedInputStream(socket.getInputStream(), 4_096)

        val requestLine = when (val firstLine = readBoundedAsciiLine(input, MAX_LINE_BYTES)) {
            BoundedLineResult.Eof -> return null
            BoundedLineResult.TooLong -> {
                writeHttpResponseSafe(
                    socket = socket,
                    statusLine = "400 Bad Request",
                    contentType = "text/plain; charset=utf-8",
                    body = "Request line exceeds maximum length.",
                )
                return null
            }
            is BoundedLineResult.Line -> firstLine.text
        }
        if (requestLine.isBlank()) return null

        // Drain request headers up to CRLF blank line with per-line length bound so closing avoids TCP RST.
        var headerCount = 0
        while (headerCount < MAX_HEADER_LINES) {
            when (val headerLine = readBoundedAsciiLine(input, MAX_LINE_BYTES)) {
                BoundedLineResult.Eof -> break
                BoundedLineResult.TooLong -> {
                    writeHttpResponseSafe(
                        socket = socket,
                        statusLine = "400 Bad Request",
                        contentType = "text/plain; charset=utf-8",
                        body = "Header line exceeds maximum length.",
                    )
                    return null
                }
                is BoundedLineResult.Line -> {
                    if (headerLine.text.isEmpty()) break
                    headerCount++
                }
            }
        }

        val parts = requestLine.split(' ')
        if (parts.size < 2) {
            writeHttpResponseSafe(
                socket = socket,
                statusLine = "400 Bad Request",
                contentType = "text/plain; charset=utf-8",
                body = "Malformed HTTP request",
            )
            return null
        }

        val method = parts[0]
        val rawTarget = parts[1]
        if (method != "GET") {
            writeHttpResponseSafe(
                socket = socket,
                statusLine = "405 Method Not Allowed",
                contentType = "text/plain; charset=utf-8",
                body = "Method Not Allowed",
            )
            return null
        }

        val path = rawTarget.substringBefore('?')
        if (path != CALLBACK_PATH) {
            writeHttpResponseSafe(
                socket = socket,
                statusLine = "404 Not Found",
                contentType = "text/plain; charset=utf-8",
                body = "Not Found",
            )
            return null
        }

        val rawQuery = rawTarget.substringAfter('?', missingDelimiterValue = "")
        val queryParams = parseQueryParamsOrNull(rawQuery)
        if (queryParams == null) {
            writeHttpResponseSafe(
                socket = socket,
                statusLine = "400 Bad Request",
                contentType = "text/plain; charset=utf-8",
                body = "Malformed OAuth callback query parameters.",
            )
            return null
        }
        val receivedState = queryParams["state"]

        if (!verifyStateConstantTime(expected = challenge.state, actual = receivedState)) {
            writeHttpResponseSafe(
                socket = socket,
                statusLine = "400 Bad Request",
                contentType = "text/plain; charset=utf-8",
                body = "Invalid OAuth state (CSRF verification failed).",
            )
            return null
        }

        val oauthError = queryParams["error"]
        if (!oauthError.isNullOrBlank()) {
            val description = queryParams["error_description"]
            writeHttpResponseSafe(
                socket = socket,
                statusLine = "400 Bad Request",
                contentType = "text/html; charset=utf-8",
                body = buildBounceHtml(
                    headline = "Sign-in could not be completed",
                    detail = "You can return to Hylo and retry.",
                ),
            )
            return LoopbackCallbackResult.OAuthError(
                error = oauthError,
                errorDescription = description,
            )
        }

        val code = queryParams["code"]
        if (code.isNullOrBlank()) {
            writeHttpResponseSafe(
                socket = socket,
                statusLine = "400 Bad Request",
                contentType = "text/plain; charset=utf-8",
                body = "Missing authorization code.",
            )
            return null
        }

        writeHttpResponseSafe(
            socket = socket,
            statusLine = "200 OK",
            contentType = "text/html; charset=utf-8",
            body = buildBounceHtml(
                headline = "Signed in to Hermes Gateway",
                detail = "Returning to Hylo...",
            ),
        )
        return LoopbackCallbackResult.Authorized(
            code = code,
            codeVerifier = challenge.codeVerifier,
            redirectUri = redirectUri,
        )
    }

    private fun writeHttpResponseSafe(
        socket: Socket,
        statusLine: String,
        contentType: String,
        body: String,
    ) {
        runCatching {
            writeHttpResponse(
                socket = socket,
                statusLine = statusLine,
                contentType = contentType,
                body = body,
            )
        }
    }

    private fun writeHttpResponse(
        socket: Socket,
        statusLine: String,
        contentType: String,
        body: String,
    ) {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 ").append(statusLine).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }.toByteArray(Charsets.US_ASCII)

        val out = socket.getOutputStream()
        out.write(headers)
        out.write(bodyBytes)
        out.flush()
        runCatching { socket.shutdownOutput() }
    }

    companion object {
        const val CALLBACK_PATH = "/cb"
        const val HYLO_AUTH_COMPLETE_INTENT_URI =
            "intent://auth-complete#Intent;scheme=hylo;package=app.pixelmark.hylo;end"

        const val DEFAULT_CLIENT_READ_TIMEOUT_MS = 2_000
        const val MAX_LINE_BYTES = 8_192
        private const val MAX_HEADER_LINES = 64
        private const val MAX_CONCURRENT_CLIENTS = 8
        private val MAX_SO_TIMEOUT_MS = Int.MAX_VALUE.toLong()

        private sealed interface BoundedLineResult {
            data object Eof : BoundedLineResult
            data object TooLong : BoundedLineResult
            data class Line(val text: String) : BoundedLineResult
        }

        private fun readBoundedAsciiLine(
            input: InputStream,
            maxBytes: Int,
        ): BoundedLineResult {
            val buffer = ByteArrayOutputStream(minOf(256, maxBytes))
            var sawAnyByte = false
            while (true) {
                val byteVal = input.read()
                if (byteVal == -1) {
                    return if (!sawAnyByte) {
                        BoundedLineResult.Eof
                    } else {
                        BoundedLineResult.Line(buffer.toString(Charsets.US_ASCII.name()))
                    }
                }
                sawAnyByte = true
                if (byteVal == '\n'.code) {
                    return BoundedLineResult.Line(buffer.toString(Charsets.US_ASCII.name()))
                }
                if (byteVal == '\r'.code) {
                    continue
                }
                if (buffer.size() >= maxBytes) {
                    return BoundedLineResult.TooLong
                }
                buffer.write(byteVal)
            }
        }

        internal fun verifyStateConstantTime(
            expected: String,
            actual: String?,
        ): Boolean {
            if (expected.isEmpty() || actual.isNullOrEmpty()) return false
            val expectedBytes = expected.toByteArray(Charsets.UTF_8)
            val actualBytes = actual.toByteArray(Charsets.UTF_8)
            return MessageDigest.isEqual(expectedBytes, actualBytes)
        }

        private fun parseQueryParamsOrNull(rawQuery: String): Map<String, String>? {
            if (rawQuery.isBlank()) return emptyMap()
            return try {
                val map = LinkedHashMap<String, String>()
                for (segment in rawQuery.split('&')) {
                    if (segment.isEmpty()) continue
                    val eq = segment.indexOf('=')
                    val rawKey = if (eq >= 0) segment.substring(0, eq) else segment
                    val rawVal = if (eq >= 0) segment.substring(eq + 1) else ""
                    val key = URLDecoder.decode(rawKey, "UTF-8")
                    val value = URLDecoder.decode(rawVal, "UTF-8")
                    map[key] = value
                }
                map
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private fun buildBounceHtml(
            headline: String,
            detail: String,
        ): String = """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>Hylo Authentication</title>
              <style>
                body { font-family: system-ui, sans-serif; margin: 2rem; text-align: center; background: #121216; color: #F2F2F7; }
                .btn { display: inline-block; margin-top: 1.25rem; padding: 0.85rem 1.5rem; border-radius: 999px; background: #6246EA; color: #FFFFFF; text-decoration: none; font-weight: 600; }
              </style>
              <script>
                window.location.replace("$HYLO_AUTH_COMPLETE_INTENT_URI");
              </script>
            </head>
            <body>
              <h1>$headline</h1>
              <p>$detail</p>
              <a class="btn" href="$HYLO_AUTH_COMPLETE_INTENT_URI">Return to Hylo</a>
            </body>
            </html>
        """.trimIndent()
    }
}

/**
 * Factory and manager for RFC 8252 loopback PKCE callback sessions (`D8`).
 */
@Singleton
class LoopbackPkceServer(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    @Inject
    constructor() : this(ioDispatcher = Dispatchers.IO)

    fun start(
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        challenge: PkceChallenge = PkceChallengeGenerator.generate(),
        clientReadTimeoutMs: Int = LoopbackPkceSession.DEFAULT_CLIENT_READ_TIMEOUT_MS,
    ): LoopbackPkceSession {
        require(timeoutMs > 0L) { "PKCE loopback timeoutMs must be positive" }
        require(clientReadTimeoutMs > 0) { "PKCE clientReadTimeoutMs must be positive" }
        val loopbackAddr = InetAddress.getByName("127.0.0.1")
        val serverSocket = ServerSocket(0, LISTEN_BACKLOG, loopbackAddr)
        return LoopbackPkceSession(
            serverSocket = serverSocket,
            challenge = challenge,
            timeoutMs = timeoutMs,
            ioDispatcher = ioDispatcher,
            clientReadTimeoutMs = clientReadTimeoutMs,
        )
    }

    companion object {
        /** 10-minute default PKCE browser completion window (`D8`). */
        const val DEFAULT_TIMEOUT_MS: Long = 10L * 60L * 1_000L
        private const val LISTEN_BACKLOG: Int = 8
    }
}
