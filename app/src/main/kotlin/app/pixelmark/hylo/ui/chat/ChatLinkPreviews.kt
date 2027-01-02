package app.pixelmark.hylo.ui.chat

import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.serviceLoaderEnabled
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.Code
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image as CmImage
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.Node
import org.commonmark.node.Text as CmText
import org.commonmark.parser.Parser
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import app.pixelmark.hylo.core.network.demo.DemoModeState
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Immutable
data class LinkPreviewMetadata(
    val url: String,
    val domain: String,
    val title: String,
    val description: String = "",
    val imageUrl: String? = null,
    val siteName: String? = null,
)

interface ChatLinkPreviewFetcher {
    suspend fun fetchPreview(url: String): LinkPreviewMetadata?
}

private object NoOpChatLinkPreviewFetcher : ChatLinkPreviewFetcher {
    override suspend fun fetchPreview(url: String): LinkPreviewMetadata? = null
}

val LocalChatLinkPreviewFetcher: ProvidableCompositionLocal<ChatLinkPreviewFetcher> =
    staticCompositionLocalOf { NoOpChatLinkPreviewFetcher }

val LocalLinkPreviewImageLoader: ProvidableCompositionLocal<ImageLoader?> =
    staticCompositionLocalOf { null }

internal val BARE_URL_REGEX = Regex("""https?://[^\s<>\[\]"`]+""", RegexOption.IGNORE_CASE)
private val TRAILING_PUNCTUATION = setOf('.', ',', ';', ':', '!', '?', '\'', '"', '*', '~')
private val INLINE_HTML_ANCHOR_HREF_REGEX = Regex(
    """(?is)<a\b[^>]*\bhref\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""",
)
private val linkPreviewMarkdownParser: Parser by lazy {
    Parser.builder()
        .extensions(
            listOf(
                TablesExtension.create(),
                StrikethroughExtension.create(),
            ),
        )
        .build()
}
internal var onLinkPreviewMarkdownParse: (() -> Unit)? = null

private const val DEFAULT_MAX_PREVIEW_URLS = 3
private const val MAX_EXTRACTED_URLS_CACHE_ENTRIES = 256
private const val HASH_CHUNK_CHARS = 256

internal fun hasPotentialPreviewableUrl(text: String): Boolean =
    text.contains("https://", ignoreCase = true)

internal class ExtractedUrlsCacheKey(
    val length: Int,
    val maxUrls: Int,
    private val sha256: ByteArray,
) {
    private val cachedHashCode: Int = (length * 31 + maxUrls) * 31 + sha256.contentHashCode()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ExtractedUrlsCacheKey) return false
        return length == other.length &&
            maxUrls == other.maxUrls &&
            sha256.contentEquals(other.sha256)
    }

    override fun hashCode(): Int = cachedHashCode
}

internal class ExtractedUrlsLruCache(
    private val maxEntries: Int = MAX_EXTRACTED_URLS_CACHE_ENTRIES,
) {
    private val lock = Any()
    private val entries = object : LinkedHashMap<ExtractedUrlsCacheKey, List<String>>(64, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<ExtractedUrlsCacheKey, List<String>>?,
        ): Boolean = size > maxEntries
    }

    fun keyFor(
        text: String,
        maxUrls: Int = DEFAULT_MAX_PREVIEW_URLS,
    ): ExtractedUrlsCacheKey {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(HASH_CHUNK_CHARS * 2)
        var index = 0
        val length = text.length
        while (index < length) {
            val count = minOf(HASH_CHUNK_CHARS, length - index)
            var out = 0
            for (i in 0 until count) {
                val code = text[index + i].code
                buffer[out++] = (code ushr 8).toByte()
                buffer[out++] = code.toByte()
            }
            digest.update(buffer, 0, out)
            index += count
        }
        return ExtractedUrlsCacheKey(
            length = length,
            maxUrls = maxUrls,
            sha256 = digest.digest(),
        )
    }

    fun get(key: ExtractedUrlsCacheKey): List<String>? = synchronized(lock) {
        entries[key]
    }

    fun put(
        key: ExtractedUrlsCacheKey,
        urls: List<String>,
    ) {
        synchronized(lock) {
            entries[key] = urls
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
        }
    }

    fun size(): Int = synchronized(lock) {
        entries.size
    }
}

