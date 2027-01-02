package app.pixelmark.hylo.core.security

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URISyntaxException
import java.net.UnknownHostException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

fun interface DnsResolver {
    @Throws(UnknownHostException::class)
    fun lookup(host: String): List<InetAddress>
}

enum class EndpointRejectionReason {
    BLANK_URL,
    INVALID_SYNTAX,
    UNSUPPORTED_SCHEME,
    USERINFO_FORBIDDEN,
    QUERY_OR_FRAGMENT_FORBIDDEN,
    CLEARTEXT_NOT_OPTED_IN,
    PUBLIC_CLEARTEXT_FORBIDDEN,
    DNS_RESOLUTION_FAILED,
}

sealed interface EndpointValidationResult {
    data class Valid(
        val normalizedBaseUrl: String,
        val scheme: String,
        val host: String,
        val port: Int?,
        val isCleartext: Boolean,
    ) : EndpointValidationResult {
        fun toWebSocketUrl(path: String = "/api/ws"): String {
            val wsScheme = if (scheme == "https") "wss" else "ws"
            val suffix = if (path.startsWith("/")) path else "/$path"
            return wsScheme + normalizedBaseUrl.removePrefix(scheme) + suffix
        }
    }

    data class Invalid(
        val reason: EndpointRejectionReason,
        val message: String,
    ) : EndpointValidationResult
}

class EndpointSecurityException(
    val reason: EndpointRejectionReason,
    override val message: String,
) : SecurityException(message)

/**
 * Enforces Hylo's canonical URL hygiene (`D7`) and private-IP cleartext policy (`D11`).
 *
 * - `https://` is always allowed once URL syntax/userinfo/query/fragment checks pass.
 * - `http://` is permitted ONLY when `allowPrivateCleartext == true` AND every DNS-resolved
 *   [InetAddress] for the target host falls inside loopback (`127.0.0.0/8`, `::1`),
 *   RFC1918 (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`), IPv6 ULA (`fc00::/7`),
 *   or Tailscale CGNAT (`100.64.0.0/10`).
 */
