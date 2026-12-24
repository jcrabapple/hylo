package app.pixelmark.hylo.ui.common

import app.pixelmark.hylo.core.network.GatewayNetworkError
import app.pixelmark.hylo.core.network.GatewayNetworkException
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.protocol.JsonRpcErrorCodes
import app.pixelmark.hylo.core.security.EndpointRejectionReason
import app.pixelmark.hylo.core.security.EndpointSecurityException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Translates gateway REST/RPC/transport exceptions into plain-language [HubNotice] values
 * with semantic severity, redacted optional technical details, and typed recovery actions.
 */
object GatewayErrorMapper {

    private const val MAX_DETAIL_LENGTH = 220

    private val bearerRegex = Regex("""(?i)\b(bearer|basic)\s+[A-Za-z0-9._~+/=-]+""")
    private val headerSecretRegex = Regex(
        """(?i)\b(authorization|proxy-authorization|cookie|set-cookie|x-api-key|api[-_]?key|access[-_]?token|refresh[-_]?token|session[-_]?token|token|secret|password)\s*[:=]\s*[^\s,;'"}\]]+""",
    )
    private val jwtRegex = Regex("""\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\b""")
    private val stackFrameRegex = Regex("""(?m)^\s*(at\s+[A-Za-z0-9_.$]+\(.*\)|Caused by:.*)$""")
    private val whitespaceRegex = Regex("""\s+""")

    fun map(
        throwable: Throwable,
        fallbackMessage: String = "Something went wrong while talking to the gateway. Please try again.",
        retryAction: (() -> Unit)? = null,
    ): HubNotice {
        val unwrapped = unwrapKnownException(throwable)
        return when (unwrapped) {
            is GatewayNetworkException -> mapNetworkError(
                error = unwrapped.error,
                fallbackMessage = fallbackMessage,
                retryAction = retryAction,
            )

            is GatewaySessionEngine.GatewayRpcException -> mapRpcException(
                exception = unwrapped,
                fallbackMessage = fallbackMessage,
                retryAction = retryAction,
            )

            is EndpointSecurityException -> mapEndpointRejection(
                reason = unwrapped.reason,
                retryAction = retryAction,
            )

            is SocketTimeoutException, is TimeoutCancellationException -> HubNotice.error(
                message = "The gateway took too long to respond. Check your connection and try again.",
                technicalDetails = "Request timed out",
                recoveryAction = if (retryAction != null) HubRecoveryAction.RETRY else HubRecoveryAction.RECONNECT,
                retryAction = retryAction,
            )

            is UnknownHostException -> HubNotice.error(
                message = "Couldn't resolve the gateway host address. Check your network or host settings and reconnect.",
                technicalDetails = "DNS lookup failed",
                recoveryAction = HubRecoveryAction.RECONNECT,
            )

            is SSLException -> HubNotice.error(
                message = "Couldn't establish a secure connection to the gateway. Check your host TLS certificate.",
                technicalDetails = "TLS handshake failed",
                recoveryAction = HubRecoveryAction.RECONNECT,
            )

            is ConnectException -> HubNotice.error(
                message = "Can't reach the gateway right now. Check that your host is online and reconnect.",
                technicalDetails = "Connection refused",
                recoveryAction = HubRecoveryAction.RECONNECT,
            )

            is SerializationException -> HubNotice.error(
                message = "The gateway returned a malformed response. Try again.",
                technicalDetails = "Response parsing failed",
                recoveryAction = if (retryAction != null) HubRecoveryAction.RETRY else HubRecoveryAction.NONE,
                retryAction = retryAction,
            )

            is IOException -> mapIoException(
                exception = unwrapped,
                fallbackMessage = fallbackMessage,
                retryAction = retryAction,
            )

            else -> HubNotice.error(
                message = fallbackMessage,
                technicalDetails = unwrapped::class.simpleName?.takeIf { it.isNotBlank() },
                recoveryAction = if (retryAction != null) HubRecoveryAction.RETRY else HubRecoveryAction.NONE,
                retryAction = retryAction,
            )
        }
    }

