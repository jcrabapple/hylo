package app.pixelmark.hylo.core.network

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress

class HermesGatewayWave6RestTest {

    private lateinit var server: MockWebServer
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var machine: MachineEntity

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        credentialVault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator()
        val okHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val refreshCoordinator = TokenRefreshCoordinator(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
        )
        restClient = HermesGatewayRestClient(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
            tokenRefreshCoordinator = refreshCoordinator,
        )
        machine = MachineEntity(
            machineId = "machine-w6",
            displayName = "Hylo Lab",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = true,
            activeProfileName = "coder",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        runBlocking {
            credentialVault.saveNativeTokens(
                machineId = machine.machineId,
                accessToken = "at_w6_1",
                refreshToken = "rt_w6_1",
                provider = "nous",
            )
        }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun searchBulkDeleteEmptyCountUploadAndMedia_hitCanonicalPathsWithBearerAuth() = runTest {
        val capturedPaths = mutableListOf<String>()
        val capturedAuths = mutableListOf<String?>()
        var uploadBodyText = ""

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                capturedPaths += "${request.method} $path"
                capturedAuths += request.getHeader("Authorization")
                return when {
                    path.startsWith("/api/sessions/search") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"results":[{"id":"s-1","session_id":"s-1","snippet":"hello world"}]}""")
                    path == "/api/sessions/bulk-delete" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ok":true,"deleted":2,"skipped_active":[]}""")
                    path.startsWith("/api/sessions/empty/count") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"count":3}""")
                    path.startsWith("/api/sessions/empty") && request.method == "DELETE" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ok":true,"deleted":3}""")
                    path.startsWith("/api/chat/file-upload") -> {
                        uploadBodyText = request.body.readUtf8()
                        MockResponse()
                            .setResponseCode(200)
                            .setBody("""{"ok":true,"path":"/home/u/.hermes/uploads/notes.pdf","size":11}""")
                    }
                    path.startsWith("/api/media?") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"data_url":"data:image/png;base64,QUJD"}""")
                    path.startsWith("/api/fs/read-data-url?") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"dataUrl":"data:image/png;base64,QUJD"}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val search = restClient.searchSessions(machine, query = "hello", limit = 25, profile = "coder")
        assertEquals(1, search.results.size)
        assertEquals("hello world", search.results.first().snippet)

        val bulk = restClient.bulkDeleteSessions(machine, ids = listOf("s-1", "s-2"), profile = "coder")
        assertEquals(2, bulk.deleted)

        val count = restClient.countEmptySessions(machine, profile = "coder")
        assertEquals(3, count.count)

        val emptyDeleted = restClient.deleteEmptySessions(machine, profile = "coder")
        assertEquals(3, emptyDeleted.deleted)

        val uploaded = restClient.uploadChatFile(
            machine = machine,
            fileName = "notes.pdf",
            bytes = "hello-pdf!!".toByteArray(),
            mimeType = "application/pdf",
            profile = "coder",
        )
        assertTrue(uploaded.ok)
        assertTrue(uploadBodyText.contains("filename=\"notes.pdf\""))
        assertTrue(uploadBodyText.contains("hello-pdf!!"))

        val media = restClient.getGatewayMediaDataUrl(machine, "/home/u/.hermes/images/out.png")
        assertEquals("data:image/png;base64,QUJD", media.dataUrl)

        val fsMedia = restClient.getGatewayFsDataUrl(
            machine = machine,
            remotePath = "/home/u/projects/logo.png",
            profile = "designer",
            sessionId = "sess-42",
        )
        assertEquals("data:image/png;base64,QUJD", fsMedia.resolvedDataUrl())

        assertTrue(capturedPaths.any { it.contains("GET /api/sessions/search?q=hello&limit=25&profile=coder") })
        assertTrue(capturedPaths.any { it == "POST /api/sessions/bulk-delete" })
        assertTrue(capturedPaths.any { it == "GET /api/sessions/empty/count?profile=coder" })
        assertTrue(capturedPaths.any { it == "DELETE /api/sessions/empty?profile=coder" })
        assertTrue(capturedPaths.any { it == "POST /api/chat/file-upload?profile=coder" })
        assertTrue(capturedPaths.any { it.startsWith("GET /api/media?path=") })
        assertTrue(
            capturedPaths.any {
                it.startsWith("GET /api/fs/read-data-url?path=") &&
                    it.contains("profile=designer") &&
                    it.contains("session_id=sess-42")
            },
        )
        assertTrue(capturedAuths.all { it == "Bearer at_w6_1" })
    }

    @Test
    fun uploadChatFile_rejectsPayloadAbove16MiBCapBeforeNetwork() = runTest {
        val oversized = ByteArray(HermesGatewayRestClient.MAX_CHAT_FILE_UPLOAD_BYTES.toInt() + 1)
        try {
            restClient.uploadChatFile(machine, "huge.bin", oversized)
            fail("Expected GatewayNetworkException for >16 MiB upload")
        } catch (ex: GatewayNetworkException) {
            val status = ex.error as GatewayNetworkError.HttpStatus
            assertEquals(413, status.statusCode)
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun searchSessions_shortCircuitsBlankQuery_andUploadManagedFileCaps50MiB() = runTest {
        val emptySearch = restClient.searchSessions(machine, query = "   ")
        assertTrue(emptySearch.results.isEmpty())
        assertEquals(0, server.requestCount)

        val oversized = ByteArray(HermesGatewayRestClient.MAX_MANAGED_FILE_UPLOAD_BYTES.toInt() + 1)
        try {
            restClient.uploadManagedFileStream(
                machine = machine,
                remotePath = "/workspace/huge.bin",
                fileName = "huge.bin",
                bytes = oversized,
            )
            fail("Expected GatewayNetworkException for >50 MiB managed upload")
        } catch (ex: GatewayNetworkException) {
            val status = ex.error as GatewayNetworkError.HttpStatus
            assertEquals(413, status.statusCode)
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun downloadGatewayFsFileAndManagedFile_streamBytesWithAuthAndRefuseRedirects() = runTest {
        val xlsxBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x06, 0x00)
        val capturedPaths = mutableListOf<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                capturedPaths += "${request.method} $path"
                if (request.getHeader("Authorization") != "Bearer at_w6_1") {
                    return MockResponse().setResponseCode(401)
                }
                return when {
                    path.startsWith("/api/fs/download?") && path.contains("redirect.xlsx") ->
                        MockResponse()
                            .setResponseCode(302)
                            .setHeader("Location", "https://evil.example/payload.xlsx")
                    path.startsWith("/api/fs/download?") ->
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader(
                                "Content-Type",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            )
                            .setHeader(
                                "Content-Disposition",
                                """attachment; filename="east_coast_weekend_getaways.xlsx"""",
                            )
                            .setBody(okio.Buffer().write(xlsxBytes))
                    path.startsWith("/api/files/download?") ->
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/pdf")
                            .setBody(okio.Buffer().write("%PDF-1.4".toByteArray()))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val fsDownload = restClient.downloadGatewayFsFile(
            machine = machine,
            remotePath = "~/.hermes/cache/scratch/east_coast_weekend_getaways.xlsx",
            profile = "default",
            sessionId = "sess-9",
        )
        assertTrue(xlsxBytes.contentEquals(fsDownload.bytes))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            fsDownload.contentType,
        )
        assertEquals(
            """attachment; filename="east_coast_weekend_getaways.xlsx"""",
            fsDownload.contentDisposition,
        )
        assertTrue(
            capturedPaths.any {
                it.startsWith("GET /api/fs/download?path=") &&
                    it.contains("profile=default") &&
                    it.contains("session_id=sess-9")
            },
        )

        val managedDownload = restClient.downloadGatewayManagedFile(
            machine = machine,
            remotePath = "/workspace/report.pdf",
        )
        assertEquals("%PDF-1.4", managedDownload.bytes.decodeToString())
        assertEquals("application/pdf", managedDownload.contentType)

        try {
            restClient.downloadGatewayFsFile(machine = machine, remotePath = "/tmp/redirect.xlsx")
            fail("Expected RedirectRefused for 302 download response")
        } catch (ex: GatewayNetworkException) {
            assertTrue(ex.error is GatewayNetworkError.RedirectRefused)
        }
    }
}
