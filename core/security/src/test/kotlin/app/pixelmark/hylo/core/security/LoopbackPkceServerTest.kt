package app.pixelmark.hylo.core.security

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

class LoopbackPkceServerTest {

    @Test
    fun rfc7636AppendixB_computesExactS256ChallengeAndRedactsVerifier() {
        // RFC 7636 Appendix B canonical S256 vector
        val rfcVerifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expectedChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"

        assertEquals(
            expectedChallenge,
            PkceChallengeGenerator.computeS256Challenge(rfcVerifier),
        )

        val generated = PkceChallengeGenerator.generate()
        assertEquals("S256", generated.codeChallengeMethod)
        assertTrue(generated.codeVerifier.length >= 43)
        assertFalse(generated.codeVerifier.contains("="))
        assertTrue(generated.state.length >= 43)
        assertFalse(generated.state.contains("="))
        assertEquals(
            PkceChallengeGenerator.computeS256Challenge(generated.codeVerifier),
            generated.codeChallenge,
        )

        val str = generated.toString()
        assertTrue(str.contains("[REDACTED]"))
        assertFalse(str.contains(generated.codeVerifier))
    }

    @Test(timeout = 10_000)
    fun loopbackServer_binds127001EphemeralPortAndReturnsIntentBounceOnValidCallback() = runBlocking {
        val server = LoopbackPkceServer()
        server.start().use { session ->
            assertTrue(session.port in 1..65535)
            assertEquals("http://127.0.0.1:${session.port}/cb", session.redirectUri)
            assertFalse(session.redirectUri.contains("localhost"))

            val authorizeUrl = session.buildAuthorizeUrl(
                baseUrl = "https://hermes.snakepit.us",
                provider = "nous",
            )
            assertTrue(authorizeUrl.startsWith("https://hermes.snakepit.us/auth/native/authorize?"))
            assertTrue(authorizeUrl.contains("provider=nous"))
            assertTrue(authorizeUrl.contains("code_challenge=${session.challenge.codeChallenge}"))
            assertTrue(authorizeUrl.contains("code_challenge_method=S256"))
            assertTrue(authorizeUrl.contains("state=${session.challenge.state}"))

            val callbackDeferred = async(Dispatchers.IO) {
                session.awaitCallback()
            }

            // Browser favicon probe must not kill the pending callback listener
            val faviconConn = (URL("http://127.0.0.1:${session.port}/favicon.ico").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            assertEquals(404, faviconConn.responseCode)
            faviconConn.disconnect()

            val cbUrl = URL("http://127.0.0.1:${session.port}/cb?code=gw_123&state=${session.challenge.state}")
            val conn = (cbUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            assertEquals(200, conn.responseCode)
            val cacheControl = conn.getHeaderField("Cache-Control").orEmpty()
            assertTrue("Expected no-store header, got $cacheControl", cacheControl.contains("no-store"))
            val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            assertTrue(
                "Expected intent deep-link bounce in HTML: $html",
                html.contains("intent://auth-complete#Intent;scheme=hylo;package=app.pixelmark.hylo;end"),
            )
            assertTrue("Expected fallback button in HTML: $html", html.contains("Return to Hylo"))

            val result = withTimeout(3_000) { callbackDeferred.await() }
            assertTrue("Expected Authorized, got $result", result is LoopbackCallbackResult.Authorized)
            val authorized = result as LoopbackCallbackResult.Authorized
            assertEquals("gw_123", authorized.code)
            assertEquals(session.challenge.codeVerifier, authorized.codeVerifier)
            assertEquals(session.redirectUri, authorized.redirectUri)

            val rendered = authorized.toString()
            assertTrue(rendered.contains("[REDACTED]"))
            assertFalse(rendered.contains("gw_123"))
            assertFalse(rendered.contains(session.challenge.codeVerifier))
            assertTrue(session.isClosed)
        }
    }

    @Test(timeout = 15_000)
    fun loopbackServer_survivesIdlePreconnectOversizedMalformedAndMismatchedStateThenCompletesValidCallback() = runBlocking {
        val server = LoopbackPkceServer()
        server.start(clientReadTimeoutMs = 150).use { session ->
            val callbackDeferred = async(Dispatchers.IO) {
                session.awaitCallback()
            }

            // 1. Speculative idle browser TCP preconnect (never writes bytes, triggers SocketTimeoutException)
            Socket().use { idlePreconnect ->
                idlePreconnect.connect(InetSocketAddress("127.0.0.1", session.port), 2_000)
                Thread.sleep(220)
            }
            assertFalse("Idle preconnect timeout must not close PKCE listener", session.isClosed)

            // 2. Oversized request line (> 8192 bytes) must be capped, rejected with 400, and keep listening
            Socket().use { oversizedSock ->
                oversizedSock.connect(InetSocketAddress("127.0.0.1", session.port), 2_000)
                oversizedSock.soTimeout = 3_000
                val hugePath = "/cb?pad=" + "A".repeat(LoopbackPkceSession.MAX_LINE_BYTES + 256)
                oversizedSock.getOutputStream().apply {
                    write("GET $hugePath HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    flush()
                }
                val statusLine = oversizedSock.getInputStream().bufferedReader(Charsets.US_ASCII).readLine().orEmpty()
                assertTrue("Expected 400 on oversized line, got '$statusLine'", statusLine.contains("400"))
            }
            assertFalse("Oversized probe must not close PKCE listener", session.isClosed)

            // 3. Malformed / missing-code request returns 400 and keeps listening
            val missingCodeUrl = URL("http://127.0.0.1:${session.port}/cb?state=${session.challenge.state}")
            val missingCodeConn = (missingCodeUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            assertEquals(400, missingCodeConn.responseCode)
            missingCodeConn.disconnect()
            assertFalse("Missing-code 400 must not close PKCE listener", session.isClosed)

            // 4. Forged / mismatched OAuth state returns 400 and keeps listening (anti-local-DoS)
            val forgedUrl = URL("http://127.0.0.1:${session.port}/cb?code=gw_attacker&state=forged_wrong_state")
            val forgedConn = (forgedUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            assertEquals(400, forgedConn.responseCode)
            forgedConn.disconnect()
            assertFalse("State-mismatch 400 must keep listener open for genuine callback", session.isClosed)

            // 5. Subsequent valid callback on the SAME listener succeeds with 200 OK
            val validUrl = URL("http://127.0.0.1:${session.port}/cb?code=gw_legit_after_probes&state=${session.challenge.state}")
            val validConn = (validUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            assertEquals(200, validConn.responseCode)
            validConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            validConn.disconnect()

            val result = withTimeout(3_000) { callbackDeferred.await() }
            assertTrue("Expected Authorized after probes, got $result", result is LoopbackCallbackResult.Authorized)
            assertEquals("gw_legit_after_probes", (result as LoopbackCallbackResult.Authorized).code)
            assertTrue(session.isClosed)
        }
    }

    @Test(timeout = 10_000)
    fun loopbackServer_closesSocketCleanlyOnCancellationAndTimeout() = runBlocking {
        val server = LoopbackPkceServer()
        val session = server.start()
        val port = session.port
        var caughtCancellation = false

        val waiterJob = launch(Dispatchers.IO) {
            try {
                session.awaitCallback()
            } catch (e: CancellationException) {
                caughtCancellation = true
                throw e
            }
        }

        // Deterministic proof that awaitCallback() is actively serving inside accept()
        val probeConn = (URL("http://127.0.0.1:$port/favicon.ico").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 3_000
            readTimeout = 3_000
        }
        assertEquals(404, probeConn.responseCode)
        probeConn.disconnect()

        waiterJob.cancel()
        withTimeout(2_000) { waiterJob.join() }

        assertTrue(caughtCancellation)
        assertTrue(session.isClosed)

        try {
            Socket().use { sock ->
                sock.connect(InetSocketAddress("127.0.0.1", port), 500)
            }
            fail("Expected loopback socket on port $port to be closed after cancellation")
        } catch (_: ConnectException) {
            // Expected: socket closed cleanly
        }

        // Also verify short timeout closes cleanly
        server.start(timeoutMs = 120L).use { timedSession ->
            try {
                timedSession.awaitCallback()
                fail("Expected LoopbackPkceTimeoutException")
            } catch (_: LoopbackPkceTimeoutException) {
                assertTrue(timedSession.isClosed)
            }
        }
    }

    @Test(timeout = 10_000)
    fun loopbackServer_stalledSlowlorisConnectionDoesNotBlockValidCallback() = runBlocking {
        val server = LoopbackPkceServer()
        // Use a long client read timeout so a blocking accept loop would hang for >4s.
        server.start(timeoutMs = 8_000L, clientReadTimeoutMs = 4_000).use { session ->
            val callbackDeferred = async(Dispatchers.IO) {
                session.awaitCallback()
            }

            // Open a stalled TCP connection that sends zero bytes and holds open.
            val stalledSocket = Socket()
            stalledSocket.connect(InetSocketAddress("127.0.0.1", session.port), 1_000)
            try {
                // Immediately issue a genuine OAuth callback on a second socket; it must complete
                // quickly without waiting 4s for the stalled socket to time out.
                val startMs = System.currentTimeMillis()
                val validUrl = URL(
                    "http://127.0.0.1:${session.port}/cb?code=gw_fast_path&state=${session.challenge.state}",
                )
                val validConn = (validUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 1_500
                    readTimeout = 1_500
                }
                assertEquals(200, validConn.responseCode)
                validConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                validConn.disconnect()

                val result = withTimeout(1_500) { callbackDeferred.await() }
                val elapsedMs = System.currentTimeMillis() - startMs
                assertTrue("Expected fast completion (< 2s), took ${elapsedMs}ms", elapsedMs < 2_000L)
                assertEquals("gw_fast_path", (result as LoopbackCallbackResult.Authorized).code)
                assertTrue(session.isClosed)
            } finally {
                runCatching { stalledSocket.close() }
            }
        }
    }
}
