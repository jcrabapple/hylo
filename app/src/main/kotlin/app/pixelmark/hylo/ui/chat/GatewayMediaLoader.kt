package app.pixelmark.hylo.ui.chat

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.LruCache
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import app.pixelmark.hylo.core.network.GatewayNetworkError
import app.pixelmark.hylo.core.network.GatewayNetworkException
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.getGatewayFsDataUrl
import app.pixelmark.hylo.core.network.getGatewayMediaDataUrl
import app.pixelmark.hylo.core.network.getGatewayMediaProxyDataUrl
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Decoded image asset fetched over Hylo's authenticated gateway endpoints (`/api/fs/read-data-url`,
 * `/api/media`, `/api/media/proxy`) or inline `data:image/...;base64,...` URIs.
 *
 * Completely separate from `LocalLinkPreviewImageLoader` / `PublicOnlyDns`.
 */
@Immutable
data class DecodedGatewayMedia(
    val bitmap: ImageBitmap,
    val rawBytes: ByteArray,
    val mime: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DecodedGatewayMedia) return false
        return bitmap == other.bitmap && mime == other.mime && rawBytes.contentEquals(other.rawBytes)
    }

    override fun hashCode(): Int {
        var result = bitmap.hashCode()
        result = 31 * result + mime.hashCode()
        result = 31 * result + rawBytes.contentHashCode()
        return result
    }

    override fun toString(): String =
        "DecodedGatewayMedia(mime=$mime, byteSize=${rawBytes.size}, width=${bitmap.width}, height=${bitmap.height})"
}

/**
 * Gateway context for resolving agent-generated media paths against the active machine,
 * profile home, and session workspace/sandbox.
 */
@Immutable
data class GatewayMediaScope(
    val machineId: String? = null,
    val profile: String? = null,
    val sessionId: String? = null,
) {
    companion object {
        val DEFAULT = GatewayMediaScope()
    }
}

fun interface GatewayMediaLoader {
    suspend fun loadMedia(source: String): DecodedGatewayMedia?

    suspend fun loadMedia(
        source: String,
        scope: GatewayMediaScope,
    ): DecodedGatewayMedia? = loadMedia(source)
}

val LocalGatewayMediaLoader: ProvidableCompositionLocal<GatewayMediaLoader?> =
    staticCompositionLocalOf { null }

val LocalGatewayMediaScope: ProvidableCompositionLocal<GatewayMediaScope> =
    compositionLocalOf { GatewayMediaScope.DEFAULT }

