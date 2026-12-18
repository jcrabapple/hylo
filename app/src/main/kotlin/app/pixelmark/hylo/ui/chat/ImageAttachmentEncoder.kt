package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.pixelmark.hylo.system.intent.isSafeExternalImageUri
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Encoded image payload produced from Android Photo Picker (`PickVisualMedia`, `W2-D6`, `W2-D10`).
 * `toString()` always redacts `base64Data` to `[REDACTED]`.
 */
data class EncodedPhotoAttachment(
    val displayName: String,
    val mime: String,
    val ext: String,
    val base64Data: String,
    val width: Int,
    val height: Int,
) {
    override fun toString(): String =
        "EncodedPhotoAttachment(displayName=$displayName, mime=$mime, ext=$ext, " +
            "base64Data=[REDACTED], width=$width, height=$height)"
}

fun interface PhotoAttachmentEncoder {
    suspend fun encode(uri: Uri): EncodedPhotoAttachment
}

fun interface CameraCaptureEncoder {
    suspend fun encodeCameraCapture(file: File): EncodedPhotoAttachment
}

/**
 * Downscales selected Photo Picker or temporary camera-capture images to `<= 2048px` on the longest edge
 * and Base64-encodes them (`NO_WRAP`) for `image.attach_bytes` with zero broad storage permissions (`W2-D6`).
 */
class AndroidPhotoAttachmentEncoder(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxDimensionPx: Int = MAX_IMAGE_DIMENSION_PX,
    private val jpegQuality: Int = DEFAULT_JPEG_QUALITY,
    private val maxInputBytes: Long = MAX_INPUT_BYTES,
) : PhotoAttachmentEncoder, CameraCaptureEncoder {

    override suspend fun encode(uri: Uri): EncodedPhotoAttachment = withContext(ioDispatcher) {
        if (!isSafeExternalImageUri(context, uri)) {
            throw IOException("Unsupported or disallowed image URI")
        }
        val resolver = context.contentResolver
        val detectedMime = resolver.getType(uri)?.lowercase().orEmpty()
        val displayName = resolveDisplayName(uri) ?: "photo.jpg"

        // A size check before any allocation, then a bounded read: a huge pick fails with a message
        // instead of an out-of-memory crash.
        val declaredLength = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull()
        if (declaredLength != null && declaredLength > maxInputBytes) {
            throw IOException("Selected image is larger than ${maxInputBytes / (1024 * 1024)} MB")
        }
        val rawBytes = resolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxInputBytes) {
                    throw IOException("Selected image is larger than ${maxInputBytes / (1024 * 1024)} MB")
                }
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        } ?: throw IOException("Unable to read selected image")
        if (rawBytes.isEmpty()) {
            throw IOException("Selected image is empty")
        }

        decodeAndCompressImageBytes(
            rawBytes = rawBytes,
            displayName = displayName,
            detectedMime = detectedMime,
        )
    }

    override suspend fun encodeCameraCapture(file: File): EncodedPhotoAttachment = withContext(ioDispatcher) {
        if (!CameraCaptureStorage.isInsideCameraCaptureDir(context, file)) {
            throw IOException("Camera capture file is outside app camera capture directory")
        }
        if (!file.isFile) {
            throw IOException("Camera capture file is missing")
        }
        val length = file.length()
        if (length <= 0L) {
            throw IOException("Captured image is empty")
        }
        if (length > maxInputBytes) {
            throw IOException("Captured image is larger than ${maxInputBytes / (1024 * 1024)} MB")
        }
        val rawBytes = file.readBytes()
        if (rawBytes.isEmpty()) {
            throw IOException("Captured image is empty")
        }
        decodeAndCompressImageBytes(
            rawBytes = rawBytes,
            displayName = file.name.ifBlank { "camera.jpg" },
            detectedMime = "image/jpeg",
        )
    }

    private fun decodeAndCompressImageBytes(
        rawBytes: ByteArray,
        displayName: String,
        detectedMime: String,
    ): EncodedPhotoAttachment {
        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
        val srcWidth = boundsOpts.outWidth
        val srcHeight = boundsOpts.outHeight
        if (srcWidth <= 0 || srcHeight <= 0) {
            throw IOException("Unsupported image format")
        }

        var sampleSize = 1
        while (max(srcWidth / sampleSize, srcHeight / sampleSize) > maxDimensionPx * 2) {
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

        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: throw IOException("Failed to decode image bitmap")

        val encodeAsPng = detectedMime == "image/png" || displayName.endsWith(".png", ignoreCase = true)
        val outMime = if (encodeAsPng) "image/png" else "image/jpeg"
        val outExt = if (encodeAsPng) "png" else "jpg"
        val compressFormat = if (encodeAsPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val quality = if (encodeAsPng) 100 else jpegQuality

        var oriented: Bitmap? = null
        var scaled: Bitmap? = null
        var finalW = 0
        var finalH = 0
        val outBytes = try {
            oriented = applyExifOrientation(decoded, exifOrientation)
            val baseBitmap = oriented
            val longest = max(baseBitmap.width, baseBitmap.height)
            scaled = if (longest > maxDimensionPx) {
                val ratio = maxDimensionPx.toFloat() / longest.toFloat()
                val targetW = (baseBitmap.width * ratio).roundToInt().coerceAtLeast(1)
                val targetH = (baseBitmap.height * ratio).roundToInt().coerceAtLeast(1)
                baseBitmap.scale(targetW, targetH)
            } else {
                baseBitmap
            }
            val finalBitmap = scaled
            finalW = finalBitmap.width
            finalH = finalBitmap.height
            ByteArrayOutputStream().use { stream ->
                if (!finalBitmap.compress(compressFormat, quality, stream)) {
                    throw IOException("Failed to compress attachment image")
                }
                stream.toByteArray()
            }
        } finally {
            if (scaled != null && scaled !== oriented && scaled !== decoded) {
                scaled.recycle()
            }
            if (oriented != null && oriented !== decoded) {
                oriented.recycle()
            }
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }

        val base64 = Base64.encodeToString(outBytes, Base64.NO_WRAP)
        val normalizedFilename = if (displayName.contains('.')) {
            displayName.substringBeforeLast('.') + ".$outExt"
        } else {
            "$displayName.$outExt"
        }

        return EncodedPhotoAttachment(
            displayName = normalizedFilename,
            mime = outMime,
            ext = outExt,
            base64Data = base64,
            width = finalW,
            height = finalH,
        )
    }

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
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    private fun resolveDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    companion object {
        const val MAX_IMAGE_DIMENSION_PX: Int = 2048
        const val MAX_INPUT_BYTES: Long = 25L * 1024L * 1024L
        const val DEFAULT_JPEG_QUALITY: Int = 85
    }
}
