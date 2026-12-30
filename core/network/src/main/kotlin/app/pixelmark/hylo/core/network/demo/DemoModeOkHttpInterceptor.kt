package app.pixelmark.hylo.core.network.demo

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer

/**
 * Layer-1 pre-DNS OkHttp application interceptor installed at index 0 of Hilt's shared [okhttp3.OkHttpClient].
 *
 * - Routes `demo.hylo.invalid` in-process to [DemoGatewayBackend].
 * - Routes `inbox.demo.hylo.invalid` in-process to [DemoInboxBackend].
 * - Fails closed (`DemoOfflineBlockedException`) for every other host whenever [demoModeState] is active,
 *   guaranteeing zero DNS lookups or socket connections.
 */
class DemoModeOkHttpInterceptor(
    private val demoModeState: DemoModeState,
    private val demoGatewayBackend: DemoGatewayBackend,
    private val demoInboxBackend: DemoInboxBackend,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val host = request.url.host

        if (host.equals(DemoModeConstants.DEMO_HOST, ignoreCase = true)) {
            val bodyUtf8 = readBodyUtf8(request.body)
            val (code, json) = demoGatewayBackend.handleHttpRequest(
                method = request.method,
                url = request.url,
                requestBodyUtf8 = bodyUtf8,
            )
            return buildJsonResponse(request = request, code = code, jsonBody = json)
        }

        if (host.equals(DemoModeConstants.DEMO_INBOX_HOST, ignoreCase = true)) {
            val bodyUtf8 = readBodyUtf8(request.body)
            val (code, json) = demoInboxBackend.handleHttpRequest(
                method = request.method,
                url = request.url,
                requestBodyUtf8 = bodyUtf8,
            )
            return buildJsonResponse(request = request, code = code, jsonBody = json)
        }

        if (demoModeState.isActive) {
            throw DemoOfflineBlockedException(
                "Blocked ${request.method} $host in offline demo mode.",
            )
        }

        return chain.proceed(request)
    }

    private fun readBodyUtf8(body: RequestBody?): String? {
        if (body == null) return null
        val buffer = Buffer()
        body.writeTo(buffer)
        return buffer.readUtf8()
    }

    private fun buildJsonResponse(
        request: okhttp3.Request,
        code: Int,
        jsonBody: String,
    ): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code in 200..299) "OK" else "Error")
        .header("Content-Type", "application/json; charset=utf-8")
        .body(jsonBody.toResponseBody(JSON_MEDIA_TYPE))
        .build()

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