internal val extractedUrlsCache = ExtractedUrlsLruCache()
private val TITLE_TAG_REGEX = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
private val META_TAG_REGEX = Regex("""<meta\b([^>]*)/?>""", RegexOption.IGNORE_CASE)
private val ATTR_REGEX = Regex(
    """([A-Za-z_:][A-Za-z0-9_.:-]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""",
)

/**
 * Extracts up to [maxUrls] unique, public `https://` URLs from Markdown prose (ignoring code blocks
 * and inline code spans, and rejecting cleartext `http://` or private/loopback/local hosts).
 */
fun extractPreviewableUrls(
    text: String,
    maxUrls: Int = DEFAULT_MAX_PREVIEW_URLS,
): List<String> {
    if (text.isBlank() || maxUrls <= 0) return emptyList()
    if (!hasPotentialPreviewableUrl(text)) return emptyList()
    onLinkPreviewMarkdownParse?.invoke()
    val doc = linkPreviewMarkdownParser.parse(text)
    val candidates = mutableListOf<String>()

    fun walk(node: Node) {
        when (node) {
            is FencedCodeBlock, is IndentedCodeBlock, is Code, is CmImage -> return
            is Link -> {
                val dest = node.destination?.trim().orEmpty()
                if (dest.isNotEmpty()) {
                    candidates += trimUrlTrailingPunctuation(dest)
                }
                return
            }
            is CmText -> {
                val literal = node.literal.orEmpty()
                for (match in BARE_URL_REGEX.findAll(literal)) {
                    val leadingChar = literal.getOrNull(match.range.first - 1)
                    candidates += trimUrlTrailingPunctuation(match.value, leadingChar = leadingChar)
                }
                return
            }
            is HtmlInline -> {
                val literal = node.literal.orEmpty()
                INLINE_HTML_ANCHOR_HREF_REGEX.find(literal)?.let { match ->
                    val href = match.groupValues[1].ifEmpty {
                        match.groupValues[2].ifEmpty { match.groupValues[3] }
                    }
                    if (href.isNotBlank()) {
                        candidates += trimUrlTrailingPunctuation(href)
                    }
                }
                return
            }
        }
        var child = node.firstChild
        while (child != null) {
            walk(child)
            child = child.next
        }
    }

    walk(doc)

    val seen = LinkedHashSet<String>()
    for (cleaned in candidates) {
        val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(cleaned) ?: continue
        val parsed = safeUrl.toHttpUrlOrNull() ?: continue
        if (!parsed.isHttps) continue
        if (!isPublicPreviewHost(parsed.host)) continue
        seen += parsed.toString()
        if (seen.size >= maxUrls) break
    }
    return seen.toList()
}

