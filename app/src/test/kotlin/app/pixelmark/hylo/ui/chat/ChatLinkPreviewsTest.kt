package app.pixelmark.hylo.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class ChatLinkPreviewsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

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

    @Test
    fun extractPreviewableUrls_filtersCodeUnsafeSchemesPrivateHostsAndCapsAtMax() {
        val text = """
            Check [Docs](https://developer.android.com/jetpack/compose?hl=en), https://kotlinlang.org/docs/home.html.
            Duplicate: https://kotlinlang.org/docs/home.html and [Balance](https://en.wikipedia.org/wiki/Function_(mathematics)).
            Extra valid fourth URL: https://github.com/google/material-components-android.
            Unsafe/cleartext/local ignored: http://example.com, https://localhost/admin, https://127.0.0.1/x, https://192.168.1.5/y, https://10.0.0.2/z, https://printer.local/, javascript:alert(1).
            Code ignored: `https://ignored-inline.example.com/`
            ```kotlin
            val url = "https://ignored-fenced.example.com/"
            ```
        """.trimIndent()

        val urls = extractPreviewableUrls(text, maxUrls = 3)
        assertEquals(
            listOf(
                "https://developer.android.com/jetpack/compose?hl=en",
                "https://kotlinlang.org/docs/home.html",
                "https://en.wikipedia.org/wiki/Function_(mathematics)",
            ),
            urls,
        )
    }

    @Test
    fun extractPreviewableUrls_stripsMarkdownFormattingDelimitersAndTrailingAsterisks() {
        val text = """
            Bold domain: **https://example.com**
            Bold path with period: **https://docs.example.org/guide.**
            Italic: *https://italic.example.net/page*
            Strikethrough: ~~https://strike.example.io/item~~
            Underscore: __https://under.example.dev/ref__
            Unbalanced trailing stars: https://rawstars.example.com**
            Parenthesized bold: **(https://paren.example.org/info)**
            Angle bracket markdown: [Angle](<https://angle.example.com/x>)
            Markdown image ignored: ![Logo](https://cdn.example.com/logo.png)
        """.trimIndent()

        val urls = extractPreviewableUrls(text, maxUrls = 10)
        assertEquals(
            listOf(
                "https://example.com/",
                "https://docs.example.org/guide",
                "https://italic.example.net/page",
                "https://strike.example.io/item",
                "https://under.example.dev/ref",
                "https://rawstars.example.com/",
                "https://paren.example.org/info",
                "https://angle.example.com/x",
            ),
            urls,
        )
        assertFalse("Host containing asterisks must be rejected", isPublicPreviewHost("example.com**"))
    }

    @Test
    fun parseLinkPreviewHtml_extractsOpenGraphTwitterEntitiesAndRejectsUnsafeImages() {
        val html = """
            <!doctype html>
            <html>
            <head>
              <meta content="Kotlin &amp; Compose &#39;Guide&#39;" property="og:title">
              <meta name="description" content="Modern UI toolkit &quot;basics&quot;">
              <meta property="og:site_name" content="Kotlin Docs">
              <meta property="og:image" content="/assets/hero.png">
              <title>Fallback Title</title>
            </head>
            </html>
        """.trimIndent()

        val meta = parseLinkPreviewHtml(
            url = "https://kotlinlang.org/docs/compose.html",
            html = html,
        )
        assertEquals("Kotlin & Compose 'Guide'", meta.title)
        assertEquals("Modern UI toolkit \"basics\"", meta.description)
        assertEquals("Kotlin Docs", meta.siteName)
        assertEquals("kotlinlang.org", meta.domain)
        assertEquals("https://kotlinlang.org/assets/hero.png", meta.imageUrl)

        val unsafeImgHtml = """<meta property="og:title" content="Test"><meta property="og:image" content="http://127.0.0.1/leak.png">"""
        val safeMeta = parseLinkPreviewHtml("https://example.org/post", unsafeImgHtml)
        assertNull(safeMeta.imageUrl)
    }

    @Test
    fun repository_fetchesHtmlCachesRepeatedRequestsAndRejectsNonHtml() {
        val requestCounter = AtomicInteger(0)
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                requestCounter.incrementAndGet()
                return when (request.path) {
                    "/article" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "text/html; charset=utf-8")
                        .setBody(
                            """
                            <html><head>
                              <meta property="og:title" content="Mock Article Title">
                              <meta property="og:description" content="Concise article summary">
                              <meta property="og:site_name" content="MockSite">
                            </head></html>
                            """.trimIndent(),
                        )
                    "/binary" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/octet-stream")
                        .setBody("BINARY")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val repo = ChatLinkPreviewRepository(
            okHttpClient = OkHttpClient(),
            allowLoopbackForTests = true,
        )
        val articleUrl = server.url("/article").toString()
        val first = runBlocking { repo.fetchPreview(articleUrl) }
        val second = runBlocking { repo.fetchPreview(articleUrl) }

        assertEquals("Mock Article Title", first?.title)
        assertEquals("Concise article summary", first?.description)
        assertEquals("MockSite", first?.siteName)
        assertEquals(first, second)
        assertEquals("Cached fetch should issue only one HTTP GET", 1, requestCounter.get())

        val binaryUrl = server.url("/binary").toString()
        val binaryFallback = runBlocking { repo.fetchPreview(binaryUrl) }
        assertTrue(binaryFallback != null && binaryFallback.description.isEmpty())
    }

    @Test
    fun linkPreviewStrip_honorsEnabledToggleWithoutNetworkFetchWhenDisabled() {
        val fetchCount = AtomicInteger(0)
        val fakeFetcher = object : ChatLinkPreviewFetcher {
            override suspend fun fetchPreview(url: String): LinkPreviewMetadata {
                fetchCount.incrementAndGet()
                return LinkPreviewMetadata(
                    url = url,
                    domain = "developer.android.com",
                    title = "Jetpack Compose Guide",
                    description = "Build native Android UIs declaratively",
                    siteName = "Android Developers",
                )
            }
        }
        var previewsEnabled by mutableStateOf(false)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                CompositionLocalProvider(LocalChatLinkPreviewFetcher provides fakeFetcher) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        ChatLinkPreviewStrip(
                            text = "See https://developer.android.com/compose for details.",
                            enabled = previewsEnabled,
                        )
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        assertEquals(0, fetchCount.get())
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_LINK_PREVIEW_PREFIX}0").assertDoesNotExist()

        previewsEnabled = true
        composeTestRule.waitForIdle()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) { fetchCount.get() == 1 }
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_LINK_PREVIEW_PREFIX}0").assertIsDisplayed()
        composeTestRule.onNodeWithText("Jetpack Compose Guide").assertIsDisplayed()
        composeTestRule.onNodeWithText("Android Developers").assertIsDisplayed()
    }

    @Test
    fun publicOnlyAddressAndDns_rejectPrivateCgnatLinkLocalUlaAndIpv4Mapped() {
        assertTrue(isPublicPreviewAddress(InetAddress.getByName("93.184.216.34")))
        assertTrue(isPublicPreviewAddress(InetAddress.getByName("2606:4700:4700::1111")))

        val blockedAddresses = listOf(
            InetAddress.getByName("127.0.0.1"),
            InetAddress.getByName("0.0.0.0"),
            InetAddress.getByName("10.0.0.1"),
            InetAddress.getByName("172.16.5.4"),
            InetAddress.getByName("192.168.1.10"),
            InetAddress.getByName("100.64.0.1"),
            InetAddress.getByName("169.254.169.254"),
            InetAddress.getByName("::1"),
            InetAddress.getByName("fc00::1"),
            InetAddress.getByName("fd12:3456:789a::1"),
            InetAddress.getByName("fe80::1"),
            // Raw 16-byte IPv4-mapped IPv6 ::ffff:127.0.0.1 and ::ffff:10.0.0.1
            InetAddress.getByAddress(byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, 127, 0, 0, 1)),
            InetAddress.getByAddress(byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, 10, 0, 0, 1)),
        )
        for (addr in blockedAddresses) {
            assertFalse("Expected non-public address to be blocked: $addr", isPublicPreviewAddress(addr))
        }

        val rebindingDns = PublicOnlyDns(
            baseDns = object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = when (hostname) {
                    "rebind-lan.example.org" -> listOf(InetAddress.getByName("10.0.0.42"))
                    "rebind-cgnat.example.org" -> listOf(InetAddress.getByName("100.64.1.2"))
                    "rebind-ula.example.org" -> listOf(InetAddress.getByName("fd00::1"))
                    else -> listOf(InetAddress.getByName("93.184.216.34"))
                }
            },
            allowLoopbackForTests = false,
        )
        for (badHost in listOf("rebind-lan.example.org", "rebind-cgnat.example.org", "rebind-ula.example.org")) {
            try {
                rebindingDns.lookup(badHost)
                fail("Expected PublicOnlyDns to reject $badHost")
            } catch (_: UnknownHostException) {
                // Expected
            }
        }
        assertEquals(1, rebindingDns.lookup("public.example.org").size)
    }

    @Test
    fun repository_blocksRedirectsToPrivateIpsAndCrossSchemeDowngrades() {
        val secretHitCount = AtomicInteger(0)
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse = when (request.path) {
                "/redirect-private-literal" -> MockResponse()
                    .setResponseCode(302)
                    .setHeader("Location", "http://10.0.0.5/secret")
                "/redirect-rebind-host" -> MockResponse()
                    .setResponseCode(302)
                    .setHeader("Location", "http://internal-rebind.example.org/secret")
                else -> {
                    secretHitCount.incrementAndGet()
                    MockResponse().setResponseCode(200).setBody("<title>Secret</title>")
                }
            }
        }

        val repo = ChatLinkPreviewRepository(
            okHttpClient = OkHttpClient(),
            allowLoopbackForTests = true,
            baseDns = object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = when (hostname) {
                    "internal-rebind.example.org" -> listOf(InetAddress.getByName("192.168.1.99"))
                    else -> listOf(InetAddress.getByName(hostname))
                }
            },
        )

        val literalRedirect = runBlocking { repo.fetchPreview(server.url("/redirect-private-literal").toString()) }
        assertTrue(literalRedirect != null && literalRedirect.description.isEmpty())
        assertFalse(literalRedirect?.title.orEmpty().contains("Secret"))

        val rebindRedirect = runBlocking { repo.fetchPreview(server.url("/redirect-rebind-host").toString()) }
        assertTrue(rebindRedirect != null && rebindRedirect.description.isEmpty())
        assertFalse(rebindRedirect?.title.orEmpty().contains("Secret"))
        assertEquals(0, secretHitCount.get())

        // Verify strict production previewClient blocks cross-scheme redirects and cleartext requests
        val strictRepo = ChatLinkPreviewRepository(
            okHttpClient = OkHttpClient(),
            allowLoopbackForTests = false,
        )
        assertFalse(strictRepo.previewClient.followSslRedirects)
        try {
            strictRepo.previewClient.newCall(
                Request.Builder().url(server.url("/redirect-private-literal")).get().build(),
            ).execute().close()
            fail("Expected strict previewClient to reject loopback / cleartext")
        } catch (_: IOException) {
            // Expected
        }
    }

    @Test
    fun repository_cancellingLeaderCompletesCoalescedWaiterWithNullInsteadOfCancellationException() {
        val enteredHandler = CountDownLatch(1)
        val releaseHandler = CountDownLatch(1)
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                enteredHandler.countDown()
                releaseHandler.await(3, TimeUnit.SECONDS)
                return MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/html")
                    .setBody("<html><head><title>Loaded Title</title></head></html>")
            }
        }

        val repo = ChatLinkPreviewRepository(
            okHttpClient = OkHttpClient(),
            allowLoopbackForTests = true,
        )
        val slowUrl = server.url("/slow-leader-cancel").toString()

        runBlocking {
            val leader = async(Dispatchers.Default) { repo.fetchPreview(slowUrl) }
            assertTrue(enteredHandler.await(3, TimeUnit.SECONDS))

            val waiterEntered = CompletableDeferred<Unit>()
            val waiter = async(Dispatchers.Default) {
                waiterEntered.complete(Unit)
                repo.fetchPreview(slowUrl)
            }
            waiterEntered.await()

            leader.cancel()
            releaseHandler.countDown()

            val waiterResult = try {
                waiter.await()
            } catch (cancelled: CancellationException) {
                fail("Coalesced waiter must not fail with CancellationException: $cancelled")
                null
            }
            assertNull(waiterResult)
        }
    }
}
