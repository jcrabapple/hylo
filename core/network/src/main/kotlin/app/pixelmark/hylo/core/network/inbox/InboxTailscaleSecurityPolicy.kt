package app.pixelmark.hylo.core.network.inbox

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * Redacts Bearer tokens, Hermes Inbox device tokens (`hi_*`), and pairing codes (`hp_*`)
 * from exception and diagnostic messages.
 */
object InboxSecretRedactor {
    private val TOKEN_REGEX = Regex(
        """(?i)(Bearer\s+[A-Za-z0-9._\-~+/]+=*|hi_[A-Za-z0-9._\-]+_[A-Za-z0-9._\-]+|hp_[A-Za-z0-9._\-]+)""",
    )

    fun redact(text: String): String = TOKEN_REGEX.replace(text, "<redacted>")
}

/**
 * Thrown when a Hermes Inbox request violates HTTPS-by-default or post-DNS LAN/Tailscale policy.
 */
class InboxSecurityPolicyException(
    rawMessage: String,
    cause: Throwable? = null,
) : IOException(InboxSecretRedactor.redact(rawMessage), cause)

/**
 * Thrown when an HTTP 301-308 redirect targets Cloudflare Access login instead of Hermes Inbox.
 */
class InboxCloudflareAccessRequiredException(
    val location: String,
) : IOException("Cloudflare Access authentication required (redirected to $location)")

/**
 * Enforces HTTPS-by-default and post-DNS RFC1918 + Tailscale CGNAT (`100.64.0.0/10`) + loopback
 * cleartext guards for Hermes Inbox endpoints.
 *
 * - HTTPS is always allowed (modulo malformed URLs or embedded userinfo credentials).
 * - Cleartext HTTP is rejected by default (`allowInsecureLanHttp = false`).
 * - When `allowInsecureLanHttp = true`, HTTP is allowed ONLY if both the URL host and every
 *   DNS-resolved / connected peer IP lie in:
 *   - RFC1918 private IPv4 (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`)
 *   - Tailscale CGNAT (`100.64.0.0/10`)
 *   - Loopback (`127.0.0.0/8`, `::1`, `localhost`)
 * - Public IPs and public hostnames are ALWAYS rejected for cleartext HTTP, even when
 *   `allowInsecureLanHttp = true`.
 * - `CF-Access-Client-Id` / `CF-Access-Client-Secret` headers are strictly restricted to HTTPS.
 */
object InboxTailscaleSecurityPolicy {
    internal const val CF_ACCESS_CLIENT_ID_HEADER = "CF-Access-Client-Id"
    internal const val CF_ACCESS_CLIENT_SECRET_HEADER = "CF-Access-Client-Secret"

    private val IPV4_REGEX = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

    fun validateUrl(
        rawUrl: String,
        allowInsecureLanHttp: Boolean = false,
    ) {
        val httpUrl = rawUrl.toHttpUrlOrNull()
            ?: throw InboxSecurityPolicyException("Malformed Hermes Inbox URL: $rawUrl")
        if (httpUrl.username.isNotEmpty() || httpUrl.password.isNotEmpty()) {
            throw InboxSecurityPolicyException("URL userinfo credentials are forbidden: ${httpUrl.host}")
        }
        if (httpUrl.isHttps) return

        val host = httpUrl.host.removeSurrounding("[", "]")
        if (!allowInsecureLanHttp) {
            throw InboxSecurityPolicyException(
                "Cleartext HTTP is blocked for '$host' (HTTPS required unless LAN HTTP is enabled)",
            )
        }

        if (isLoopbackHost(host)) return

        val ipv4 = parseIpv4(host)
        if (ipv4 != null) {
            if (!isRfc1918(ipv4) && !isTailscaleCgnat(ipv4) && !isLoopbackIpv4(ipv4)) {
                throw InboxSecurityPolicyException("Cleartext HTTP forbidden for public IPv4 '$host'")
            }
            return
        }

        if (host.contains(':')) {
            val addr = parseIpv6Literal(host)
            if (addr == null || !isPermittedLanAddress(addr)) {
                throw InboxSecurityPolicyException("Cleartext HTTP forbidden for non-private IPv6 literal '$host'")
            }
            return
        }

        if (!isLocalOrTailscaleHostname(host)) {
            throw InboxSecurityPolicyException("Cleartext HTTP blocked for public hostname '$host'")
        }
    }

    fun validateResolvedAddress(
        address: InetAddress,
        allowInsecureLanHttp: Boolean,
    ) {
        if (!allowInsecureLanHttp) {
            throw InboxSecurityPolicyException(
                "Cleartext HTTP blocked post-DNS to ${address.hostAddress}",
            )
        }
        if (address.isLoopbackAddress) return

        val allowed = when (address) {
            is Inet4Address -> isRfc1918(address.address) || isTailscaleCgnat(address.address)
            is Inet6Address -> isPermittedIpv6(address)
            else -> false
        }
        if (!allowed) {
            throw InboxSecurityPolicyException(
                "Cleartext HTTP refused post-DNS: ${address.hostAddress} is outside RFC1918, IPv6 ULA (fc00::/7), 100.64.0.0/10, and loopback",
            )
        }
    }

