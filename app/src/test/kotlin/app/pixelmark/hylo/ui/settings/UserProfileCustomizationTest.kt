package app.pixelmark.hylo.ui.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionStatus
import app.pixelmark.hylo.core.database.prefs.ChatStyle
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.database.prefs.UserProfile
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.chat.AssistantTurnPart
import app.pixelmark.hylo.ui.chat.ChatTestTags
import app.pixelmark.hylo.ui.chat.ChatThreadScreen
import app.pixelmark.hylo.ui.chat.ChatThreadUiState
import app.pixelmark.hylo.ui.chat.TimelineItem
import app.pixelmark.hylo.ui.common.LocalUserProfile
import app.pixelmark.hylo.ui.common.UserAvatarStorage
import app.pixelmark.hylo.ui.host.ChatSettingsAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import okhttp3.OkHttpClient
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class UserProfileCustomizationTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var prefsScope: CoroutineScope
    private lateinit var preferencesRepository: HyloPreferencesRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dsFile = File(context.filesDir, "user_profile_test_${System.nanoTime()}.preferences_pb")
        preferencesRepository = HyloPreferencesRepository(
            PreferenceDataStoreFactory.create(scope = prefsScope, produceFile = { dsFile }),
        )
        UserAvatarStorage.clearMemoryCacheForTests()
        UserAvatarStorage.pruneAvatarsExcept(context, keepFilePath = null)
    }

    @After
    fun tearDown() {
        UserAvatarStorage.clearMemoryCacheForTests()
        UserAvatarStorage.pruneAvatarsExcept(context, keepFilePath = null)
        prefsScope.cancel()
    }

    @Test
    fun preferencesRepository_persistsAndNormalizesUserProfile() = runBlocking {
        val initial = preferencesRepository.preferences.first()
        assertEquals("You", initial.userProfile.resolvedDisplayName)
        assertFalse(initial.userProfile.hasCustomDisplayName)
        assertFalse(initial.userProfile.hasCustomAvatar)

        preferencesRepository.setUserProfile(
            displayName = "  Jason\nCrabapple  ",
            avatarFilePath = "/tmp/avatar.jpg",
        )
        val updated = preferencesRepository.preferences.first()
        assertEquals("Jason Crabapple", updated.userProfile.displayName)
        assertEquals("Jason Crabapple", updated.userProfile.resolvedDisplayName)
        assertEquals("/tmp/avatar.jpg", updated.userProfile.avatarFilePath)
        assertTrue(updated.userProfile.hasCustomDisplayName)
        assertTrue(updated.userProfile.hasCustomAvatar)

        // Blank name resets back to "You" while preserving or clearing avatar cleanly
        preferencesRepository.setUserProfile(displayName = "   ", avatarFilePath = null)
        val cleared = preferencesRepository.preferences.first()
        assertNull(cleared.userProfile.displayName)
        assertEquals("You", cleared.userProfile.resolvedDisplayName)
        assertNull(cleared.userProfile.avatarFilePath)

        // Over-length display names are safely bounded to MAX_DISPLAY_NAME_LENGTH
        val veryLong = "A".repeat(80)
        assertEquals(UserProfile.MAX_DISPLAY_NAME_LENGTH, UserProfile.normalizeDisplayName(veryLong)?.length)
    }

    @Test
    fun userAvatarStorage_cropsSquareEnforcesContainmentAndPrunesOldFiles() = runBlocking {
        val firstBytes = createTestPngBytes(width = 800, height = 400, color = Color.BLUE)
        val firstFile = UserAvatarStorage.saveProcessedAvatarBytes(context, firstBytes, preferPng = true)
        assertTrue(firstFile.isFile)
        assertTrue(UserAvatarStorage.isInsideProfileDir(context, firstFile))
        assertNotNull(UserAvatarStorage.resolveValidAvatarFile(context, firstFile.absolutePath))

        val decodedFirst = BitmapFactory.decodeFile(firstFile.absolutePath)
        assertNotNull(decodedFirst)
        assertEquals(decodedFirst.width, decodedFirst.height)
        assertEquals(400, decodedFirst.width)

        // Oversized image is scaled down to MAX_AVATAR_DIMENSION_PX square
        val bigBytes = createTestPngBytes(width = 1200, height = 900, color = Color.GREEN)
        val secondFile = UserAvatarStorage.saveProcessedAvatarBytes(context, bigBytes, preferPng = false)
        val decodedSecond = BitmapFactory.decodeFile(secondFile.absolutePath)
        assertNotNull(decodedSecond)
        assertEquals(UserAvatarStorage.MAX_AVATAR_DIMENSION_PX, decodedSecond.width)
        assertEquals(UserAvatarStorage.MAX_AVATAR_DIMENSION_PX, decodedSecond.height)

        // Containment check rejects files outside filesDir/profile/
        val outsideFile = File(context.cacheDir, "outside_avatar.jpg").apply { writeBytes(firstBytes) }
        assertNull(UserAvatarStorage.resolveValidAvatarFile(context, outsideFile.absolutePath))
        outsideFile.delete()

        // Notification bitmap helper decodes a square icon
        val notifBitmap = UserAvatarStorage.decodeNotificationAvatarBitmap(
            context = context,
            avatarFilePath = secondFile.absolutePath,
            targetSizePx = 128,
        )
        assertNotNull(notifBitmap)
        assertEquals(128, notifBitmap!!.width)
        assertEquals(128, notifBitmap.height)

        // Pruning removes obsolete avatar files while preserving the active one
        UserAvatarStorage.pruneAvatarsExcept(context, keepFilePath = secondFile.absolutePath)
        assertFalse(firstFile.exists())
        assertTrue(secondFile.exists())
    }

    @Test
    fun appSettingsScreen_allowsCustomizingDisplayNameAndRemovingAvatar() {
        val savedAvatar = UserAvatarStorage.saveProcessedAvatarBytes(
            context = context,
            rawBytes = createTestPngBytes(width = 256, height = 256, color = Color.MAGENTA),
            preferPng = true,
        )
        var prefsState by mutableStateOf(
            UserPreferences(
                userProfile = UserProfile(
                    displayName = null,
                    avatarFilePath = savedAvatar.absolutePath,
                ),
            ),
        )
        val capturedActions = mutableListOf<ChatSettingsAction>()

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = false) {
                AppSettingsScreen(
                    userPreferences = prefsState,
                    onBack = {},
                    onOpenAppearanceSheet = {},
                    onAppModeChange = {},
                    onChatSettingsAction = { action ->
                        capturedActions += action
                        if (action is ChatSettingsAction.SetUserProfile) {
                            prefsState = prefsState.copy(
                                userProfile = UserProfile(
                                    displayName = action.displayName,
                                    avatarFilePath = action.avatarFilePath,
                                ),
                            )
                        }
                    },
                    onNotificationSettingsAction = {},
                    onSystemReliabilityAction = {},
                )
            }
        }

        // Profile card is shown at top of Settings with >= 48dp touch target
        composeTestRule.onNodeWithTag(UserProfileTestTags.PROFILE_CARD)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeTestRule.onNodeWithTag(UserProfileTestTags.EDITOR_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithTag(UserProfileTestTags.CHOOSE_PHOTO_BUTTON).assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithTag(UserProfileTestTags.REMOVE_PHOTO_BUTTON).assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithTag(UserProfileTestTags.SAVE_BUTTON).assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithTag(UserProfileTestTags.CANCEL_BUTTON).assertHeightIsAtLeast(48.dp)

        // Type custom display name and confirm live preview updates
        composeTestRule.onNodeWithTag(UserProfileTestTags.NAME_INPUT).performTextInput("Jason")
        composeTestRule.onNode(
            hasText("Jason") and hasAnyAncestor(hasTestTag(UserProfileTestTags.PREVIEW_CARD)),
            useUnmergedTree = true,
        ).assertIsDisplayed()

        // Remove photo and save
        composeTestRule.onNodeWithTag(UserProfileTestTags.REMOVE_PHOTO_BUTTON).performClick()
        composeTestRule.onNodeWithTag(UserProfileTestTags.SAVE_BUTTON).performClick()

        val saveAction = capturedActions.filterIsInstance<ChatSettingsAction.SetUserProfile>().lastOrNull()
        assertNotNull(saveAction)
        assertEquals("Jason", saveAction!!.displayName)
        assertNull(saveAction.avatarFilePath)

        // Settings profile card reflects updated display name
        composeTestRule.onNode(
            hasText("Jason") and hasAnyAncestor(hasTestTag(UserProfileTestTags.PROFILE_CARD)),
            useUnmergedTree = true,
        ).assertIsDisplayed()

        // Re-open, clear name, and save -> falls back to "You"
        composeTestRule.onNodeWithTag(UserProfileTestTags.PROFILE_CARD).performClick()
        composeTestRule.onNodeWithTag(UserProfileTestTags.NAME_INPUT).performTextClearance()
        composeTestRule.onNodeWithTag(UserProfileTestTags.SAVE_BUTTON).performClick()

        val resetAction = capturedActions.filterIsInstance<ChatSettingsAction.SetUserProfile>().lastOrNull()
        assertNotNull(resetAction)
        assertNull(resetAction!!.displayName)
        composeTestRule.onNode(
            hasText("You") and hasAnyAncestor(hasTestTag(UserProfileTestTags.PROFILE_CARD)),
            useUnmergedTree = true,
        ).assertIsDisplayed()
    }

    @Test
    fun chatThreadScreen_rendersCustomUserNameAndAvatarInUserAndPendingHeaders() {
        val savedAvatar = UserAvatarStorage.saveProcessedAvatarBytes(
            context = context,
            rawBytes = createTestPngBytes(width = 256, height = 256, color = Color.CYAN),
            preferPng = true,
        )
        val okHttpClient = OkHttpClient()
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        val restClient = HermesGatewayRestClient(
            okHttpClient,
            vault,
            validator,
            TokenRefreshCoordinator(okHttpClient, vault, validator),
        )
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = prefsScope)
        val livingRegistry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalUserProfile provides UserProfile(
                    displayName = "Jason",
                    avatarFilePath = savedAvatar.absolutePath,
                ),
            ) {
                HyloExpressiveTheme(darkTheme = true) {
                    ChatThreadScreen(
                        uiState = ChatThreadUiState(
                            machineId = "m1",
                            profileName = "default",
                            activeSessionId = "sess-profile",
                            sessionTitle = "Custom Profile Chat",
                            agentDisplayName = "Hermes",
                            agentShapeId = AgentShapeId.SUNNY,
                            timeline = listOf(
                                TimelineItem.UserMessage(
                                    itemKey = "u1",
                                    text = "Check my new avatar!",
                                    rowId = 1L,
                                ),
                                TimelineItem.AssistantTurn(
                                    itemKey = "t1",
                                    turnId = "t1",
                                    isTurnStreaming = false,
                                    parts = listOf(
                                        AssistantTurnPart.ProseSegment(
                                            partId = "p1",
                                            segmentIndex = 0,
                                            rawText = "Looking sharp!",
                                            isSealed = true,
                                        ),
                                    ),
                                ),
                            ),
                            pendingOutbox = listOf(
                                PendingSubmissionEntity(
                                    submissionId = "sub-1",
                                    machineId = "m1",
                                    profileName = "default",
                                    sessionId = "sess-profile",
                                    text = "Pending message",
                                    status = PendingSubmissionStatus.PENDING,
                                    createdAtEpochMs = 1_000L,
                                ),
                            ),
                        ),
                        genUiRepository = boardRepo,
                        genUiLivingRegistry = livingRegistry,
                        isExpandedWidth = false,
                        showBackButton = true,
                        chatStyle = ChatStyle.STANDARD,
                        onNavigateBack = {},
                        onDraftChanged = {},
                        onSendPrompt = { _, _ -> },
                        onRetryOutbox = {},
                        onStopTurn = {},
                        onSteerTurn = {},
                        onUndoLastTurn = {},
                        onLoadOlderTranscript = {},
                        onSteerQueuedAdmission = {},
                        onReplaceQueuedAdmission = { _, _ -> },
                        onResumeHeldQueue = {},
                        onAttachPhotos = {},
                        onRemoveAttachment = {},
                        onRenameSession = {},
                        onArchiveSession = {},
                        onDeleteSession = {},
                        onOpenAgentSwitcher = {},
                        onRespondApproval = { _, _ -> },
                        onRespondClarify = { _, _ -> },
                        onRespondSecret = { _, _ -> },
                        onRejectSecret = {},
                    )
                }
            }
        }

        // User message header shows "Jason" instead of "You"
        composeTestRule.onNode(
            hasText("Jason") and hasAnyAncestor(hasTestTag("${ChatTestTags.CHAT_USER_HEADER_PREFIX}u1")),
            useUnmergedTree = true,
        ).assertIsDisplayed()

        // Pending message capsule also shows "Jason"
        composeTestRule.onNode(
            hasText("Jason") and hasAnyAncestor(hasTestTag("${ChatTestTags.CHAT_PENDING_CAPSULE_PREFIX}sub-1")),
            useUnmergedTree = true,
        ).assertIsDisplayed()

        composeTestRule.onNodeWithText("You").assertDoesNotExist()
    }

    private fun createTestPngBytes(width: Int, height: Int, color: Int): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }
}
