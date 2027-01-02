package app.pixelmark.hylo.ui.settings

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.backup.HyloBackupManager
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.MessageFavoritesRepository
import app.pixelmark.hylo.core.database.prefs.QuickPhrase
import app.pixelmark.hylo.core.database.prefs.QuickPhrasesRepository
import app.pixelmark.hylo.core.database.prefs.RoutineTemplatesRepository
import app.pixelmark.hylo.core.database.prefs.SavedRoutineTemplate
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.EncryptedBackupCrypto
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.host.HostControlTestTags
import java.io.File
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
class BackupRestoreSubScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var dsScope: CoroutineScope
    private lateinit var prefsRepo: HyloPreferencesRepository
    private lateinit var phrasesRepo: QuickPhrasesRepository
    private lateinit var favoritesRepo: MessageFavoritesRepository
    private lateinit var templatesRepo: RoutineTemplatesRepository
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var manager: HyloBackupManager
    private lateinit var viewModel: BackupRestoreViewModel

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val suffix = "ui_backup_${System.nanoTime()}"
        prefsRepo = HyloPreferencesRepository(
            PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(context.filesDir, "prefs_$suffix.preferences_pb") },
            ),
        )
        phrasesRepo = QuickPhrasesRepository(
            PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(context.filesDir, "phrases_$suffix.preferences_pb") },
            ),
        )
        favoritesRepo = MessageFavoritesRepository(
            PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(context.filesDir, "favs_$suffix.preferences_pb") },
            ),
        )
        templatesRepo = RoutineTemplatesRepository(
            PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(context.filesDir, "templates_$suffix.preferences_pb") },
            ),
        )
        vault = InMemoryCredentialVault()
        val crypto = EncryptedBackupCrypto(
            defaultIterations = 2_000,
            secureRandom = SecureRandom(),
        )
        manager = HyloBackupManager(
            machineDao = database.machineDao(),
            preferencesRepository = prefsRepo,
            quickPhrasesRepository = phrasesRepo,
            messageFavoritesRepository = favoritesRepo,
            routineTemplatesRepository = templatesRepo,
            credentialVault = vault,
            crypto = crypto,
        )
        viewModel = BackupRestoreViewModel(
            backupManager = manager,
            appContext = context,
        )
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        dsScope.cancel()
        database.close()
    }

    @Test
    fun backupRestoreRowOpensSubScreenAndValidatesPassphraseAndRestoreFlow() {
        // Seed one host and one template, then create an encrypted archive from them
        val archiveBytes = runBlocking {
            database.machineDao().upsert(
                MachineEntity(
                    machineId = "host-demo",
                    displayName = "Demo Host",
                    baseUrl = "https://demo.hylo.test",
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "session-token",
                    allowPrivateCleartext = false,
                    isPrimary = true,
                    createdAtEpochMs = 1_700_000_000L,
                ),
            )
            phrasesRepo.savePhrase(
                QuickPhrase(
                    id = "qp-ui-1",
                    title = "Be brief",
                    content = "Keep responses under 3 sentences.",
                ),
            )
            templatesRepo.saveTemplate(
                SavedRoutineTemplate(
                    id = "tpl-ui-1",
                    name = "Daily standup",
                    promptTemplate = "Summarize yesterday and today.",
                ),
            )
            vault.saveSessionToken("host-demo", "tok-ui-secret")
            manager.exportEncryptedBackup(
                includeCredentials = true,
                passphrase = "ui-test-passphrase".toCharArray(),
            ).first
        }

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                AppSettingsScreen(
                    userPreferences = UserPreferences(),
                    onBack = {},
                    onOpenAppearanceSheet = {},
                    onAppModeChange = {},
                    onChatSettingsAction = {},
                    onNotificationSettingsAction = {},
                    onSystemReliabilityAction = {},
                    backupRestoreViewModel = viewModel,
                )
            }
        }
        composeTestRule.waitForIdle()

        // Navigate from AppSettingsGroup into Backup & Restore
        composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_BACKUP_RESTORE_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_BACKUP_RESTORE_ROW)
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_RESTORE_SCREEN).assertIsDisplayed()
        composeTestRule.onNodeWithText("Backup & Restore").assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_INCLUDED_DATA_CARD).assertIsDisplayed()

        // Export button starts disabled until passphrase meets minimum length & matches confirmation
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_RESTORE_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.BACKUP_EXPORT_BUTTON))
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_EXPORT_BUTTON).assertIsNotEnabled()

        // Short passphrase shows inline validation error
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_PASSPHRASE_INPUT)
            .performTextInput("short")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_VALIDATION_ERROR).assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_EXPORT_BUTTON).assertIsNotEnabled()

        // Complete valid matching passphrases enables Export button
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_PASSPHRASE_INPUT)
            .performTextInput("-enough-123")
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_CONFIRM_PASSPHRASE_INPUT)
            .performTextInput("short-enough-123")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_EXPORT_BUTTON).assertIsEnabled()

        // Simulate loading an encrypted backup file from SAF
        composeTestRule.runOnUiThread {
            viewModel.loadImportBytes(archiveBytes, "hylo-backup-20270101.hylo-backup")
        }
        composeTestRule.waitForIdle()

        // Wrong passphrase shows inline authentication error
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_RESTORE_PASSPHRASE_INPUT)
            .assertIsDisplayed()
            .performTextInput("wrong-pass")
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_RESTORE_DECRYPT_BUTTON)
            .performClick()
        waitUntil { viewModel.uiState.value.restoreSheet?.errorMessage != null }
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_RESTORE_ERROR).assertIsDisplayed()

        // Correct passphrase decrypts and displays preview counts
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_RESTORE_PASSPHRASE_INPUT)
            .performTextInput("ui-test-passphrase")
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_RESTORE_DECRYPT_BUTTON)
            .performClick()
        waitUntil { viewModel.uiState.value.restoreSheet?.preview != null }
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_RESTORE_PREVIEW_CARD).assertIsDisplayed()

        // Switch to Replace mode and confirm restore
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_RESTORE_MODE_REPLACE).performClick()
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_RESTORE_CONFIRM_BUTTON).performClick()
        waitUntil { viewModel.uiState.value.banner != null }

        // Confirmation banner shows exact restored counts
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_RESTORE_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.BACKUP_STATUS_BANNER))
        composeTestRule.onNodeWithTag(HostControlTestTags.BACKUP_STATUS_BANNER).assertIsDisplayed()
        val bannerMsg = viewModel.uiState.value.banner!!.message
        assertEquals(
            "Backup restored (Replace): 1 host, preferences, 6 quick phrases, 0 starred messages, 1 routine template, 1 credential.",
            bannerMsg,
        )
        assertEquals(1, runBlocking { database.machineDao().listMachines().size })
        assertEquals(1, runBlocking { templatesRepo.templates.first().size })
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeTestRule.waitForIdle()
            if (condition()) return
            Thread.sleep(25)
        }
        throw AssertionError("Condition not met within ${timeoutMs}ms")
    }
}
