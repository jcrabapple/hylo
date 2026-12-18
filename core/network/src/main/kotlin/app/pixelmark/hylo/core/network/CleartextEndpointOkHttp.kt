package app.pixelmark.hylo.core.network

import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import app.pixelmark.hylo.core.security.EndpointRejectionReason
import app.pixelmark.hylo.core.security.EndpointSecurityException
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * Per-request OkHttp tag carrying the caller's explicit private-IP cleartext opt-in (`D11`).
 *
 * Untagged cleartext (`http://` / `ws://`) requests on Hylo's shared [OkHttpClient] fail closed by
 * default before DNS resolution or TCP socket creation.
 */
data class CleartextRequestPolicy(
    val allowPrivateCleartext: Boolean,
)

fun Request.Builder.withCleartextPolicy(
    allowPrivateCleartext: Boolean,
): Request.Builder = tag(
    CleartextRequestPolicy::class.java,
    CleartextRequestPolicy(allowPrivateCleartext = allowPrivateCleartext),
)

internal data class ActiveCleartextCallContext(
    val isCleartext: Boolean,
    val allowPrivateCleartext: Boolean,
)

/**
 * Application-layer OkHttp [Interceptor] that rejects unopted cleartext requests pre-DNS and binds
 * the active request's scheme + opt-in policy onto a thread-scoped context consumed by
 * [CleartextEnforcingDns] on the same synchronous OkHttp interceptor chain.
 */
class CleartextEnforcingInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val isCleartext = !request.isHttps
        val allowPrivateCleartext =
            request.tag(CleartextRequestPolicy::class.java)?.allowPrivateCleartext ?: false

        if (isCleartext && !allowPrivateCleartext) {
            throw blockedCleartextIoException(
                EndpointSecurityException(
                    reason = EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN,
                    message = "HTTPS is required unless 'Allow private LAN or Tailscale HTTP' is enabled.",
                ),
            )
        }

        val previous = activeContext.get()
        activeContext.set(
            ActiveCleartextCallContext(
                isCleartext = isCleartext,
                allowPrivateCleartext = allowPrivateCleartext,
            ),
        )
        return try {
            chain.proceed(request)
        } finally {
            if (previous == null) {
                activeContext.remove()
            } else {
                activeContext.set(previous)
            }
        }
    }

    companion object {
        private val activeContext = ThreadLocal<ActiveCleartextCallContext?>()

        internal fun currentContext(): ActiveCleartextCallContext? = activeContext.get()
    }
}

/**
 * Validator-aware OkHttp [Dns] that enforces [EndpointSecurityValidator.resolveForConnect] at
 * socket connect time (`D11`), closing DNS-rebinding TOCTOU windows between pre-flight validation
 * and TCP connection establishment.
 *
 * When invoked directly outside an [OkHttpClient] interceptor chain (e.g. direct unit tests),
 * defaults to strict HTTPS / no cleartext opt-in so uncontextualized calls always fail closed.
 */
class CleartextEnforcingDns(
    private val validator: EndpointSecurityValidator,
) : Dns {

    @Throws(UnknownHostException::class)
    override fun lookup(hostname: String): List<InetAddress> {
        val callContext = CleartextEnforcingInterceptor.currentContext()
        val isCleartext = callContext?.isCleartext ?: true
        val allowPrivateCleartext = callContext?.allowPrivateCleartext ?: false
        return try {
            validator.resolveForConnect(
                host = hostname,
                isCleartext = isCleartext,
                allowPrivateCleartext = allowPrivateCleartext,
            )
        } catch (securityEx: EndpointSecurityException) {
            throw UnknownHostException(securityEx.message).apply {
                initCause(securityEx)
            }
        }
    }
}

/**
 * Network-layer OkHttp [Interceptor] providing defense-in-depth on pooled keep-alive sockets by
 * verifying the connected peer [InetAddress] satisfies [EndpointSecurityValidator.isPermittedCleartextAddress]
 * before writing any cleartext HTTP request bytes.
 */
class CleartextPeerVerificationInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.isHttps) {
            val allowPrivateCleartext =
                request.tag(CleartextRequestPolicy::class.java)?.allowPrivateCleartext ?: false
            if (!allowPrivateCleartext) {
                throw blockedCleartextIoException(
                    EndpointSecurityException(
                        reason = EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN,
                        message = "HTTPS is required unless 'Allow private LAN or Tailscale HTTP' is enabled.",
                    ),
                )
            }
            val peerAddress = chain.connection()?.route()?.socketAddress?.address
            if (peerAddress == null || !EndpointSecurityValidator.isPermittedCleartextAddress(peerAddress)) {
                throw blockedCleartextIoException(
                    EndpointSecurityException(
                        reason = EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN,
                        message = "Cleartext HTTP is permitted only on loopback, RFC1918 private LAN, IPv6 ULA (fc00::/7), or Tailscale CGNAT (100.64.0.0/10).",
                    ),
                )
            }
        }
        return chain.proceed(request)
    }
}

fun OkHttpClient.Builder.enforceCleartextEndpointSecurity(
    validator: EndpointSecurityValidator,
): OkHttpClient.Builder = apply {
    if (interceptors().none { it is CleartextEnforcingInterceptor }) {
        addInterceptor(CleartextEnforcingInterceptor())
    }
    if (networkInterceptors().none { it is CleartextPeerVerificationInterceptor }) {
        addNetworkInterceptor(CleartextPeerVerificationInterceptor())
    }
    dns(CleartextEnforcingDns(validator))
}

internal fun blockedCleartextIoException(cause: EndpointSecurityException): IOException =
    IOException(cause.message, cause)

internal fun findEndpointSecurityCause(throwable: Throwable?): EndpointSecurityException? {
    var cursor = throwable
    var depth = 0
    while (cursor != null && depth < 6) {
        if (cursor is EndpointSecurityException) {
            return cursor
        }
        for (suppressed in cursor.suppressed) {
            if (suppressed is EndpointSecurityException) {
                return suppressed
            }
        }
        cursor = cursor.cause
        depth++
    }
    return null
}
