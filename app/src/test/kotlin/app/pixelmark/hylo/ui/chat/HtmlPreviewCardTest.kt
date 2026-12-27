package app.pixelmark.hylo.ui.chat

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class HtmlPreviewCardTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun parseMarkdownBlocks_classifiesClosedHtmlFencesStreamingFencesAndRawHtmlBlocks() {
        val closedHtml = """
            ```html
            <div class="card"><h1>Hello</h1></div>
            ```
        """.trimIndent()
        val closedBlocks = parseMarkdownBlocks(closedHtml)
        assertEquals(1, closedBlocks.size)
        val htmlBlock = closedBlocks.single() as MdBlockNode.HtmlPreviewBlock
        assertEquals("html", htmlBlock.language)
        assertTrue(htmlBlock.html.contains("<h1>Hello</h1>"))

        val closedHtm = """
            ```htm
            <p>Hi</p>
            ```
        """.trimIndent()
        val htmBlocks = parseMarkdownBlocks(closedHtm)
        assertEquals(1, htmBlocks.size)
        assertEquals("htm", (htmBlocks.single() as MdBlockNode.HtmlPreviewBlock).language)

        // Unclosed streaming fence stays a CodeBlock until closing fence arrives
        val streamingHtml = """
            ```html
            <div>streaming...
        """.trimIndent()
        val streamingBlocks = parseMarkdownBlocks(streamingHtml)
        assertEquals(1, streamingBlocks.size)
        assertTrue(streamingBlocks.single() is MdBlockNode.CodeBlock)

        // Raw HTML block renders as HtmlPreviewBlock, comments are skipped, <hr/> becomes DividerBlock
        val rawHtmlMd = """
            <!-- ignored comment -->

            <section><h2>Preview Card</h2><p>Rendered inline</p></section>

            <hr/>
        """.trimIndent()
        val rawBlocks = parseMarkdownBlocks(rawHtmlMd)
        assertEquals(2, rawBlocks.size)
        assertTrue(rawBlocks[0] is MdBlockNode.HtmlPreviewBlock)
        assertEquals(MdBlockNode.DividerBlock, rawBlocks[1])
    }

    @Test
    fun chatHtmlPreviewSecurity_sanitizesInlineZeroJsAndFullscreenOfflineDocuments() {
        val hostile = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta http-equiv="refresh" content="0;url=https://evil.test" />
              <link rel="stylesheet" href="https://evil.test/s.css" />
              <script src="https://evil.test/tracker.js"></script>
              <style>@import url("https://evil.test/a.css"); body { background-image: url("https://evil.test/px.png"); }</style>
            </head>
            <body>
              <iframe src="https://evil.test/frame"></iframe>
              <script>document.getElementById('out').textContent = 'ok';</script>
              <a href="javascript:alert(1)">Bad</a>
              <a href="https://example.com/ok">Good</a>
              <div id="out">Hello</div>
            </body>
            </html>
        """.trimIndent()

        val inlineDoc = ChatHtmlPreviewSecurity.buildInlineDocument(
            rawHtml = hostile,
            useDarkPalette = true,
            lightPaperOverride = false,
        )
        assertTrue(inlineDoc.contains("Content-Security-Policy"))
        assertTrue(inlineDoc.contains(ChatHtmlPreviewSecurity.INLINE_CSP))
        assertFalse(inlineDoc.contains("<script", ignoreCase = true))
        assertFalse(inlineDoc.contains("<iframe", ignoreCase = true))
        assertFalse(inlineDoc.contains("javascript:alert", ignoreCase = true))
        assertFalse(inlineDoc.contains("@import", ignoreCase = true))
        assertTrue(inlineDoc.contains("https://example.com/ok"))

        val fullscreenDoc = ChatHtmlPreviewSecurity.buildFullscreenDocument(
            rawHtml = hostile,
            useDarkPalette = false,
            lightPaperOverride = false,
        )
        assertTrue(fullscreenDoc.contains(ChatHtmlPreviewSecurity.FULLSCREEN_OFFLINE_CSP))
        assertFalse(fullscreenDoc.contains("tracker.js", ignoreCase = true))
        assertFalse(fullscreenDoc.contains("<iframe", ignoreCase = true))
        assertFalse(fullscreenDoc.contains("<meta http-equiv=\"refresh\"", ignoreCase = true))
        assertFalse(fullscreenDoc.contains("<link", ignoreCase = true))
        assertFalse(fullscreenDoc.contains("javascript:alert", ignoreCase = true))
        assertTrue(
            "Inline script should be preserved inside offline fullscreen CSP",
            fullscreenDoc.contains("document.getElementById('out')"),
        )
    }

    @Test
    fun chatHtmlPreviewSecurity_webViewClientBlocksSubresourcesAndEnforcesGestureOnLinks() {
        val opened = mutableListOf<String>()
        val client = ChatHtmlPreviewSecurity.createHardenedWebViewClient(
            onOpenExternalUrl = { opened += it },
            requireUserGestureForLinks = true,
        )

        val subresource = client.shouldInterceptRequest(null, fakeRequest("https://evil.test/img.png", hasGesture = false))
        assertEquals(403, subresource?.statusCode)

        // Programmatic redirect without user gesture must NOT open external browser
        assertTrue(client.shouldOverrideUrlLoading(null, fakeRequest("https://example.com/auto", hasGesture = false)))
        assertTrue(opened.isEmpty())

        // Unsafe scheme with gesture must NOT open
        assertTrue(client.shouldOverrideUrlLoading(null, fakeRequest("javascript:alert(1)", hasGesture = true)))
        assertTrue(opened.isEmpty())

        // User-tapped https link opens cleanly
        assertTrue(client.shouldOverrideUrlLoading(null, fakeRequest("https://example.com/safe", hasGesture = true)))
        assertEquals(listOf("https://example.com/safe"), opened)

        // Renderer process termination returns true and invokes recovery callback
        var recovered = false
        val recoveryClient = ChatHtmlPreviewSecurity.createHardenedWebViewClient(
            onOpenExternalUrl = {},
            onRenderProcessGone = { _, _ -> recovered = true },
        )
        assertTrue(recoveryClient.onRenderProcessGone(null, fakeRenderProcessGoneDetail()))
        assertTrue(recovered)
    }

    @Test
    fun chatHtmlPreviewSecurity_stripsNestedReconstructedTagsAndFailsClosedPastPassCap() {
        val nestedHostile = """
            <me<meta>ta http-equiv="refresh" content="0;url=https://evil.test/redirect" />
            <scr<meta>ipt src="https://evil.test/tracker.js">bad()</script>
            <scr<script src="https://evil.test/a.js"></script>ipt src="https://evil.test/b.js">worse()</script>
            <if<iframe src="x"></iframe>rame src="https://evil.test/f">inner</iframe>
            <script>document.getElementById('ok').textContent = 'inline-ok';</script>
            <div id="ok">Preview</div>
        """.trimIndent()

        val inlineDoc = ChatHtmlPreviewSecurity.buildInlineDocument(
            rawHtml = nestedHostile,
            useDarkPalette = false,
            lightPaperOverride = false,
        )
        assertFalse(inlineDoc.contains("evil.test", ignoreCase = true))
        assertFalse(inlineDoc.contains("refresh", ignoreCase = true))
        assertFalse(inlineDoc.contains("<script", ignoreCase = true))
        assertFalse(inlineDoc.contains("<iframe", ignoreCase = true))

        val fullscreenSanitized = ChatHtmlPreviewSecurity.sanitizeForFullscreenOffline(nestedHostile)
        assertFalse(fullscreenSanitized.contains("<meta", ignoreCase = true))
        assertFalse(fullscreenSanitized.contains("refresh", ignoreCase = true))
        assertFalse(fullscreenSanitized.contains("tracker.js", ignoreCase = true))
        assertFalse(fullscreenSanitized.contains("evil.test", ignoreCase = true))
        assertFalse(fullscreenSanitized.contains("<iframe", ignoreCase = true))
        assertTrue(
            "Valid inline script should remain intact in fullscreen offline mode",
            fullscreenSanitized.contains("inline-ok"),
        )

        val deeplyNested = "<me".repeat(ChatHtmlPreviewSecurity.MAX_SANITIZE_PASSES + 2) +
            "<meta>" +
            "ta>".repeat(ChatHtmlPreviewSecurity.MAX_SANITIZE_PASSES + 2)
        assertEquals("", ChatHtmlPreviewSecurity.sanitizeForFullscreenOffline(deeplyNested))
    }

    @Test
    fun htmlPreviewCard_inlinePreviewEnforcesUserGestureForExternalLinks() {
        val opened = mutableListOf<String>()
        var rootView: View? = null
        val md = """
            ```html
            <a href="https://example.com/inline-link">Open</a>
            ```
        """.trimIndent()

        composeTestRule.setContent {
            rootView = LocalView.current.rootView
            HyloExpressiveTheme {
                MarkdownContent(
                    markdown = md,
                    keyPrefix = "inline_gesture",
                    onOpenUrl = { opened += it },
                )
            }
        }

        composeTestRule.waitForIdle()
        val webView = findFirstWebView(rootView)
        assertNotNull("Expected inline HtmlPreviewCard to mount a WebView", webView)
        val client = webView!!.webViewClient

        // Non-gesture navigation in inline preview must be blocked
        assertTrue(client.shouldOverrideUrlLoading(webView, fakeRequest("https://evil.test/auto", hasGesture = false)))
        assertTrue(opened.isEmpty())

        // Explicit user-tapped link in inline preview opens via onOpenUrl
        assertTrue(client.shouldOverrideUrlLoading(webView, fakeRequest("https://example.com/inline-link", hasGesture = true)))
        assertEquals(listOf("https://example.com/inline-link"), opened)
    }

    @Test
    fun htmlPreviewCard_rendersInlinePreviewTogglesCodeCopiesAndOpensFullscreenDialog() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val htmlSource = """<div class="box"><h2>Pricing</h2><p>$19/mo</p></div>"""
        val md = """
            ```html
            $htmlSource
            ```
        """.trimIndent()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                MarkdownContent(
                    markdown = md,
                    keyPrefix = "htmltest",
                )
            }
        }

        val blockKey = "htmltest_0"
        composeTestRule.onNodeWithTag("${HtmlPreviewCardTestTags.CARD_PREFIX}$blockKey").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${HtmlPreviewCardTestTags.WEBVIEW_PREFIX}$blockKey").assertIsDisplayed()
        composeTestRule.onNodeWithText("Offline preview").assertIsDisplayed()

        // Segmented toggle tabs meet >= 48dp minimum touch targets
        composeTestRule
            .onNodeWithTag("${HtmlPreviewCardTestTags.TAB_PREVIEW_PREFIX}$blockKey")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeTestRule
            .onNodeWithTag("${HtmlPreviewCardTestTags.TAB_CODE_PREFIX}$blockKey")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        // Switch to Code tab
        composeTestRule.onNodeWithTag("${HtmlPreviewCardTestTags.TAB_CODE_PREFIX}$blockKey").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${HtmlPreviewCardTestTags.CODE_VIEW_PREFIX}$blockKey").assertIsDisplayed()
        composeTestRule.onNodeWithText("Source code").assertIsDisplayed()

        // Switch back to Preview tab
        composeTestRule.onNodeWithTag("${HtmlPreviewCardTestTags.TAB_PREVIEW_PREFIX}$blockKey").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${HtmlPreviewCardTestTags.WEBVIEW_PREFIX}$blockKey").assertIsDisplayed()

        // Copy HTML source with >= 48dp touch target
        composeTestRule
            .onNodeWithTag("${HtmlPreviewCardTestTags.COPY_PREFIX}$blockKey")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            htmlSource,
            clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString(),
        )

        // Expand opens fullscreen offline dialog and Close dismisses it
        composeTestRule
            .onNodeWithTag("${HtmlPreviewCardTestTags.EXPAND_PREFIX}$blockKey")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HtmlPreviewCardTestTags.FULLSCREEN_DIALOG).assertIsDisplayed()
        composeTestRule.onNodeWithText("HTML preview").assertIsDisplayed()
        composeTestRule.onNodeWithText("Offline").assertIsDisplayed()

        // Fullscreen reload button meets >= 48dp touch target and reloads without error
        composeTestRule
            .onNodeWithTag(HtmlPreviewCardTestTags.FULLSCREEN_RELOAD)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HtmlPreviewCardTestTags.FULLSCREEN_DIALOG).assertIsDisplayed()

        composeTestRule
            .onNodeWithTag(HtmlPreviewCardTestTags.FULLSCREEN_CLOSE)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HtmlPreviewCardTestTags.FULLSCREEN_DIALOG).assertDoesNotExist()
    }

    @Test
    fun htmlPreviewCard_oversizedHtmlShowsErrorBannerAndCodeFallback() {
        val hugeHtml = "<p>" + "a".repeat(ChatHtmlPreviewSecurity.MAX_HTML_PREVIEW_CHARS + 100) + "</p>"
        val md = "```html\n$hugeHtml\n```"

        composeTestRule.setContent {
            HyloExpressiveTheme {
                MarkdownContent(
                    markdown = md,
                    keyPrefix = "huge",
                )
            }
        }

        val blockKey = "huge_0"
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            runCatching {
                composeTestRule.onNodeWithTag("${HtmlPreviewCardTestTags.ERROR_BANNER_PREFIX}$blockKey")
                    .assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeTestRule.onNodeWithTag("${HtmlPreviewCardTestTags.CODE_VIEW_PREFIX}$blockKey").assertIsDisplayed()
    }

    @Test
    fun htmlPreviewCard_showsLoadingUntilFinishedSignalsOverflowWithTapToExpandAndRecoversOnCrash() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var rootView: View? = null
        val md = """
            ```html
            <div style="height: 900px">Tall preview content</div>
            ```
        """.trimIndent()

        composeTestRule.setContent {
            rootView = LocalView.current.rootView
            HyloExpressiveTheme {
                MarkdownContent(
                    markdown = md,
                    keyPrefix = "overflow",
                )
            }
        }

        composeTestRule.waitForIdle()
        val blockKey = "overflow_0"

        // Loading indicator is displayed until onPageFinished completes
        composeTestRule.onNodeWithTag("${HtmlPreviewCardTestTags.LOADING_PREFIX}$blockKey").assertIsDisplayed()

        val webView = findFirstWebView(rootView)
        assertNotNull(webView)
        val tallWebView = object : WebView(context) {
            override fun getContentHeight(): Int = 640
        }
        composeTestRule.runOnUiThread {
            webView!!.webViewClient.onPageFinished(tallWebView, ChatHtmlPreviewSecurity.SANDBOX_BASE_URL)
        }
        composeTestRule.waitForIdle()

        // Loading clears and overflow cue ("Tap to expand") appears for content > 360dp
        composeTestRule.onNodeWithTag("${HtmlPreviewCardTestTags.LOADING_PREFIX}$blockKey").assertDoesNotExist()
        composeTestRule
            .onNodeWithTag("${HtmlPreviewCardTestTags.OVERFLOW_CUE_PREFIX}$blockKey")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        // Tapping overflow cue opens fullscreen dialog
        composeTestRule.onNodeWithTag(HtmlPreviewCardTestTags.FULLSCREEN_DIALOG).assertIsDisplayed()
        composeTestRule.onNodeWithTag(HtmlPreviewCardTestTags.FULLSCREEN_CLOSE).performClick()
        composeTestRule.waitForIdle()

        // Simulated renderer crash shows recovery UI and Reload remounts a fresh WebView
        val crashedWebView = findFirstWebView(rootView)
        assertNotNull(crashedWebView)
        var handled = false
        composeTestRule.runOnUiThread {
            handled = crashedWebView!!.webViewClient.onRenderProcessGone(
                crashedWebView,
                fakeRenderProcessGoneDetail(),
            )
        }
        assertTrue(handled)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("${HtmlPreviewCardTestTags.CRASH_FALLBACK_PREFIX}$blockKey").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("${HtmlPreviewCardTestTags.CRASH_RELOAD_PREFIX}$blockKey")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("${HtmlPreviewCardTestTags.CRASH_FALLBACK_PREFIX}$blockKey").assertDoesNotExist()
        val recoveredWebView = findFirstWebView(rootView)
        assertNotNull(recoveredWebView)
        assertTrue("Expected a fresh WebView instance after recovery", recoveredWebView !== crashedWebView)
    }

    private fun fakeRenderProcessGoneDetail(): RenderProcessGoneDetail =
        object : RenderProcessGoneDetail() {
            override fun didCrash(): Boolean = true
            override fun rendererPriorityAtExit(): Int = 0
        }

    private fun fakeRequest(url: String, hasGesture: Boolean): WebResourceRequest =
        object : WebResourceRequest {
            override fun getUrl(): Uri = Uri.parse(url)
            override fun isForMainFrame(): Boolean = true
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
}
