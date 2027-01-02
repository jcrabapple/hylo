package app.pixelmark.hylo.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import app.pixelmark.hylo.system.intent.isSafeExternalImageUri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.min

/**
 * Manages local app-private storage, safe EXIF-aware center-crop resizing, and in-memory bitmap
 * caching for the user's custom profile picture (`filesDir/profile/`).
 *
 * Uses Android Photo Picker URIs (`PickVisualMedia`) with zero storage permissions and rejects
 * any path outside the app-private profile directory.
 */
object UserAvatarStorage {
    private const val PROFILE_DIR_NAME: String = "profile"
    private const val AVATAR_FILE_PREFIX: String = "user_avatar_"
    internal const val MAX_AVATAR_DIMENSION_PX: Int = 512
    internal const val MAX_INPUT_BYTES: Long = 25L * 1024L * 1024L
    private const val JPEG_QUALITY: Int = 90

    private val imageCache = object : LruCache<String, ImageBitmap>(4) {}

    fun profileDir(context: Context): File = File(context.filesDir, PROFILE_DIR_NAME)

    fun isInsideProfileDir(context: Context, file: File): Boolean = runCatching {
        val dirCanonical = profileDir(context).canonicalFile
        val fileCanonical = file.canonicalFile
        fileCanonical.parentFile == dirCanonical
    }.getOrDefault(false)

    fun resolveValidAvatarFile(context: Context, avatarFilePath: String?): File? {
        val clean = avatarFilePath?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val candidate = File(clean)
        if (!isInsideProfileDir(context, candidate)) return null
        if (!candidate.isFile || candidate.length() <= 0L) return null
        return candidate
    }