    fun mapNetworkError(
        error: GatewayNetworkError,
        fallbackMessage: String = "Something went wrong while talking to the gateway. Please try again.",
        retryAction: (() -> Unit)? = null,
    ): HubNotice = when (error) {
        is GatewayNetworkError.Timeout -> HubNotice.error(
            message = "The gateway took too long to respond. Check your connection and try again.",
            technicalDetails = "Gateway timeout",
            recoveryAction = if (retryAction != null) HubRecoveryAction.RETRY else HubRecoveryAction.RECONNECT,
            retryAction = retryAction,
        )

        is GatewayNetworkError.Unreachable -> HubNotice.error(
            message = "Can't reach the gateway right now. Check that your host is online and reconnect.",
            technicalDetails = "Gateway unreachable",
            recoveryAction = HubRecoveryAction.RECONNECT,
        )

        is GatewayNetworkError.DnsFailure -> {
            val safeHost = sanitizeTechnicalDetail(error.host)
            HubNotice.error(
                message = "Couldn't find the gateway host address. Check your network or host address and reconnect.",
                technicalDetails = if (safeHost != null) "DNS lookup failed ($safeHost)" else "DNS lookup failed",
                recoveryAction = HubRecoveryAction.RECONNECT,
            )
        }

        is GatewayNetworkError.TlsFailure -> HubNotice.error(
            message = "Couldn't establish a secure connection to the gateway. Check your host TLS certificate.",
            technicalDetails = "TLS handshake failed",
            recoveryAction = HubRecoveryAction.RECONNECT,
        )

        is GatewayNetworkError.SessionExpired -> HubNotice.error(
            message = "Your gateway session expired. Sign in again to continue.",
            technicalDetails = "Session expired",
            recoveryAction = HubRecoveryAction.SIGN_IN_AGAIN,
        )

        is GatewayNetworkError.RedirectRefused -> HubNotice.error(
            message = "The gateway returned an unexpected redirect, which was blocked for security.",
            technicalDetails = "HTTP ${error.statusCode} redirect refused",
            recoveryAction = HubRecoveryAction.RECONNECT,
        )

        is GatewayNetworkError.EndpointRejected -> mapEndpointRejection(
            reason = error.reason,
            retryAction = retryAction,
        )

        is GatewayNetworkError.MalformedResponse -> HubNotice.error(
            message = "The gateway returned a malformed response. Try again.",
            technicalDetails = "Malformed gateway response",
            recoveryAction = if (retryAction != null) HubRecoveryAction.RETRY else HubRecoveryAction.NONE,
            retryAction = retryAction,
        )

        is GatewayNetworkError.HttpStatus -> mapHttpStatus(
            statusCode = error.statusCode,
            detail = error.detail,
            fallbackMessage = fallbackMessage,
            retryAction = retryAction,
        )
    }