@Singleton
class AuthenticatedGatewayMediaLoader private constructor(
    private val machineDao: MachineDao,
    private val restClient: HermesGatewayRestClient,
    private val ioDispatcher: CoroutineDispatcher,
) : GatewayMediaLoader {

    @Inject
    constructor(
        machineDao: MachineDao,
        restClient: HermesGatewayRestClient,
    ) : this(
        machineDao = machineDao,
        restClient = restClient,
        ioDispatcher = Dispatchers.IO,
    )

    private val cacheLock = Any()
    private val cache = object : LruCache<String, DecodedGatewayMedia>(MAX_CACHE_KB) {
        override fun sizeOf(key: String, value: DecodedGatewayMedia): Int {
            val bitmapBytes = value.bitmap.width.toLong() * value.bitmap.height.toLong() * 4L
            val totalKb = (bitmapBytes + value.rawBytes.size.toLong()) / 1024L
            return totalKb.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        }
    }

    override suspend fun loadMedia(source: String): DecodedGatewayMedia? =
        loadMedia(source, GatewayMediaScope.DEFAULT)

    override suspend fun loadMedia(
        source: String,
        scope: GatewayMediaScope,
    ): DecodedGatewayMedia? {
        val trimmed = source.trim()
        if (trimmed.isEmpty()) return null

        val cacheKey = buildCacheKey(trimmed, scope)
        synchronized(cacheLock) {
            cache.get(cacheKey)
        }?.let { return it }

        val dataUrl = resolveDataUrl(trimmed, scope) ?: return null
        val decoded = decodeImageDataUrl(dataUrl) ?: return null

        if (decoded.rawBytes.size <= MAX_CACHEABLE_BYTES) {
            synchronized(cacheLock) {
                cache.put(cacheKey, decoded)
            }
        }
        return decoded
    }

    private fun buildCacheKey(source: String, scope: GatewayMediaScope): String {
        if (source.startsWith("data:", ignoreCase = true)) {
            return source
        }
        val machineKey = scope.machineId?.trim().orEmpty()
        val profileKey = scope.profile?.trim().orEmpty()
        val sessionKey = scope.sessionId?.trim().orEmpty()
        return if (machineKey.isEmpty() && profileKey.isEmpty() && sessionKey.isEmpty()) {
            source
        } else {
            "$machineKey|$profileKey|$sessionKey|$source"
        }
    }

    private suspend fun resolveMachine(scope: GatewayMediaScope): MachineEntity? {
        val requestedId = scope.machineId?.trim()?.takeIf { it.isNotEmpty() }
        if (requestedId != null) {
            machineDao.getMachineById(requestedId)?.let { return it }
        }
        return machineDao.getPrimaryMachine()
    }

    private suspend fun resolveDataUrl(
        source: String,
        scope: GatewayMediaScope,
    ): String? {
        if (source.startsWith("data:image/", ignoreCase = true)) {
            return source
        }
        val machine = resolveMachine(scope) ?: return null
        return try {
            when {
                source.startsWith("/api/media/proxy", ignoreCase = true) -> {
                    val targetUrl = source.toUri().getQueryParameter("url")?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return null
                    val validatedTarget = validateProxyTargetUrl(targetUrl, machine) ?: return null
                    restClient.getGatewayMediaProxyDataUrl(machine, validatedTarget).dataUrl
                }

                source.startsWith("/api/fs/read-data-url", ignoreCase = true) -> {
                    val parsed = source.toUri()
                    val remotePath = parsed.getQueryParameter("path")?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return null
                    val queryScope = scope.copy(
                        profile = parsed.getQueryParameter("profile")?.trim()?.takeIf { it.isNotEmpty() }
                            ?: scope.profile,
                        sessionId = parsed.getQueryParameter("session_id")?.trim()?.takeIf { it.isNotEmpty() }
                            ?: scope.sessionId,
                    )
                    loadGatewayLocalPathDataUrl(
                        machine = machine,
                        remotePath = remotePath,
                        scope = queryScope,
                        preferLegacyMediaEndpoint = false,
                    )
                }

                source.startsWith("/api/media", ignoreCase = true) -> {
                    val remotePath = source.toUri().getQueryParameter("path")?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return null
                    loadGatewayLocalPathDataUrl(
                        machine = machine,
                        remotePath = remotePath,
                        scope = scope,
                        preferLegacyMediaEndpoint = true,
                    )
                }

                source.startsWith("https://", ignoreCase = true) ||
                    source.startsWith("http://", ignoreCase = true) -> {
                    val parsed = source.toUri()
                    val sourceHttpUrl = source.toHttpUrlOrNull() ?: return null
                    val pairedHttpUrl = machine.baseUrl.trim().toHttpUrlOrNull()
                    val samePairedOrigin = sourceHttpUrl.matchesOrigin(pairedHttpUrl)
                    val isMediaPath = parsed.path.equals("/api/media", ignoreCase = true)
                    val isFsDataUrlPath = parsed.path.equals("/api/fs/read-data-url", ignoreCase = true)
                    val remotePath = if (isMediaPath || isFsDataUrlPath) {
                        parsed.getQueryParameter("path")?.trim()?.takeIf { it.isNotEmpty() }
                    } else {
                        null
                    }
                    when {
                        remotePath != null && samePairedOrigin -> {
                            val queryScope = if (isFsDataUrlPath) {
                                scope.copy(
                                    profile = parsed.getQueryParameter("profile")?.trim()?.takeIf { it.isNotEmpty() }
                                        ?: scope.profile,
                                    sessionId = parsed.getQueryParameter("session_id")?.trim()?.takeIf { it.isNotEmpty() }
                                        ?: scope.sessionId,
                                )
                            } else {
                                scope
                            }
                            loadGatewayLocalPathDataUrl(
                                machine = machine,
                                remotePath = remotePath,
                                scope = queryScope,
                                preferLegacyMediaEndpoint = isMediaPath,
                            )
                        }
                        isMediaPath || isFsDataUrlPath -> {
                            null
                        }
                        parsed.path.equals("/api/media/proxy", ignoreCase = true) && samePairedOrigin -> {
                            val targetUrl = parsed.getQueryParameter("url")?.trim()?.takeIf { it.isNotEmpty() }
                                ?: return null
                            val validatedTarget = validateProxyTargetUrl(targetUrl, machine) ?: return null
                            restClient.getGatewayMediaProxyDataUrl(machine, validatedTarget).dataUrl
                        }
                        else -> {
                            val validatedTarget = validateProxyTargetUrl(source, machine) ?: return null
                            restClient.getGatewayMediaProxyDataUrl(machine, validatedTarget).dataUrl
                        }
                    }
                }

                source.startsWith("file:", ignoreCase = true) -> {
                    val localPath = localPathFromFileUri(source) ?: return null
                    loadGatewayLocalPathDataUrl(
                        machine = machine,
                        remotePath = localPath,
                        scope = scope,
                        preferLegacyMediaEndpoint = false,
                    )
                }

                source.startsWith("//") || URI_SCHEME_PREFIX_REGEX.containsMatchIn(source) -> {
                    null
                }

                else -> {
                    loadGatewayLocalPathDataUrl(
                        machine = machine,
                        remotePath = source,
                        scope = scope,
                        preferLegacyMediaEndpoint = false,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun loadGatewayLocalPathDataUrl(
        machine: MachineEntity,
        remotePath: String,
        scope: GatewayMediaScope,
        preferLegacyMediaEndpoint: Boolean,
    ): String? {
        if (preferLegacyMediaEndpoint) {
            fetchViaLegacyMediaEndpoint(machine, remotePath)?.let { return it }
            return fetchViaFsDataUrlEndpoint(machine, remotePath, scope)
        }
        fetchViaFsDataUrlEndpoint(machine, remotePath, scope)?.let { return it }
        return fetchViaLegacyMediaEndpoint(machine, remotePath)
    }

    private suspend fun fetchViaFsDataUrlEndpoint(
        machine: MachineEntity,
        remotePath: String,
        scope: GatewayMediaScope,
    ): String? {
        val profile = scope.profile?.trim()?.takeIf { it.isNotEmpty() }
        val sessionId = scope.sessionId?.trim()?.takeIf { it.isNotEmpty() }

        var abortFurtherRetries = false
        suspend fun attempt(p: String?, s: String?): String? = try {
            restClient.getGatewayFsDataUrl(
                machine = machine,
                remotePath = remotePath,
                profile = p,
                sessionId = s,
            ).resolvedDataUrl().takeIf { it.isNotBlank() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (netEx: GatewayNetworkException) {
            val err = netEx.error
            if (err is GatewayNetworkError.SessionExpired ||
                (err is GatewayNetworkError.HttpStatus && err.statusCode == 401)
            ) {
                abortFurtherRetries = true
            }
            null
        } catch (_: Throwable) {
            null
        }

        attempt(profile, sessionId)?.let { return it }
        if (abortFurtherRetries) return null
        if (sessionId != null) {
            attempt(profile, null)?.let { return it }
            if (abortFurtherRetries) return null
        }
        if (profile != null && isAbsoluteGatewayPath(remotePath)) {
            attempt(null, null)?.let { return it }
        }
        return null
    }

    private suspend fun fetchViaLegacyMediaEndpoint(
        machine: MachineEntity,
        remotePath: String,
    ): String? = try {
        restClient.getGatewayMediaDataUrl(machine, remotePath).dataUrl.takeIf { it.isNotBlank() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        null
    }

    private fun HttpUrl.matchesOrigin(other: HttpUrl?): Boolean =
        other != null &&
            scheme.equals(other.scheme, ignoreCase = true) &&
            host.equals(other.host, ignoreCase = true) &&
            port == other.port

    private fun validateProxyTargetUrl(
        rawUrl: String,
        machine: MachineEntity,
    ): String? {
        val targetHttpUrl = rawUrl.toHttpUrlOrNull() ?: return null
        val pairedHttpUrl = machine.baseUrl.trim().toHttpUrlOrNull()
        val samePairedOrigin = targetHttpUrl.matchesOrigin(pairedHttpUrl)
        if (samePairedOrigin && (targetHttpUrl.isHttps || machine.allowPrivateCleartext)) {
            return targetHttpUrl.toString()
        }
        val sanitized = GenUiSafetyFilter.sanitizeHttpUrl(rawUrl, httpsOnly = true) ?: return null
        val sanitizedHttpUrl = sanitized.toHttpUrlOrNull() ?: return null
        if (!isPublicPreviewHost(sanitizedHttpUrl.host)) return null
        return sanitized
    }

    private suspend fun decodeImageDataUrl(dataUrl: String): DecodedGatewayMedia? = withContext(ioDispatcher) {
        val trimmed = dataUrl.trim()
        val (mime, bodyStart) = parseImageDataUrlHeader(trimmed) ?: return@withContext null
        val bodyLength = trimmed.length - bodyStart
        if (bodyLength <= 0 || bodyLength.toLong() > MAX_BASE64_CHARS) {
            return@withContext null
        }
        val ascii = ByteArray(bodyLength)
        for (i in 0 until bodyLength) {
            val ch = trimmed[bodyStart + i]
            val valid = ch in 'A'..'Z' ||
                ch in 'a'..'z' ||
                ch in '0'..'9' ||
                ch == '+' ||
                ch == '/' ||
                ch == '=' ||
                ch == '\r' ||
                ch == '\n'
            if (!valid) return@withContext null
            ascii[i] = ch.code.toByte()
        }
        val rawBytes = runCatching {
            Base64.decode(ascii, 0, bodyLength, Base64.DEFAULT)
        }.getOrNull()?.takeIf { it.isNotEmpty() && it.size <= MAX_DECODE_BYTES } ?: return@withContext null

        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
        val width = boundsOpts.outWidth
        val height = boundsOpts.outHeight
        if (width <= 0 || height <= 0) {
            return@withContext null
        }

        var sampleSize = 1
        while (max(width / sampleSize, height / sampleSize) > MAX_DECODE_DIMENSION_PX) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: return@withContext null
        val decodedMax = max(bitmap.width, bitmap.height)
        if (decodedMax > MAX_DECODE_DIMENSION_PX) {
            val ratio = MAX_DECODE_DIMENSION_PX.toFloat() / decodedMax.toFloat()
            val targetW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
            val targetH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            if (scaled !== bitmap) {
                bitmap.recycle()
            }
            bitmap = scaled
        }

        DecodedGatewayMedia(
            bitmap = bitmap.asImageBitmap(),
            rawBytes = rawBytes,
            mime = mime,
        )
    }

    companion object {
        private const val MAX_CACHE_KB = 24 * 1024
        private const val MAX_CACHEABLE_BYTES = 4 * 1024 * 1024
        private const val MAX_DECODE_BYTES = 25 * 1024 * 1024
        private const val MAX_BASE64_CHARS = (MAX_DECODE_BYTES.toLong() * 4L / 3L) + 16L
        private const val MAX_DECODE_DIMENSION_PX = 2048
        private val URI_SCHEME_PREFIX_REGEX = Regex("^[A-Za-z][A-Za-z0-9+.-]{1,}:")
        private val WINDOWS_DRIVE_URI_PATH_REGEX = Regex("^/[A-Za-z]:/.*")
        private val WINDOWS_DRIVE_PATH_REGEX = Regex("^[A-Za-z]:[/\\\\].*")

        internal fun isAbsoluteGatewayPath(path: String): Boolean {
            val trimmed = path.trim()
            return trimmed.startsWith("/") ||
                trimmed.startsWith("~/") ||
                trimmed == "~" ||
                WINDOWS_DRIVE_PATH_REGEX.matches(trimmed)
        }

        internal fun localPathFromFileUri(source: String): String? {
            val trimmed = source.trim()
            if (!trimmed.startsWith("file:", ignoreCase = true)) return null
            if (trimmed.contains("%2f", ignoreCase = true) ||
                trimmed.contains("%5c", ignoreCase = true)
            ) {
                return null
            }
            val parsed = runCatching { trimmed.toUri() }.getOrNull() ?: return null
            if (!parsed.scheme.equals("file", ignoreCase = true)) return null
            val authority = parsed.authority.orEmpty()
            if (authority.isNotEmpty() && !authority.equals("localhost", ignoreCase = true)) {
                return null
            }
            val decodedPath = parsed.path?.takeIf { it.isNotBlank() } ?: return null
            if (decodedPath.startsWith("//") || decodedPath.startsWith("\\\\")) return null
            return if (WINDOWS_DRIVE_URI_PATH_REGEX.matches(decodedPath)) {
                decodedPath.substring(1)
            } else {
                decodedPath
            }
        }

        internal fun parseImageDataUrlHeader(trimmed: String): Pair<String, Int>? {
            if (!trimmed.startsWith("data:", ignoreCase = true)) return null
            val commaIdx = trimmed.indexOf(',')
            if (commaIdx <= 5 || commaIdx > 256) return null
            val header = trimmed.substring(5, commaIdx)
            val markerIdx = header.lastIndexOf(";base64", ignoreCase = true)
            if (markerIdx <= 0 || markerIdx + 7 != header.length) return null
            val mimeAndParams = header.substring(0, markerIdx)
            val parts = mimeAndParams.split(';')
            if (parts.any { it.isEmpty() || it.any(Char::isWhitespace) }) return null
            val mime = parts[0].trim().lowercase(Locale.ROOT)
            if (!mime.startsWith("image/") || mime == "image/svg+xml") return null
            return mime to (commaIdx + 1)
        }
    }
}

internal fun saveImageToShareCache(
    context: Context,
    media: DecodedGatewayMedia,
    suggestedName: String,
): Uri? = runCatching {
    val dir = CameraCaptureStorage.sharedMediaDir(context)
    val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
    dir.listFiles()?.forEach { child ->
        if (child.isFile && child.lastModified() < cutoff) {
            runCatching { child.delete() }
        }
    }
    val ext = when (media.mime.lowercase(Locale.ROOT)) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        else -> "jpg"
    }
    val safeStem = suggestedName
        .substringBeforeLast('.')
        .replace(Regex("[^A-Za-z0-9._-]"), "_")
        .trim('_', '.')
        .take(48)
        .ifBlank { "hylo_media" }
    val outFile = File(dir, "${safeStem}_${System.currentTimeMillis()}.$ext")
    outFile.writeBytes(media.rawBytes)
    FileProvider.getUriForFile(context, CameraCaptureStorage.fileProviderAuthority(context), outFile)
}.getOrNull()

internal fun saveImageToDeviceGallery(
    context: Context,
    media: DecodedGatewayMedia,
    suggestedName: String,
): Boolean = runCatching {
    val ext = when (media.mime.lowercase(Locale.ROOT)) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        else -> "jpg"
    }
    val safeStem = suggestedName
        .substringBeforeLast('.')
        .replace(Regex("[^A-Za-z0-9._-]"), "_")
        .trim('_', '.')
        .take(48)
        .ifBlank { "hylo_media" }
    val displayName = "${safeStem}_${System.currentTimeMillis()}.$ext"
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
        put(MediaStore.Images.Media.MIME_TYPE, media.mime.ifBlank { "image/$ext" })
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Hylo")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
    try {
        resolver.openOutputStream(uri)?.use { stream ->
            stream.write(media.rawBytes)
        } ?: return@runCatching false
        val doneValues = ContentValues().apply {
            put(MediaStore.Images.Media.IS_PENDING, 0)
        }
        resolver.update(uri, doneValues, null, null)
        true
    } catch (err: Throwable) {
        runCatching { resolver.delete(uri, null, null) }
        throw err
    }
}.getOrDefault(false)

internal fun shareDecodedGatewayMedia(
    context: Context,
    media: DecodedGatewayMedia,
    title: String,
) {
    val shareUri = saveImageToShareCache(context, media, title) ?: return
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = media.mime
        putExtra(Intent.EXTRA_STREAM, shareUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(shareIntent, "Share image"))
    } catch (_: ActivityNotFoundException) {
        // Ignore when no share target handles image intents.
    }
}

@Immutable
internal data class LightboxGalleryEntry(
    val media: DecodedGatewayMedia,
    val title: String,
)

@Composable
internal fun ChatMediaLightboxDialog(
    media: DecodedGatewayMedia,
    title: String,
    onDismiss: () -> Unit,
) {
    ChatMediaGalleryLightboxDialog(
        entries = remember(media, title) { listOf(LightboxGalleryEntry(media = media, title = title)) },
        initialIndex = 0,
        onDismiss = onDismiss,
    )
}

@Composable
internal fun ChatMediaGalleryLightboxDialog(
    entries: List<LightboxGalleryEntry>,
    initialIndex: Int = 0,
    onDismiss: () -> Unit,
) {
    if (entries.isEmpty()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currentIndex by remember(entries, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, entries.lastIndex))
    }
    val activeEntry = entries[currentIndex.coerceIn(0, entries.lastIndex)]
    var scale by remember(currentIndex) { mutableFloatStateOf(1f) }
    var offset by remember(currentIndex) { mutableStateOf(Offset.Zero) }
    var savedRecently by remember(currentIndex) { mutableStateOf(false) }
    LaunchedEffect(savedRecently) {
        if (savedRecently) {
            delay(1_500L)
            savedRecently = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag(ChatTestTags.CHAT_MEDIA_LIGHTBOX),
        ) {
            // Minimal top bar with title, gallery counter, and close button — sits above the image frame.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (activeEntry.title.isNotBlank()) {
                    Text(
                        text = activeEntry.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                if (entries.size > 1) {
                    Text(
                        text = "${currentIndex + 1} / ${entries.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.78f),
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(ChatTestTags.CHAT_MEDIA_LIGHTBOX_CLOSE),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close lightbox",
                    )
                }
            }

            // Centered image canvas — unobstructed by action buttons, swipeable between images when unzoomed.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .galleryHorizontalSwipe(
                        enabled = { entries.size > 1 && scale <= 1.05f },
                        onStep = { step ->
                            currentIndex = (currentIndex + step).coerceIn(0, entries.lastIndex)
                        },
                    )
                    .pointerInput(currentIndex) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.05f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.2f
                                }
                            },
                        )
                    }
                    .pointerInput(currentIndex) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = nextScale
                            offset = if (nextScale <= 1.01f) {
                                Offset.Zero
                            } else {
                                offset + pan
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = activeEntry.media.bitmap,
                    contentDescription = activeEntry.title.ifBlank { "Full size image" },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            }

            HorizontalDivider(thickness = 1.dp, color = Color.White.copy(alpha = 0.14f))

            // Clean actions bar below the preview (Save + Share).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                IconButton(
                    onClick = {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                saveImageToDeviceGallery(context, activeEntry.media, activeEntry.title)
                            }
                            if (ok) {
                                savedRecently = true
                                Toast.makeText(context, "Saved to Pictures/Hylo", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(ChatTestTags.CHAT_MEDIA_LIGHTBOX_SAVE),
                ) {
                    Icon(
                        imageVector = if (savedRecently) Icons.Rounded.Check else Icons.Rounded.Download,
                        contentDescription = "Save image",
                    )
                }

                IconButton(
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                saveImageToShareCache(context, activeEntry.media, activeEntry.title)
                            }?.let { shareUri ->
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = activeEntry.media.mime
                                    putExtra(Intent.EXTRA_STREAM, shareUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                try {
                                    context.startActivity(Intent.createChooser(shareIntent, "Share image"))
                                } catch (_: ActivityNotFoundException) {
                                    // Ignore when no share target handles image intents.
                                }
                            }
                        }
                    },
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(ChatTestTags.CHAT_MEDIA_LIGHTBOX_SHARE),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share image",
                    )
                }
            }
        }
    }
}
