package app.pixelmark.hylo.coil

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.serviceLoaderEnabled
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import app.pixelmark.hylo.core.network.CleartextRequestPolicy
import app.pixelmark.hylo.core.network.withCleartextPolicy
import app.pixelmark.hylo.ui.chat.BoundedResponseBodyInterceptor
import app.pixelmark.hylo.ui.chat.PublicOnlyDns
import app.pixelmark.hylo.ui.chat.PublicOnlyPreviewNetworkInterceptor
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Builds Hylo's shared Coil 3 [ImageLoader] backed directly by Hylo's hardened,
 * cleartext-enforcing [OkHttpClient] (`D11`, `W2-D1`, `W2-D7`).
 *
 * - Never instantiates a bare [OkHttpClient]: paired-origin requests traverse
 *   `CleartextEnforcingInterceptor`, `CleartextEnforcingDns`, and
 *   `CleartextPeerVerificationInterceptor`, while all other origins are strictly
 *   isolated to public-IP HTTPS via [PublicOnlyDns] and [PublicOnlyPreviewNetworkInterceptor].
 * - Cleartext `http://` image requests matching the paired primary machine's origin inherit
 *   its explicit `allowPrivateCleartext` opt-in (`false` by default); cross-origin cleartext
 *   and private/loopback third-party URLs are always rejected.
 */
object HardenedCoilImageLoader {

    private fun HttpUrl.matchesOrigin(other: HttpUrl): Boolean =
        scheme.equals(other.scheme, ignoreCase = true) &&
            host.equals(other.host, ignoreCase = true) &&
            port == other.port

    fun createCallFactory(
        sharedOkHttpClient: OkHttpClient,
        allowPrivateCleartextProvider: () -> Boolean,
        pairedOriginProvider: () -> HttpUrl? = { null },
    ): Call.Factory {
        val publicOnlyClient = sharedOkHttpClient.newBuilder()
            .callTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .dns(PublicOnlyDns(baseDns = sharedOkHttpClient.dns))
            .addInterceptor { chain ->
                val req = chain.request()
                if (!req.isHttps) {
                    throw IOException("Blocked cleartext image request to non-paired origin: ${req.url.host}")
                }
                chain.proceed(req)
            }
            .addInterceptor(BoundedResponseBodyInterceptor())
            .addNetworkInterceptor(PublicOnlyPreviewNetworkInterceptor())
            .build()

        return Call.Factory { request: Request ->
            val pairedOrigin = pairedOriginProvider()
            val isPairedOrigin = pairedOrigin != null && request.url.matchesOrigin(pairedOrigin)
            if (isPairedOrigin) {
                val effectiveRequest = if (
                    !request.isHttps &&
                    request.tag(CleartextRequestPolicy::class.java) == null
                ) {
                    request.newBuilder()
                        .withCleartextPolicy(allowPrivateCleartext = allowPrivateCleartextProvider())
                        .build()
                } else {
                    request
                }
                sharedOkHttpClient.newCall(effectiveRequest)
            } else {
                publicOnlyClient.newCall(request)
            }
        }
    }

    fun build(
        context: PlatformContext,
        sharedOkHttpClientProvider: () -> OkHttpClient,
        allowPrivateCleartextProvider: () -> Boolean = { false },
        pairedOriginProvider: () -> HttpUrl? = { null },
    ): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(
                OkHttpNetworkFetcherFactory(
                    callFactory = {
                        createCallFactory(
                            sharedOkHttpClient = sharedOkHttpClientProvider(),
                            allowPrivateCleartextProvider = allowPrivateCleartextProvider,
                            pairedOriginProvider = pairedOriginProvider,
                        )
                    },
                ),
            )
        }
        // Only the fetcher above may load images: no service-loaded default fetcher (which would
        // build its own bare OkHttp client outside the cleartext enforcement) can take over.
        .serviceLoaderEnabled(enable = false)
        .build()
}