    fun mapRpcException(
        exception: GatewaySessionEngine.GatewayRpcException,
        fallbackMessage: String = "The gateway couldn't complete that action. Please try again.",
        retryAction: (() -> Unit)? = null,
    ): HubNotice {
        val code = exception.rpcError.code
        val method = sanitizeTechnicalDetail(exception.method) ?: "unknown"
        val safeDetail = sanitizeTechnicalDetail(exception.rpcError.message)
        val details = buildString {
            append("RPC ")
            append(method)
            append(" (")
            append(code)
            append(")")
            if (!safeDetail.isNullOrBlank()) {
                append(": ")
                append(safeDetail)
            }
        }

        val lowerMsg = exception.rpcError.message.lowercase()
        if (code == 401 || lowerMsg.contains("unauthorized") || lowerMsg.contains("session expired")) {
            return HubNotice.error(
                message = "Your gateway session expired. Sign in again to continue.",
                technicalDetails = details,
                recoveryAction = HubRecoveryAction.SIGN_IN_AGAIN,
            )
        }

        return when (code) {
            JsonRpcErrorCodes.METHOD_NOT_FOUND -> HubNotice.error(
                message = "This gateway version doesn't support this action.",
                technicalDetails = details,
                recoveryAction = HubRecoveryAction.NONE,
            )

            JsonRpcErrorCodes.INVALID_PARAMS,
            JsonRpcErrorCodes.INVALID_REQUEST -> HubNotice.error(
                message = fallbackMessage,
                technicalDetails = details,
                recoveryAction = HubRecoveryAction.NONE,
            )

            JsonRpcErrorCodes.INTERNAL_ERROR,
            JsonRpcErrorCodes.PARSE_ERROR -> HubNotice.error(
                message = "The gateway encountered an internal error. Please try again.",
                technicalDetails = details,
                recoveryAction = if (retryAction != null) HubRecoveryAction.RETRY else HubRecoveryAction.RECONNECT,
                retryAction = retryAction,
            )

            else -> {
                val userMessage = if (isUserReadableDomainMessage(safeDetail)) {
                    safeDetail!!
                } else {
                    fallbackMessage
                }
                HubNotice.error(
                    message = userMessage,
                    technicalDetails = details,
                    recoveryAction = if (retryAction != null) HubRecoveryAction.RETRY else HubRecoveryAction.NONE,
                    retryAction = retryAction,
                )
            }
        }
    }

    private fun mapHttpStatus(
        statusCode: Int,
        detail: String,
        fallbackMessage: String,
        retryAction: (() -> Unit)?,
    ): HubNotice {
        val safeDetail = sanitizeTechnicalDetail(detail)
        val technical = if (safeDetail != null) "HTTP $statusCode: $safeDetail" else "HTTP $statusCode"

        return when (statusCode) {
            401 -> HubNotice.error(
                message = "Your gateway session expired. Sign in again to continue.",
                technicalDetails = technical,
                recoveryAction = HubRecoveryAction.SIGN_IN_AGAIN,
            )

            403 -> HubNotice.error(
                message = "You don't have permission to perform this action on the gateway.",
                technicalDetails = technical,
                recoveryAction = HubRecoveryAction.NONE,
            )

            404 -> HubNotice.error(
                message = "The requested item wasn't found on the gateway.",
                technicalDetails = technical,
                recoveryAction = HubRecoveryAction.NONE,
            )

            408, 429 -> HubNotice.error(
                message = "The gateway is busy or timed out. Please try again in a moment.",
                technicalDetails = technical,
                recoveryAction = if (retryAction != null) HubRecoveryAction.RETRY else HubRecoveryAction.RECONNECT,
                retryAction = retryAction,
            )

            in 500..599 -> HubNotice.error(
                message = "The gateway encountered a server error. Please try again.",
                technicalDetails = technical,
                recoveryAction = if (retryAction != null) HubRecoveryAction.RETRY else HubRecoveryAction.RECONNECT,
                retryAction = retryAction,
            )

            else -> HubNotice.error(
                message = fallbackMessage,
                technicalDetails = technical,
                recoveryAction = HubRecoveryAction.NONE,
            )
        }
    }

    private fun mapEndpointRejection(
        reason: EndpointRejectionReason,
        retryAction: (() -> Unit)?,
    ): HubNotice {
        val message = when (reason) {
            EndpointRejectionReason.BLANK_URL ->
                "No gateway address is configured for this host."
            EndpointRejectionReason.INVALID_SYNTAX ->
                "The gateway address isn't a valid URL. Check your host settings."
            EndpointRejectionReason.UNSUPPORTED_SCHEME ->
                "The gateway address must use HTTPS or HTTP."
            EndpointRejectionReason.USERINFO_FORBIDDEN ->
                "The gateway address can't include embedded credentials."
            EndpointRejectionReason.QUERY_OR_FRAGMENT_FORBIDDEN ->
                "The gateway address can't include query parameters or fragments."
            EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN ->
                "Cleartext HTTP connections aren't enabled for this gateway."
            EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN ->
                "Public gateway hosts must use HTTPS for security."
            EndpointRejectionReason.DNS_RESOLUTION_FAILED ->
                "Couldn't resolve the gateway host address. Check your network and reconnect."
        }
        val recovery = when (reason) {
            EndpointRejectionReason.DNS_RESOLUTION_FAILED -> HubRecoveryAction.RECONNECT
            else -> if (retryAction != null) HubRecoveryAction.RETRY else HubRecoveryAction.NONE
        }
        return HubNotice.error(
            message = message,
            technicalDetails = "Endpoint rejected (${reason.name})",
            recoveryAction = recovery,
            retryAction = if (recovery == HubRecoveryAction.RETRY) retryAction else null,
        )
    }