internal fun isPublicPreviewAddress(
    addr: InetAddress,
    allowLoopbackForTests: Boolean = false,
): Boolean {
    if (allowLoopbackForTests && addr.isLoopbackAddress) {
        return true
    }
    if (addr.isAnyLocalAddress ||
        addr.isLoopbackAddress ||
        addr.isLinkLocalAddress ||
        addr.isSiteLocalAddress ||
        addr.isMulticastAddress
    ) {
        return false
    }
    val bytes = addr.address
    if (bytes.size == 4) {
        return isPublicIpv4(
            b0 = bytes[0].toInt() and 0xFF,
            b1 = bytes[1].toInt() and 0xFF,
            b2 = bytes[2].toInt() and 0xFF,
            b3 = bytes[3].toInt() and 0xFF,
        )
    } else if (bytes.size == 16) {
        // IPv4-mapped IPv6 ::ffff:0:0/96
        val isIpv4Mapped = (0..9).all { bytes[it] == 0.toByte() } &&
            bytes[10] == 0xFF.toByte() &&
            bytes[11] == 0xFF.toByte()
        if (isIpv4Mapped) {
            val b0 = bytes[12].toInt() and 0xFF
            val b1 = bytes[13].toInt() and 0xFF
            val b2 = bytes[14].toInt() and 0xFF
            val b3 = bytes[15].toInt() and 0xFF
            if (allowLoopbackForTests && b0 == 127) {
                return true
            }
            return isPublicIpv4(b0, b1, b2, b3)
        }
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        val b4 = bytes[4].toInt() and 0xFF
        val b5 = bytes[5].toInt() and 0xFF
        // Global Unicast (2000::/3) allowlist — blocks NAT64 (64:ff9b::/96, 64:ff9b:1::/48),
        // SIIT (::ffff:0:0:0/96), ULA (fc00::/7), link-local (fe80::/10), discard (100::/64), etc.
        if ((b0 and 0xE0) != 0x20) return false
        // Reject Teredo (2001:0000::/32)
        if (b0 == 0x20 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) return false
        // Reject IPv6 Benchmarking (2001:0002::/48)
        if (b0 == 0x20 && b1 == 0x01 && b2 == 0x00 && b3 == 0x02 && b4 == 0x00 && b5 == 0x00) return false
        // Reject Documentation (2001:db8::/32)
        if (b0 == 0x20 && b1 == 0x01 && b2 == 0x0D && b3 == 0xB8) return false
        // Reject 6to4 (2002::/16)
        if (b0 == 0x20 && b1 == 0x02) return false
        return true
    }
    return false
}

private fun isPublicIpv4(b0: Int, b1: Int, b2: Int, @Suppress("UNUSED_PARAMETER") b3: Int): Boolean {
    if (b0 == 0) return false // 0.0.0.0/8
    if (b0 == 10) return false // 10.0.0.0/8
    if (b0 == 100 && b1 in 64..127) return false // 100.64.0.0/10
    if (b0 == 127) return false // 127.0.0.0/8
    if (b0 == 169 && b1 == 254) return false // 169.254.0.0/16
    if (b0 == 172 && b1 in 16..31) return false // 172.16.0.0/12
    if (b0 == 192 && b1 == 0 && b2 == 0) return false // 192.0.0.0/24
    if (b0 == 192 && b1 == 0 && b2 == 2) return false // 192.0.2.0/24 (TEST-NET-1)
    if (b0 == 192 && b1 == 168) return false // 192.168.0.0/16
    if (b0 == 198 && b1 in 18..19) return false // 198.18.0.0/15 (Benchmarking / TUN proxies)
    if (b0 == 198 && b1 == 51 && b2 == 100) return false // 198.51.100.0/24 (TEST-NET-2)
    if (b0 == 203 && b1 == 0 && b2 == 113) return false // 203.0.113.0/24 (TEST-NET-3)
    if (b0 >= 224) return false // Multicast / Reserved
    return true
}

internal fun isPublicPreviewHost(
    host: String,
    allowLoopbackForTests: Boolean = false,
): Boolean {
    val normalized = host.trim().trimStart('[').trimEnd(']').lowercase(Locale.US)
    if (normalized.isEmpty()) return false
    if (normalized == "localhost" || normalized == "ip6-localhost" || normalized == "0.0.0.0") {
        return allowLoopbackForTests && normalized == "localhost"
    }
    if (normalized.endsWith(".local") || normalized.endsWith(".internal") || normalized.endsWith(".localhost")) {
        return false
    }
    if (normalized.any { it !in 'a'..'z' && it !in '0'..'9' && it != '.' && it != '-' && it != ':' }) {
        return false
    }
    if (allowLoopbackForTests && (normalized == "127.0.0.1" || normalized == "::1")) {
        return true
    }

    // Check IPv4 literals or IPv6 literals directly without triggering DNS lookups on hostnames.
    val looksLikeIp = normalized.all { it in '0'..'9' || it == '.' } || ':' in normalized
    if (looksLikeIp) {
        val addr = runCatching { InetAddress.getByName(normalized) }.getOrNull() ?: return false
        return isPublicPreviewAddress(addr, allowLoopbackForTests = allowLoopbackForTests)
    }
    return true
}

