package app.pixelmark.hylo.ui.inbox

import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxItemListRow
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.inbox.HermesInboxJson
import app.pixelmark.hylo.core.network.inbox.InboxDiffDto
import app.pixelmark.hylo.core.network.inbox.InboxDiffHunkDto
import app.pixelmark.hylo.core.protocol.InboxItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1000dp-h900dp")
class InboxReaderAndHtmlSecurityTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    // ── SafeHtmlSanitizer Tests ──────────────────────────────────────────────────────────────────

    @Test
    fun safeHtmlSanitizer_stripsDangerousTagsHandlersSchemesAndExternalCss_whilePreservingSafeMarkup() {
        val hostileHtml = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta http-equiv="refresh" content="0;url=https://evil.test" />
              <link rel="stylesheet" href="https://evil.test/track.css" />
              <style>
                @import url("https://evil.test/imported.css");
                body { color: #1a1a1a; background-image: url("https://evil.test/pixel.png"); width: expression(alert(1)); }
                table { border-collapse: collapse; }
              </style>
            </head>
            <body onload="stealCookies()">
              <script>alert('xss')</script>
              <iframe src="https://evil.test/frame"></iframe>
              <object data="https://evil.test/obj"></object>
              <embed src="https://evil.test/emb" />
              <form action="https://evil.test/phish"><input name="x" /></form>
              <table class="digest">
                <tr>
                  <td>
                    <a href="javascript:alert(1)" onclick="bad()">JS link</a>
                    <a href="hermesinbox://pair?url=https://evil.test&code=hp_1">Pair hijack</a>
                    <a href="hylo://pair?token=secret">Hylo hijack</a>
                    <a href="data:text/html,<script>x</script>">Data html</a>
                    <a href="https://news.ycombinator.com/item?id=42">Safe HN story</a>
                  </td>
                </tr>
              </table>
            </body>
            </html>
        """.trimIndent()

        val clean = SafeHtmlSanitizer.sanitize(hostileHtml)

        assertFalse(clean.contains("<script", ignoreCase = true))
        assertFalse(clean.contains("alert('xss')", ignoreCase = true))
        assertFalse(clean.contains("<iframe", ignoreCase = true))
        assertFalse(clean.contains("<object", ignoreCase = true))
        assertFalse(clean.contains("<embed", ignoreCase = true))
        assertFalse(clean.contains("<form", ignoreCase = true))
        assertFalse(clean.contains("<meta", ignoreCase = true))
        assertFalse(clean.contains("<link", ignoreCase = true))
        assertFalse(clean.contains("onload=", ignoreCase = true))
        assertFalse(clean.contains("onclick=", ignoreCase = true))
        assertFalse(clean.contains("javascript:", ignoreCase = true))
        assertFalse(clean.contains("hermesinbox:", ignoreCase = true))
        assertFalse(clean.contains("hylo:", ignoreCase = true))
        assertFalse(clean.contains("data:text/html", ignoreCase = true))
        assertFalse(clean.contains("@import", ignoreCase = true))
        assertFalse(clean.contains("url(\"https://evil.test/pixel.png\")", ignoreCase = true))
        assertFalse(clean.contains("expression(", ignoreCase = true))

        // Safe styling, tables, and https:// links preserved
        assertTrue(clean.contains("<style>", ignoreCase = true))
        assertTrue(clean.contains("border-collapse: collapse", ignoreCase = true))
        assertTrue(clean.contains("<table class=\"digest\">", ignoreCase = true))
        assertTrue(clean.contains("href=\"https://news.ycombinator.com/item?id=42\""))
    }

    @Test
    fun safeHtmlSanitizer_stripsNestedReconstructedTagsAndFailsClosedPastPassCap() {
        val nestedHostile = """
            <me<meta>ta http-equiv="refresh" content="0;url=https://evil.test/redirect" />
            <scr<script>x</script>ipt>alert('nested-script')</script>
            <scr<meta>ipt>alert('cross-rule')</script>
            <div on<meta>click="alert(1)">Safe text</div>
            <a href="java<meta>script:alert(2)">Bad</a>
            <a href="https://example.com/ok">Good</a>
        """.trimIndent()

        val clean = SafeHtmlSanitizer.sanitize(nestedHostile)

        assertFalse(clean.contains("<meta", ignoreCase = true))
        assertFalse(clean.contains("refresh", ignoreCase = true))
        assertFalse(clean.contains("<script", ignoreCase = true))
        assertFalse(clean.contains("nested-script", ignoreCase = true))
        assertFalse(clean.contains("cross-rule", ignoreCase = true))
        assertFalse(clean.contains("onclick=", ignoreCase = true))
        assertFalse(clean.contains("javascript:", ignoreCase = true))
        assertTrue(clean.contains("Safe text"))
        assertTrue(clean.contains("https://example.com/ok"))

        val deeplyNested = "<me".repeat(SafeHtmlSanitizer.MAX_SANITIZE_PASSES + 2) +
            "<meta>" +
            "ta>".repeat(SafeHtmlSanitizer.MAX_SANITIZE_PASSES + 2)
        assertEquals("", SafeHtmlSanitizer.sanitize(deeplyNested))
    }

    @Test
    fun sandboxedHtmlWebView_blocksNonGestureNavigationsAndAllowsUserTappedHttpLinks() {
        val opened = mutableListOf<String>()
        val client = SafeHtmlSanitizer.createHardenedWebViewClient(
            onOpenExternalUrl = { opened += it },
        )

        val blockedSubresource = client.shouldInterceptRequest(
            null,
            fakeWebResourceRequest("https://evil.test/pixel.png", hasGesture = false),
        )
        assertEquals(403, blockedSubresource?.statusCode)

        // Main-frame loadDataWithBaseURL data:text/html request must pass through (null) so
        // Chromium WebView does not abort with net::ERR_HTTP_RESPONSE_CODE_FAILURE.
        assertNull(
            client.shouldInterceptRequest(
                null,
                fakeWebResourceRequest("data:text/html;charset=utf-8;base64,", hasGesture = false, isMainFrame = true),
            ),
        )
        assertNull(
            client.shouldInterceptRequest(
                null,
                fakeWebResourceRequest("about:blank", hasGesture = false, isMainFrame = true),
            ),
        )
        // Safe inline raster data:image/* subresource passes through; subframe data:text/html,
        // data:image/svg+xml, and file:// remain blocked with HTTP 403.
        assertNull(
            client.shouldInterceptRequest(
                null,
                fakeWebResourceRequest("data:image/png;base64,iVBORw0KGgo=", hasGesture = false, isMainFrame = false),
            ),
        )
        assertEquals(
            403,
            client.shouldInterceptRequest(
                null,
                fakeWebResourceRequest("data:text/html;charset=utf-8;base64,PGgxPmg8L2gxPg==", hasGesture = false, isMainFrame = false),
            )?.statusCode,
        )
        assertEquals(
            403,
            client.shouldInterceptRequest(
                null,
                fakeWebResourceRequest("data:image/svg+xml;base64,PHN2Zy8+", hasGesture = false, isMainFrame = false),
            )?.statusCode,
        )
        assertEquals(
            403,
            client.shouldInterceptRequest(
                null,
                fakeWebResourceRequest("file:///etc/passwd", hasGesture = false, isMainFrame = false),
            )?.statusCode,
        )

        // Programmatic/meta-refresh navigation without user gesture must be blocked
        assertTrue(
            client.shouldOverrideUrlLoading(
                null,
                fakeWebResourceRequest("https://evil.test/redirect", hasGesture = false),
            ),
        )
        assertTrue(opened.isEmpty())

        // Unsafe scheme even with user gesture must be blocked
        assertTrue(
            client.shouldOverrideUrlLoading(
                null,
                fakeWebResourceRequest("javascript:alert(1)", hasGesture = true),
            ),
        )
        assertTrue(opened.isEmpty())

        // Explicit user-tapped https:// and http:// links open cleanly
        assertTrue(
            client.shouldOverrideUrlLoading(
                null,
                fakeWebResourceRequest("https://example.com/story", hasGesture = true),
            ),
        )
        assertTrue(
            client.shouldOverrideUrlLoading(
                null,
                fakeWebResourceRequest("http://example.com/plain", hasGesture = true),
            ),
        )
        assertEquals(listOf("https://example.com/story", "http://example.com/plain"), opened)

        // Also verify mounted SandboxedHtmlWebView wires the gesture-enforcing client
        val mountedOpened = mutableListOf<String>()
        var rootView: View? = null
        composeTestRule.setContent {
            rootView = LocalView.current.rootView
            HyloExpressiveTheme {
                SandboxedHtmlWebView(
                    html = """<a href="https://example.com/digest">Read</a>""",
                    useDarkPalette = false,
                    lightPaperOverride = false,
                    onOpenExternalUrl = { mountedOpened += it },
                )
            }
        }
        composeTestRule.waitForIdle()
        val webView = findFirstWebView(rootView)
        assertNotNull(webView)
        val mountedClient = webView!!.webViewClient
        assertTrue(
            mountedClient.shouldOverrideUrlLoading(
                webView,
                fakeWebResourceRequest("https://evil.test/auto", hasGesture = false),
            ),
        )
        assertTrue(mountedOpened.isEmpty())
        assertTrue(
            mountedClient.shouldOverrideUrlLoading(
                webView,
                fakeWebResourceRequest("https://example.com/digest", hasGesture = true),
            ),
        )
        assertEquals(listOf("https://example.com/digest"), mountedOpened)

        // Simulate renderer process termination: returns true, shows crash fallback, and Reload remounts fresh WebView
        val detail = object : RenderProcessGoneDetail() {
            override fun didCrash(): Boolean = true
            override fun rendererPriorityAtExit(): Int = 0
        }
        var handled = false
        composeTestRule.runOnUiThread {
            handled = mountedClient.onRenderProcessGone(webView, detail)
        }
        assertTrue("onRenderProcessGone must return true to prevent app crash", handled)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(SandboxedHtmlWebViewTestTags.CRASH_FALLBACK).assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(SandboxedHtmlWebViewTestTags.CRASH_RELOAD_BUTTON)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(SandboxedHtmlWebViewTestTags.CRASH_FALLBACK).assertDoesNotExist()
        val recoveredWebView = findFirstWebView(rootView)
        assertNotNull(recoveredWebView)
        assertTrue("Expected a fresh WebView instance after reload", recoveredWebView !== webView)
    }

    private fun fakeWebResourceRequest(
        url: String,
        hasGesture: Boolean,
        isMainFrame: Boolean = true,
    ): WebResourceRequest =
        object : WebResourceRequest {
            override fun getUrl(): Uri = Uri.parse(url)
            override fun isForMainFrame(): Boolean = isMainFrame
            override fun isRedirect(): Boolean = false
            override fun hasGesture(): Boolean = hasGesture
            override fun getMethod(): String = "GET"
            override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
        }

    private fun findFirstWebView(root: View?): WebView? {
        if (root == null) return null
        if (root is WebView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findFirstWebView(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    // ── DarkModeHtmlAdapter Tests ────────────────────────────────────────────────────────────────

    @Test
    fun darkModeHtmlAdapter_adaptsLightAuthoredNeutralColors_preservesBrandOrange_andSkipsAlreadyDark() {
        val lightDigest = """
            <html>
            <head>
              <style>
                body { background-color: #ffffff; color: #1a1a1a; }
                .brand-bar { background: #ff6600; border-left: 3px solid #ff6600; color: #ff6600; }
              </style>
            </head>
            <body style="background:#ffffff; color:#1a1a1a;">
              <div class="brand-bar" style="border-top: 2px solid #ff6600;">Hacker News Digest</div>
            </body>
            </html>
        """.trimIndent()

        val adapted = DarkModeHtmlAdapter.adapt(lightDigest)

        // Neutral dark text & white background remapped to high-contrast dark theme tokens
        assertFalse(adapted.contains("#1a1a1a", ignoreCase = true))
        assertFalse(adapted.contains("#ffffff", ignoreCase = true))
        assertTrue(adapted.contains("#EAECEF", ignoreCase = true))
        assertTrue(adapted.contains("#12151E", ignoreCase = true))

        // Saturated brand orange #ff6600 preserved intact
        assertTrue(adapted.contains("#ff6600", ignoreCase = true))

        // Already dark-authored HTML using prefers-color-scheme: dark is left untouched
        val darkAuthored = """
            <html>
            <head>
              <style>
                @media (prefers-color-scheme: dark) { body { background: #0d1117; color: #c9d1d9; } }
                .card { background: #ffffff; color: #1a1a1a; }
              </style>
            </head>
            <body><div class="card">Keep as authored</div></body>
            </html>
        """.trimIndent()

        assertEquals(darkAuthored, DarkModeHtmlAdapter.adapt(darkAuthored))
    }

    // ── InboxItemReaderScreen UI Tests ───────────────────────────────────────────────────────────

    @Test
    fun inboxItemReaderScreen_normalItemShowsDiscussInChat_diffCard_and48dpTouchTargets() {
        val diffJson = HermesInboxJson.encodeToString(
            InboxDiffDto.serializer(),
            InboxDiffDto(
                addedN = 3,
                removedN = 1,
                hunks = listOf(
                    InboxDiffHunkDto(
                        before = listOf("status: healthy"),
                        removed = listOf("latency_ms: 420"),
                        added = listOf("latency_ms: 185", "cache_hit: 98.4%", "region: us-east"),
                        after = listOf("checks: 12/12"),
                    ),
                ),
            ),
        )
        val item = InboxItemEntity(
            machineId = "m-1",
            remoteId = 101L,
            source = "cron",
            lane = InboxItemEntity.LANE_RESULTS,
            category = "morning_brief",
            title = "Morning Infrastructure Brief",
            summary = "All services healthy with improved cache hit rate.",
            body = "## Summary\n\nAll 12 services are green.",
            bodyContentType = InboxItemEntity.BODY_TYPE_MARKDOWN,
            status = "ok",
            attention = false,
            profileName = "ops",
            tsEpochSec = 1_766_563_200.0,
            costUsd = 0.012,
            tokensIn = 1800L,
            tokensOut = 640L,
            diffJson = diffJson,
            hasFullBody = true,
        )

        var discussed = false
        var starred = false

        composeTestRule.setContent {
            HyloExpressiveTheme {
                InboxItemReaderScreen(
                    item = item,
                    showBackButton = true,
                    notificationProvenance = "Pushed · immediate",
                    onToggleStar = { starred = true },
                    onDiscussInChat = { discussed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithTag(InboxReaderTestTags.READER_ROOT).assertIsDisplayed()
        composeTestRule.onNodeWithText("Morning Infrastructure Brief").assertIsDisplayed()
        composeTestRule.onNodeWithText("@ops").assertIsDisplayed()
        composeTestRule.onNodeWithText("Discuss in Chat").assertIsDisplayed()

        // Diff card renders +3 / -1 and expands on click
        composeTestRule.onNodeWithTag(InboxReaderTestTags.READER_DIFF_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithText("+3").assertIsDisplayed()
        composeTestRule.onNodeWithText("-1").assertIsDisplayed()
        composeTestRule.onNodeWithText("What Changed").performClick()
        composeTestRule.onNodeWithText("+ latency_ms: 185").assertIsDisplayed()

        // Touch target >= 48.dp checks
        composeTestRule
            .onNodeWithTag(InboxReaderTestTags.READER_DISCUSS_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule
            .onNodeWithTag(InboxReaderTestTags.READER_STAR_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule
            .onNodeWithTag(InboxReaderTestTags.READER_SNOOZE_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeTestRule
            .onNodeWithTag(InboxReaderTestTags.READER_ARCHIVE_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        assertTrue(discussed)
        assertTrue(starred)
    }

    @Test
    fun inboxItemReaderScreen_attentionOrFailedItemShowsInvestigateFailureLabel() {
        val failedItem = InboxItemEntity(
            machineId = "m-1",
            remoteId = 202L,
            source = "cron",
            lane = InboxItemEntity.LANE_RESULTS,
            title = "Nightly Backup Verification",
            summary = "Snapshot checksum mismatch on volume-2.",
            body = "Backup verification failed with exit code 2.",
            bodyContentType = InboxItemEntity.BODY_TYPE_MARKDOWN,
            status = "failed",
            attention = true,
            profileName = "sre",
            tsEpochSec = 1_766_563_200.0,
            hasFullBody = true,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                InboxItemReaderScreen(
                    item = failedItem,
                    showBackButton = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithText("Investigate Failure").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(InboxReaderTestTags.READER_DISCUSS_BUTTON)
            .assertHeightIsAtLeast(48.dp)
    }

    // ── InboxPairingSheet UI Tests ───────────────────────────────────────────────────────────────

    @Test
    fun inboxPairingSheet_autoParsesPairingUriAndHas48dpSubmitButton() {
        var submitted: InboxPairingSubmission? = null

        composeTestRule.setContent {
            HyloExpressiveTheme {
                InboxPairingSheet(
                    onDismiss = {},
                    onSubmit = { submitted = it },
                )
            }
        }

        composeTestRule.onNodeWithTag(InboxPairingTestTags.PAIRING_SHEET).assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(InboxPairingTestTags.PAIRING_URI_OR_URL_INPUT)
            .performTextInput("hermesinbox://pair?url=https%3A%2F%2Finbox.example.com&code=hp_secret42")

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag(InboxPairingTestTags.PAIRING_SUBMIT_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        val result = submitted
        assertNotNull(result)
        assertEquals("https://inbox.example.com", result?.serverUrl)
        assertEquals("hp_secret42", result?.pairCode)
        assertFalse(result?.allowInsecureLanHttp ?: true)
    }

    // ── HermesInboxWorkspace UI Tests ────────────────────────────────────────────────────────────

    @Test
    fun hermesInboxWorkspace_unpairedShowsBannerAndFallbackItems_pairedWideShowsTwoPane() {
        val fallbackItem = InboxItem(
            sessionId = "sess-gw-1",
            jobId = "job-1",
            jobName = "Gateway Digest",
            preview = "Fallback delivery preview",
            unread = true,
        )

        var pairingClicked = false

        composeTestRule.setContent {
            HyloExpressiveTheme {
                HermesInboxWorkspace(
                    state = HermesInboxWorkspaceState(
                        server = null,
                        fallbackGatewayItems = listOf(fallbackItem),
                    ),
                    onOpenPairing = { pairingClicked = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithTag(InboxWorkspaceTestTags.WORKSPACE_ROOT).assertIsDisplayed()
        composeTestRule.onNodeWithText("Routine Inbox").assertIsDisplayed()
        composeTestRule.onNodeWithText("Gateway Digest").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(InboxWorkspaceTestTags.PAIR_BANNER_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(pairingClicked)
    }

    @Test
    fun hermesInboxWorkspace_unpairedEmptyShowsBuiltInClearState() {
        composeTestRule.setContent {
            HyloExpressiveTheme {
                HermesInboxWorkspace(
                    state = HermesInboxWorkspaceState(
                        server = null,
                        fallbackGatewayItems = emptyList(),
                    ),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithText("Routine Inbox").assertIsDisplayed()
        composeTestRule.onNodeWithText("Routine Inbox is clear").assertIsDisplayed()
        composeTestRule.onNodeWithTag(InboxWorkspaceTestTags.PAIR_BANNER_BUTTON).assertIsDisplayed()
    }

    @Test
    fun hermesInboxWorkspace_pairedWideScreenRendersTwoPaneWithLiveReader() {
        val item = InboxItemEntity(
            machineId = "m-1",
            remoteId = 303L,
            source = "cron",
            lane = InboxItemEntity.LANE_RESULTS,
            title = "Weekly Metrics Rollup",
            summary = "Latency dropped 18% week over week.",
            body = "Detailed weekly metrics body.",
            bodyContentType = InboxItemEntity.BODY_TYPE_MARKDOWN,
            profileName = "analytics",
            tsEpochSec = 1_766_563_200.0,
            hasFullBody = true,
        )
        val server = InboxServerEntity(
            machineId = "m-1",
            serverUrl = "https://inbox.example.com",
            deviceId = "dev-1",
            deviceName = "Pixel",
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                HermesInboxWorkspace(
                    state = HermesInboxWorkspaceState(
                        server = server,
                        items = listOf(item),
                        inboxUnreadCount = 1,
                    ),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithTag(InboxWorkspaceTestTags.WIDE_TWO_PANE).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${InboxWorkspaceTestTags.ITEM_CARD_PREFIX}303").assertIsDisplayed()
        composeTestRule.onNodeWithTag(InboxReaderTestTags.READER_ROOT).assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(InboxWorkspaceTestTags.OPEN_RULES_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun snoozePresetsAt9Am_handleDstAndMonday0859StrictlyNextWeek() {
        val zone = java.time.ZoneId.of("America/New_York")
        // Monday 08:59 -> Next Monday 9:00 AM MUST be +7 days (next week's Monday), not same day!
        val monMorning = java.time.ZonedDateTime.of(2026, 12, 28, 8, 59, 0, 0, zone)
        val nextMon = java.time.Instant.ofEpochSecond(computeSnoozeNextMondayNineAmEpochSec(zone, monMorning).toLong())
            .atZone(zone)
        assertEquals(java.time.LocalDate.of(2027, 1, 4), nextMon.toLocalDate())
        assertEquals(9, nextMon.hour)
        assertEquals(0, nextMon.minute)

        // DST spring-forward eve (March 7, 2026 -> March 8, 2026 9:00 AM local wall time)
        val springEve = java.time.ZonedDateTime.of(2026, 3, 7, 15, 0, 0, 0, zone)
        val tomorrowSpring = java.time.Instant.ofEpochSecond(computeSnoozeTomorrowNineAmEpochSec(zone, springEve).toLong())
            .atZone(zone)
        assertEquals(java.time.LocalDate.of(2026, 3, 8), tomorrowSpring.toLocalDate())
        assertEquals(9, tomorrowSpring.hour)
        assertEquals(0, tomorrowSpring.minute)

        // 1h, 3h, and +3 days 9:00 AM
        assertEquals(3_600.0, computeSnoozeOneHourEpochSec(zone, monMorning) - monMorning.toEpochSecond(), 1.0)
        assertEquals(10_800.0, computeSnoozeThreeHoursEpochSec(zone, monMorning) - monMorning.toEpochSecond(), 1.0)
        val plusThree = java.time.Instant.ofEpochSecond(computeSnoozeInThreeDaysNineAmEpochSec(zone, monMorning).toLong())
            .atZone(zone)
        assertEquals(java.time.LocalDate.of(2026, 12, 31), plusThree.toLocalDate())
        assertEquals(9, plusThree.hour)
    }

    @Test
    fun pairedInbox_rendersBackFromSnoozeBadgeGroupDrawerBulkDockAndArchiveHeader() {
        val server = InboxServerEntity(
            machineId = "m-1",
            serverUrl = "https://inbox.example.com",
            deviceId = "dev-1",
            deviceName = "Pixel",
            autoArchiveDays = 14,
        )
        val wokenItem = InboxItemEntity(
            machineId = "m-1",
            remoteId = 401L,
            source = "cron",
            groupKey = "g-1",
            lane = InboxItemEntity.LANE_RESULTS,
            title = "Cert Check Woken",
            profileName = "ops",
            tsEpochSec = 1_766_563_200.0,
            wokeAtEpochSec = 1_766_570_000.0,
            read = false,
            hasFullBody = true,
        )
        val olderItem = wokenItem.copy(remoteId = 400L, title = "Cert Check Older", wokeAtEpochSec = null)
        val group = InboxFeedRow.JobGroup(
            groupId = "ops:g-1",
            profileName = "ops",
            groupKey = "g-1",
            latestItem = wokenItem,
            otherRuns = listOf(olderItem),
            unreadCount = 2,
            isExpanded = false,
        )

        var toggledGroup: String? = null
        composeTestRule.setContent {
            HyloExpressiveTheme {
                HermesInboxWorkspace(
                    state = HermesInboxWorkspaceState(
                        server = server,
                        items = listOf(wokenItem, olderItem),
                        feedRows = listOf(group),
                        activeFilter = InboxWorkspaceFilter.ARCHIVE,
                        autoArchiveDays = 14,
                        autoArchiveLocked = false,
                        isSelectionMode = true,
                        selectedRemoteIds = setOf(401L),
                    ),
                    onToggleGroupExpanded = { toggledGroup = it },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithTag(InboxWorkspaceTestTags.AUTO_ARCHIVE_HEADER_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithText("Auto-archive: read items after 14 days").assertIsDisplayed()
        composeTestRule.onNodeWithText("Read-only on mobile · Change on web.").assertIsDisplayed()
        composeTestRule.onNodeWithTag(InboxWorkspaceTestTags.BULK_SELECTION_DOCK).assertIsDisplayed()
        composeTestRule.onNodeWithText("1 selected").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("${InboxWorkspaceTestTags.GROUP_TOGGLE_PREFIX}ops:g-1")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("ops:g-1", toggledGroup)
        composeTestRule.onAllNodesWithText("Back from snooze")[0].assertIsDisplayed()
    }

    @Test
    fun darkModeHtmlAdapter_remapsLegacyAttributesHexAlphaAndHsl() {
        val legacyHtml = """
            <html>
            <head>
              <style>
                .alpha-card { background: #ffffffff; }
                .hsl-card { background-color: hsl(0, 0%, 98%); }
              </style>
            </head>
            <body>
              <table><tr><td bgcolor="#ffffff"><font color="#111111">Legacy row</font></td></tr></table>
            </body>
            </html>
        """.trimIndent()

        val adapted = DarkModeHtmlAdapter.adapt(legacyHtml)

        assertFalse(adapted.contains("#ffffff", ignoreCase = true))
        assertFalse(adapted.contains("#ffffffff", ignoreCase = true))
        assertFalse(adapted.contains("#111111", ignoreCase = true))
        assertFalse(adapted.contains("hsl(0, 0%, 98%)", ignoreCase = true))
        assertTrue(adapted.contains("#12151E", ignoreCase = true))
        assertTrue(adapted.contains("#EAECEF", ignoreCase = true))
    }

    @Test
    fun inboxItemActionResolver_suppressesDuplicateCreateKanbanOnKanbanListRows() {
        val kanbanSourceRow = InboxItemListRow(
            machineId = "m-1",
            remoteId = 501L,
            source = "kanban",
            category = "task_update",
            title = "Card moved to review",
            summary = "Moved by @coder",
        )
        val kanbanCategoryRow = InboxItemListRow(
            machineId = "m-1",
            remoteId = 502L,
            source = "webhook",
            category = "kanban",
            title = "Board event",
            summary = "Task updated",
        )
        val cronRow = InboxItemListRow(
            machineId = "m-1",
            remoteId = 503L,
            source = "cron",
            category = "digest",
            title = "Morning Brief",
            summary = "Daily summary",
        )

        val sourceActions = InboxItemActionResolver.resolve(kanbanSourceRow)
        val categoryActions = InboxItemActionResolver.resolve(kanbanCategoryRow)
        val cronActions = InboxItemActionResolver.resolve(cronRow)

        assertTrue(sourceActions.none { it is InboxItemAction.CreateKanbanCard })
        assertTrue(categoryActions.none { it is InboxItemAction.CreateKanbanCard })
        assertTrue(cronActions.any { it is InboxItemAction.CreateKanbanCard })
    }

    @Test
    fun inboxItemReaderScreen_expiredSnoozeDoesNotRenderSnoozedBanner() {
        val expiredItem = InboxItemEntity(
            machineId = "m-1",
            remoteId = 601L,
            source = "cron",
            lane = InboxItemEntity.LANE_RESULTS,
            title = "Expired Snooze Report",
            summary = "Should not show Snoozed badge.",
            body = "Report body.",
            snoozedUntilEpochSec = 1_000.0,
            hasFullBody = true,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                InboxItemReaderScreen(
                    item = expiredItem,
                    showBackButton = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithTag(InboxReaderTestTags.READER_ROOT).assertIsDisplayed()
        composeTestRule.onNodeWithText("Snoozed", substring = true).assertDoesNotExist()
    }
}