    fun isLoopbackHost(host: String): Boolean {
        val canonical = host.removeSurrounding("[", "]").lowercase()
        if (canonical == "localhost" || canonical == "::1" || canonical == "0:0:0:0:0:0:0:1") {
            return true
        }
        val ipv4 = parseIpv4(canonical) ?: return false
        return isLoopbackIpv4(ipv4)
    }

    fun isPermittedLanAddress(address: InetAddress): Boolean {
        if (address.isLoopbackAddress) return true
        return when (address) {
            is Inet4Address -> isRfc1918(address.address) || isTailscaleCgnat(address.address)
            is Inet6Address -> isPermittedIpv6(address)
            else -> false
        }
    }

    private val IPV6_LITERAL_REGEX = Regex("""^[0-9a-fA-F:.]+$""")

    private fun parseIpv6Literal(host: String): InetAddress? {
        val canonical = host.removeSurrounding("[", "]").trim()
        if (canonical.isEmpty() || !canonical.contains(':') || !IPV6_LITERAL_REGEX.matches(canonical)) {
            return null
        }
        return runCatching { InetAddress.getByName("[$canonical]") }.getOrNull()
    }

    private fun isPermittedIpv6(address: Inet6Address): Boolean {
        val bytes = address.address
        if (bytes.size != 16) return false
        if (address.isLoopbackAddress) return true

        // IPv4-mapped IPv6 ::ffff:w.x.y.z
        val isIpv4Mapped = (0 until 10).all { bytes[it].toInt() == 0 } &&
            (bytes[10].toInt() and 0xFF) == 0xFF &&
            (bytes[11].toInt() and 0xFF) == 0xFF
        if (isIpv4Mapped) {
            val v4 = bytes.copyOfRange(12, 16)
            return isLoopbackIpv4(v4) || isRfc1918(v4) || isTailscaleCgnat(v4)
        }

        // RFC 4193 IPv6 Unique Local Address (ULA): fc00::/7 (covers Tailscale fd7a:115c:a1e0::/48)
        val b0 = bytes[0].toInt() and 0xFF
        return (b0 and 0xFE) == 0xFC
    }

    internal fun parseIpv4(host: String): ByteArray? {
        val match = IPV4_REGEX.matchEntire(host.trim()) ?: return null
        val out = ByteArray(4)
        for (index in 0..3) {
            val octet = match.groupValues[index + 1].toIntOrNull() ?: return null
            if (octet !in 0..255) return null
            out[index] = octet.toByte()
        }
        return out
    }

    private fun isLoopbackIpv4(bytes: ByteArray): Boolean =
        (bytes[0].toInt() and 0xFF) == 127

    private fun isRfc1918(bytes: ByteArray): Boolean {
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        return b0 == 10 ||
            (b0 == 172 && (b1 and 0xF0) == 16) ||
            (b0 == 192 && b1 == 168)
    }

    private fun isTailscaleCgnat(bytes: ByteArray): Boolean {
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        return b0 == 100 && (b1 and 0xC0) == 64
    }

    private fun isLocalOrTailscaleHostname(host: String): Boolean {
        val lower = host.lowercase().trimEnd('.')
        if (lower.isEmpty()) return false
        return lower.endsWith(".local") ||
            lower.endsWith(".lan") ||
            lower.endsWith(".home.arpa") ||
            lower.endsWith(".ts.net") ||
            !lower.contains('.')
    }
}

/**
 * DNS resolver wrapper that verifies every resolved [InetAddress] against
 * [InboxTailscaleSecurityPolicy.validateResolvedAddress] before TCP connect for cleartext requests.
 */
class InboxTailscaleDns(
    private val delegate: Dns = Dns.SYSTEM,
    private val allowInsecureLanHttp: Boolean = false,
) : Dns {

    @Throws(UnknownHostException::class)
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = delegate.lookup(hostname)
        val isHttps = InboxTailscaleSecurityInterceptor.currentRequestIsHttps() ?: false
        if (!isHttps) {
            for (address in addresses) {
                try {
                    InboxTailscaleSecurityPolicy.validateResolvedAddress(
                        address = address,
                        allowInsecureLanHttp = allowInsecureLanHttp,
                    )
                } catch (securityEx: InboxSecurityPolicyException) {
                    throw UnknownHostException(securityEx.message).apply {
                        initCause(securityEx)
                    }
                }
            }
        }
        return addresses
    }
}