internal class PublicOnlyDns(
    private val baseDns: Dns = Dns.SYSTEM,
    private val allowLoopbackForTests: Boolean = false,
) : Dns {
    @Throws(UnknownHostException::class)
    override fun lookup(hostname: String): List<InetAddress> {
        if (!isPublicPreviewHost(hostname, allowLoopbackForTests = allowLoopbackForTests)) {
            throw UnknownHostException("Blocked non-public preview host: $hostname")
        }
        val resolved = baseDns.lookup(hostname)
        if (resolved.isEmpty() || resolved.any { !isPublicPreviewAddress(it, allowLoopbackForTests = allowLoopbackForTests) }) {
            throw UnknownHostException("Blocked non-public resolved address for preview host: $hostname")
        }
        return resolved
    }
}

internal class PublicOnlyPreviewNetworkInterceptor(
    private val allowLoopbackForTests: Boolean = false,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!allowLoopbackForTests && !request.isHttps) {
            throw IOException("Link preview requests require HTTPS")
        }
        val peerAddress = chain.connection()?.socket()?.inetAddress
            ?: chain.connection()?.route()?.socketAddress?.address
        if (peerAddress == null || !isPublicPreviewAddress(peerAddress, allowLoopbackForTests = allowLoopbackForTests)) {
            throw IOException("Link preview peer address is not public")
        }
        return chain.proceed(request)
    }
}

internal const val MAX_PREVIEW_RESPONSE_BYTES: Long = 15L * 1024L * 1024L

internal class BoundedResponseBodyInterceptor(
    private val maxBytes: Long = MAX_PREVIEW_RESPONSE_BYTES,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val body = response.body ?: return response
        val contentLength = body.contentLength()
        if (contentLength > maxBytes) {
            body.close()
            throw IOException("Preview response exceeded $maxBytes byte limit ($contentLength bytes)")
        }
        val cappedSource = object : ForwardingSource(body.source()) {
            private var totalRead = 0L

            override fun read(sink: Buffer, byteCount: Long): Long {
                val bytesRead = super.read(sink, byteCount)
                if (bytesRead > 0L) {
                    totalRead += bytesRead
                    if (totalRead > maxBytes) {
                        throw IOException("Preview response stream exceeded $maxBytes byte limit")
                    }
                }
                return bytesRead
            }
        }.buffer()
        val cappedBody = cappedSource.asResponseBody(body.contentType(), contentLength)
        return response.newBuilder().body(cappedBody).build()
    }
}

/**
 * Parses OpenGraph / Twitter / standard `<meta>` and `<title>` tags from HTML into [LinkPreviewMetadata].
 */