@Singleton
class EndpointSecurityValidator(
    private val dnsResolver: DnsResolver = DnsResolver { host ->
        InetAddress.getAllByName(host.removeSurrounding("[", "]")).toList()
    },
) {
    @Volatile
    private var isNetworkBlocked: () -> Boolean = { false }

    constructor() : this(
        dnsResolver = DnsResolver { host ->
            InetAddress.getAllByName(host.removeSurrounding("[", "]")).toList()
        },
    )

    internal fun attachNetworkBlockGuard(guard: () -> Boolean): EndpointSecurityValidator = apply {
        this.isNetworkBlocked = guard
    }

    fun validate(
        rawUrl: String,
        allowPrivateCleartext: Boolean,
    ): EndpointValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return EndpointValidationResult.Invalid(
                reason = EndpointRejectionReason.BLANK_URL,
                message = "Enter a Hermes Gateway URL.",
            )
        }

        if (trimmed.any { it.code <= 0x20 || it.code == 0x7F || it == '\\' }) {
            return EndpointValidationResult.Invalid(
                reason = EndpointRejectionReason.INVALID_SYNTAX,
                message = "Gateway URL contains invalid whitespace or control characters.",
            )
        }

        val schemeDelimiterIndex = trimmed.indexOf("://")
        if (schemeDelimiterIndex <= 0) {
            if (HOST_PORT_REGEX.matches(trimmed)) {
                return EndpointValidationResult.Invalid(
                    reason = EndpointRejectionReason.INVALID_SYNTAX,
                    message = "Include http:// (for LAN/Tailscale) or https:// before $trimmed.",
                )
            }
            val hasColonScheme = trimmed.indexOf(':') > 0
            return if (hasColonScheme) {
                EndpointValidationResult.Invalid(
                    reason = EndpointRejectionReason.UNSUPPORTED_SCHEME,
                    message = "Only https:// or private-LAN http:// URLs are supported.",
                )
            } else {
                EndpointValidationResult.Invalid(
                    reason = EndpointRejectionReason.INVALID_SYNTAX,
                    message = "Include https:// (or http:// for private LAN/Tailscale hosts).",
                )
            }
        }

        val scheme = trimmed.substring(0, schemeDelimiterIndex).lowercase(Locale.ROOT)
        if (scheme != "https" && scheme != "http") {
            return EndpointValidationResult.Invalid(
                reason = EndpointRejectionReason.UNSUPPORTED_SCHEME,
                message = "Unsupported URL scheme '$scheme://'. Use https:// or opt-in private http://.",
            )
        }

        if ('?' in trimmed || '#' in trimmed) {
            return EndpointValidationResult.Invalid(
                reason = EndpointRejectionReason.QUERY_OR_FRAGMENT_FORBIDDEN,
                message = "Gateway URL must not include query parameters or fragments.",
            )
        }

        val afterScheme = trimmed.substring(schemeDelimiterIndex + 3)
        val authority = afterScheme.substringBefore('/')
        if (authority.isBlank()) {
            return EndpointValidationResult.Invalid(
                reason = EndpointRejectionReason.INVALID_SYNTAX,
                message = "Gateway URL is missing a hostname.",
            )
        }
        if ('@' in authority) {
            return EndpointValidationResult.Invalid(
                reason = EndpointRejectionReason.USERINFO_FORBIDDEN,
                message = "Gateway URL must not contain embedded username or password credentials.",
            )
        }

        if (!hasValidAuthorityPort(authority)) {
            return EndpointValidationResult.Invalid(
                reason = EndpointRejectionReason.INVALID_SYNTAX,
                message = "Gateway URL contains an invalid port.",
            )
        }

        val uri = try {
            URI(trimmed)
        } catch (_: URISyntaxException) {
            return EndpointValidationResult.Invalid(
                reason = EndpointRejectionReason.INVALID_SYNTAX,
                message = "Malformed Gateway URL.",
            )
        }

        if (uri.rawUserInfo != null) {
            return EndpointValidationResult.Invalid(
                reason = EndpointRejectionReason.USERINFO_FORBIDDEN,
                message = "Gateway URL must not contain embedded username or password credentials.",
            )
        }
        if (uri.rawQuery != null || uri.rawFragment != null) {
            return EndpointValidationResult.Invalid(
                reason = EndpointRejectionReason.QUERY_OR_FRAGMENT_FORBIDDEN,
                message = "Gateway URL must not include query parameters or fragments.",
            )
        }

        val parsedHost = uri.host
        if (parsedHost.isNullOrBlank()) {
            return EndpointValidationResult.Invalid(
                reason = EndpointRejectionReason.INVALID_SYNTAX,
                message = "Gateway URL contains an invalid host or port.",
            )
        }

        val explicitPort = if (uri.port != -1) uri.port else null
        if (explicitPort != null && explicitPort !in 1..65535) {
            return EndpointValidationResult.Invalid(
                reason = EndpointRejectionReason.INVALID_SYNTAX,
                message = "Port must be between 1 and 65535.",
            )
        }

        val normalizedHost = parsedHost.lowercase(Locale.ROOT)
        val unbracketedHost = normalizedHost.removeSurrounding("[", "]")
        val isCleartext = scheme == "http"

        if (isCleartext) {
            if (!allowPrivateCleartext) {
                return EndpointValidationResult.Invalid(
                    reason = EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN,
                    message = "HTTPS is required unless 'Allow private LAN or Tailscale HTTP' is enabled.",
                )
            }
            if (isNetworkBlocked()) {
                return EndpointValidationResult.Invalid(
                    reason = EndpointRejectionReason.DNS_RESOLUTION_FAILED,
                    message = "DNS resolution blocked in offline demo mode.",
                )
            }

            val resolvedAddresses = try {
                dnsResolver.lookup(unbracketedHost)
            } catch (_: UnknownHostException) {
                return EndpointValidationResult.Invalid(
                    reason = EndpointRejectionReason.DNS_RESOLUTION_FAILED,
                    message = "Unable to resolve '$unbracketedHost' to verify private IP security policy.",
                )
            } catch (_: SecurityException) {
                return EndpointValidationResult.Invalid(
                    reason = EndpointRejectionReason.DNS_RESOLUTION_FAILED,
                    message = "DNS resolution blocked while verifying '$unbracketedHost'.",
                )
            }

            if (resolvedAddresses.isEmpty()) {
                return EndpointValidationResult.Invalid(
                    reason = EndpointRejectionReason.DNS_RESOLUTION_FAILED,
                    message = "No IP addresses resolved for '$unbracketedHost'.",
                )
            }

            if (!resolvedAddresses.all { isPermittedCleartextAddress(it) }) {
                return EndpointValidationResult.Invalid(
                    reason = EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN,
                    message = "Cleartext HTTP is permitted only on loopback, RFC1918 private LAN, IPv6 ULA (fc00::/7), or Tailscale CGNAT (100.64.0.0/10).",
                )
            }
        }

        val normalizedPort = explicitPort?.takeUnless { isDefaultPort(scheme, it) }
        val portSegment = if (normalizedPort != null) ":$normalizedPort" else ""
        val normalizedPath = uri.rawPath.orEmpty().trimEnd('/')
        val normalizedBaseUrl = "$scheme://$normalizedHost$portSegment$normalizedPath"

        return EndpointValidationResult.Valid(
            normalizedBaseUrl = normalizedBaseUrl,
            scheme = scheme,
            host = unbracketedHost,
            port = normalizedPort,
            isCleartext = isCleartext,
        )
    }

    fun requireValid(
        rawUrl: String,
        allowPrivateCleartext: Boolean,
    ): EndpointValidationResult.Valid = when (val result = validate(rawUrl, allowPrivateCleartext)) {
        is EndpointValidationResult.Valid -> result
        is EndpointValidationResult.Invalid -> throw EndpointSecurityException(result.reason, result.message)
    }

    /**
     * Resolves [host] via [dnsResolver] and, when [isCleartext] is `true`, enforces both
     * [allowPrivateCleartext] opt-in and that **every** resolved [InetAddress] satisfies
     * [isPermittedCleartextAddress] (`D11`).
     *
     * Used at OkHttp connect-time DNS resolution to close DNS-rebinding TOCTOU windows between
     * pre-flight validation and socket connection.
     */
    @Throws(UnknownHostException::class, EndpointSecurityException::class)
    fun resolveForConnect(
        host: String,
        isCleartext: Boolean,
        allowPrivateCleartext: Boolean,
    ): List<InetAddress> {
        val unbracketedHost = host.trim().lowercase(Locale.ROOT).removeSurrounding("[", "]")
        if (unbracketedHost.isEmpty()) {
            throw UnknownHostException("Gateway hostname is empty.")
        }
        if (isCleartext && !allowPrivateCleartext) {
            throw EndpointSecurityException(
                reason = EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN,
                message = "HTTPS is required unless 'Allow private LAN or Tailscale HTTP' is enabled.",
            )
        }
        if (isNetworkBlocked()) {
            throw UnknownHostException("DNS blocked in offline demo mode.")
        }
        val resolvedAddresses = try {
            dnsResolver.lookup(unbracketedHost)
        } catch (unknownHost: UnknownHostException) {
            throw unknownHost
        } catch (securityEx: SecurityException) {
            throw UnknownHostException("DNS resolution blocked while verifying '$unbracketedHost'.").apply {
                initCause(securityEx)
            }
        }
        if (resolvedAddresses.isEmpty()) {
            throw UnknownHostException("No IP addresses resolved for '$unbracketedHost'.")
        }
        if (isCleartext && !resolvedAddresses.all { isPermittedCleartextAddress(it) }) {
            throw EndpointSecurityException(
                reason = EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN,
                message = "Cleartext HTTP is permitted only on loopback, RFC1918 private LAN, IPv6 ULA (fc00::/7), or Tailscale CGNAT (100.64.0.0/10).",
            )
        }
        return resolvedAddresses
    }

    companion object {
        private val HOST_PORT_REGEX = Regex("""^(?:\[[0-9a-fA-F:]+\]|[A-Za-z0-9.-]+):\d{1,5}(?:/.*)?$""")

        fun withNetworkBlockGuard(
            isNetworkBlocked: () -> Boolean,
            dnsResolver: DnsResolver = DnsResolver { host ->
                InetAddress.getAllByName(host.removeSurrounding("[", "]")).toList()
            },
        ): EndpointSecurityValidator =
            EndpointSecurityValidator(dnsResolver = dnsResolver).attachNetworkBlockGuard(isNetworkBlocked)

        private fun isDefaultPort(scheme: String, port: Int): Boolean =
            (scheme == "https" && port == 443) || (scheme == "http" && port == 80)

        private fun hasValidAuthorityPort(authority: String): Boolean {
            val portCandidate = if (authority.startsWith("[")) {
                val closeBracket = authority.indexOf(']')
                if (closeBracket < 0) return false
                val remainder = authority.substring(closeBracket + 1)
                if (remainder.isEmpty()) return true
                if (!remainder.startsWith(":")) return false
                remainder.substring(1)
            } else {
                val firstColon = authority.indexOf(':')
                if (firstColon < 0) return true
                if (authority.indexOf(':', firstColon + 1) >= 0) return false
                authority.substring(firstColon + 1)
            }
            val parsed = portCandidate.toIntOrNull() ?: return false
            return parsed in 1..65535
        }

        fun isPermittedCleartextAddress(address: InetAddress): Boolean = when (address) {
            is Inet4Address -> isPermittedIpv4Bytes(address.address)
            is Inet6Address -> isPermittedIpv6(address)
            else -> false
        }

        private fun isPermittedIpv4Bytes(bytes: ByteArray): Boolean {
            if (bytes.size != 4) return false
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF

            // Loopback: 127.0.0.0/8
            if (b0 == 127) return true
            // RFC1918: 10.0.0.0/8
            if (b0 == 10) return true
            // RFC1918: 172.16.0.0/12 (172.16.0.0 .. 172.31.255.255)
            if (b0 == 172 && (b1 and 0xF0) == 16) return true
            // RFC1918: 192.168.0.0/16
            if (b0 == 192 && b1 == 168) return true
            // Tailscale / RFC 6598 Shared CGNAT: 100.64.0.0/10 (100.64.0.0 .. 100.127.255.255)
            if (b0 == 100 && (b1 and 0xC0) == 64) return true

            return false
        }

        private fun isPermittedIpv6(address: Inet6Address): Boolean {
            val bytes = address.address
            if (bytes.size != 16) return false

            // IPv6 loopback ::1
            val first15Zero = (0 until 15).all { bytes[it].toInt() == 0 }
            if (first15Zero && (bytes[15].toInt() and 0xFF) == 1) {
                return true
            }

            // IPv4-mapped IPv6 ::ffff:w.x.y.z
            val isIpv4Mapped = (0 until 10).all { bytes[it].toInt() == 0 } &&
                (bytes[10].toInt() and 0xFF) == 0xFF &&
                (bytes[11].toInt() and 0xFF) == 0xFF
            if (isIpv4Mapped) {
                return isPermittedIpv4Bytes(bytes.copyOfRange(12, 16))
            }

            // RFC 4193 IPv6 Unique Local Address (ULA): fc00::/7 (fc00:: .. fdff:...)
            val b0 = bytes[0].toInt() and 0xFF
            return (b0 and 0xFE) == 0xFC
        }
    }
}
