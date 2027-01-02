package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.system.intent.isSafeExternalContentUri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID

/**
 * Manages app-private temporary camera captures (`cacheDir/camera_captures/`) and shared media
 * (`cacheDir/shared_media/`) exposed only via Hylo's internal [FileProvider].
 */
object CameraCaptureStorage {
    const val CAMERA_CAPTURE_DIR: String = "camera_captures"
    const val SHARED_MEDIA_DIR: String = "shared_media"
    private const val STALE_CAPTURE_AGE_MS: Long = 24L * 60L * 60L * 1000L

    fun cameraCaptureDir(context: Context): File =
        File(context.cacheDir, CAMERA_CAPTURE_DIR).apply { mkdirs() }

    fun sharedMediaDir(context: Context): File =
        File(context.cacheDir, SHARED_MEDIA_DIR).apply { mkdirs() }

    fun fileProviderAuthority(context: Context): String =
        "${context.packageName}.fileprovider"

    fun createTempPhotoCapture(context: Context): Pair<File, Uri> {
        pruneStaleCameraCaptures(context)
        val dir = cameraCaptureDir(context)
        val suffix = UUID.randomUUID().toString().replace("-", "").take(8)
        val file = File(dir, "hylo_cam_${System.currentTimeMillis()}_$suffix.jpg")
        val uri = FileProvider.getUriForFile(context, fileProviderAuthority(context), file)
        return file to uri
    }

    suspend fun createTempPhotoCapture(
        context: Context,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Pair<File, Uri> = withContext(ioDispatcher) {
        createTempPhotoCapture(context)
    }

    fun isInsideCameraCaptureDir(context: Context, file: File): Boolean = runCatching {
        val baseCanonical = cameraCaptureDir(context).canonicalFile
        val targetCanonical = file.canonicalFile
        val basePath = baseCanonical.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        targetCanonical.path.startsWith(basePath)
    }.getOrDefault(false)

    fun isInsideSharedMediaDir(context: Context, file: File): Boolean = runCatching {
        val baseCanonical = sharedMediaDir(context).canonicalFile
        val targetCanonical = file.canonicalFile
        val basePath = baseCanonical.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        targetCanonical.path.startsWith(basePath)
    }.getOrDefault(false)

    fun deleteIfInsideCameraCaptureDir(context: Context, pathOrUri: String?) {
        if (pathOrUri.isNullOrBlank()) return
        val candidateFile = when {
            pathOrUri.startsWith("file://", ignoreCase = true) -> {
                pathOrUri.toUri().path?.let(::File)
            }
            pathOrUri.startsWith("/") -> File(pathOrUri)
            else -> null
        } ?: return
        if (isInsideCameraCaptureDir(context, candidateFile)) {
            runCatching { candidateFile.delete() }
        }
    }

    fun deleteIfInsideSharedMediaDir(context: Context, pathOrUri: String?) {
        if (pathOrUri.isNullOrBlank()) return
        val candidateFile = when {
            pathOrUri.startsWith("file://", ignoreCase = true) -> {
                pathOrUri.toUri().path?.let(::File)
            }
            pathOrUri.startsWith("/") -> File(pathOrUri)
            else -> null
        } ?: return
        if (isInsideSharedMediaDir(context, candidateFile)) {
            runCatching { candidateFile.delete() }
        }
    }

    suspend fun deleteIfInsideCameraCaptureDir(
        context: Context,
        pathOrUri: String?,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) = withContext(ioDispatcher) {
        deleteIfInsideCameraCaptureDir(context, pathOrUri)
    }

    suspend fun deleteIfInsideSharedMediaDir(
        context: Context,
        pathOrUri: String?,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) = withContext(ioDispatcher) {
        deleteIfInsideSharedMediaDir(context, pathOrUri)
    }

    fun pruneStaleCameraCaptures(
        context: Context,
        maxAgeMs: Long = STALE_CAPTURE_AGE_MS,
    ) {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        val dir = File(context.cacheDir, CAMERA_CAPTURE_DIR)
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { child ->
            if (child.isFile && child.lastModified() < cutoff) {
                runCatching { child.delete() }
            }
        }
    }
}

/**
 * Validated document / binary attachment read from SAF (`OpenMultipleDocuments`).
 */
data class EncodedFileAttachment(
    val displayName: String,
    val mime: String,
    val bytes: ByteArray,
    val sizeBytes: Long = bytes.size.toLong(),
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EncodedFileAttachment) return false
        return displayName == other.displayName &&
            mime == other.mime &&
            sizeBytes == other.sizeBytes &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = displayName.hashCode()
        result = 31 * result + mime.hashCode()
        result = 31 * result + sizeBytes.hashCode()
        result = 31 * result + bytes.contentHashCode()
        return result
    }

    override fun toString(): String =
        "EncodedFileAttachment(displayName=$displayName, mime=$mime, sizeBytes=$sizeBytes)"
}