    /**
     * Imports a user-selected image URI from Photo Picker, respects EXIF orientation, center-crops
     * it to a square (`<= 512x512`), and saves it inside `filesDir/profile/`.
     */
    suspend fun importAvatarFromUri(
        context: Context,
        uri: Uri,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): File = withContext(ioDispatcher) {
        if (!isSafeExternalImageUri(context, uri)) {
            throw IOException("Unsupported or disallowed image URI")
        }
        val resolver = context.contentResolver
        val detectedMime = resolver.getType(uri)?.lowercase().orEmpty()
        val declaredLength = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull()
        if (declaredLength != null && declaredLength > MAX_INPUT_BYTES) {
            throw IOException("Selected image is larger than ${MAX_INPUT_BYTES / (1024 * 1024)} MB")
        }
        val rawBytes = resolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > MAX_INPUT_BYTES) {
                    throw IOException("Selected image is larger than ${MAX_INPUT_BYTES / (1024 * 1024)} MB")
                }
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        } ?: throw IOException("Unable to read selected image")
        if (rawBytes.isEmpty()) {
            throw IOException("Selected image is empty")
        }
        saveProcessedAvatarBytes(
            context = context,
            rawBytes = rawBytes,
            preferPng = detectedMime == "image/png",
        )
    }

    internal fun saveProcessedAvatarBytes(
        context: Context,
        rawBytes: ByteArray,
        preferPng: Boolean = false,
    ): File {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val srcWidth = bounds.outWidth
        val srcHeight = bounds.outHeight
        if (srcWidth <= 0 || srcHeight <= 0) {
            throw IOException("Unsupported image format")
        }

        var sampleSize = 1
        while (min(srcWidth, srcHeight) / (sampleSize * 2) >= MAX_AVATAR_DIMENSION_PX) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val exifOrientation = runCatching {
            ByteArrayInputStream(rawBytes).use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        var activeBitmap: Bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: throw IOException("Failed to decode image")

        val ext = if (preferPng) "png" else "jpg"
        val format = if (preferPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val quality = if (preferPng) 100 else JPEG_QUALITY

        val dir = profileDir(context).apply { mkdirs() }
        val targetFile = File(dir, "$AVATAR_FILE_PREFIX${System.currentTimeMillis()}_${System.nanoTime()}.$ext")

        try {
            val oriented = applyExifOrientation(activeBitmap, exifOrientation)
            if (oriented !== activeBitmap) {
                activeBitmap.recycle()
                activeBitmap = oriented
            }
            val square = centerCropAndScaleSquare(activeBitmap, MAX_AVATAR_DIMENSION_PX)
            if (square !== activeBitmap) {
                activeBitmap.recycle()
                activeBitmap = square
            }

            FileOutputStream(targetFile).use { fos ->
                if (!activeBitmap.compress(format, quality, fos)) {
                    throw IOException("Failed to save profile photo")
                }
            }
            // Prime the in-memory cache immediately so the UI renders without flicker.
            val cacheKey = targetFile.absolutePath
            val copyForCache = activeBitmap.copy(Bitmap.Config.ARGB_8888, false)
            if (copyForCache != null) {
                imageCache.put(cacheKey, copyForCache.asImageBitmap())
            }
            return targetFile
        } catch (t: Throwable) {
            runCatching { targetFile.delete() }
            throw t
        } finally {
            if (!activeBitmap.isRecycled) {
                activeBitmap.recycle()
            }
        }
    }

    /**
     * Deletes any stored avatar files in `filesDir/profile/` other than [keepFilePath].
     * Pass `null` to delete all stored user avatars.
     */
    fun pruneAvatarsExcept(context: Context, keepFilePath: String?) {
        val keepCanonical = normalizeCacheKey(keepFilePath)
            ?.let { runCatching { File(it).canonicalFile }.getOrNull() }
        if (keepCanonical == null) {
            imageCache.evictAll()
        }
        val dir = profileDir(context)
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { child ->
            if (!child.isFile || !child.name.startsWith(AVATAR_FILE_PREFIX)) return@forEach
            val childCanonical = runCatching { child.canonicalFile }.getOrNull() ?: return@forEach
            if (keepCanonical == null || childCanonical != keepCanonical) {
                imageCache.remove(child.absolutePath)
                imageCache.remove(childCanonical.path)
                runCatching { child.delete() }
            }
        }
    }

    fun deleteAvatarFile(context: Context, filePath: String?) {
        normalizeCacheKey(filePath)?.let { imageCache.remove(it) }
        val valid = resolveValidAvatarFile(context, filePath) ?: return
        imageCache.remove(valid.absolutePath)
        runCatching { valid.delete() }
    }

    fun getCachedImageBitmap(
        @Suppress("UNUSED_PARAMETER") context: Context,
        avatarFilePath: String?,
    ): ImageBitmap? {
        val key = normalizeCacheKey(avatarFilePath) ?: return null
        return imageCache.get(key)
    }

    suspend fun loadImageBitmap(
        context: Context,
        avatarFilePath: String?,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): ImageBitmap? {
        val key = normalizeCacheKey(avatarFilePath) ?: return null
        imageCache.get(key)?.let { return it }
        return withContext(ioDispatcher) {
            imageCache.get(key)?.let { return@withContext it }
            val file = resolveValidAvatarFile(context, key) ?: return@withContext null
            val decoded = runCatching {
                BitmapFactory.decodeFile(file.absolutePath)
            }.getOrNull() ?: return@withContext null
            val imageBitmap = decoded.asImageBitmap()
            imageCache.put(key, imageBitmap)
            imageBitmap
        }
    }

    /**
     * Synchronously decodes a small square [Bitmap] suitable for Android notification [Person]
     * icons, returning `null` if no valid custom avatar is stored.
     */
    fun decodeNotificationAvatarBitmap(
        context: Context,
        avatarFilePath: String?,
        targetSizePx: Int = 128,
    ): Bitmap? {
        val file = resolveValidAvatarFile(context, avatarFilePath) ?: return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sampleSize = 1
            while (min(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= targetSizePx) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@runCatching null
            val scaled = centerCropAndScaleSquare(raw, targetSizePx)
            if (scaled !== raw) {
                raw.recycle()
            }
            scaled
        }.getOrNull()
    }

    internal fun clearMemoryCacheForTests() {
        imageCache.evictAll()
    }

    private fun normalizeCacheKey(avatarFilePath: String?): String? =
        avatarFilePath?.trim()?.takeIf { it.isNotEmpty() }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    private fun centerCropAndScaleSquare(bitmap: Bitmap, maxDimPx: Int): Bitmap {
        val side = min(bitmap.width, bitmap.height)
        val x = (bitmap.width - side) / 2
        val y = (bitmap.height - side) / 2
        val cropped = if (bitmap.width == bitmap.height) {
            bitmap
        } else {
            Bitmap.createBitmap(bitmap, x, y, side, side)
        }
        if (side <= maxDimPx) return cropped
        val scaled = Bitmap.createScaledBitmap(cropped, maxDimPx, maxDimPx, true)
        if (cropped !== bitmap && scaled !== cropped) {
            cropped.recycle()
        }
        return scaled
    }
}
