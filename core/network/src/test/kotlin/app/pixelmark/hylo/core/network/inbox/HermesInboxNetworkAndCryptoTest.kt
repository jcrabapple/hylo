package app.pixelmark.hylo.core.network.inbox

import app.pixelmark.hylo.core.network.di.NetworkModule
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Dns
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.net.InetAddress

class HermesInboxNetworkAndCryptoTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun serverBaseUrl(): String = server.url("/").toString().trimEnd('/')

    private fun lanClient(
        bearerToken: String? = "hi_dev1_secret123",
        cfAccessClientId: String? = null,
        cfAccessClientSecret: String? = null,
        dns: Dns = Dns.SYSTEM,
    ): HermesInboxApiClient = HermesInboxApiClient(
        config = InboxServerConfig(
            baseUrl = serverBaseUrl(),
            bearerToken = bearerToken,
            cfAccessClientId = cfAccessClientId,
            cfAccessClientSecret = cfAccessClientSecret,
            allowInsecureLanHttp = true,
        ),
        dns = dns,
    )

    // ── parseHermesInboxPairUri ───────────────────────────────────────────

    @Test
    fun parsePairUriAcceptsValidAndUrlEncodedParams() {
        val simple = parseHermesInboxPairUri(
            "hermesinbox://pair?url=https://inbox.example.com&code=hp_abc123",
        )
        assertNotNull(simple)
        assertEquals("https://inbox.example.com", simple?.baseUrl)
        assertEquals("hp_abc123", simple?.pairCode)

        val encoded = parseHermesInboxPairUri(
            "  HERMESINBOX://PAIR/?code=hp_987-xyz_01&url=https%3A%2F%2Finbox.example.com%3A8941%2Fsub%2F  ",
        )
        assertNotNull(encoded)
        assertEquals("https://inbox.example.com:8941/sub", encoded?.baseUrl)
        assertEquals("hp_987-xyz_01", encoded?.pairCode)

        val tailscaleHttp = parseHermesInboxPairUri(
            "hermesinbox://pair?url=http%3A%2F%2F100.100.10.1%3A8941&code=hp_ts01",
        )
        assertNotNull(tailscaleHttp)
        assertEquals("http://100.100.10.1:8941", tailscaleHttp?.baseUrl)
        assertEquals("hp_ts01", tailscaleHttp?.pairCode)
    }

    @Test
    fun parsePairUriRejectsMissingFieldsAndUnsafeSchemes() {
        val invalidInputs = listOf(
            "",
            "   ",
            "https://pair?url=https://inbox.example.com&code=hp_1",
            "hermesinbox://item/42?url=https://inbox.example.com&code=hp_1",
            "hermesinbox://pair",
            "hermesinbox://pair?url=https://inbox.example.com",
            "hermesinbox://pair?code=hp_1",
            "hermesinbox://pair?url=&code=hp_1",
            "hermesinbox://pair?url=https://inbox.example.com&code=",
            "hermesinbox://pair?url=javascript%3Aalert(1)&code=hp_1",
            "hermesinbox://pair?url=file%3A%2F%2F%2Fetc%2Fpasswd&code=hp_1",
            "hermesinbox://pair?url=ftp%3A%2F%2Finbox.example.com&code=hp_1",
            "hermesinbox://pair?url=intent%3A%2F%2Fscan&code=hp_1",
            "hermesinbox://pair?url=https%3A%2F%2Fuser%3Apass%40inbox.example.com&code=hp_1",
            "hermesinbox://pair?url=https%3A%2F%2Finbox.example.com&code=hp%20space",
            "hermesinbox://pair?url=%ZZbad&code=hp_1",
        )
        for (raw in invalidInputs) {
            assertNull("Expected null for invalid URI: $raw", parseHermesInboxPairUri(raw))
        }
    }

    // ── InboxTailscaleSecurityPolicy ──────────────────────────────────────

    @Test
    fun securityPolicyAllowsHttpsAndGatesLanAndTailscaleHttp() {
        // HTTPS is always allowed (public hosts and IPs)
        InboxTailscaleSecurityPolicy.validateUrl("https://inbox.example.com", allowInsecureLanHttp = false)
        InboxTailscaleSecurityPolicy.validateUrl("https://8.8.8.8:8941", allowInsecureLanHttp = false)

        // Cleartext HTTP is blocked by default even on RFC1918, Tailscale CGNAT, and loopback
        for (url in listOf(
            "http://10.0.0.5:8941",
            "http://172.16.4.2:8941",
            "http://192.168.1.20:8941",
            "http://100.64.0.1:8941",
            "http://100.100.10.1:8941",
            "http://127.0.0.1:8941",
            "http://localhost:8941",
        )) {
            assertThrowsSecurityPolicy("Default mode must block $url") {
                InboxTailscaleSecurityPolicy.validateUrl(url, allowInsecureLanHttp = false)
            }
        }

        // Opt-in LAN HTTP allows RFC1918, 100.64.0.0/10 Tailscale CGNAT, loopback, and local/ts hostnames
        for (url in listOf(
            "http://10.0.0.5:8941",
            "http://172.16.0.1:8941",
            "http://172.31.255.254:8941",
            "http://192.168.1.20:8941",
            "http://100.64.0.1:8941",
            "http://100.100.10.1:8941",
            "http://100.127.255.254:8941",
            "http://127.0.0.1:8941",
            "http://localhost:8941",
            "http://[::1]:8941",
            "http://hermes.tail1234.ts.net:8941",
            "http://macmini.local:8941",
        )) {
            InboxTailscaleSecurityPolicy.validateUrl(url, allowInsecureLanHttp = true)
        }

        // Public hosts and out-of-range IPs remain blocked EVEN when allowInsecureLanHttp = true
        for (bad in listOf(
            "http://example.com:8941",
            "http://8.8.8.8:8941",
            "http://100.63.255.254:8941",
            "http://100.128.0.1:8941",
            "http://172.15.255.254:8941",
            "http://172.32.0.1:8941",
            "http://[2001:4860:4860::8888]:8941",
            "https://user:pass@inbox.example.com",
        )) {
            assertThrowsSecurityPolicy("Public/unsafe URL must be blocked even with LAN opt-in: $bad") {
                InboxTailscaleSecurityPolicy.validateUrl(bad, allowInsecureLanHttp = true)
            }
        }
    }

    @Test
    fun securityPolicyBlocksPostDnsPublicResolutionAndRebinding() = runTest {
        assertThrowsSecurityPolicy("Post-DNS must block public IPv4") {
            InboxTailscaleSecurityPolicy.validateResolvedAddress(
                address = InetAddress.getByName("1.2.3.4"),
                allowInsecureLanHttp = true,
            )
        }
        assertThrowsSecurityPolicy("Post-DNS must block 100.63.255.254") {
            InboxTailscaleSecurityPolicy.validateResolvedAddress(
                address = InetAddress.getByName("100.63.255.254"),
                allowInsecureLanHttp = true,
            )
        }
        InboxTailscaleSecurityPolicy.validateResolvedAddress(
            address = InetAddress.getByName("100.64.10.2"),
            allowInsecureLanHttp = true,
        )
        InboxTailscaleSecurityPolicy.validateResolvedAddress(
            address = InetAddress.getByName("192.168.10.5"),
            allowInsecureLanHttp = true,
        )

        // Simulate DNS rebinding: `.local` hostname resolves to public IPv4 93.184.216.34
        val rebindingDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                listOf(InetAddress.getByName("93.184.216.34"))
        }
        val client = HermesInboxApiClient(
            config = InboxServerConfig(
                baseUrl = "http://rebind.local:8941",
                bearerToken = "hi_dev1_secret",
                allowInsecureLanHttp = true,
            ),
            dns = rebindingDns,
        )
        try {
            client.getSummary()
            fail("Expected HermesInboxApiException.SecurityBlocked for DNS-rebound public IP")
        } catch (_: HermesInboxApiException.SecurityBlocked) {
            // expected
        }
    }

    @Test
    fun securityPolicyStripsCfAccessHeadersOnHttpAndBlocksCfRedirect() = runTest {
        // 1. Direct hardened OkHttpClient strips manually-attached CF-Access headers on HTTP
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
        val hardened = buildHardenedInboxOkHttpClient(allowInsecureLanHttp = true)
        val rawRequest = Request.Builder()
            .url(server.url("/api/test"))
            .header("CF-Access-Client-Id", "secret-cf-id")
            .header("CF-Access-Client-Secret", "secret-cf-key")
            .get()
            .build()
        hardened.newCall(rawRequest).execute().use { resp ->
            assertEquals(200, resp.code)
        }
        val recordedRaw = server.takeRequest()
        assertNull(recordedRaw.getHeader("CF-Access-Client-Id"))
        assertNull(recordedRaw.getHeader("CF-Access-Client-Secret"))

        // 2. HermesInboxApiClient omits CF-Access headers on HTTP and catches 302 CF Access redirect
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", "https://team.cloudflareaccess.com/cdn-cgi/access/login"),
        )
        val api = lanClient(
            bearerToken = "hi_dev1_secret",
            cfAccessClientId = "cf-id",
            cfAccessClientSecret = "cf-secret",
        )
        try {
            api.getSummary()
            fail("Expected HermesInboxApiException.SecurityBlocked on Cloudflare Access 302")
        } catch (ex: HermesInboxApiException.SecurityBlocked) {
            assertEquals(
                "https://team.cloudflareaccess.com/cdn-cgi/access/login",
                ex.cloudflareAccessLocation,
            )
        }
        val recordedApi = server.takeRequest()
        assertEquals("Bearer hi_dev1_secret", recordedApi.getHeader("Authorization"))
        assertNull(recordedApi.getHeader("CF-Access-Client-Id"))
        assertNull(recordedApi.getHeader("CF-Access-Client-Secret"))
    }

    // ── WebPushCrypto ─────────────────────────────────────────────────────

    @Test
    fun webPushCryptoRfc8291RoundTripAndTamperRejection() {
        val keys = WebPushCrypto.generateKeyMaterial()
        assertEquals(65, keys.publicKeyUncompressed.size)
        assertEquals(0x04.toByte(), keys.publicKeyUncompressed[0])
        assertEquals(16, keys.authSecret.size)
        assertEquals(keys, keys.copy())

        val payload = """{"v":1,"id":9813,"kind":"run_failed","ch":"alerts_failures","title":"FAILED: Backup"}"""
        val plaintext = payload.toByteArray(Charsets.UTF_8)

        val encryptedPadded = WebPushCrypto.encryptAes128Gcm(
            plaintext = plaintext,
            subscriberP256dhBase64Url = keys.p256dhBase64Url,
            authSecretBase64Url = keys.authBase64Url,
            bucketPad = true,
        )
        // 86-byte aes128gcm header + 512-byte bucket + 16-byte GCM tag = 614 bytes
        assertEquals(86 + 512 + 16, encryptedPadded.size)

        val decryptedPadded = WebPushCrypto.decryptAes128Gcm(
            body = encryptedPadded,
            privateKeyPkcs8 = keys.privateKeyPkcs8,
            publicKeyUncompressed = keys.publicKeyUncompressed,
            authSecret = keys.authSecret,
        )
        assertEquals(payload, String(decryptedPadded, Charsets.UTF_8))

        // Unpadded round-trip
        val encryptedUnpadded = WebPushCrypto.encryptAes128Gcm(
            plaintext = plaintext,
            subscriberP256dhBase64Url = keys.p256dhBase64Url,
            authSecretBase64Url = keys.authBase64Url,
            bucketPad = false,
        )
        val decryptedUnpadded = WebPushCrypto.decryptAes128Gcm(
            body = encryptedUnpadded,
            privateKeyPkcs8 = keys.privateKeyPkcs8,
            publicKeyUncompressed = keys.publicKeyUncompressed,
            authSecret = keys.authSecret,
        )
        assertEquals(payload, String(decryptedUnpadded, Charsets.UTF_8))

        // Flipping 1 ciphertext byte must fail AEAD authentication
        val tampered = encryptedPadded.copyOf()
        tampered[tampered.size - 4] = (tampered[tampered.size - 4].toInt() xor 0x01).toByte()
        var tamperFailed = false
        try {
            WebPushCrypto.decryptAes128Gcm(
                body = tampered,
                privateKeyPkcs8 = keys.privateKeyPkcs8,
                publicKeyUncompressed = keys.publicKeyUncompressed,
                authSecret = keys.authSecret,
            )
        } catch (_: Exception) {
            tamperFailed = true
        }
        assertTrue("Tampered aes128gcm ciphertext must fail AEAD verification", tamperFailed)

        // Wrong receiver key must fail
        val otherKeys = WebPushCrypto.generateKeyMaterial()
        var wrongKeyFailed = false
        try {
            WebPushCrypto.decryptAes128Gcm(
                body = encryptedPadded,
                privateKeyPkcs8 = otherKeys.privateKeyPkcs8,
                publicKeyUncompressed = otherKeys.publicKeyUncompressed,
                authSecret = otherKeys.authSecret,
            )
        } catch (_: Exception) {
            wrongKeyFailed = true
        }
        assertTrue("Wrong recipient keys must fail decryption", wrongKeyFailed)
    }

    @Test
    fun webPushCryptoTickleHmacValidAndTampered() {
        val keys = WebPushCrypto.generateKeyMaterial()
        val frame = WebPushCrypto.buildTickleHmac(deliveryId = 7741L, authSecret = keys.authSecret)
        assertEquals(WebPushCrypto.TICKLE_FRAME_SIZE, frame.size)
        assertTrue(WebPushCrypto.isTickleFrame(frame))
        assertEquals(7741L, WebPushCrypto.verifyTickleHmac(frame, keys.authSecret))

        // Tampered MAC tag
        val badTag = frame.copyOf().also { it[48] = (it[48].toInt() xor 0xFF).toByte() }
        assertNull(WebPushCrypto.verifyTickleHmac(badTag, keys.authSecret))

        // Tampered delivery ID
        val badId = frame.copyOf().also { it[24] = (it[24].toInt() xor 0x01).toByte() }
        assertNull(WebPushCrypto.verifyTickleHmac(badId, keys.authSecret))

        // Wrong version byte
        val badVersion = frame.copyOf().also { it[0] = 0x02 }
        assertFalse(WebPushCrypto.isTickleFrame(badVersion))
        assertNull(WebPushCrypto.verifyTickleHmac(badVersion, keys.authSecret))

        // Wrong auth secret
        val otherKeys = WebPushCrypto.generateKeyMaterial()
        assertNull(WebPushCrypto.verifyTickleHmac(frame, otherKeys.authSecret))

        // Truncated frame
        assertFalse(WebPushCrypto.isTickleFrame(ByteArray(12)))
        assertNull(WebPushCrypto.verifyTickleHmac(ByteArray(12), keys.authSecret))
    }

    // ── HermesInboxApiClient ──────────────────────────────────────────────

    @Test
    fun apiClientPairExchangesCodeForDeviceToken() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setBody(
                    """
                    {
                      "id": "dev-pixel9",
                      "device_token": "hi_dev-pixel9_secretvalue",
                      "server_id": "srv-home-1",
                      "baseline_item_id": 120,
                      "push_crypto": "aes128gcm",
                      "latest_rev": 450
                    }
                    """.trimIndent(),
                ),
        )

        val api = HermesInboxApiClient()
        val response = api.pair(
            baseUrl = serverBaseUrl(),
            pairCode = "hp_5mincode",
            deviceName = "Pixel 9",
            allowInsecureLanHttp = true,
            cfAccessId = null,
            cfAccessSecret = null,
        )
        assertEquals("dev-pixel9", response.id)
        assertEquals("hi_dev-pixel9_secretvalue", response.deviceToken)
        assertEquals("srv-home-1", response.serverId)
        assertEquals(120L, response.baselineItemId)
        assertEquals("aes128gcm", response.pushCrypto)
        assertEquals(450L, response.latestRev)

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/devices/pair", req.path)
        assertNull(req.getHeader("Authorization"))
        val body = HermesInboxJson.decodeFromString(JsonObject.serializer(), req.body.readUtf8())
        assertEquals("Pixel 9", body["name"]?.jsonPrimitive?.content)
        assertEquals("android", body["platform"]?.jsonPrimitive?.content)
        assertEquals("hp_5mincode", body["pair_code"]?.jsonPrimitive?.content)
    }

    @Test
    fun apiClientPairWithMasterWebTokenSendsBearerHeaderAndOmitsPairCode() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setBody(
                    """
                    {
                      "id": "dev-s25",
                      "device_token": "hi_dev-s25_scopedsecret",
                      "server_id": "srv-snakepit",
                      "baseline_item_id": 42,
                      "push_crypto": "aes128gcm",
                      "latest_rev": 99
                    }
                    """.trimIndent(),
                ),
        )

        val api = HermesInboxApiClient()
        val response = api.pair(
            baseUrl = serverBaseUrl(),
            pairCode = "web_master_login_token_123",
            deviceName = "SM-S948U1",
            allowInsecureLanHttp = true,
            cfAccessId = null,
            cfAccessSecret = null,
        )
        assertEquals("dev-s25", response.id)
        assertEquals("hi_dev-s25_scopedsecret", response.deviceToken)
        assertEquals("srv-snakepit", response.serverId)

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/devices/pair", req.path)
        assertEquals("Bearer web_master_login_token_123", req.getHeader("Authorization"))
        val body = HermesInboxJson.decodeFromString(JsonObject.serializer(), req.body.readUtf8())
        assertEquals("SM-S948U1", body["name"]?.jsonPrimitive?.content)
        assertEquals("android", body["platform"]?.jsonPrimitive?.content)
        assertNull(body["pair_code"])
    }

    @Test
    fun apiClientDeltaSyncDecodesItemsGoneAndRev() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "items": [
                        {
                          "id": 42,
                          "source": "cron",
                          "title": "Nightly Backup",
                          "summary": "All snapshots uploaded",
                          "status": "ok",
                          "group_key": "job-backup",
                          "group_label": "Nightly Backup",
                          "profile": "default",
                          "ts": 1700000100.5,
                          "read": 0,
                          "starred": 1,
                          "archived": 0,
                          "rev": 19,
                          "lane": "results"
                        }
                      ],
                      "gone": [11, 12],
                      "next_rev": 19,
                      "more": true,
                      "rules_version": 7,
                      "now": 1700000200.0
                    }
                    """.trimIndent(),
                ),
        )

        val sync = lanClient().sync(sinceRev = 10L, limit = 50)
        assertEquals(1, sync.items.size)
        assertEquals(42L, sync.items[0].id)
        assertEquals(19L, sync.items[0].rev)
        assertEquals("results", sync.items[0].lane)
        assertEquals(listOf(11L, 12L), sync.gone)
        assertEquals(19L, sync.nextRev)
        assertTrue(sync.more)
        assertEquals(7, sync.rulesVersion)

        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/api/sync?since_rev=10&limit=50", req.path)
        assertEquals("Bearer hi_dev1_secret123", req.getHeader("Authorization"))
    }

    @Test
    fun apiClientGetItemDetailDecodesDiffHunks() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "id": 99,
                      "source": "cron",
                      "source_ref": "cron:job-deploy:1700000000",
                      "title": "Deploy Config Check",
                      "summary": "1 file changed",
                      "body": "## Report\nUpdated threshold.",
                      "status": "ok",
                      "tokens_in": 1200,
                      "tokens_out": 340,
                      "cost_usd": 0.0125,
                      "diff": {
                        "added_n": 2,
                        "removed_n": 1,
                        "hunks": [
                          {
                            "before": ["line 1"],
                            "removed": ["timeout = 10"],
                            "added": ["timeout = 30", "retries = 3"],
                            "after": ["line 4"]
                          }
                        ],
                        "more_hunks": 0
                      },
                      "chat_count": 2
                    }
                    """.trimIndent(),
                ),
        )

        val detail = lanClient().getItemDetail(99L)
        assertEquals(99L, detail.id)
        assertEquals("cron:job-deploy:1700000000", detail.sourceRef)
        assertEquals(1200L, detail.tokensIn)
        assertEquals(340L, detail.tokensOut)
        assertEquals(2, detail.chatCount)
        val diff = detail.diff
        assertNotNull(diff)
        assertEquals(2, diff?.addedN)
        assertEquals(1, diff?.removedN)
        assertEquals(1, diff?.hunks?.size)
        assertEquals(listOf("timeout = 10"), diff?.hunks?.get(0)?.removed)
        assertEquals(listOf("timeout = 30", "retries = 3"), diff?.hunks?.get(0)?.added)

        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/api/items/99", req.path)
    }

    @Test
    fun apiClientRulesUpdateJobRuleMuteAndFlushDigest() = runTest {
        val api = lanClient()

        // 1. updateRules -> POST /api/rules/global
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"version":8}"""))
        val rulesRes = api.updateRules(
            InboxRulesUpdateRequest(
                enabled = true,
                quietBreakthrough = "failure",
                rateLimitPerHour = 20,
                pushContent = "title_only",
                defaultMode = mapOf("silent" to "failures", "explicit" to "all"),
            ),
        )
        assertTrue(rulesRes.ok)
        assertEquals(8, rulesRes.version)
        val rulesReq = server.takeRequest()
        assertEquals("POST", rulesReq.method)
        assertEquals("/api/rules/global", rulesReq.path)
        val rulesJson = HermesInboxJson.decodeFromString(JsonObject.serializer(), rulesReq.body.readUtf8())
        assertEquals(true, rulesJson["enabled"]?.jsonPrimitive?.boolean)
        assertEquals("failure", rulesJson["quiet_breakthrough"]?.jsonPrimitive?.content)
        assertEquals(20, rulesJson["rate_limit_per_hour"]?.jsonPrimitive?.int)
        assertEquals("title_only", rulesJson["push_content"]?.jsonPrimitive?.content)
        assertEquals("all", rulesJson["default_mode"]?.jsonObject?.get("explicit")?.jsonPrimitive?.content)

        // 2. setJobRule -> POST /api/rules/jobs/{profile}/{jobId}
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"version":9}"""))
        val jobRuleRes = api.setJobRule(
            profile = "work",
            jobId = "job-backup",
            request = InboxJobRuleUpdateRequest(
                mode = "digest",
                priority = "high",
                muteForSeconds = 3600.0,
                alwaysPushFailures = true,
            ),
        )
        assertTrue(jobRuleRes.ok)
        assertEquals(9, jobRuleRes.version)
        val jobRuleReq = server.takeRequest()
        assertEquals("POST", jobRuleReq.method)
        assertEquals("/api/rules/jobs/work/job-backup", jobRuleReq.path)
        val jobRuleJson = HermesInboxJson.decodeFromString(JsonObject.serializer(), jobRuleReq.body.readUtf8())
        assertEquals("digest", jobRuleJson["mode"]?.jsonPrimitive?.content)
        assertEquals("high", jobRuleJson["priority"]?.jsonPrimitive?.content)
        assertEquals(3600.0, requireNotNull(jobRuleJson["mute_for"]?.jsonPrimitive?.double), 0.0001)
        assertEquals(true, jobRuleJson["always_push_failures"]?.jsonPrimitive?.boolean)

        // 3. muteAll (duration + clear) -> POST /api/rules/mute-all
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"ok":true,"mute_all_until":1700003600.0,"version":10}"""),
        )
        val muteRes = api.muteAll(InboxMuteRequest(forSeconds = 1800.0))
        assertTrue(muteRes.ok)
        assertEquals(1700003600.0, requireNotNull(muteRes.muteAllUntil), 0.0001)
        val muteReq = server.takeRequest()
        assertEquals("/api/rules/mute-all", muteReq.path)
        val muteJson = HermesInboxJson.decodeFromString(JsonObject.serializer(), muteReq.body.readUtf8())
        assertEquals(1800.0, requireNotNull(muteJson["for"]?.jsonPrimitive?.double), 0.0001)

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"mute_all_until":null,"version":11}"""))
        val unmuteRes = api.muteAll(InboxMuteRequest(clear = true))
        assertTrue(unmuteRes.ok)
        assertNull(unmuteRes.muteAllUntil)
        val unmuteReq = server.takeRequest()
        val unmuteJson = HermesInboxJson.decodeFromString(JsonObject.serializer(), unmuteReq.body.readUtf8())
        assertEquals(JsonNull, unmuteJson["until"])

        // 4. flushDigest -> POST /api/rules/digest/flush
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"flushed":3}"""))
        val flushRes = api.flushDigest()
        assertTrue(flushRes.ok)
        assertEquals(3, flushRes.flushed)
        val flushReq = server.takeRequest()
        assertEquals("POST", flushReq.method)
        assertEquals("/api/rules/digest/flush", flushReq.path)
    }

    @Test
    fun apiClientMutateBulkPushRevokeAndReindex() = runTest {
        val api = lanClient()

        // mutateItem
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
        api.mutateItem(7L, InboxMutationRequest(read = true, clearSnooze = true))
        val mutReq = server.takeRequest()
        assertEquals("/api/items/7", mutReq.path)
        val mutJson = HermesInboxJson.decodeFromString(JsonObject.serializer(), mutReq.body.readUtf8())
        assertEquals(true, mutJson["read"]?.jsonPrimitive?.boolean)
        assertEquals(0, mutJson["snoozed_until"]?.jsonPrimitive?.int)

        // bulkMutate
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"changed":2}"""))
        val bulkRes = api.bulkMutate(InboxBulkMutationRequest(action = "archive", ids = listOf(1L, 2L)))
        assertEquals(2, bulkRes.changed)
        val bulkReq = server.takeRequest()
        assertEquals("/api/bulk", bulkReq.path)
        val bulkJson = HermesInboxJson.decodeFromString(JsonObject.serializer(), bulkReq.body.readUtf8())
        assertEquals("archive", bulkJson["action"]?.jsonPrimitive?.content)
        assertEquals(2, bulkJson["ids"]?.jsonArray?.size)

        // registerPush
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
        api.registerPush(
            deviceId = "dev-1",
            push = InboxPushRegistrationRequest(
                transport = "unifiedpush",
                endpoint = "https://ntfy.sh/up_topic",
                p256dh = "BPubKey",
                auth = "AuthSecret",
            ),
        )
        val pushReq = server.takeRequest()
        assertEquals("/api/devices/dev-1", pushReq.path)
        val pushJson = HermesInboxJson.decodeFromString(JsonObject.serializer(), pushReq.body.readUtf8())
        assertEquals("unifiedpush", pushJson["push"]?.jsonObject?.get("transport")?.jsonPrimitive?.content)

        // revokeDevice
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"revoked_at":1700000999.0}"""))
        val revokeRes = api.revokeDevice("dev-1")
        assertEquals(1700000999.0, requireNotNull(revokeRes.revokedAt), 0.0001)
        assertEquals("/api/devices/dev-1/revoke", server.takeRequest().path)

        // triggerReindex
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"new":5}"""))
        val reindexRes = api.triggerReindex()
        assertEquals(5, reindexRes.indexedCount)
        assertEquals("/api/reindex", server.takeRequest().path)
    }

    @Test
    fun apiClientMaps401And403ToTypedExceptions() = runTest {
        val api = lanClient()

        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"invalid token"}"""))
        try {
            api.getSummary()
            fail("Expected HermesInboxApiException.Unauthorized")
        } catch (ex: HermesInboxApiException.Unauthorized) {
            assertTrue(ex.responseBody.contains("invalid token"))
        }

        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"forbidden"}"""))
        try {
            api.triggerReindex()
            fail("Expected HermesInboxApiException.Forbidden")
        } catch (ex: HermesInboxApiException.Forbidden) {
            assertTrue(ex.responseBody.contains("forbidden"))
        }
    }

    // ── HermesInboxSseClient ──────────────────────────────────────────────

    @Test
    fun sseClientEmitsConnectedPingSyncHintsAndDisconnected() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "event: hello\n" +
                        "data: {\"now\":1700000000.0,\"rules_version\":4,\"cursor\":10,\"rev\":42}\n\n" +
                        ": ping\n\n" +
                        "event: sync\n" +
                        "data: {\"rev\":43}\n\n" +
                        "event: rules\n" +
                        "data: {\"version\":5}\n\n" +
                        "event: notification\n" +
                        "id: 11\n" +
                        "data: {\"id\":11,\"source\":\"cron\",\"kind\":\"run_failed\",\"severity\":\"error\"," +
                        "\"channel\":\"alerts_failures\",\"title\":\"Job Failed\",\"decision\":\"push\"," +
                        "\"reason\":\"failure\"}\n\n",
                ),
        )

        val sse = HermesInboxSseClient(
            config = InboxServerConfig(
                baseUrl = serverBaseUrl(),
                bearerToken = "hi_dev1_secret123",
                allowInsecureLanHttp = true,
            ),
        )
        val events = sse.observeEvents(lastEventId = 10L).toList()

        assertEquals(6, events.size)
        val connected = events[0] as HermesInboxSseEvent.Connected
        assertEquals(4, connected.rulesVersion)
        assertEquals(10L, connected.cursor)
        assertEquals(42L, connected.rev)

        val ping = events[1] as HermesInboxSseEvent.Ping
        assertEquals("ping", ping.comment)

        val syncHint = events[2] as HermesInboxSseEvent.SyncHint
        assertEquals(InboxSyncHintKind.SYNC, syncHint.kind)
        assertEquals(43L, syncHint.rev)

        val rulesHint = events[3] as HermesInboxSseEvent.SyncHint
        assertEquals(InboxSyncHintKind.RULES, rulesHint.kind)
        assertEquals(5, rulesHint.rulesVersion)

        val notifHint = events[4] as HermesInboxSseEvent.SyncHint
        assertEquals(InboxSyncHintKind.NOTIFICATION, notifHint.kind)
        assertEquals(11L, notifHint.eventId)
        assertEquals("Job Failed", notifHint.notification?.title)

        assertTrue(events[5] is HermesInboxSseEvent.Disconnected)

        val recorded = server.takeRequest()
        assertEquals("/api/events", recorded.path)
        assertEquals("10", recorded.getHeader("Last-Event-ID"))
        assertEquals("Bearer hi_dev1_secret123", recorded.getHeader("Authorization"))
    }

    @Test
    fun bulkSnoozeAndAutoArchiveSettings_roundTripWithoutCapabilities() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"changed":2}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"views":{"inbox":3,"results":2,"activity":1,"attention":1,"attention_total":1,"starred":0,"snoozed":1,"archive":2,"inbox_groups":2,"unread_cron_jobs":1},"auto_archive":{"days":14,"locked":true},"now":1798000000.0}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"days":14,"locked":true,"source":"env"}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"items":[{"id":7,"source":"cron","title":"Wake test","woke_at":1798000100.0,"read_at":null,"auto_archive_exempt":1,"ts":1797990000.0}],"gone":[],"next_rev":9,"more":false,"rules_version":1,"now":1798000200.0}""",
            ),
        )

        val client = lanClient()
        client.bulkMutate(
            InboxBulkMutationRequest(
                action = "snooze",
                ids = listOf(10L, 11L),
                snoozedUntil = 1798010000.0,
                returnUndo = true,
            ),
        )
        val bulkReq = server.takeRequest()
        assertEquals("/api/bulk", bulkReq.path)
        val bulkBody = HermesInboxJson.parseToJsonElement(bulkReq.body.readUtf8()).jsonObject
        assertEquals("snooze", bulkBody["action"]?.jsonPrimitive?.content)
        assertEquals(listOf(10L, 11L), bulkBody["ids"]?.jsonArray?.map { it.jsonPrimitive.content.toLong() })
        assertEquals(1798010000.0, bulkBody["snoozed_until"]?.jsonPrimitive?.double ?: 0.0, 0.001)
        assertEquals(true, bulkBody["return_undo"]?.jsonPrimitive?.boolean)
        assertFalse(bulkBody.containsKey("capabilities"))

        val summary = client.getSummary()
        assertEquals("/api/summary", server.takeRequest().path)
        assertEquals(14, summary.autoArchive?.days)
        assertEquals(true, summary.autoArchive?.locked)
        assertEquals(2, summary.views.inboxGroups)
        assertEquals(1, summary.views.unreadCronJobs)

        val autoArchiveSettings = client.getAutoArchiveSettings()
        val settingsReq = server.takeRequest()
        assertEquals("/api/settings/auto-archive", settingsReq.path)
        assertEquals(14, autoArchiveSettings.days)
        assertEquals(true, autoArchiveSettings.locked)
        assertEquals("env", autoArchiveSettings.source)

        val syncResp = client.sync(sinceRev = 0L)
        assertEquals(1798000100.0, syncResp.items.first().wokeAt ?: 0.0, 0.001)
        assertNull(syncResp.items.first().readAt)
        assertEquals(1, syncResp.items.first().autoArchiveExempt)
    }

    @Test
    fun sharedNetworkModuleOkHttpClient_allowsOptedInLanHttpAndFailsClosedWithoutOptIn() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"views":{"inbox":0,"results":0,"activity":0,"attention":0,"attention_total":0,"starred":0,"snoozed":0,"archive":0}}""",
            ),
        )
        val sharedClient = NetworkModule.provideOkHttpClient(EndpointSecurityValidator())
        val baseUrl = serverBaseUrl()

        val optedIn = HermesInboxApiClient(
            config = InboxServerConfig(
                baseUrl = baseUrl,
                bearerToken = "hi_dev1_secret",
                allowInsecureLanHttp = true,
            ),
            baseOkHttpClient = sharedClient,
        )
        val summary = optedIn.getSummary()
        assertEquals(0, summary.views.inbox)

        val strict = HermesInboxApiClient(
            config = InboxServerConfig(
                baseUrl = baseUrl,
                bearerToken = "hi_dev1_secret",
                allowInsecureLanHttp = false,
            ),
            baseOkHttpClient = sharedClient,
        )
        try {
            strict.getSummary()
            fail("Expected strict Inbox client to fail closed on HTTP")
        } catch (_: HermesInboxApiException.SecurityBlocked) {
            // expected
        }
    }

    @Test
    fun securityPolicyAllowsTailscaleIpv6UlaAndDualStackWhileBlockingPublicAndLinkLocal() = runTest {
        InboxTailscaleSecurityPolicy.validateUrl("http://[fd7a:115c:a1e0::1]:8941", allowInsecureLanHttp = true)
        InboxTailscaleSecurityPolicy.validateResolvedAddress(
            address = InetAddress.getByName("fd7a:115c:a1e0::1"),
            allowInsecureLanHttp = true,
        )
        assertThrowsSecurityPolicy("Link-local IPv6 fe80::1 must stay blocked") {
            InboxTailscaleSecurityPolicy.validateUrl("http://[fe80::1]:8941", allowInsecureLanHttp = true)
        }
        assertThrowsSecurityPolicy("Public IPv6 must stay blocked") {
            InboxTailscaleSecurityPolicy.validateResolvedAddress(
                address = InetAddress.getByName("2001:4860:4860::8888"),
                allowInsecureLanHttp = true,
            )
        }

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"views":{"inbox":1,"results":0,"activity":0,"attention":0,"attention_total":0,"starred":0,"snoozed":0,"archive":0}}""",
            ),
        )
        val dualStackDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = listOf(
                InetAddress.getByName("fd7a:115c:a1e0::1"),
                InetAddress.getByName("100.64.10.2"),
            )
        }
        // Validate directly through InboxTailscaleDns + server loopback
        val tsDns = InboxTailscaleDns(delegate = dualStackDns, allowInsecureLanHttp = true)
        val resolved = tsDns.lookup("box.tail1234.ts.net")
        assertEquals(2, resolved.size)

        val mixedPublicDns = InboxTailscaleDns(
            delegate = object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = listOf(
                    InetAddress.getByName("fd7a:115c:a1e0::1"),
                    InetAddress.getByName("93.184.216.34"),
                )
            },
            allowInsecureLanHttp = true,
        )
        try {
            mixedPublicDns.lookup("box.tail1234.ts.net")
            fail("Expected dual-stack resolution with public IPv4 to fail closed")
        } catch (_: java.net.UnknownHostException) {
            // expected
        }
    }

    @Test
    fun inboxServerConfigToString_redactsSecrets() {
        val cfg = InboxServerConfig(
            baseUrl = "https://inbox.example.com",
            bearerToken = "hi_dev_supersecret",
            cfAccessClientId = "cf-client-id",
            cfAccessClientSecret = "cf-super-secret",
            allowInsecureLanHttp = false,
        )
        val text = cfg.toString()
        assertFalse(text.contains("hi_dev_supersecret"))
        assertFalse(text.contains("cf-super-secret"))
        assertTrue(text.contains("<redacted>"))
        assertTrue(text.contains("cf-client-id"))
    }

    private inline fun assertThrowsSecurityPolicy(message: String, block: () -> Unit) {
        try {
            block()
            fail(message)
        } catch (_: InboxSecurityPolicyException) {
            // expected
        }
    }
}