data class CachedSharedFileSpec(
    val path: String,
    val displayName: String,
    val mimeType: String,
)

data class SharedFileCacheResult(
    val cachedFiles: List<CachedSharedFileSpec> = emptyList(),
    val oversizedFileNames: List<String> = emptyList(),
    val failedCount: Int = 0,
)

data class SharedAttachmentPreviewMeta(
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long?,
    val isImage: Boolean,
)

fun interface FileAttachmentReader {
    suspend fun read(uri: Uri): EncodedFileAttachment
}

fun interface CachedFileAttachmentReader {
    suspend fun readCachedFile(spec: CachedSharedFileSpec): EncodedFileAttachment
}

/**
 * Reads document URIs selected through Android SAF (`content://`) or cached shared files inside
 * `cacheDir/shared_media/` into bounded memory buffers matching the Hermes gateway
 * `/api/chat/file-upload` 16 MiB cap.
 */
class AndroidFileAttachmentReader(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxBytes: Long = HermesGatewayRestClient.MAX_CHAT_FILE_UPLOAD_BYTES,
) : FileAttachmentReader, CachedFileAttachmentReader {

    override suspend fun read(uri: Uri): EncodedFileAttachment = withContext(ioDispatcher) {
        if (!isSafeExternalContentUri(context, uri)) {
            throw IOException("Unsupported or disallowed file URI")
        }

        val resolver = context.contentResolver
        var resolvedName: String? = null
        var declaredSize: Long? = null
        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        resolvedName = cursor.getString(nameIdx)?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        declaredSize = cursor.getLong(sizeIdx).takeIf { it >= 0L }
                    }
                }
            }
        }

        val knownSize = declaredSize
        if (knownSize != null && knownSize > maxBytes) {
            throw IOException("File exceeds ${maxBytes / (1024L * 1024L)} MiB limit")
        }

        val rawBytes = resolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val readCount = input.read(buffer)
                if (readCount <= 0) break
                total += readCount
                if (total > maxBytes) {
                    throw IOException("File exceeds ${maxBytes / (1024L * 1024L)} MiB limit")
                }
                out.write(buffer, 0, readCount)
            }
            out.toByteArray()
        } ?: throw IOException("Unable to read selected file")

        if (rawBytes.isEmpty()) {
            throw IOException("Selected file is empty")
        }

        val mime = resolver.getType(uri)?.trim()?.takeIf { it.isNotEmpty() }
            ?: "application/octet-stream"
        val cleanName = sanitizeAttachmentFilename(resolvedName, mime)

        EncodedFileAttachment(
            displayName = cleanName,
            mime = mime,
            bytes = rawBytes,
            sizeBytes = rawBytes.size.toLong(),
        )
    }

    override suspend fun readCachedFile(spec: CachedSharedFileSpec): EncodedFileAttachment = withContext(ioDispatcher) {
        val file = File(spec.path)
        if (!CameraCaptureStorage.isInsideSharedMediaDir(context, file) || !file.isFile) {
            throw IOException("Cached shared file is unavailable")
        }
        val fileLen = file.length()
        if (fileLen > maxBytes) {
            throw IOException("File exceeds ${maxBytes / (1024L * 1024L)} MiB limit")
        }
        val rawBytes = FileInputStream(file).use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val readCount = input.read(buffer)
                if (readCount <= 0) break
                total += readCount
                if (total > maxBytes) {
                    throw IOException("File exceeds ${maxBytes / (1024L * 1024L)} MiB limit")
                }
                out.write(buffer, 0, readCount)
            }
            out.toByteArray()
        }
        if (rawBytes.isEmpty()) {
            throw IOException("Selected file is empty")
        }
        val mime = spec.mimeType.trim().takeIf { it.isNotEmpty() } ?: "application/octet-stream"
        val cleanName = sanitizeAttachmentFilename(spec.displayName, mime)
        EncodedFileAttachment(
            displayName = cleanName,
            mime = mime,
            bytes = rawBytes,
            sizeBytes = rawBytes.size.toLong(),
        )
    }
}

