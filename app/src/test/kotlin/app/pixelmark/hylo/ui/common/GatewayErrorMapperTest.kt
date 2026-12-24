package app.pixelmark.hylo.ui.common

import app.pixelmark.hylo.core.network.GatewayNetworkError
import app.pixelmark.hylo.core.network.GatewayNetworkException
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.protocol.JsonRpcError
import app.pixelmark.hylo.core.protocol.JsonRpcErrorCodes
import app.pixelmark.hylo.core.security.EndpointRejectionReason
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class GatewayErrorMapperTest {

    @Test
    fun mapsAllGatewayNetworkErrorVariantsToPlainLanguageAndRecoveryActions() {
        val retry: () -> Unit = {}

        val timeoutWithRetry = GatewayErrorMapper.map(
            GatewayNetworkException(GatewayNetworkError.Timeout("SocketTimeoutException: read timed out")),
            retryAction = retry,
        )
        assertEquals(HubNoticeSeverity.ERROR, timeoutWithRetry.severity)
        assertEquals(HubRecoveryAction.RETRY, timeoutWithRetry.recoveryAction)
        assertEquals("Retry", timeoutWithRetry.resolvedActionLabel)
        assertFalse(timeoutWithRetry.message.contains("SocketTimeoutException"))

        val timeoutNoRetry = GatewayErrorMapper.map(
            GatewayNetworkException(GatewayNetworkError.Timeout("timed out")),
        )
        assertEquals(HubRecoveryAction.RECONNECT, timeoutNoRetry.recoveryAction)

        val unreachable = GatewayErrorMapper.map(
            GatewayNetworkException(GatewayNetworkError.Unreachable("ECONNREFUSED 10.0.0.5:8080")),
            retryAction = retry,
        )
        assertEquals(HubRecoveryAction.RECONNECT, unreachable.recoveryAction)
        assertEquals("Reconnect", unreachable.resolvedActionLabel)
        assertFalse(unreachable.message.contains("ECONNREFUSED"))

        val dns = GatewayErrorMapper.map(
            GatewayNetworkException(GatewayNetworkError.DnsFailure("hermes.local", "Unable to resolve host")),
            retryAction = retry,
        )
        assertEquals(HubRecoveryAction.RECONNECT, dns.recoveryAction)
        assertTrue(dns.technicalDetails?.contains("hermes.local") == true)

        val tls = GatewayErrorMapper.map(
            GatewayNetworkException(GatewayNetworkError.TlsFailure("CertPathValidatorException")),
        )
        assertEquals(HubRecoveryAction.RECONNECT, tls.recoveryAction)
        assertFalse(tls.message.contains("CertPathValidatorException"))

        val sessionExpired = GatewayErrorMapper.map(
            GatewayNetworkException(GatewayNetworkError.SessionExpired("Refresh token revoked")),
        )
        assertEquals(HubRecoveryAction.SIGN_IN_AGAIN, sessionExpired.recoveryAction)
        assertEquals("Sign in again", sessionExpired.resolvedActionLabel)

        val redirectRefused = GatewayErrorMapper.map(
            GatewayNetworkException(GatewayNetworkError.RedirectRefused(302, "https://evil.example/steal")),
        )
        assertEquals(HubRecoveryAction.RECONNECT, redirectRefused.recoveryAction)
        assertTrue(redirectRefused.technicalDetails?.contains("302") == true)

        val endpointRejected = GatewayErrorMapper.map(
            GatewayNetworkException(
                GatewayNetworkError.EndpointRejected(
                    reason = EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN,
                    message = "Cleartext forbidden",
                ),
            ),
        )
        assertEquals(HubRecoveryAction.NONE, endpointRejected.recoveryAction)
        assertTrue(endpointRejected.message.contains("HTTPS"))
        assertTrue(endpointRejected.technicalDetails?.contains("PUBLIC_CLEARTEXT_FORBIDDEN") == true)

        val malformed = GatewayErrorMapper.map(
            GatewayNetworkException(GatewayNetworkError.MalformedResponse("Unexpected JSON token at offset 4")),
            retryAction = retry,
        )
        assertEquals(HubRecoveryAction.RETRY, malformed.recoveryAction)
        assertTrue(malformed.message.contains("malformed", ignoreCase = true))
    }

    @Test
    fun mapsHttpStatusBucketsCorrectly() {
        val retry: () -> Unit = {}

        val http401 = GatewayErrorMapper.map(
            GatewayNetworkException(GatewayNetworkError.HttpStatus(401, "Invalid token")),
            retryAction = retry,
        )
        assertEquals(HubRecoveryAction.SIGN_IN_AGAIN, http401.recoveryAction)
        assertTrue(http401.technicalDetails?.contains("HTTP 401") == true)

        val http403 = GatewayErrorMapper.map(
            GatewayNetworkException(GatewayNetworkError.HttpStatus(403, "Forbidden")),
            retryAction = retry,
        )
        assertEquals(HubRecoveryAction.NONE, http403.recoveryAction)
        assertTrue(http403.technicalDetails?.contains("HTTP 403") == true)

        val http404 = GatewayErrorMapper.map(
            GatewayNetworkException(GatewayNetworkError.HttpStatus(404, "Not found")),
            retryAction = retry,
        )
        assertEquals(HubRecoveryAction.NONE, http404.recoveryAction)
        assertTrue(http404.technicalDetails?.contains("HTTP 404") == true)

        val http500 = GatewayErrorMapper.map(
            GatewayNetworkException(GatewayNetworkError.HttpStatus(500, "Internal Server Error")),
            retryAction = retry,
        )
        assertEquals(HubRecoveryAction.RETRY, http500.recoveryAction)
        assertTrue(http500.technicalDetails?.contains("HTTP 500") == true)
        assertFalse(http500.message.contains("Internal Server Error"))

        val http503NoRetry = GatewayErrorMapper.map(
            GatewayNetworkException(GatewayNetworkError.HttpStatus(503, "Service Unavailable")),
        )
        assertEquals(HubRecoveryAction.RECONNECT, http503NoRetry.recoveryAction)
        assertTrue(http503NoRetry.technicalDetails?.contains("HTTP 503") == true)
    }

    @Test
    fun mapsGatewayRpcExceptionVariants() {
        val retry: () -> Unit = {}

        val methodNotFound = GatewayErrorMapper.map(
            GatewaySessionEngine.GatewayRpcException(
                method = "session.export",
                rpcError = JsonRpcError(JsonRpcErrorCodes.METHOD_NOT_FOUND, "Method not found"),
            ),
            retryAction = retry,
        )
        assertEquals(HubRecoveryAction.NONE, methodNotFound.recoveryAction)
        assertTrue(methodNotFound.technicalDetails?.contains("session.export") == true)
        assertTrue(methodNotFound.technicalDetails?.contains("-32601") == true)

        val internalError = GatewayErrorMapper.map(
            GatewaySessionEngine.GatewayRpcException(
                method = "session.list",
                rpcError = JsonRpcError(JsonRpcErrorCodes.INTERNAL_ERROR, "sqlite busy"),
            ),
            retryAction = retry,
        )
        assertEquals(HubRecoveryAction.RETRY, internalError.recoveryAction)
        assertTrue(internalError.technicalDetails?.contains("-32603") == true)

        val unauthorizedRpc = GatewayErrorMapper.map(
            GatewaySessionEngine.GatewayRpcException(
                method = "session.list",
                rpcError = JsonRpcError(401, "Unauthorized session"),
            ),
        )
        assertEquals(HubRecoveryAction.SIGN_IN_AGAIN, unauthorizedRpc.recoveryAction)

        val domainRpc = GatewayErrorMapper.map(
            GatewaySessionEngine.GatewayRpcException(
                method = "prompt.submit",
                rpcError = JsonRpcError(-32000, "Session locked by another run"),
            ),
            fallbackMessage = "Prompt could not be sent.",
            retryAction = retry,
        )
        assertEquals("Session locked by another run", domainRpc.message)
        assertEquals(HubRecoveryAction.RETRY, domainRpc.recoveryAction)
        assertTrue(domainRpc.technicalDetails?.contains("-32000") == true)

        val technicalRpc = GatewayErrorMapper.map(
            GatewaySessionEngine.GatewayRpcException(
                method = "prompt.submit",
                rpcError = JsonRpcError(-32000, "java.lang.IllegalStateException: {\"bad\":true} Bearer secret_123"),
            ),
            fallbackMessage = "Prompt could not be sent.",
        )
        assertEquals("Prompt could not be sent.", technicalRpc.message)
        assertFalse(technicalRpc.technicalDetails.orEmpty().contains("secret_123"))
    }

    @Test
    fun mapsGenericThrowablesAndRedactsSecretsAndStackTraces() {
        val retry: () -> Unit = {}

        val timeout = GatewayErrorMapper.map(SocketTimeoutException("read timed out"), retryAction = retry)
        assertEquals(HubRecoveryAction.RETRY, timeout.recoveryAction)

        val dns = GatewayErrorMapper.map(UnknownHostException("bad.host"))
        assertEquals(HubRecoveryAction.RECONNECT, dns.recoveryAction)

        val tls = GatewayErrorMapper.map(SSLException("handshake failed"))
        assertEquals(HubRecoveryAction.RECONNECT, tls.recoveryAction)

        val serialization = GatewayErrorMapper.map(SerializationException("unexpected token"), retryAction = retry)
        assertEquals(HubRecoveryAction.RETRY, serialization.recoveryAction)
        assertTrue(serialization.message.contains("malformed", ignoreCase = true))

        val wsClosed = GatewayErrorMapper.map(IOException("WebSocket closed: 1006"))
        assertEquals(HubRecoveryAction.RECONNECT, wsClosed.recoveryAction)

        val generic = GatewayErrorMapper.map(
            IllegalStateException("raw internal crash"),
            fallbackMessage = "Could not load agents.",
            retryAction = retry,
        )
        assertEquals("Could not load agents.", generic.message)
        assertEquals(HubRecoveryAction.RETRY, generic.recoveryAction)
        assertFalse(generic.message.contains("raw internal crash"))

        val leakyError = GatewayNetworkException(
            GatewayNetworkError.HttpStatus(
                statusCode = 500,
                detail = "Authorization: Bearer super_secret_token_12345 token=abc123 " +
                    "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U\n" +
                    "\tat app.pixelmark.hylo.SecretClass.leak(SecretClass.kt:42)",
            ),
        )
        val mappedLeaky = GatewayErrorMapper.map(leakyError)
        val details = mappedLeaky.technicalDetails
        assertNotNull(details)
        assertFalse(details!!.contains("super_secret_token_12345"))
        assertFalse(details.contains("abc123"))
        assertFalse(details.contains("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"))
        assertFalse(details.contains("SecretClass.leak"))
    }

    @Test
    fun redactsAllSecretFormatsTracebacksAndSanitizesRawMessages() {
        val cases = listOf(
            """{"api_key": "sk-proj-secret1234567890"}""" to "sk-proj-secret1234567890",
            """token="my_quoted_secret" password='hunter2'""" to "my_quoted_secret",
            """password='hunter2'""" to "hunter2",
            "https://admin:SuperSecretPass@host:8443/api" to "SuperSecretPass",
            "client_secret=cs_123 id_token=id_456 auth_token=at_789 x_api_key=xk_000 ws_ticket=wt_111 db_password=pw_222 signing_secret=ss_333" to "cs_123",
            "https://example.com/cb?code=oauth_code_99&sig=hmac_sig_88&key=my_qkey_77&pwd=my_pwd_66" to "oauth_code_99",
            "ghp_0123456789abcdef0123456789abcdef" to "ghp_0123456789abcdef0123456789abcdef",
            "AKIAIOSFODNN7EXAMPLE" to "AKIAIOSFODNN7EXAMPLE",
            "AIzaSyDummyKeyValue1234567890abcdef" to "AIzaSyDummyKeyValue1234567890abcdef",
            "xoxb-1234567890-abcdef" to "xoxb-1234567890-abcdef",
            "-----BEGIN RSA PRIVATE KEY----- MIIEowIBAAKCAQEA -----END RSA PRIVATE KEY-----" to "MIIEowIBAAKCAQEA",
            "Authorization: Token super_secret_123" to "super_secret_123",
            "Authorization: AWS4-HMAC-SHA256 Credential=AKIAIOSFODNN7EXAMPLE/2026, Signature=deadbeef123456" to "deadbeef123456",
            "Cookie: a=1; session_id=cookie_secret_99" to "cookie_secret_99",
            "Boom at app.pixelmark.hylo.Foo.bar(Foo.kt:12) Caused by: java.lang.RuntimeException: hidden" to "Foo.bar",
            "Traceback (most recent call last):\n  File \"/home/dev/app.py\", line 42, in run\nValueError: secret" to "/home/dev/app.py",
        )
        for ((input, secret) in cases) {
            val sanitized = GatewayErrorMapper.sanitizeTechnicalDetail(input).orEmpty()
            assertFalse("Secret '$secret' leaked from input: $input -> $sanitized", sanitized.contains(secret))
        }

        // Additional substring checks for multi-secret lines
        val multiUnderscore = GatewayErrorMapper.sanitizeTechnicalDetail(
            "client_secret=cs_123 id_token=id_456 auth_token=at_789 db_password=pw_222",
        ).orEmpty()
        assertFalse(multiUnderscore.contains("id_456"))
        assertFalse(multiUnderscore.contains("at_789"))
        assertFalse(multiUnderscore.contains("pw_222"))

        val queryParams = GatewayErrorMapper.sanitizeTechnicalDetail(
            "https://example.com/cb?code=oauth_code_99&sig=hmac_sig_88&key=my_qkey_77&pwd=my_pwd_66",
        ).orEmpty()
        assertFalse(queryParams.contains("hmac_sig_88"))
        assertFalse(queryParams.contains("my_qkey_77"))
        assertFalse(queryParams.contains("my_pwd_66"))

        val rawLeak = GatewayErrorMapper.mapRawErrorMessage(
            raw = "MCP failed: sk-proj-secret1234567890",
            fallbackMessage = "MCP test failed.",
            recoveryAction = HubRecoveryAction.RETRY,
            retryAction = {},
        )
        assertEquals("MCP test failed.", rawLeak.message)
        assertFalse(rawLeak.technicalDetails.orEmpty().contains("sk-proj-secret1234567890"))
        assertEquals(HubRecoveryAction.RETRY, rawLeak.recoveryAction)

        // Upstream tool unauthorized message does NOT trigger gateway reauth
        val toolUnauth = GatewayErrorMapper.map(
            GatewaySessionEngine.GatewayRpcException(
                method = "mcp.test",
                rpcError = JsonRpcError(-32000, "MCP tool unauthorized"),
            ),
        )
        assertEquals(HubRecoveryAction.NONE, toolUnauth.recoveryAction)

        // Deterministic config rejection does NOT expose Retry even when retryAction is passed
        val badEndpoint = GatewayErrorMapper.map(
            GatewayNetworkException(
                GatewayNetworkError.EndpointRejected(
                    reason = EndpointRejectionReason.INVALID_SYNTAX,
                    message = "Bad URL",
                ),
            ),
            retryAction = {},
        )
        assertEquals(HubRecoveryAction.NONE, badEndpoint.recoveryAction)

        // Wrapped SocketTimeoutException unwraps properly
        val wrappedTimeout = GatewayErrorMapper.map(
            RuntimeException("Wrapper", SocketTimeoutException("read timed out")),
            retryAction = {},
        )
        assertEquals(HubRecoveryAction.RETRY, wrappedTimeout.recoveryAction)
        assertTrue(wrappedTimeout.technicalDetails?.contains("timed out", ignoreCase = true) == true)
    }
}