fun parseLinkPreviewHtml(
    url: String,
    html: String,
    allowLoopbackImagesForTests: Boolean = false,
): LinkPreviewMetadata {
    val parsedUrl = url.toHttpUrlOrNull()
    val domain = parsedUrl?.host?.removePrefix("www.").orEmpty().ifBlank { url }
    val defaultTitle = buildDefaultUrlTitle(url, domain)

    if (html.isBlank()) {
        return LinkPreviewMetadata(
            url = url,
            domain = domain,
            title = defaultTitle,
        )
    }

    val metaValues = LinkedHashMap<String, String>()
    for (match in META_TAG_REGEX.findAll(html)) {
        val attrsText = match.groupValues[1]
        var key: String? = null
        var content: String? = null
        for (attr in ATTR_REGEX.findAll(attrsText)) {
            val attrName = attr.groupValues[1].lowercase(Locale.US)
            val attrVal = attr.groupValues[2].ifEmpty {
                attr.groupValues[3].ifEmpty { attr.groupValues[4] }
            }
            when (attrName) {
                "property", "name", "itemprop" -> key = attrVal.trim().lowercase(Locale.US)
                "content" -> content = attrVal
            }
        }
        if (!key.isNullOrBlank() && !content.isNullOrBlank()) {
            metaValues.putIfAbsent(key, decodeHtmlEntities(content).replace(Regex("""\s+"""), " ").trim())
        }
    }

    val titleTag = TITLE_TAG_REGEX.find(html)?.groupValues?.getOrNull(1)
        ?.let(::decodeHtmlEntities)
        ?.replace(Regex("""\s+"""), " ")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

    val resolvedTitle = listOfNotNull(
        metaValues["og:title"],
        metaValues["twitter:title"],
        titleTag,
    ).firstOrNull { it.isNotBlank() }?.take(160) ?: defaultTitle

    val resolvedDescription = listOfNotNull(
        metaValues["og:description"],
        metaValues["twitter:description"],
        metaValues["description"],
    ).firstOrNull { it.isNotBlank() }?.take(260).orEmpty()

    val resolvedSiteName = metaValues["og:site_name"]?.takeIf { it.isNotBlank() }?.take(64)

    val rawImage = listOfNotNull(
        metaValues["og:image:secure_url"],
        metaValues["og:image"],
        metaValues["twitter:image"],
        metaValues["twitter:image:src"],
    ).firstOrNull { it.isNotBlank() }

    val resolvedImageUrl = rawImage?.let { candidate ->
        val resolved = parsedUrl?.resolve(candidate)?.toString() ?: candidate
        val imgHttpUrl = resolved.toHttpUrlOrNull()
        val schemeOk = if (allowLoopbackImagesForTests) {
            resolved.startsWith("https://", ignoreCase = true) || resolved.startsWith("http://", ignoreCase = true)
        } else {
            imgHttpUrl?.isHttps == true
        }
        if (imgHttpUrl != null && schemeOk && isPublicPreviewHost(imgHttpUrl.host, allowLoopbackImagesForTests)) {
            imgHttpUrl.toString()
        } else {
            null
        }
    }

    return LinkPreviewMetadata(
        url = url,
        domain = domain,
        title = resolvedTitle,
        description = resolvedDescription,
        imageUrl = resolvedImageUrl,
        siteName = resolvedSiteName,
    )
}