internal fun sanitizeAttachmentFilename(raw: String?, mime: String): String {
    val base = raw
        ?.replace('\\', '_')
        ?.replace('/', '_')
        ?.replace("\u0000", "")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    if (base != null) return base.take(120)
    val normalizedMime = mime.substringBefore(';').trim().lowercase(Locale.ROOT)
    return when {
        normalizedMime == "application/pdf" -> "document.pdf"
        normalizedMime == "application/json" -> "data.json"
        normalizedMime.startsWith("audio/") -> "audio"
        normalizedMime.startsWith("text/") -> "document.txt"
        normalizedMime.startsWith("image/") -> "image.jpg"
        else -> "attachment"
    }
}

private class SharedFileSizeLimitExceededException : IOException("Shared file exceeds size limit")

internal suspend fun copySharedFileUrisToCache(
    context: Context,
    uris: List<Uri>,
    maxBytes: Long = HermesGatewayRestClient.MAX_CHAT_FILE_UPLOAD_BYTES,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): SharedFileCacheResult = withContext(ioDispatcher) {
    if (uris.isEmpty()) return@withContext SharedFileCacheResult()
    val sharedDir = CameraCaptureStorage.sharedMediaDir(context)
    val resolver = context.contentResolver
    val cachedFiles = mutableListOf<CachedSharedFileSpec>()
    val oversizedFileNames = mutableListOf<String>()
    var failedCount = 0

    for (uri in uris) {
        if (!isSafeExternalContentUri(context, uri)) {
            failedCount += 1
            continue
        }
        var resolvedName: String? = null
        var declaredSize: Long? = null
        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        resolvedName = cursor.getString(nameIdx)?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        declaredSize = cursor.getLong(sizeIdx).takeIf { it >= 0L }
                    }
                }
            }
        }
        val mime = resolver.getType(uri)?.trim()?.takeIf { it.isNotEmpty() }
            ?: "application/octet-stream"
        val cleanName = sanitizeAttachmentFilename(
            resolvedName ?: uri.lastPathSegment?.substringAfterLast('/'),
            mime,
        )
        val knownSize = declaredSize
        if (knownSize != null && knownSize > maxBytes) {
            oversizedFileNames += cleanName
            continue
        }

        val ext = cleanName.substringAfterLast('.', "").take(10).takeIf { it.isNotBlank() }
        val suffix = UUID.randomUUID().toString().replace("-", "").take(8)
        val fileName = if (ext != null) {
            "hylo_share_file_${System.currentTimeMillis()}_$suffix.$ext"
        } else {
            "hylo_share_file_${System.currentTimeMillis()}_$suffix"
        }
        val destFile = File(sharedDir, fileName)
        var sizeExceeded = false
        val copied = try {
            resolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                FileOutputStream(destFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > maxBytes) {
                            throw SharedFileSizeLimitExceededException()
                        }
                        output.write(buffer, 0, read)
                    }
                }
                total > 0L
            } ?: false
        } catch (_: SharedFileSizeLimitExceededException) {
            sizeExceeded = true
            false
        } catch (_: Throwable) {
            false
        }

        if (copied) {
            cachedFiles += CachedSharedFileSpec(
                path = destFile.absolutePath,
                displayName = cleanName,
                mimeType = mime,
            )
        } else {
            runCatching { destFile.delete() }
            if (sizeExceeded) {
                oversizedFileNames += cleanName
            } else {
                failedCount += 1
            }
        }
    }

    SharedFileCacheResult(
        cachedFiles = cachedFiles,
        oversizedFileNames = oversizedFileNames,
        failedCount = failedCount,
    )
}

internal suspend fun querySharedUriPreviewMeta(
    context: Context,
    uri: Uri,
    isImage: Boolean,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): SharedAttachmentPreviewMeta = withContext(ioDispatcher) {
    val resolver = context.contentResolver
    var resolvedName: String? = null
    var declaredSize: Long? = null
    runCatching {
        resolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) {
                    resolvedName = cursor.getString(nameIdx)?.trim()?.takeIf { it.isNotEmpty() }
                }
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    declaredSize = cursor.getLong(sizeIdx).takeIf { it >= 0L }
                }
            }
        }
    }
    val mime = resolver.getType(uri)?.trim()?.takeIf { it.isNotEmpty() }
        ?: if (isImage) "image/*" else "application/octet-stream"
    val cleanName = sanitizeAttachmentFilename(
        resolvedName ?: uri.lastPathSegment?.substringAfterLast('/'),
        mime,
    )
    SharedAttachmentPreviewMeta(
        displayName = cleanName,
        mimeType = mime,
        sizeBytes = declaredSize,
        isImage = isImage,
    )
}

internal fun formatAttachmentByteSize(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${(bytes / 1024.0).toInt().coerceAtLeast(1)} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
