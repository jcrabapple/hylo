package app.pixelmark.hylo.backup

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.ChatDisplayOverrides
import app.pixelmark.hylo.core.database.prefs.ChatStyle
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.LastActiveSessionRecord
import app.pixelmark.hylo.core.database.prefs.MessageFavoritesRepository
import app.pixelmark.hylo.core.database.prefs.PaletteSourceMode
import app.pixelmark.hylo.core.database.prefs.QuickPhrase
import app.pixelmark.hylo.core.database.prefs.QuickPhraseKind
import app.pixelmark.hylo.core.database.prefs.QuickPhrasesRepository
import app.pixelmark.hylo.core.database.prefs.RoutineAlertOverride
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.database.prefs.RoutineTemplatesRepository
import app.pixelmark.hylo.core.database.prefs.SavedRoutineTemplate
import app.pixelmark.hylo.core.database.prefs.SavedRoutineVariable
import app.pixelmark.hylo.core.database.prefs.StarredMessageRecord
import app.pixelmark.hylo.core.database.prefs.ThemeMode
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.BackupAuthenticationException
import app.pixelmark.hylo.core.security.EncryptedBackupCrypto
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.core.security.InboxPushKeyMaterial
import app.pixelmark.hylo.core.security.InboxVaultBundle
import app.pixelmark.hylo.core.security.MachineCredentials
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HyloBackupManagerTest {

    private lateinit var context: Context
    private val scopes = mutableListOf<CoroutineScope>()
    private val databases = mutableListOf<HyloDatabase>()

    private data class TestEnv(
        val db: HyloDatabase,
        val prefsRepo: HyloPreferencesRepository,
        val phrasesRepo: QuickPhrasesRepository,
        val favoritesRepo: MessageFavoritesRepository,
        val templatesRepo: RoutineTemplatesRepository,
        val vault: InMemoryCredentialVault,
        val manager: HyloBackupManager,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
        databases.forEach { it.close() }
    }

    private fun createEnv(tag: String): TestEnv {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        val db = HyloDatabase.buildInMemory(context).also { databases += it }
        val suffix = "${tag}_${System.nanoTime()}"
        val prefsRepo = HyloPreferencesRepository(
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(context.filesDir, "prefs_$suffix.preferences_pb") },
            ),
        )
        val phrasesRepo = QuickPhrasesRepository(
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(context.filesDir, "phrases_$suffix.preferences_pb") },
            ),
        )
        val favoritesRepo = MessageFavoritesRepository(
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(context.filesDir, "favs_$suffix.preferences_pb") },
            ),
        )
        val templatesRepo = RoutineTemplatesRepository(
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(context.filesDir, "templates_$suffix.preferences_pb") },
            ),
        )
        val vault = InMemoryCredentialVault()
        val crypto = EncryptedBackupCrypto(
            defaultIterations = 2_000,
            secureRandom = SecureRandom(),
        )
        val manager = HyloBackupManager(
            machineDao = db.machineDao(),
            preferencesRepository = prefsRepo,
            quickPhrasesRepository = phrasesRepo,
            messageFavoritesRepository = favoritesRepo,
            routineTemplatesRepository = templatesRepo,
            credentialVault = vault,
            crypto = crypto,
        )
        return TestEnv(db, prefsRepo, phrasesRepo, favoritesRepo, templatesRepo, vault, manager)
    }

    @Test
    fun exportAndRestoreOnCleanDevicePreservesAllFiveCategoriesAndOptedInCredentials() = runBlocking {
        val source = createEnv("source")
        val target = createEnv("target")

        // Populate source with all 5 data categories + credentials + non-portable fields
        val hostA = MachineEntity(
            machineId = "host-alpha",
            displayName = "Alpha Studio",
            baseUrl = "https://alpha-gateway.internal.test",
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = false,
            activeProfileName = "architect",
            isPrimary = true,
            lastConnectedAtEpochMs = 1_700_000_000_000L,
            createdAtEpochMs = 1_690_000_000_000L,
        )
        val hostB = MachineEntity(
            machineId = "host-beta",
            displayName = "Beta Lab",
            baseUrl = "http://100.64.0.42:8787",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "session-token",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = false,
            lastConnectedAtEpochMs = null,
            createdAtEpochMs = 1_695_000_000_000L,
        )
        source.db.machineDao().upsert(hostA)
        source.db.machineDao().upsert(hostB)

        source.prefsRepo.setThemeMode(ThemeMode.DARK)
        source.prefsRepo.setPaletteSource(PaletteSourceMode.HYLO_SIGNATURE)
        source.prefsRepo.setAmoledDark(true)
        source.prefsRepo.setAppMode(AppExperienceMode.BOT_FIRST)
        source.prefsRepo.setChatStyle(ChatStyle.BUBBLES)
        source.prefsRepo.setRoutineNotificationMode(RoutineNotificationMode.ALL)
        source.prefsRepo.setRoutineAlertOverride("cron:default:morning", RoutineAlertOverride.FAILURES_ONLY)
        source.prefsRepo.setChatDisplayOverrides("host-alpha:s1", ChatDisplayOverrides(showThinking = false))
        source.prefsRepo.toggleStarredModel("anthropic/claude-opus-4")
        source.prefsRepo.setUserProfile(displayName = "Jordan", avatarFilePath = "/data/local/avatar_only_on_source.png")
        source.prefsRepo.setLastActiveSession(
            LastActiveSessionRecord(
                machineId = "host-alpha",
                profileName = "architect",
                sessionId = "ephemeral-session-99",
            ),
        )
        source.prefsRepo.setCachedLivingBriefJson("""{"ephemeral":true}""")

        source.phrasesRepo.savePhrase(
            QuickPhrase(
                id = "qp-1",
                title = "Audit diff",
                content = "Review this diff strictly for security regressions.",
                kind = QuickPhraseKind.INSTRUCTION,
                isPinned = true,
                updatedAtEpochMs = 100L,
            ),
        )
        source.favoritesRepo.toggleFavorite(
            StarredMessageRecord(
                machineId = "host-alpha",
                profileName = "architect",
                sessionId = "sess-1",
                sessionTitle = "Architecture",
                messageId = "msg-42",
                role = "assistant",
                excerpt = "Use AES-256-GCM with AAD",
                fullMarkdown = "## Security\nUse AES-256-GCM with AAD.",
                starredAtMs = 200L,
            ),
        )
        source.templatesRepo.saveTemplate(
            SavedRoutineTemplate(
                id = "tpl-1",
                name = "Release checklist",
                promptTemplate = "Prepare release notes for {{version:1.0}}",
                defaultProfileName = "architect",
                variables = listOf(SavedRoutineVariable(name = "version", label = "Version", defaultValue = "1.0")),
                createdAtEpochMs = 50L,
                updatedAtEpochMs = 300L,
            ),
        )

        source.vault.saveCredentials(
            "host-alpha",
            MachineCredentials(
                accessToken = "super-secret-access-token-xyz",
                refreshToken = "super-secret-refresh-token-abc",
                provider = "nous",
                customHeaders = mapOf("CF-Access-Client-Id" to "cf-id-123"),
                inboxBundle = InboxVaultBundle(
                    deviceToken = "device-bound-inbox-token-do-not-export",
                    pushKeys = InboxPushKeyMaterial(
                        privateKeyPkcs8Base64 = "priv",
                        publicKeyRawBase64 = "pub",
                        authSecretBase64 = "auth",
                    ),
                ),
            ),
        )

        // Export encrypted backup
        val (archiveBytes, exportSummary) = source.manager.exportEncryptedBackup(
            includeCredentials = true,
            passphrase = "migration-passphrase-2027".toCharArray(),
            nowEpochMs = 1_700_000_123_000L,
            appVersionName = "1.23.0",
        )
        assertEquals(2, exportSummary.hostCount)
        assertEquals(1, exportSummary.credentialCount)

        // Ciphertext inspection: zero readable URLs, phrases, or tokens
        val rawAscii = String(archiveBytes, Charsets.ISO_8859_1)
        assertTrue(rawAscii.startsWith("HYLOBAK1"))
        assertFalse(rawAscii.contains("alpha-gateway.internal.test"))
        assertFalse(rawAscii.contains("super-secret-access-token-xyz"))
        assertFalse(rawAscii.contains("Review this diff strictly"))
        assertFalse(rawAscii.contains("device-bound-inbox-token-do-not-export"))
        assertFalse(rawAscii.contains("avatar_only_on_source.png"))

        // Inspect on target device
        val validated = target.manager.inspectEncryptedBackup(
            archiveBytes = archiveBytes,
            passphrase = "migration-passphrase-2027".toCharArray(),
        )
        assertEquals(2, validated.preview.hostCount)
        assertEquals(1, validated.preview.starredMessageCount)
        assertEquals(1, validated.preview.routineTemplateCount)
        assertEquals(1, validated.preview.credentialCount)
        assertTrue(validated.preview.credentialsIncluded)

        // Apply restore on clean target
        val restoreSummary = target.manager.applyBackup(validated, BackupRestoreMode.REPLACE)
        assertEquals(2, restoreSummary.hostCount)
        assertEquals(1, restoreSummary.credentialCount)

        // Verify all 5 categories + credentials restored with 100% fidelity
        val restoredMachines = target.db.machineDao().listMachines()
        assertEquals(2, restoredMachines.size)
        assertEquals("host-alpha", restoredMachines.first { it.isPrimary }.machineId)
        assertEquals("https://alpha-gateway.internal.test", restoredMachines.first { it.machineId == "host-alpha" }.baseUrl)

        val restoredPrefs = target.prefsRepo.preferences.first()
        assertEquals(ThemeMode.DARK, restoredPrefs.themeMode)
        assertEquals(PaletteSourceMode.HYLO_SIGNATURE, restoredPrefs.paletteSource)
        assertTrue(restoredPrefs.amoledDark)
        assertEquals(AppExperienceMode.BOT_FIRST, restoredPrefs.appMode)
        assertEquals(ChatStyle.BUBBLES, restoredPrefs.chatStyle)
        assertEquals(RoutineNotificationMode.ALL, restoredPrefs.routineNotificationMode)
        assertEquals(RoutineAlertOverride.FAILURES_ONLY, restoredPrefs.routineAlertOverrides["cron:default:morning"])
        assertEquals(false, restoredPrefs.chatDisplayOverrides["host-alpha:s1"]?.showThinking)
        assertEquals(listOf("anthropic/claude-opus-4"), restoredPrefs.starredModels)
        assertEquals("Jordan", restoredPrefs.userProfile.displayName)
        // Non-portable fields must NOT have been copied
        assertNull(restoredPrefs.userProfile.avatarFilePath)
        assertNull(restoredPrefs.lastActiveSession)
        assertNull(restoredPrefs.cachedLivingBriefJson)

        val restoredPhrases = target.phrasesRepo.phrases.first()
        assertTrue(restoredPhrases.any { it.id == "qp-1" && it.title == "Audit diff" })

        val restoredFavs = target.favoritesRepo.favorites.first()
        assertEquals(1, restoredFavs.size)
        assertEquals("msg-42", restoredFavs.single().messageId)

        val restoredTemplates = target.templatesRepo.templates.first()
        assertEquals(1, restoredTemplates.size)
        assertEquals("Release checklist", restoredTemplates.single().name)

        // Credentials restored without device-bound inbox push keys
        val restoredCreds = target.vault.getCredentials("host-alpha")
        assertNotNull(restoredCreds)
        assertEquals("super-secret-access-token-xyz", restoredCreds?.accessToken)
        assertEquals("super-secret-refresh-token-abc", restoredCreds?.refreshToken)
        assertEquals("cf-id-123", restoredCreds?.customHeaders?.get("CF-Access-Client-Id"))
        assertNull(restoredCreds?.inboxBundle)
    }

    @Test
    fun wrongPassphraseLeavesLocalStorageUntouched() = runBlocking {
        val env = createEnv("wrong_pass")
        env.db.machineDao().upsert(
            MachineEntity(
                machineId = "existing-host",
                displayName = "Existing",
                baseUrl = "https://existing.test",
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "session-token",
                allowPrivateCleartext = false,
                isPrimary = true,
                createdAtEpochMs = 10L,
            ),
        )
        env.vault.saveSessionToken("existing-host", "keep-this-token")

        val (archive, _) = env.manager.exportEncryptedBackup(
            includeCredentials = true,
            passphrase = "right-passphrase-123".toCharArray(),
        )

        try {
            env.manager.inspectEncryptedBackup(archive, "wrong-passphrase-999".toCharArray())
            fail("Expected BackupAuthenticationException")
        } catch (_: BackupAuthenticationException) {
            // Expected
        }

        // Verify local state is completely unchanged
        assertEquals(1, env.db.machineDao().listMachines().size)
        assertEquals("keep-this-token", env.vault.getCredentials("existing-host")?.sessionToken)
    }

    @Test
    fun mergePreservesNonConflictingLocalItemsWhileReplaceOverwritesCleanly() = runBlocking {
        val source = createEnv("merge_src")
        val target = createEnv("merge_dst")

        // Source backup has host-1 and template-1
        source.db.machineDao().upsert(
            MachineEntity(
                machineId = "host-1",
                displayName = "Backup Host 1",
                baseUrl = "https://backup-1.test",
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "session-token",
                allowPrivateCleartext = false,
                isPrimary = true,
                createdAtEpochMs = 10L,
            ),
        )
        source.templatesRepo.saveTemplate(
            SavedRoutineTemplate(
                id = "tpl-shared",
                name = "Shared (from backup)",
                promptTemplate = "Updated prompt",
                updatedAtEpochMs = 500L,
            ),
        )
        source.vault.saveSessionToken("host-1", "backup-token-1")

        val (archive, _) = source.manager.exportEncryptedBackup(
            includeCredentials = true,
            passphrase = "merge-replace-passphrase".toCharArray(),
        )

        // Target already has host-local, tpl-local, and older tpl-shared
        target.db.machineDao().upsert(
            MachineEntity(
                machineId = "host-local",
                displayName = "Local Host",
                baseUrl = "https://local.test",
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "session-token",
                allowPrivateCleartext = false,
                isPrimary = true,
                createdAtEpochMs = 20L,
            ),
        )
        target.templatesRepo.saveTemplate(
            SavedRoutineTemplate(
                id = "tpl-local",
                name = "Local Only",
                promptTemplate = "Keep me in merge",
                updatedAtEpochMs = 400L,
            ),
        )
        target.templatesRepo.saveTemplate(
            SavedRoutineTemplate(
                id = "tpl-shared",
                name = "Shared (local)",
                promptTemplate = "Old prompt",
                updatedAtEpochMs = 100L,
            ),
        )
        target.vault.saveSessionToken("host-local", "local-token")

        // 1. MERGE mode preserves host-local, tpl-local, and local-token while adding host-1 & updating tpl-shared
        val validatedForMerge = target.manager.inspectEncryptedBackup(
            archive,
            "merge-replace-passphrase".toCharArray(),
        )
        target.manager.applyBackup(validatedForMerge, BackupRestoreMode.MERGE)

        val mergedHosts = target.db.machineDao().listMachines()
        assertEquals(setOf("host-local", "host-1"), mergedHosts.map { it.machineId }.toSet())
        assertEquals("host-local", mergedHosts.first { it.isPrimary }.machineId)
        assertEquals("local-token", target.vault.getCredentials("host-local")?.sessionToken)
        assertEquals("backup-token-1", target.vault.getCredentials("host-1")?.sessionToken)

        val mergedTemplates = target.templatesRepo.templates.first().associateBy { it.id }
        assertEquals(setOf("tpl-local", "tpl-shared"), mergedTemplates.keys)
        assertEquals("Shared (from backup)", mergedTemplates["tpl-shared"]?.name)

        // 2. REPLACE mode overwrites hosts, templates, and removes deleted host credentials
        val validatedForReplace = target.manager.inspectEncryptedBackup(
            archive,
            "merge-replace-passphrase".toCharArray(),
        )
        target.manager.applyBackup(validatedForReplace, BackupRestoreMode.REPLACE)

        val replacedHosts = target.db.machineDao().listMachines()
        assertEquals(listOf("host-1"), replacedHosts.map { it.machineId })
        assertTrue(replacedHosts.single().isPrimary)
        assertNull(target.vault.getCredentials("host-local"))
        assertEquals("backup-token-1", target.vault.getCredentials("host-1")?.sessionToken)

        val replacedTemplates = target.templatesRepo.templates.first()
        assertEquals(listOf("tpl-shared"), replacedTemplates.map { it.id })
    }
}