@Singleton
class ChatLinkPreviewRepository internal constructor(
    okHttpClient: OkHttpClient,
    private val allowLoopbackForTests: Boolean = false,
    private val appContext: Context? = null,
    baseDns: Dns = okHttpClient.dns,
    private val demoModeState: DemoModeState? = null,
) : ChatLinkPreviewFetcher {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient,
        demoModeState: DemoModeState,
    ) : this(
        okHttpClient = okHttpClient,
        allowLoopbackForTests = false,
        appContext = context,
        baseDns = okHttpClient.dns,
        demoModeState = demoModeState,
    )

    // Derived directly from Hylo's hardened shared OkHttpClient (`D11`) — never instantiated bare.
    internal val previewClient: OkHttpClient = okHttpClient.newBuilder()
        .callTimeout(15, TimeUnit.SECONDS)
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .dns(PublicOnlyDns(baseDns = baseDns, allowLoopbackForTests = allowLoopbackForTests))
        .addInterceptor(BoundedResponseBodyInterceptor())
        .addNetworkInterceptor(PublicOnlyPreviewNetworkInterceptor(allowLoopbackForTests = allowLoopbackForTests))
        .build()

    val previewImageLoader: ImageLoader? by lazy {
        appContext?.let { ctx ->
            ImageLoader.Builder(ctx)
                .components {
                    add(
                        OkHttpNetworkFetcherFactory(
                            callFactory = { previewClient },
                        ),
                    )
                }
                .serviceLoaderEnabled(enable = false)
                .build()
        }
    }

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, LinkPreviewMetadata>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LinkPreviewMetadata>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<LinkPreviewMetadata?>>()

    override suspend fun fetchPreview(url: String): LinkPreviewMetadata? {
        if (demoModeState?.isActive == true) return null
        val httpUrl = url.toHttpUrlOrNull() ?: return null
        if (!allowLoopbackForTests && !httpUrl.isHttps) return null
        if (!isPublicPreviewHost(httpUrl.host, allowLoopbackForTests = allowLoopbackForTests)) return null
        val canonicalUrl = httpUrl.toString()

        synchronized(cacheLock) {
            cache[canonicalUrl]?.let { return it }
        }

        val fresh = CompletableDeferred<LinkPreviewMetadata?>()
        val existing = inFlight.putIfAbsent(canonicalUrl, fresh)
        if (existing != null) {
            return existing.await()
        }

        return try {
            val fetched = withContext(Dispatchers.IO) {
                fetchAndParse(canonicalUrl)
            } ?: buildFallbackMetadata(canonicalUrl)
            synchronized(cacheLock) {
                cache[canonicalUrl] = fetched
            }
            fresh.complete(fetched)
            fetched
        } catch (cancelled: CancellationException) {
            fresh.complete(null)
            throw cancelled
        } catch (_: Throwable) {
            val fallback = buildFallbackMetadata(canonicalUrl)
            synchronized(cacheLock) {
                cache[canonicalUrl] = fallback
            }
            fresh.complete(fallback)
            fallback
        } finally {
            inFlight.remove(canonicalUrl, fresh)
        }
    }

    private fun fetchAndParse(url: String): LinkPreviewMetadata? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.1")
            .header("User-Agent", "HyloAndroid/1.0 LinkPreview")
            .get()
            .build()

        previewClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val finalUrl = response.request.url
            if (!allowLoopbackForTests && !finalUrl.isHttps) return null
            if (!isPublicPreviewHost(finalUrl.host, allowLoopbackForTests = allowLoopbackForTests)) return null

            val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
            if (contentType.isNotBlank() && "html" !in contentType && "xhtml" !in contentType) {
                return null
            }

            val body = response.body ?: return null
            val bytes = readBoundedBytes(body.byteStream(), MAX_HTML_BYTES)
            val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            val html = bytes.toString(charset)
            return parseLinkPreviewHtml(
                url = url,
                html = html,
                allowLoopbackImagesForTests = allowLoopbackForTests,
            )
        }
    }

    companion object {
        private const val MAX_CACHE_ENTRIES = 128
        private const val MAX_HTML_BYTES = 65_536
    }
}