/**
 * Application-layer OkHttp [Interceptor] enforcing pre-DNS URL validation, binding HTTPS state
 * for [InboxTailscaleDns], stripping `CF-Access` headers on cleartext HTTP, and surfacing
 * Cloudflare Access 302 login redirects without following them.
 */
class InboxTailscaleSecurityInterceptor(
    private val allowInsecureLanHttp: Boolean = false,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        val isHttps = request.isHttps
        if (!isHttps) {
            InboxTailscaleSecurityPolicy.validateUrl(
                rawUrl = request.url.toString(),
                allowInsecureLanHttp = allowInsecureLanHttp,
            )
            if (request.header(InboxTailscaleSecurityPolicy.CF_ACCESS_CLIENT_ID_HEADER) != null ||
                request.header(InboxTailscaleSecurityPolicy.CF_ACCESS_CLIENT_SECRET_HEADER) != null
            ) {
                request = request.newBuilder()
                    .removeHeader(InboxTailscaleSecurityPolicy.CF_ACCESS_CLIENT_ID_HEADER)
                    .removeHeader(InboxTailscaleSecurityPolicy.CF_ACCESS_CLIENT_SECRET_HEADER)
                    .build()
            }
        }

        val previous = activeRequestIsHttps.get()
        activeRequestIsHttps.set(isHttps)
        val response = try {
            chain.proceed(request)
        } finally {
            if (previous == null) {
                activeRequestIsHttps.remove()
            } else {
                activeRequestIsHttps.set(previous)
            }
        }

        if (response.code in 301..308) {
            val location = response.header("Location").orEmpty()
            if (location.contains("cloudflareaccess.com", ignoreCase = true) ||
                location.contains("/cdn-cgi/access/", ignoreCase = true)
            ) {
                response.close()
                throw InboxCloudflareAccessRequiredException(location)
            }
        }
        return response
    }

    companion object {
        private val activeRequestIsHttps = ThreadLocal<Boolean?>()

        internal fun currentRequestIsHttps(): Boolean? = activeRequestIsHttps.get()
    }
}

/**
 * Network-layer OkHttp [Interceptor] providing post-DNS peer IP verification on every connected
 * socket (including pooled keep-alive connections) and stripping `CF-Access` headers on HTTP.
 */
class InboxTailscaleNetworkInterceptor(
    private val allowInsecureLanHttp: Boolean = false,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        if (!request.isHttps) {
            InboxTailscaleSecurityPolicy.validateUrl(
                rawUrl = request.url.toString(),
                allowInsecureLanHttp = allowInsecureLanHttp,
            )
            val peerAddress = chain.connection()?.route()?.socketAddress?.address
                ?: chain.connection()?.socket()?.inetAddress
                ?: throw InboxSecurityPolicyException("Cleartext HTTP refused: missing resolved peer address")
            InboxTailscaleSecurityPolicy.validateResolvedAddress(
                address = peerAddress,
                allowInsecureLanHttp = allowInsecureLanHttp,
            )
            if (request.header(InboxTailscaleSecurityPolicy.CF_ACCESS_CLIENT_ID_HEADER) != null ||
                request.header(InboxTailscaleSecurityPolicy.CF_ACCESS_CLIENT_SECRET_HEADER) != null
            ) {
                request = request.newBuilder()
                    .removeHeader(InboxTailscaleSecurityPolicy.CF_ACCESS_CLIENT_ID_HEADER)
                    .removeHeader(InboxTailscaleSecurityPolicy.CF_ACCESS_CLIENT_SECRET_HEADER)
                    .build()
            }
        }
        return chain.proceed(request)
    }
}

/**
 * Creates a hardened [OkHttpClient] for Hermes Inbox requests with redirects disabled,
 * pre/post-DNS RFC1918 + Tailscale CGNAT + loopback enforcement, and HTTPS-only `CF-Access` headers.
 */
fun buildHardenedInboxOkHttpClient(
    baseClient: OkHttpClient? = null,
    allowInsecureLanHttp: Boolean = false,
    dns: Dns? = null,
): OkHttpClient {
    val effectiveDelegateDns = dns ?: baseClient?.dns ?: Dns.SYSTEM
    val builder = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
        .dns(InboxTailscaleDns(delegate = effectiveDelegateDns, allowInsecureLanHttp = allowInsecureLanHttp))
        .followRedirects(false)
        .followSslRedirects(false)

    builder.interceptors().removeAll { it is InboxTailscaleSecurityInterceptor }
    builder.networkInterceptors().removeAll { it is InboxTailscaleNetworkInterceptor }

    return builder
        .addInterceptor(InboxTailscaleSecurityInterceptor(allowInsecureLanHttp = allowInsecureLanHttp))
        .addNetworkInterceptor(InboxTailscaleNetworkInterceptor(allowInsecureLanHttp = allowInsecureLanHttp))
        .build()
}
