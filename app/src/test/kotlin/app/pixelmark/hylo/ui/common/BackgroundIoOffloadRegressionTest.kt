package app.pixelmark.hylo.ui.common

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import android.os.StrictMode
import android.os.strictmode.Violation
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.app.NotificationCompat
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.cleanupCachedShareImages
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.database.prefs.UserProfile
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.ui.chat.AndroidPhotoAttachmentEncoder
import app.pixelmark.hylo.ui.chat.CameraCaptureStorage
import app.pixelmark.hylo.ui.chat.ChatThreadViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class BackgroundIoOffloadRegressionTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var engineScope: CoroutineScope
    private lateinit var sessionEngine: GatewaySessionEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(context as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        database = Room.inMemoryDatabaseBuilder(context, HyloDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient()
        val tokenRefresh = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, tokenRefresh)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = tokenRefresh,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )
        runBlocking {
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-io",
                    displayName = "IO Test Host",
                    baseUrl = "https://example.invalid",
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "",
                    allowPrivateCleartext = false,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_000L,
                ),
            )
        }
        UserAvatarStorage.clearMemoryCacheForTests()
        UserAvatarStorage.pruneAvatarsExcept(context, keepFilePath = null)
        clearFileProviderCacheForRobolectric()
    }

    @After
    fun tearDown() {
        clearFileProviderCacheForRobolectric()
        UserAvatarStorage.clearMemoryCacheForTests()
        UserAvatarStorage.pruneAvatarsExcept(context, keepFilePath = null)
        sessionEngine.disconnect()
        engineScope.cancel()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        database.close()
    }

    private fun clearFileProviderCacheForRobolectric() {
        runCatching {
            val field = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
    }

    @Test
    fun userAvatarStorage_memoryCachePrimingEvictionAndBackgroundLoad() = runBlocking {
        val bytes = createTestPngBytes(width = 128, height = 128, color = Color.BLUE)
        val firstFile = UserAvatarStorage.saveProcessedAvatarBytes(context, bytes, preferPng = true)

        // Primed immediately in memory cache and trims whitespace
        assertNotNull(UserAvatarStorage.getCachedImageBitmap(context, firstFile.absolutePath))
        assertNotNull(UserAvatarStorage.getCachedImageBitmap(context, "  ${firstFile.absolutePath}  "))

        // deleteAvatarFile evicts cache key before deleting file
        UserAvatarStorage.deleteAvatarFile(context, firstFile.absolutePath)
        assertNull(UserAvatarStorage.getCachedImageBitmap(context, firstFile.absolutePath))
        assertFalse(firstFile.exists())

        // pruneAvatarsExcept evicts pruned file and keeps retained file cached
        val secondFile = UserAvatarStorage.saveProcessedAvatarBytes(context, bytes, preferPng = true)
        val thirdFile = UserAvatarStorage.saveProcessedAvatarBytes(context, bytes, preferPng = true)
        UserAvatarStorage.pruneAvatarsExcept(context, keepFilePath = thirdFile.absolutePath)
        assertNull(UserAvatarStorage.getCachedImageBitmap(context, secondFile.absolutePath))
        assertFalse(secondFile.exists())
        assertNotNull(UserAvatarStorage.getCachedImageBitmap(context, thirdFile.absolutePath))
        assertTrue(thirdFile.exists())

        // pruneAvatarsExcept(context, null) evicts all entries
        UserAvatarStorage.pruneAvatarsExcept(context, keepFilePath = null)
        assertNull(UserAvatarStorage.getCachedImageBitmap(context, thirdFile.absolutePath))
        assertFalse(thirdFile.exists())

        // Cold cache miss runs resolveValidAvatarFile + BitmapFactory.decodeFile on ioDispatcher
        val fourthFile = UserAvatarStorage.saveProcessedAvatarBytes(context, bytes, preferPng = true)
        UserAvatarStorage.clearMemoryCacheForTests()
        assertNull(UserAvatarStorage.getCachedImageBitmap(context, fourthFile.absolutePath))

        val ioDispatches = AtomicInteger(0)
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "test-avatar-io")
        }
        val baseDispatcher = ioExecutor.asCoroutineDispatcher()
        val trackingDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
                ioDispatches.incrementAndGet()
                baseDispatcher.dispatch(context, block)
            }
        }
        try {
            val loaded = UserAvatarStorage.loadImageBitmap(
                context = context,
                avatarFilePath = fourthFile.absolutePath,
                ioDispatcher = trackingDispatcher,
            )
            assertNotNull(loaded)
            assertEquals("Cold cache miss must dispatch once to ioDispatcher", 1, ioDispatches.get())

            // Subsequent lookup hits in-memory cache without dispatching to ioDispatcher
            val cached = UserAvatarStorage.loadImageBitmap(
                context = context,
                avatarFilePath = fourthFile.absolutePath,
                ioDispatcher = trackingDispatcher,
            )
            assertNotNull(cached)
            assertEquals("Warm cache hit must not dispatch to ioDispatcher", 1, ioDispatches.get())

            // Outside-of-profile-dir path is still rejected on ioDispatcher
            val outsideFile = File(context.cacheDir, "outside_avatar_regression.png").apply {
                writeBytes(bytes)
            }
            try {
                assertNull(
                    UserAvatarStorage.loadImageBitmap(
                        context = context,
                        avatarFilePath = outsideFile.absolutePath,
                        ioDispatcher = trackingDispatcher,
                    ),
                )
            } finally {
                outsideFile.delete()
            }
        } finally {
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun openSessionAsBubble_returnsImmediatelyAndPostsAvatarNotificationOnInjectedScope() {
        val avatarFile = UserAvatarStorage.saveProcessedAvatarBytes(
            context = context,
            rawBytes = createTestPngBytes(width = 128, height = 128, color = Color.GREEN),
            preferPng = true,
        )
        val testDispatcher = StandardTestDispatcher()
        val testScope = TestScope(testDispatcher)
        val manager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = testScope,
            ioDispatcher = testDispatcher,
        )
        manager.setPreferencesForTest(
            UserPreferences(
                userProfile = UserProfile(
                    displayName = "Jason",
                    avatarFilePath = avatarFile.absolutePath,
                ),
            ),
        )

        val nm = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(nm)
        val notifId = HyloLiveUpdateManager.completionNotificationId("reply:m-io:sess-bubble-async")

        val allowed = manager.openSessionAsBubble(
            machineId = "m-io",
            profileName = "default",
            sessionId = "sess-bubble-async",
            title = "Async Bubble",
            summary = "Decoded off main",
        )
        assertFalse("Robolectric default BUBBLE_PREFERENCE_NONE returns false immediately", allowed)
        assertNull(
            "Notification must not be built/posted synchronously on caller thread before injected dispatcher runs",
            shadowNm.getNotification(notifId),
        )

        // Advance injected scope dispatcher -> builds notification with user's avatar and posts it
        testDispatcher.scheduler.advanceUntilIdle()

        val posted = shadowNm.getNotification(notifId)
        assertNotNull("Bubble notification must be posted on injected coroutine scope", posted)
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(posted!!)
        assertNotNull(style)
        assertEquals("Jason", style!!.user.name.toString())
        assertNotNull("Self user Person icon must include decoded custom avatar", style.user.icon)
    }

    @Test
    fun cameraCaptureStorageAndViewModelCleanup_runOnIoDispatcherAndEnforceContainment() = runBlocking {
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "test-camera-io")
        }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        val cleanupScope = CoroutineScope(SupervisorJob() + ioDispatcher)
        val captureDir = CameraCaptureStorage.cameraCaptureDir(context)
        val staleFile = File(captureDir, "hylo_cam_stale_test.jpg").apply {
            writeBytes(createJpegBytes(16, 16))
            setLastModified(System.currentTimeMillis() - (48L * 60L * 60L * 1000L))
        }
        val outsideFile = File(context.cacheDir, "outside_keep_regression.jpg").apply {
            writeBytes(createJpegBytes(16, 16))
        }

        try {
            // Suspending createTempPhotoCapture prunes stale captures and creates URI on ioDispatcher
            val (createdFile, contentUri) = CameraCaptureStorage.createTempPhotoCapture(
                context = context,
                ioDispatcher = ioDispatcher,
            )
            assertFalse("Stale camera capture must be pruned", staleFile.exists())
            assertTrue(CameraCaptureStorage.isInsideCameraCaptureDir(context, createdFile))
            assertEquals(CameraCaptureStorage.fileProviderAuthority(context), contentUri.authority)

            createdFile.writeBytes(createJpegBytes(16, 16))

            // Containment check: outside file is never deleted
            CameraCaptureStorage.deleteIfInsideCameraCaptureDir(
                context = context,
                pathOrUri = outsideFile.absolutePath,
                ioDispatcher = ioDispatcher,
            )
            assertTrue("Files outside camera_captures/ must never be deleted", outsideFile.exists())

            // Inside file is deleted via suspending helper
            CameraCaptureStorage.deleteIfInsideCameraCaptureDir(
                context = context,
                pathOrUri = createdFile.absolutePath,
                ioDispatcher = ioDispatcher,
            )
            assertFalse(createdFile.exists())

            // ChatThreadViewModel cleanup (including onCleared) executes on ioDispatcher and enforces containment
            val insideVmFile = File(captureDir, "hylo_cam_vm_oncleared.jpg").apply {
                writeBytes(createJpegBytes(24, 24))
            }
            val cleanupThreads = CopyOnWriteArrayList<String>()
            val cleanupLatch = CountDownLatch(1)
            val encoder = AndroidPhotoAttachmentEncoder(context)
            val genUiRepo = GenUiBoardRepository(restClient = restClient, scope = engineScope)
            val genUiRegistry = GenUiLivingBoardRegistry()
            val vm = ChatThreadViewModel(
                machineDao = database.machineDao(),
                agentProfileDao = database.agentProfileDao(),
                sessionSummaryDao = database.sessionSummaryDao(),
                pendingSubmissionDao = database.pendingSubmissionDao(),
                gatewaySessionEngine = sessionEngine,
                genUiBoardRepository = genUiRepo,
                genUiLivingBoardRegistry = genUiRegistry,
                photoAttachmentEncoder = encoder,
                cameraCaptureEncoder = encoder,
                restClient = restClient,
                cameraCaptureCleanup = { path ->
                    cleanupThreads += Thread.currentThread().name
                    CameraCaptureStorage.deleteIfInsideCameraCaptureDir(context, path)
                    if (path?.contains("hylo_cam_vm_oncleared.jpg") == true) {
                        cleanupLatch.countDown()
                    }
                },
                draftPersistScope = cleanupScope,
                ioDispatcher = ioDispatcher,
            )

            // Populate active session and attach camera photo so onCleared has a draft attachment to clean up
            vm.openExistingSession("m-io", "default", "sess-vm-clean", "Cleanup Session", "hermes-3")
            vm.attachCameraPhoto(insideVmFile)

            // Trigger ViewModel.onCleared() via ViewModelStore.clear()
            val store = ViewModelStore()
            val putMethod = ViewModelStore::class.java.getDeclaredMethod(
                "put",
                String::class.java,
                androidx.lifecycle.ViewModel::class.java,
            )
            putMethod.isAccessible = true
            putMethod.invoke(store, "test-vm", vm)
            store.clear()

            assertTrue(
                "Expected onCleared camera capture cleanup to run on ioDispatcher",
                cleanupLatch.await(3, TimeUnit.SECONDS),
            )
            assertTrue(
                "Cleanup must execute on test-camera-io thread, saw: $cleanupThreads",
                cleanupThreads.isNotEmpty() && cleanupThreads.all { it.startsWith("test-camera-io") },
            )
            assertFalse("Camera capture inside camera_captures/ must be deleted onCleared", insideVmFile.exists())
            assertTrue("Outside file must remain untouched", outsideFile.exists())

            // cleanupCachedShareImages dispatches deletions onto ioDispatcher and enforces containment
            val shareInsideFile = File(captureDir, "hylo_share_cleanup_test.jpg").apply {
                writeBytes(createJpegBytes(16, 16))
            }
            cleanupCachedShareImages(
                context = context,
                paths = listOf(shareInsideFile.absolutePath, outsideFile.absolutePath),
                ioDispatcher = ioDispatcher,
                scope = cleanupScope,
            )
            val deadline = System.currentTimeMillis() + 3_000L
            while (shareInsideFile.exists() && System.currentTimeMillis() < deadline) {
                Thread.sleep(10L)
            }
            assertFalse("Shared cache file inside camera_captures/ must be deleted", shareInsideFile.exists())
            assertTrue("Outside file must never be deleted by cleanupCachedShareImages", outsideFile.exists())
        } finally {
            staleFile.delete()
            outsideFile.delete()
            cleanupScope.cancel()
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun strictModeMainThread_zeroDiskViolationsAcrossAvatarBubbleAndCameraFlows() {
        // Prepare avatar file on disk BEFORE enabling StrictMode on Main
        val avatarFile = UserAvatarStorage.saveProcessedAvatarBytes(
            context = context,
            rawBytes = createTestPngBytes(width = 128, height = 128, color = Color.RED),
            preferPng = true,
        )

        val manager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = engineScope,
        )
        manager.setPreferencesForTest(
            UserPreferences(
                userProfile = UserProfile(
                    displayName = "StrictMode User",
                    avatarFilePath = avatarFile.absolutePath,
                ),
            ),
        )

        val violations = CopyOnWriteArrayList<Violation>()
        val originalPolicy = StrictMode.getThreadPolicy()
        var avatarPathState by mutableStateOf<String?>(avatarFile.absolutePath)

        // Compose once to warm Robolectric/Compose framework classes before enabling StrictMode
        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = false) {
                UserProfileAvatar(avatarFilePath = avatarPathState)
            }
        }
        composeTestRule.waitForIdle()

        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .penaltyListener(Runnable::run) { violation ->
                    violations.add(violation)
                }
                .build(),
        )
        try {
            // 1. Avatar cache hit lookup + recomposition on Main thread
            assertNotNull(UserAvatarStorage.getCachedImageBitmap(context, avatarFile.absolutePath))
            avatarPathState = " ${avatarFile.absolutePath} "
            composeTestRule.waitForIdle()

            // 2. Avatar cold cache miss lookup + LaunchedEffect load on Dispatchers.IO
            UserAvatarStorage.clearMemoryCacheForTests()
            assertNull(UserAvatarStorage.getCachedImageBitmap(context, avatarFile.absolutePath))
            avatarPathState = avatarFile.absolutePath
            composeTestRule.waitForIdle()
            val cacheDeadline = System.currentTimeMillis() + 3_000L
            while (UserAvatarStorage.getCachedImageBitmap(context, avatarFile.absolutePath) == null &&
                System.currentTimeMillis() < cacheDeadline
            ) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(10L)
            }
            assertNotNull(UserAvatarStorage.getCachedImageBitmap(context, avatarFile.absolutePath))

            // 3. Bubble promotion on Main thread (notification build + avatar decode offloaded to IO)
            manager.openSessionAsBubble(
                machineId = "m-io",
                profileName = "default",
                sessionId = "sess-strict-bubble",
                title = "StrictMode Bubble",
                summary = "Zero main thread disk IO",
            )
            val nm = context.getSystemService(NotificationManager::class.java)
            val shadowNm = Shadows.shadowOf(nm)
            val notifId = HyloLiveUpdateManager.completionNotificationId("reply:m-io:sess-strict-bubble")
            val bubbleDeadline = System.currentTimeMillis() + 3_000L
            while (shadowNm.getNotification(notifId) == null && System.currentTimeMillis() < bubbleDeadline) {
                Thread.sleep(10L)
            }
            assertNotNull(shadowNm.getNotification(notifId))

            // 4. Camera capture launch prep + cleanup invoked from Main thread
            val (captureFile, _) = runBlocking {
                CameraCaptureStorage.createTempPhotoCapture(context, Dispatchers.IO)
            }
            runBlocking {
                CameraCaptureStorage.deleteIfInsideCameraCaptureDir(
                    context = context,
                    pathOrUri = captureFile.absolutePath,
                    ioDispatcher = Dispatchers.IO,
                )
            }
            cleanupCachedShareImages(context, listOf(captureFile.absolutePath))

            assertTrue(
                "Expected zero StrictMode disk violations on Main thread, but recorded: ${violations.map { it.message ?: it.javaClass.simpleName }}",
                violations.isEmpty(),
            )
        } finally {
            StrictMode.setThreadPolicy(originalPolicy)
        }
    }

    private fun createTestPngBytes(width: Int, height: Int, color: Int): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun createJpegBytes(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }
}
