package app.pixelmark.hylo.system.intent

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.MainActivity
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.prefs.LastActiveSessionRecord
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.resolveColdStartResumeTarget
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase1K1ProcessTextTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun processText_normalPayloadParsesAsReadOnlyConfirmationDraft() {
        val intent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "  Explain this stack trace  ")
            putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        }

        val parsed = HyloSystemIntents.parseSystemAction(context, intent) as? HyloSystemAction.StartNewChat
        assertNotNull(parsed)
        assertEquals("Explain this stack trace", parsed?.initialText)
        assertEquals(StartNewChatSource.PROCESS_TEXT, parsed?.source)
        assertTrue(parsed?.requiresConfirmation == true)
        assertFalse(parsed?.textWasTruncated ?: true)
        // Must not mutate incoming intent during parsing
        assertEquals("  Explain this stack trace  ", intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString())
        assertFalse(intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true))

        HyloSystemIntents.clearConsumedSystemAction(intent)
        assertNull(intent.action)
        assertFalse(intent.hasExtra(Intent.EXTRA_PROCESS_TEXT))
        assertFalse(intent.hasExtra(Intent.EXTRA_PROCESS_TEXT_READONLY))
    }

    @Test
    fun processText_nullEmptyAndWhitespaceReturnNull() {
        val nullExtra = Intent(Intent.ACTION_PROCESS_TEXT).apply { type = "text/plain" }
        assertNull(HyloSystemIntents.parseSystemAction(context, nullExtra))

        val emptyExtra = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "")
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, emptyExtra))

        val blankExtra = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "   \n\t  ")
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, blankExtra))
    }

    @Test
    fun processText_oversizedUtf8EmojiClampsCleanlyWithoutSplitSurrogates() {
        // 13,998 UTF-16 chars (< 16,000 char cap) but 17,998 UTF-8 bytes (> 16,384 byte cap),
        // with a 4-byte emoji straddling the 16,384-byte UTF-8 boundary (16,381 + 4 > 16,384).
        val oversized = "a".repeat(9_997) + "🚀".repeat(2_000)
        val intent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, oversized)
        }

        val parsed = HyloSystemIntents.parseSystemAction(context, intent) as? HyloSystemAction.StartNewChat
        assertNotNull(parsed)
        assertTrue(parsed?.textWasTruncated == true)
        val clamped = parsed?.initialText.orEmpty()
        assertEquals(16_381, clamped.toByteArray(Charsets.UTF_8).size)
        assertTrue(clamped.toByteArray(Charsets.UTF_8).size <= HyloSystemIntents.MAX_SHARED_TEXT_UTF8_BYTES)
        assertFalse(Character.isHighSurrogate(clamped.last()))
        assertTrue(clamped.endsWith("🚀"))
    }

    @Test
    fun processText_explicitIncomingIntentOverridesColdStartResume() {
        val prefs = UserPreferences(
            resumeLastChatEnabled = true,
            lastActiveSession = LastActiveSessionRecord(
                machineId = "m-1",
                profileName = "default",
                sessionId = "sess-old",
                title = "Old chat",
                model = "gpt-5",
                updatedAtEpochMs = 1_000L,
            ),
        )
        val processIntent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "Summarize this article")
        }
        val hasExplicitIncomingDeepLink = HyloSystemIntents.parseSystemAction(context, processIntent) != null
        assertTrue(hasExplicitIncomingDeepLink)

        val resumeTarget = resolveColdStartResumeTarget(
            allowColdStartResume = !hasExplicitIncomingDeepLink,
            hasPendingSystemAction = true,
            primaryMachineId = "m-1",
            preferences = prefs,
            nowEpochMs = 2_000L,
        )
        assertNull(resumeTarget)
    }

    @Test
    fun manifest_declaresProcessTextFilterOnMainActivityWithoutSetResultMutation() {
        val appDir = locateAppModuleDir()
        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android.intent.action.PROCESS_TEXT"))
        assertTrue(manifest.contains("@string/process_text_ask_hylo"))
        assertEquals("Ask Hylo", context.getString(R.string.process_text_ask_hylo))

        // Read-only contract: MainActivity must never write back to EXTRA_PROCESS_TEXT via setResult.
        val mainActivitySource = File(
            appDir,
            "src/main/kotlin/app/pixelmark/hylo/MainActivity.kt",
        ).readText()
        assertFalse(mainActivitySource.contains("setResult("))

        val filter = Intent(Intent.ACTION_PROCESS_TEXT).apply { type = "text/plain" }
        val resolved = context.packageManager.queryIntentActivities(filter, 0)
        // Robolectric may not populate packageManager from merged manifest automatically in all configs,
        // so validate the source manifest strictly and check activity class name when resolved.
        if (resolved.isNotEmpty()) {
            assertTrue(resolved.any { it.activityInfo.name == MainActivity::class.java.name })
        }
    }

    private fun locateAppModuleDir(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "app/src/main/AndroidManifest.xml")
            if (candidate.isFile) return File(dir, "app")
            if (File(dir, "src/main/AndroidManifest.xml").isFile && dir.name == "app") return dir
            dir = dir.parentFile
        }
        error("Could not locate :app module directory from user.dir=${System.getProperty("user.dir")}")
    }
}
