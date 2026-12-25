package app.pixelmark.hylo.ui.chat

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import org.junit.Assert.assertArrayEquals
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
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class MarkdownErgonomicsAndEmailDraftTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun parseEmailDraftBlock_parsesHeaderAndBodyFormatAcrossSupportedLanguages() {
        val raw = """
            To: Alice <alice@example.com>, bob+ops@example.com
            Cc: carol@example.com; CAROL@example.com
            Subject: Quarterly Launch Plan

            Hi team,

            Sharing the final checklist before Tuesday's release.
        """.trimIndent()

        for (lang in listOf("email", "EMAIL", "email-draft", "mailto")) {
            val parsed = parseEmailDraftBlock(lang, raw)
            assertNotNull("Expected valid payload for language '$lang'", parsed)
            parsed!!
            assertEquals(listOf("alice@example.com", "bob+ops@example.com"), parsed.to)
            assertEquals(listOf("carol@example.com"), parsed.cc)
            assertEquals("Quarterly Launch Plan", parsed.subject)
            assertEquals(
                "Hi team,\n\nSharing the final checklist before Tuesday's release.",
                parsed.body,
            )
        }
    }

    @Test
    fun parseEmailDraftBlock_parsesJsonFormatWithStringOrArrayRecipients() {
        val jsonArrayBlock = """
            {
              "to": ["alice@example.com", "bob@example.org"],
              "cc": "lead@example.com",
              "subject": "Status Update",
              "body": "Line 1\nLine 2"
            }
        """.trimIndent()

        val parsed = parseEmailDraftBlock("email-draft", jsonArrayBlock)
        assertNotNull(parsed)
        parsed!!
        assertEquals(listOf("alice@example.com", "bob@example.org"), parsed.to)
        assertEquals(listOf("lead@example.com"), parsed.cc)
        assertEquals("Status Update", parsed.subject)
        assertEquals("Line 1\nLine 2", parsed.body)

        val jsonSingleStringBlock = """
            {
              "to": "solo@example.com",
              "cc": null,
              "subject": "Quick hello",
              "body": "Thanks!"
            }
        """.trimIndent()
        val parsedSingle = parseEmailDraftBlock("email", jsonSingleStringBlock)
        assertNotNull(parsedSingle)
        assertEquals(listOf("solo@example.com"), parsedSingle!!.to)
        assertTrue(parsedSingle.cc.isEmpty())
        assertEquals("Quick hello", parsedSingle.subject)
        assertEquals("Thanks!", parsedSingle.body)
    }

    @Test
    fun parseEmailDraftBlock_returnsNullForNonEmailLanguagesAndMalformedDrafts() {
        val validHeaders = "To: alice@example.com\nSubject: Hi\n\nBody"
        assertNull(parseEmailDraftBlock(null, validHeaders))
        assertNull(parseEmailDraftBlock("", validHeaders))
        assertNull(parseEmailDraftBlock("kotlin", validHeaders))
        assertNull(parseEmailDraftBlock("json", """{"to":"alice@example.com"}"""))
        assertNull(parseEmailDraftBlock("email", "   \n  "))
        assertNull(parseEmailDraftBlock("email", "Just plain prose with no headers"))
        assertNull(parseEmailDraftBlock("email", "To: not-an-email\nSubject: Hi"))
        assertNull(parseEmailDraftBlock("email", """{"unrelated": "value"}"""))
    }

    @Test
    fun parseEmailDraftBlock_stripsControlAndBidiCharactersWhilePreservingBodyNewlines() {
        val dirty = "To: alice@example.com\u0007\n" +
            "Subject: Launch\u0000 Plan\u202E Now\n\n" +
            "Hello\u200B team,\r\n\tItem\u0007 one\nItem two"

        val parsed = parseEmailDraftBlock("email", dirty)
        assertNotNull(parsed)
        parsed!!
        assertEquals(listOf("alice@example.com"), parsed.to)
        assertEquals("Launch Plan Now", parsed.subject)
        assertEquals("Hello team,\n\tItem one\nItem two", parsed.body)
    }

    @Test
    fun parseMailtoUri_parsesValidUrisWithQueryParamsAndRejectsMalformedOrOtherSchemes() {
        val uri = "mailto:alice+dev@example.com,bob@example.org" +
            "?cc=carol@example.com&subject=Hello%20World%00&body=Line+1%0ALine%202%07"
        val parsed = parseMailtoUri(uri)
        assertNotNull(parsed)
        parsed!!
        assertEquals(listOf("alice+dev@example.com", "bob@example.org"), parsed.to)
        assertEquals(listOf("carol@example.com"), parsed.cc)
        assertEquals("Hello World", parsed.subject)
        assertEquals("Line 1\nLine 2", parsed.body)

        // Single-line mailto inside a mailto fenced block
        val fencedMailto = parseEmailDraftBlock("mailto", "mailto:ops@example.com?subject=Ping")
        assertNotNull(fencedMailto)
        assertEquals(listOf("ops@example.com"), fencedMailto!!.to)
        assertEquals("Ping", fencedMailto.subject)

        // Reject malformed or non-mailto schemes
        assertNull(parseMailtoUri(null))
        assertNull(parseMailtoUri(""))
        assertNull(parseMailtoUri("mailto:"))
        assertNull(parseMailtoUri("mailto:not-an-email"))
        assertNull(parseMailtoUri("https://example.com"))
        assertNull(parseMailtoUri("javascript:alert(1)"))
        assertNull(parseMailtoUri("intent://compose#Intent;end"))
        assertNull(parseMailtoUri("tel:+15551234567"))
        assertNull(parseMailtoUri("mailto:alice@example.com?body=" + "a".repeat(9_000)))
    }

    @Test
    fun buildEmailDraftIntent_usesStrictActionSendtoAndMailtoScheme() {
        val draft = EmailDraftPayload(
            to = listOf("alice@example.com", "bob@example.org"),
            cc = listOf("carol@example.com"),
            subject = "Release\u0000 Notes",
            body = "Ready to ship.",
        )

        val intent = buildEmailDraftIntent(draft)
        assertNotNull(intent)
        intent!!
        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals("mailto:".toUri(), intent.data)
        assertArrayEquals(
            arrayOf("alice@example.com", "bob@example.org"),
            intent.getStringArrayExtra(Intent.EXTRA_EMAIL),
        )
        assertArrayEquals(
            arrayOf("carol@example.com"),
            intent.getStringArrayExtra(Intent.EXTRA_CC),
        )
        assertEquals("Release Notes", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals("Ready to ship.", intent.getStringExtra(Intent.EXTRA_TEXT))

        assertNull(buildEmailDraftIntent(EmailDraftPayload(to = emptyList(), subject = "", body = "")))
    }

    @Test
    fun shouldDefaultTableToStacked_distinguishesNarrowAndWideTables() {
        assertFalse(shouldDefaultTableToStacked(columnCount = 2, maxWidthDp = 360f))
        assertTrue(shouldDefaultTableToStacked(columnCount = 3, maxWidthDp = 360f))
        assertFalse(shouldDefaultTableToStacked(columnCount = 3, maxWidthDp = 600f))
        assertTrue(shouldDefaultTableToStacked(columnCount = 5, maxWidthDp = 600f))
        assertFalse(shouldDefaultTableToStacked(columnCount = 4, maxWidthDp = 0f))
    }

    @Test
    fun gfmTable_stackedToggleSwitchesBetweenTableAndStackedCardsCleanly() {
        val wideTableMd = """
            | Service | Region | Latency | Status |
            | --- | --- | --- | --- |
            | Gateway | us-east | `14ms` | **Healthy** |
            | Worker | eu-west | `29ms` | Ready |
        """.trimIndent()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                MarkdownContent(
                    markdown = wideTableMd,
                    keyPrefix = "tbl",
                )
            }
        }

        val toggleTag = "${MarkdownErgonomicsTestTags.TABLE_LAYOUT_TOGGLE_PREFIX}tbl_0"
        val gridTag = "${MarkdownErgonomicsTestTags.TABLE_GRID_CONTAINER_PREFIX}tbl_0"
        val stackedTag = "${MarkdownErgonomicsTestTags.TABLE_STACKED_CONTAINER_PREFIX}tbl_0"
        val copyTag = "${ChatTestTags.CHAT_TABLE_COPY_PREFIX}tbl_0"

        // Defaults to Table grid view so existing layouts stay predictable
        composeTestRule.onNodeWithTag(gridTag).assertIsDisplayed()
        composeTestRule.onNodeWithTag(copyTag)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        composeTestRule.onNodeWithTag(toggleTag)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithText("Stacked").assertIsDisplayed()

        // Toggle into Stacked card view
        composeTestRule.onNodeWithTag(toggleTag).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(stackedTag).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${stackedTag}_row_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${stackedTag}_row_1").assertIsDisplayed()
        composeTestRule.onNodeWithText("Table").assertIsDisplayed()
        composeTestRule.onNodeWithText("Gateway").assertIsDisplayed()
        composeTestRule.onNodeWithText("Healthy").assertIsDisplayed()
        assertEquals(2, composeTestRule.onAllNodesWithText("Service").fetchSemanticsNodes().size)

        // Toggle back to Table grid view
        composeTestRule.onNodeWithTag(toggleTag).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(gridTag).assertIsDisplayed()
        composeTestRule.onNodeWithText("Stacked").assertIsDisplayed()
    }

    @Test
    fun emailDraftCard_rendersFieldsMeetsTouchTargetsAndHandlesActions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val draft = EmailDraftPayload(
            to = listOf("alice@example.com"),
            cc = listOf("bob@example.com"),
            subject = "Design Review Follow-up",
            body = "Sharing notes from today's review.",
        )
        var launchedDraft: EmailDraftPayload? = null

        composeTestRule.setContent {
            HyloExpressiveTheme {
                EmailDraftCard(
                    draft = draft,
                    cardKey = "demo",
                    onOpenInMail = { launchedDraft = it },
                )
            }
        }

        composeTestRule.onNodeWithTag("${EmailDraftTestTags.CARD_PREFIX}demo").assertIsDisplayed()
        composeTestRule.onNodeWithText("Email draft").assertIsDisplayed()
        composeTestRule.onNodeWithText("alice@example.com").assertIsDisplayed()
        composeTestRule.onNodeWithText("bob@example.com").assertIsDisplayed()
        composeTestRule.onNodeWithText("Design Review Follow-up").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sharing notes from today's review.").assertIsDisplayed()

        composeTestRule.onNodeWithTag("${EmailDraftTestTags.OPEN_MAIL_PREFIX}demo")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(draft, launchedDraft)

        composeTestRule.onNodeWithTag("${EmailDraftTestTags.COPY_DRAFT_PREFIX}demo")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Copied").assertIsDisplayed()
        val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        assertTrue(clipText.contains("To: alice@example.com"))
        assertTrue(clipText.contains("Cc: bob@example.com"))
        assertTrue(clipText.contains("Subject: Design Review Follow-up"))
        assertTrue(clipText.contains("Sharing notes from today's review."))
    }

    @Test
    fun markdownContent_wiresEmailDraftFencesWhileLeavingCodeBlocksUntouched() {
        val md = """
            ```email
            To: founder@example.com
            Subject: Ship Notes

            Everything is ready to go.
            ```

            ```kotlin
            val answer = 42
            ```
        """.trimIndent()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                MarkdownContent(
                    markdown = md,
                    keyPrefix = "mix",
                )
            }
        }

        composeTestRule.onNodeWithTag("${EmailDraftTestTags.CARD_PREFIX}mix_0").assertIsDisplayed()
        composeTestRule.onNodeWithText("founder@example.com").assertIsDisplayed()
        composeTestRule.onNodeWithText("Ship Notes").assertIsDisplayed()

        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_CODE_COPY_PREFIX}mix_1").assertIsDisplayed()
        composeTestRule.onNodeWithText("val answer = 42", substring = true).assertIsDisplayed()
    }

    @Test
    fun markdownLink_singleTapOpensAndLongPressShowsCopyUrlCopyTextAndOpenMenu() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val openedUrls = mutableListOf<String>()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                MarkdownContent(
                    markdown = "[Hylo Docs](https://example.com/docs)",
                    keyPrefix = "lnk",
                    onOpenUrl = { openedUrls += it },
                )
            }
        }

        // Single tap opens link directly without showing the context menu
        composeTestRule.onNodeWithText("Hylo Docs").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(listOf("https://example.com/docs"), openedUrls)
        assertTrue(
            composeTestRule
                .onAllNodesWithText("Copy URL")
                .fetchSemanticsNodes()
                .isEmpty(),
        )

        // Long-press opens menu without firing onOpenUrl
        composeTestRule.onNodeWithText("Hylo Docs").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        assertEquals(1, openedUrls.size)

        composeTestRule.onNodeWithTag(MarkdownErgonomicsTestTags.LINK_OPTIONS_MENU).assertIsDisplayed()
        composeTestRule.onNodeWithText("example.com").assertIsDisplayed()
        composeTestRule.onNodeWithTag(MarkdownErgonomicsTestTags.LINK_ACTION_OPEN).assertIsDisplayed()
        composeTestRule.onNodeWithTag(MarkdownErgonomicsTestTags.LINK_ACTION_COPY_URL).assertIsDisplayed()
        composeTestRule.onNodeWithTag(MarkdownErgonomicsTestTags.LINK_ACTION_COPY_TEXT).assertIsDisplayed()

        // Copy URL copies the sanitized link destination
        composeTestRule.onNodeWithTag(MarkdownErgonomicsTestTags.LINK_ACTION_COPY_URL).performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            "https://example.com/docs",
            clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString(),
        )

        // Long-press again -> Copy link text
        composeTestRule.onNodeWithText("Hylo Docs").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(MarkdownErgonomicsTestTags.LINK_ACTION_COPY_TEXT).performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            "Hylo Docs",
            clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString(),
        )

        // Long-press again -> Open link delegates to onOpenUrl
        composeTestRule.onNodeWithText("Hylo Docs").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(MarkdownErgonomicsTestTags.LINK_ACTION_OPEN).performClick()
        composeTestRule.waitForIdle()
        assertEquals(2, openedUrls.size)
        assertEquals("https://example.com/docs", openedUrls.last())
    }

    @Test
    fun markdownBareUrlsBoldUrlsAndInlineHtmlAnchors_areClickableWithoutTrailingAsterisksAndSurviveParentClickable() {
        val openedUrls = mutableListOf<String>()
        var parentClicks = 0
        val md = """
            **https://example.com/bold**

            Visit https://example.org/docs.

            <a href="https://example.net/html">HTML Anchor</a>

            `https://ignored-code.example.com/`
        """.trimIndent()

        // Verify AST autolinking skips inline code spans and preserves clean URLs
        val parsed = parseMarkdownBlocks(md)
        val codeParagraph = parsed.last() as MdBlockNode.ParagraphBlock
        assertTrue(codeParagraph.inlines.single() is MdInlineNode.CodeSpan)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                CompositionLocalProvider(
                    LocalHyloUrlOpener provides { openedUrls += it },
                ) {
                    Column(
                        modifier = Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                        ) {
                            parentClicks++
                        },
                    ) {
                        MarkdownContent(
                            markdown = md,
                            keyPrefix = "autolink",
                        )
                    }
                }
            }
        }

        // Bold bare URL opens cleanly without trailing "**"
        composeTestRule.onNodeWithText("https://example.com/bold", useUnmergedTree = true)
            .performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(listOf("https://example.com/bold"), openedUrls)

        // Plain bare URL opens cleanly without trailing "."
        composeTestRule.onNodeWithText("Visit https://example.org/docs.", useUnmergedTree = true)
            .performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(
            listOf("https://example.com/bold", "https://example.org/docs"),
            openedUrls,
        )

        // Inline HTML <a href="..."> link is clickable
        composeTestRule.onNodeWithText("HTML Anchor", useUnmergedTree = true)
            .performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(
            listOf(
                "https://example.com/bold",
                "https://example.org/docs",
                "https://example.net/html",
            ),
            openedUrls,
        )
        assertEquals("Tapping links inside a clickable turn container must not toggle parent", 0, parentClicks)
    }
}
