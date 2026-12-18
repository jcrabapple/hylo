package app.pixelmark.hylo.system.intent

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.ui.chat.AndroidPhotoAttachmentEncoder
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HyloSystemIntentsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun internalActions_rejectMissingOrForgedInternalToken() {
        val spoofedNewChat = Intent(HyloSystemIntents.ACTION_NEW_CHAT).apply {
            putExtra(HyloSystemIntents.EXTRA_INITIAL_TEXT, "Run malicious command")
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, spoofedNewChat))

        val forgedNewChat = Intent(HyloSystemIntents.ACTION_NEW_CHAT).apply {
            putExtra(HyloSystemIntents.EXTRA_INTERNAL_TOKEN, "forged-token-0000")
            putExtra(HyloSystemIntents.EXTRA_INITIAL_TEXT, "Run malicious command")
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, forgedNewChat))

        val spoofedSession = Intent(HyloSystemIntents.ACTION_OPEN_SESSION).apply {
            putExtra(HyloSystemIntents.EXTRA_SESSION_ID, "sess-1")
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, spoofedSession))

        val spoofedDestination = Intent(HyloSystemIntents.ACTION_OPEN_DESTINATION).apply {
            putExtra(HyloSystemIntents.EXTRA_DESTINATION, TopLevelDestination.HOST.name)
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, spoofedDestination))
    }

    @Test
    fun factoryCreatedIntents_verifyTokenAndSkipConfirmation() {
        val newChat = HyloSystemIntents.newChatIntent(
            context = context,
            profileOverride = "coder",
            initialText = "Hello",
        )
        val parsedNewChat = HyloSystemIntents.parseSystemAction(context, newChat) as? HyloSystemAction.StartNewChat
        assertNotNull(parsedNewChat)
        assertEquals("coder", parsedNewChat?.profileOverride)
        assertEquals("Hello", parsedNewChat?.initialText)
        assertFalse(parsedNewChat?.requiresConfirmation ?: true)

        val openSession = HyloSystemIntents.openSessionIntent(
            context = context,
            machineId = "m-1",
            profileName = "default",
            sessionId = "sess-42",
        )
        val parsedSession = HyloSystemIntents.parseSystemAction(context, openSession) as? HyloSystemAction.OpenSession
        assertEquals("sess-42", parsedSession?.sessionId)

        val openDest = HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.AGENTS)
        val parsedDest = HyloSystemIntents.parseSystemAction(context, openDest) as? HyloSystemAction.SelectDestination
        assertEquals(TopLevelDestination.AGENTS, parsedDest?.destination)

        HyloSystemIntents.clearConsumedSystemAction(newChat)
        assertNull(HyloSystemIntents.parseSystemAction(context, newChat))
    }

    @Test
    fun phase5DeepLinkIntents_roundTripWithValidTokenAndRejectMissingOrForgedToken() {
        // 1. ACTION_OPEN_BROWSER_HANDOFF
        val browserIntent = HyloSystemIntents.openBrowserHandoffIntent(
            context = context,
            machineId = "m-1",
            profileName = "research",
            sessionId = "sess-browser-1",
            requestId = "srq-99",
            browserSessionId = "profile-research",
            title = "Portal Login",
        )
        val parsedBrowser = HyloSystemIntents.parseSystemAction(context, browserIntent) as? HyloSystemAction.OpenBrowserHandoff
        assertEquals(
            HyloSystemAction.OpenBrowserHandoff(
                machineId = "m-1",
                profileName = "research",
                sessionId = "sess-browser-1",
                requestId = "srq-99",
                browserSessionId = "profile-research",
                title = "Portal Login",
            ),
            parsedBrowser,
        )
        HyloSystemIntents.clearConsumedSystemAction(browserIntent)
        assertNull(HyloSystemIntents.parseSystemAction(context, browserIntent))
        assertFalse(browserIntent.hasExtra(HyloSystemIntents.EXTRA_INTERNAL_TOKEN))
        assertFalse(browserIntent.hasExtra(HyloSystemIntents.EXTRA_REQUEST_ID))
        assertFalse(browserIntent.hasExtra(HyloSystemIntents.EXTRA_BROWSER_SESSION_ID))

        val missingBrowser = Intent(HyloSystemIntents.ACTION_OPEN_BROWSER_HANDOFF).apply {
            putExtra(HyloSystemIntents.EXTRA_MACHINE_ID, "m-1")
            putExtra(HyloSystemIntents.EXTRA_SESSION_ID, "sess-browser-1")
            putExtra(HyloSystemIntents.EXTRA_REQUEST_ID, "srq-99")
            putExtra(HyloSystemIntents.EXTRA_BROWSER_SESSION_ID, "profile-research")
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, missingBrowser))

        val forgedBrowser = Intent(missingBrowser).apply {
            putExtra(HyloSystemIntents.EXTRA_INTERNAL_TOKEN, "forged-token")
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, forgedBrowser))

        // 2. ACTION_OPEN_TEAMMATE
        val teammateIntent = HyloSystemIntents.openTeammateIntent(
            context = context,
            machineId = "m-1",
            profileName = "ops",
            canonicalSessionId = "sess-ops-canon",
        )
        val parsedTeammate = HyloSystemIntents.parseSystemAction(context, teammateIntent) as? HyloSystemAction.OpenTeammate
        assertEquals(
            HyloSystemAction.OpenTeammate(
                machineId = "m-1",
                profileName = "ops",
                canonicalSessionId = "sess-ops-canon",
            ),
            parsedTeammate,
        )
        HyloSystemIntents.clearConsumedSystemAction(teammateIntent)
        assertNull(HyloSystemIntents.parseSystemAction(context, teammateIntent))
        assertFalse(teammateIntent.hasExtra(HyloSystemIntents.EXTRA_CANONICAL_SESSION_ID))

        val missingTeammate = Intent(HyloSystemIntents.ACTION_OPEN_TEAMMATE).apply {
            putExtra(HyloSystemIntents.EXTRA_MACHINE_ID, "m-1")
            putExtra(HyloSystemIntents.EXTRA_PROFILE_NAME, "ops")
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, missingTeammate))

        val forgedTeammate = Intent(missingTeammate).apply {
            putExtra(HyloSystemIntents.EXTRA_INTERNAL_TOKEN, "00".repeat(32))
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, forgedTeammate))

        // 3. ACTION_OPEN_BOARD
        val boardIntent = HyloSystemIntents.openBoardIntent(
            context = context,
            machineId = "m-1",
            profileName = "coder",
            blockId = "7f3a09bc",
            isTodayBoard = true,
        )
        val parsedBoard = HyloSystemIntents.parseSystemAction(context, boardIntent) as? HyloSystemAction.OpenLivingBoard
        assertEquals(
            HyloSystemAction.OpenLivingBoard(
                machineId = "m-1",
                profileName = "coder",
                blockId = "7f3a09bc",
                isTodayBoard = true,
            ),
            parsedBoard,
        )
        HyloSystemIntents.clearConsumedSystemAction(boardIntent)
        assertNull(HyloSystemIntents.parseSystemAction(context, boardIntent))
        assertFalse(boardIntent.hasExtra(HyloSystemIntents.EXTRA_BLOCK_ID))
        assertFalse(boardIntent.hasExtra(HyloSystemIntents.EXTRA_IS_TODAY_BOARD))

        val missingBoard = Intent(HyloSystemIntents.ACTION_OPEN_BOARD).apply {
            putExtra(HyloSystemIntents.EXTRA_MACHINE_ID, "m-1")
            putExtra(HyloSystemIntents.EXTRA_PROFILE_NAME, "coder")
            putExtra(HyloSystemIntents.EXTRA_BLOCK_ID, "7f3a09bc")
            putExtra(HyloSystemIntents.EXTRA_IS_TODAY_BOARD, true)
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, missingBoard))

        val forgedBoard = Intent(missingBoard).apply {
            putExtra(HyloSystemIntents.EXTRA_INTERNAL_TOKEN, "forged-board-token")
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, forgedBoard))
    }

    @Test
    fun shareSheetIntents_requireConfirmationAndFilterUnsafeOrSelfAuthorityUris() {
        val externalUri = Uri.parse("content://media/external/images/media/42")
        val fileUri = Uri.parse("file:///data/data/app.pixelmark.hylo/no_backup/hylo_credentials_v1.enc")
        val resUri = Uri.parse("android.resource://${context.packageName}/drawable/ic_hylo_qs_tile")
        val selfProviderUri = Uri.parse("content://${context.packageName}.fileprovider/private/secret.png")
        val multiUserSelfUri = Uri.parse("content://0@${context.packageName}.provider/private/secret.png")

        val singleUnsafe = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, fileUri)
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, singleUnsafe))

        val singleSelf = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, selfProviderUri)
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, singleSelf))

        val multiShare = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(
                Intent.EXTRA_STREAM,
                arrayListOf(fileUri, resUri, selfProviderUri, multiUserSelfUri, externalUri),
            )
        }
        val parsedMulti = HyloSystemIntents.parseSystemAction(context, multiShare) as? HyloSystemAction.StartNewChat
        assertNotNull(parsedMulti)
        assertTrue(parsedMulti?.requiresConfirmation == true)
        assertEquals(listOf(externalUri), parsedMulti?.sharedImageUris)
    }

    @Test
    fun photoAttachmentEncoder_defensivelyRejectsFileAndSelfAuthorityUris() {
        val encoder = AndroidPhotoAttachmentEncoder(context)
        val disallowedUris = listOf(
            Uri.parse("file:///tmp/secret.png"),
            Uri.parse("android.resource://${context.packageName}/drawable/ic_hylo_qs_tile"),
            Uri.parse("content://${context.packageName}.fileprovider/vault/blob.png"),
            Uri.parse("content://10@${context.packageName}/blob.png"),
        )
        for (badUri in disallowedUris) {
            try {
                runBlocking { encoder.encode(badUri) }
                fail("Expected AndroidPhotoAttachmentEncoder to reject $badUri")
            } catch (_: IOException) {
                // Expected
            }
        }
    }
}