@Composable
fun ChatLinkPreviewStrip(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onOpenUrl: ((String) -> Unit)? = null,
) {
    if (!enabled || text.isBlank()) return
    val hasPotentialUrl = remember(text) { hasPotentialPreviewableUrl(text) }
    if (!hasPotentialUrl) return

    val cacheKey = remember(text) { extractedUrlsCache.keyFor(text) }
    val cachedUrls = remember(cacheKey) { extractedUrlsCache.get(cacheKey) }
    val urls = cachedUrls ?: produceState<List<String>>(
        initialValue = emptyList(),
        key1 = cacheKey,
    ) {
        value = withContext(Dispatchers.Default) {
            extractedUrlsCache.get(cacheKey) ?: extractPreviewableUrls(text).also { extracted ->
                extractedUrlsCache.put(cacheKey, extracted)
            }
        }
    }.value
    if (urls.isEmpty()) return

    val context = LocalContext.current
    val fetcher = LocalChatLinkPreviewFetcher.current
    val localOpener = LocalHyloUrlOpener.current
    val resolvedOpener = remember(onOpenUrl, localOpener, context) {
        { rawUrl: String ->
            GenUiSafetyFilter.sanitizeHttpUrl(rawUrl)?.let { safeUrl ->
                val delegate = onOpenUrl ?: localOpener
                if (delegate != null) {
                    delegate(safeUrl)
                } else {
                    openSafeHyloUrl(context = context, rawUrl = safeUrl, openInApp = true)
                }
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        urls.forEachIndexed { index, url ->
            val fallback = remember(url) { buildFallbackMetadata(url) }
            var metadata by remember(url) { mutableStateOf(fallback) }

            LaunchedEffect(url, fetcher) {
                fetcher.fetchPreview(url)?.let { loaded ->
                    metadata = loaded
                }
            }

            LinkPreviewCard(
                metadata = metadata,
                onClick = { resolvedOpener(metadata.url) },
                modifier = Modifier.testTag("${ChatTestTags.CHAT_LINK_PREVIEW_PREFIX}$index"),
            )
        }
    }
}

@Composable
private fun LinkPreviewCard(
    metadata: LinkPreviewMetadata,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = HyloShapeTokens.Medium,
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .animateContentSize(animationSpec = HyloMotion.effectsDefault())
            .clip(HyloShapeTokens.Medium)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val previewImageLoader = LocalLinkPreviewImageLoader.current
                ?: (LocalChatLinkPreviewFetcher.current as? ChatLinkPreviewRepository)?.previewImageLoader
            if (!metadata.imageUrl.isNullOrBlank() && previewImageLoader != null) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(HyloShapeTokens.Small)
                        .background(colorScheme.surfaceContainer),
                ) {
                    AsyncImage(
                        model = metadata.imageUrl,
                        contentDescription = metadata.title,
                        imageLoader = previewImageLoader,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = metadata.siteName?.takeIf { it.isNotBlank() } ?: metadata.domain,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = metadata.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (metadata.description.isNotBlank()) {
                    Text(
                        text = metadata.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = stringResource(R.string.chat_open_link_cd),
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private fun buildFallbackMetadata(url: String): LinkPreviewMetadata {
    val parsed = url.toHttpUrlOrNull()
    val domain = parsed?.host?.removePrefix("www.").orEmpty().ifBlank { url }
    return LinkPreviewMetadata(
        url = url,
        domain = domain,
        title = buildDefaultUrlTitle(url, domain),
    )
}

private fun buildDefaultUrlTitle(url: String, domain: String): String {
    val parsed = url.toHttpUrlOrNull() ?: return domain
    val path = parsed.encodedPath.trimEnd('/')
    return if (path.isBlank()) domain else "$domain$path"
}

internal fun trimUrlTrailingPunctuation(
    raw: String,
    leadingChar: Char? = null,
): String {
    var trimmed = raw.trim()
    while (trimmed.isNotEmpty()) {
        val last = trimmed.last()
        val drop = when {
            last in TRAILING_PUNCTUATION -> true
            last == ')' -> trimmed.count { it == ')' } > trimmed.count { it == '(' }
            last == ']' -> trimmed.count { it == ']' } > trimmed.count { it == '[' }
            last == '}' -> trimmed.count { it == '}' } > trimmed.count { it == '{' }
            last == '_' -> trimmed.endsWith("__") || leadingChar == '_'
            else -> false
        }
        if (!drop) break
        trimmed = trimmed.dropLast(1)
    }
    return trimmed
}

private fun readBoundedBytes(stream: java.io.InputStream, maxBytes: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(4096)
    var total = 0
    while (total < maxBytes) {
        val toRead = minOf(buf.size, maxBytes - total)
        val n = stream.read(buf, 0, toRead)
        if (n <= 0) break
        out.write(buf, 0, n)
        total += n
    }
    return out.toByteArray()
}

private fun decodeHtmlEntities(raw: String): String {
    if ('&' !in raw) return raw
    return raw
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")
        .replace(Regex("""&#x([0-9a-fA-F]+);""")) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
        }
        .replace(Regex("""&#(\d+);""")) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
        }
}