    private fun mapIoException(
        exception: IOException,
        fallbackMessage: String,
        retryAction: (() -> Unit)?,
    ): HubNotice {
        val lower = exception.message.orEmpty().lowercase()
        val isDisconnect = lower.contains("websocket") ||
            lower.contains("not connected") ||
            lower.contains("disconnected") ||
            lower.contains("closed") ||
            lower.contains("connection reset") ||
            lower.contains("broken pipe")
        if (isDisconnect) {
            return HubNotice.error(
                message = "The connection to the gateway was interrupted. Reconnect to resume.",
                technicalDetails = "Gateway connection closed",
                recoveryAction = HubRecoveryAction.RECONNECT,
            )
        }
        if (lower.contains("timed out") || lower.contains("timeout")) {
            return HubNotice.error(
                message = "The gateway took too long to respond. Check your connection and try again.",
                technicalDetails = "Gateway timeout",
                recoveryAction = if (retryAction != null) HubRecoveryAction.RETRY else HubRecoveryAction.RECONNECT,
                retryAction = retryAction,
            )
        }
        return HubNotice.error(
            message = fallbackMessage,
            technicalDetails = exception::class.simpleName ?: "IOException",
            recoveryAction = if (retryAction != null) HubRecoveryAction.RETRY else HubRecoveryAction.RECONNECT,
            retryAction = retryAction,
        )
    }

    private fun unwrapKnownException(throwable: Throwable): Throwable {
        var current: Throwable? = throwable
        var depth = 0
        while (current != null && depth < 5) {
            if (current is GatewayNetworkException ||
                current is GatewaySessionEngine.GatewayRpcException ||
                current is EndpointSecurityException
            ) {
                return current
            }
            current = current.cause
            depth++
        }
        return throwable
    }

    internal fun sanitizeTechnicalDetail(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val withoutStack = stackFrameRegex.replace(raw, "")
        val firstLine = withoutStack.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: return null
        val redacted = firstLine
            .let { bearerRegex.replace(it, "$1 [redacted]") }
            .let { headerSecretRegex.replace(it, "$1=[redacted]") }
            .let { jwtRegex.replace(it, "[redacted-jwt]") }
            .let { whitespaceRegex.replace(it, " ").trim() }
        if (redacted.isEmpty()) return null
        return if (redacted.length > MAX_DETAIL_LENGTH) {
            redacted.take(MAX_DETAIL_LENGTH - 1).trimEnd() + "…"
        } else {
            redacted
        }
    }

    private fun isUserReadableDomainMessage(detail: String?): Boolean {
        if (detail.isNullOrBlank() || detail.length !in 3..140) return false
        val lower = detail.lowercase()
        if (lower.contains("[redacted") ||
            lower.contains("exception") ||
            lower.contains("throwable") ||
            lower.contains("error:") ||
            lower.contains("java.") ||
            lower.contains("kotlin.") ||
            lower.contains("http://") ||
            lower.contains("https://") ||
            lower.contains("ws://") ||
            lower.contains("wss://") ||
            detail.contains('{') ||
            detail.contains('}') ||
            detail.contains("::") ||
            detail.contains("=>")
        ) {
            return false
        }
        return true
    }
}
