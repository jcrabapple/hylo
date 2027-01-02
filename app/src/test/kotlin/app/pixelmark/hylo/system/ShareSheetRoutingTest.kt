package app.pixelmark.hylo.system

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.ui.chat.AndroidFileAttachmentReader
import app.pixelmark.hylo.ui.chat.CachedSharedFileSpec
import app.pixelmark.hylo.ui.chat.CameraCaptureStorage
import app.pixelmark.hylo.ui.chat.copySharedFileUrisToCache
import app.pixelmark.hylo.ui.chat.filterShareTargetSessions
import app.pixelmark.hylo.ui.chat.mergeAppendedDraftText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShareSheetRoutingTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CameraCaptureStorage.sharedMediaDir(context).listFiles()?.forEach { it.delete() }
        Robolectric.buildContentProvider(FakeExternalShareProvider::class.java)
            .create(FakeExternalShareProvider.AUTHORITY)
        FakeExternalShareProvider.reset(context)
    }

    @Test
    fun copySharedFileUrisToCache_cachesValidFilesAndRejectsOversizedWithoutLeavingTempFiles() = runBlocking {
        val validBytes = "%PDF-1.7 sample payload".toByteArray()
        val validUri = FakeExternalShareProvider.register(
            name = "Q3-architecture-review.pdf",
            mime = "application/pdf",
            bytes = validBytes,
            declaredSize = validBytes.size.toLong(),
        )
        val oversizedByStreamBytes = ByteArray(2048) { 0x42 }
        val oversizedStreamUri = FakeExternalShareProvider.register(
            name = "huge-report.pdf",
            mime = "application/pdf",
            bytes = oversizedByStreamBytes,
            declaredSize = null, // Force streaming size check
        )
        val oversizedByMetadataUri = FakeExternalShareProvider.register(
            name = "declared-huge.json",
            mime = "application/json",
            bytes = "{}".toByteArray(),
            declaredSize = 10_000L,
        )

        val result = copySharedFileUrisToCache(
            context = context,
            uris = listOf(validUri, oversizedStreamUri, oversizedByMetadataUri),
            maxBytes = 1024L,
        )

        assertEquals(1, result.cachedFiles.size)
        val cached = result.cachedFiles.first()
        assertEquals("Q3-architecture-review.pdf", cached.displayName)
        assertEquals("application/pdf", cached.mimeType)
        assertEquals(listOf("huge-report.pdf", "declared-huge.json"), result.oversizedFileNames)
        assertEquals(0, result.failedCount)

        // Only the valid file should remain in shared_media/ (zero temp files left for oversized items).
        val remainingFiles = CameraCaptureStorage.sharedMediaDir(context).listFiles().orEmpty()
        assertEquals(1, remainingFiles.size)
        assertEquals(File(cached.path).canonicalPath, remainingFiles.first().canonicalPath)

        // AndroidFileAttachmentReader.readCachedFile reads it cleanly
        val reader = AndroidFileAttachmentReader(context, maxBytes = 1024L)
        val encoded = reader.readCachedFile(cached)
        assertEquals("Q3-architecture-review.pdf", encoded.displayName)
        assertEquals("application/pdf", encoded.mime)
        assertArrayEquals(validBytes, encoded.bytes)

        // Cleanup removes it cleanly
        CameraCaptureStorage.deleteIfInsideSharedMediaDir(context, cached.path)
        assertEquals(0, CameraCaptureStorage.sharedMediaDir(context).listFiles().orEmpty().size)
    }

    @Test
    fun readCachedFile_rejectsPathsOutsideSharedMediaDir() = runBlocking {
        val outsideFile = File(context.cacheDir, "outside_secret.txt").apply {
            writeText("secret")
        }
        val reader = AndroidFileAttachmentReader(context)
        try {
            reader.readCachedFile(
                CachedSharedFileSpec(
                    path = outsideFile.absolutePath,
                    displayName = "outside_secret.txt",
                    mimeType = "text/plain",
                ),
            )
            fail("Expected IOException for file outside shared_media/")
        } catch (_: IOException) {
            // Expected
        } finally {
            outsideFile.delete()
        }
    }

    @Test
    fun mergeAppendedDraftText_appendsOnNewLineInsteadOfOverwriting() {
        assertEquals("Existing draft\nShared note", mergeAppendedDraftText("Existing draft", "Shared note"))
        assertEquals("Shared note", mergeAppendedDraftText("", "Shared note"))
        assertEquals("Shared note", mergeAppendedDraftText("   ", "  Shared note  "))
        assertEquals("Existing draft", mergeAppendedDraftText("Existing draft", "   "))
    }

    @Test
    fun filterShareTargetSessions_combinesPinnedAndRecentDeduplicatesExcludesArchivedAndFilters() {
        val pinned = session(id = "s-1", title = "API migration checklist", profile = "coder", isPinned = true)
        val recentDup = session(id = "s-1", title = "API migration checklist", profile = "coder", isPinned = true)
        val recent2 = session(id = "s-2", title = "Release notes draft", profile = "default")
        val archived = session(id = "s-3", title = "Old archived thread", profile = "research", isArchived = true)

        val all = filterShareTargetSessions(
            pinnedSessions = listOf(pinned),
            sessions = listOf(recentDup, recent2, archived),
            query = "",
        )
        assertEquals(listOf("s-1", "s-2"), all.map { it.sessionId })

        val byTitle = filterShareTargetSessions(
            pinnedSessions = listOf(pinned),
            sessions = listOf(recentDup, recent2, archived),
            query = "release",
        )
        assertEquals(listOf("s-2"), byTitle.map { it.sessionId })

        val byProfile = filterShareTargetSessions(
            pinnedSessions = listOf(pinned),
            sessions = listOf(recentDup, recent2, archived),
            query = "coder",
        )
        assertEquals(listOf("s-1"), byProfile.map { it.sessionId })

        assertTrue(
            filterShareTargetSessions(
                pinnedSessions = listOf(pinned),
                sessions = listOf(recent2),
                query = "nonexistent",
            ).isEmpty(),
        )
    }

    private fun session(
        id: String,
        title: String,
        profile: String,
        isPinned: Boolean = false,
        isArchived: Boolean = false,
    ): SessionSummaryEntity = SessionSummaryEntity(
        machineId = "m-1",
        profileName = profile,
        sessionId = id,
        title = title,
        preview = "",
        lastReply = "",
        model = "claude",
        isPinned = isPinned,
        isArchived = isArchived,
        lastActiveAtEpochMs = 1_700_000_000_000L,
        updatedAtEpochMs = 1_700_000_000_000L,
    )

    class FakeExternalShareProvider : ContentProvider() {
        data class Entry(
            val name: String,
            val mime: String,
            val file: File,
            val declaredSize: Long?,
        )

        companion object {
            const val AUTHORITY: String = "external.share.testprovider"
            private val entries = LinkedHashMap<String, Entry>()
            private var backingDir: File? = null

            fun reset(context: Context) {
                entries.clear()
                backingDir?.deleteRecursively()
                backingDir = File(context.cacheDir, "fake_external_provider").apply { mkdirs() }
            }

            fun register(
                name: String,
                mime: String,
                bytes: ByteArray,
                declaredSize: Long?,
            ): Uri {
                val id = "${entries.size + 1}_$name"
                val file = File(requireNotNull(backingDir), id).apply { writeBytes(bytes) }
                entries[id] = Entry(name = name, mime = mime, file = file, declaredSize = declaredSize)
                return Uri.parse("content://$AUTHORITY/$id")
            }
        }

        override fun onCreate(): Boolean = true

        override fun getType(uri: Uri): String? = entries[uri.lastPathSegment]?.mime

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? {
            val entry = entries[uri.lastPathSegment] ?: return null
            val cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
            cursor.addRow(arrayOf<Any?>(entry.name, entry.declaredSize))
            return cursor
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            val entry = entries[uri.lastPathSegment] ?: return null
            return ParcelFileDescriptor.open(entry.file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
