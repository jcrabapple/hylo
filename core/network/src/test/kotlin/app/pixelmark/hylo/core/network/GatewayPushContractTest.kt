package app.pixelmark.hylo.core.network

import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.inbox.WebPushCrypto
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayPushRegistrationRequest
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList

class GatewayPushContractTest {

    private lateinit var server: MockWebServer
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var machine: MachineEntity

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        credentialVault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator()
        val okHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val refreshCoordinator = TokenRefreshCoordinator(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
        )
        restClient = HermesGatewayRestClient(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
            tokenRefreshCoordinator = refreshCoordinator,
        )
        machine = MachineEntity(
            machineId = "machine-gw-push",
            displayName = "Hylo Gateway",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        runBlocking {
            credentialVault.saveNativeTokens(
                machineId = machine.machineId,
                accessToken = "at_gw_push_1",
                refreshToken = "rt_gw_push_1",
                provider = "nous",
            )
        }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `registerPush posts endpoint and P-256 keys to gateway`() = runTest {
        val observed = CopyOnWriteArrayList<Triple<String, String?, String>>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                observed += Triple(
                    "${request.method} ${request.path.orEmpty()}",
                    request.getHeader("Authorization"),
                    request.body.readUtf8(),
                )
                return MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ok":true,"device_id":"device-01","push_crypto":"aes128gcm"}""")
            }
        }

        val response = restClient.registerPush(
            machine = machine,
            request = GatewayPushRegistrationRequest(
                endpoint = "https://ntfy.example.com/up_gateway_topic_123",
                p256dh = "BNcRdreALRFXTkOOUHK1EtK2wtaz5Ry4YfYCA_0QTpQtUbVlUls0VJXg7A8u-Ts1XbjhazAkj7I99e8QcYP7DkM",
                auth = "tBHItJI5svbpez7KI4CCXg",
                deviceId = "device-01",
                transport = "unifiedpush",
            ),
        )

        assertTrue(response.ok)
        assertEquals("device-01", response.deviceId)
        assertEquals("aes128gcm", response.pushCrypto)

        assertEquals(1, observed.size)
        assertEquals("POST /api/push/register", observed[0].first)
        assertEquals("Bearer at_gw_push_1", observed[0].second)
        assertTrue(observed[0].third.contains("https://ntfy.example.com/up_gateway_topic_123"))
        assertTrue(observed[0].third.contains("p256dh"))
        assertTrue(observed[0].third.contains("tBHItJI5svbpez7KI4CCXg"))
        assertTrue(observed[0].third.contains("unifiedpush"))
    }

    @Test
    fun `unregisterPush sends DELETE with device_id to gateway push register endpoint`() = runTest {
        val observed = CopyOnWriteArrayList<Pair<String, String?>>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                observed += "${request.method} ${request.path.orEmpty()}" to request.getHeader("Authorization")
                return MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ok":true}""")
            }
        }

        val response = restClient.unregisterPush(machine, deviceId = "device-01")
        assertTrue(response.ok)
        assertEquals(1, observed.size)
        assertEquals("DELETE /api/push/register?device_id=device-01", observed[0].first)
        assertEquals("Bearer at_gw_push_1", observed[0].second)
    }

    @Test
    fun `gateway wake tickle HMAC verifies and is domain-separated from inbox tickle`() {
        val authSecret = ByteArray(16) { (it + 11).toByte() }
        val wrongSecret = ByteArray(16) { (it + 99).toByte() }
        val nonce = ByteArray(16) { (it + 3).toByte() }
        val deliveryId = 42_000_123L

        val gatewayFrame = WebPushCrypto.buildGatewayTickleHmac(
            deliveryId = deliveryId,
            authSecret = authSecret,
            nonce = nonce,
        )
        assertEquals(WebPushCrypto.TICKLE_FRAME_SIZE, gatewayFrame.size)
        assertEquals(deliveryId, WebPushCrypto.verifyGatewayTickleHmac(gatewayFrame, authSecret))
        assertNull(WebPushCrypto.verifyGatewayTickleHmac(gatewayFrame, wrongSecret))
        // Must NOT validate as an Inbox wake tickle (different domain separation label).
        assertNull(WebPushCrypto.verifyTickleHmac(gatewayFrame, authSecret))

        val inboxFrame = WebPushCrypto.buildTickleHmac(
            deliveryId = deliveryId,
            authSecret = authSecret,
            nonce = nonce,
        )
        assertEquals(deliveryId, WebPushCrypto.verifyTickleHmac(inboxFrame, authSecret))
        assertNull(WebPushCrypto.verifyGatewayTickleHmac(inboxFrame, authSecret))

        // Flip a bit in the MAC tag and verify rejection.
        val tampered = gatewayFrame.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0x01).toByte()
        assertNull(WebPushCrypto.verifyGatewayTickleHmac(tampered, authSecret))
    }
}
