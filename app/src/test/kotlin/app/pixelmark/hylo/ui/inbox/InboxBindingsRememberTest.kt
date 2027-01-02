package app.pixelmark.hylo.ui.inbox

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.system.notifications.InboxNotificationChannels
import app.pixelmark.hylo.system.notifications.InboxPushTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class InboxBindingsRememberTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var database: HyloDatabase
    private lateinit var viewModel: HermesInboxViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = HyloDatabase.buildInMemory(context)
        val repository = HermesInboxRepository(
            dao = database.hermesInboxDao(),
            credentialVault = InMemoryCredentialVault(),
        )
        viewModel = HermesInboxViewModel(
            machineDao = database.machineDao(),
            repository = repository,
        )
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        database.close()
    }

    private class CountingPushTransportSpy(
        override val isSupported: Boolean = true,
        initialDistributors: List<String> = listOf("io.heckel.ntfy"),
        initialConfigured: String? = null,
        private val onFindDistributors: (() -> Unit)? = null,
    ) : InboxPushTransport {
        val findDistributorsCalls = AtomicInteger(0)
        val readConfiguredCalls = AtomicInteger(0)
        val registerCalls = AtomicInteger(0)
        val unregisterCalls = AtomicInteger(0)

        val findDistributorsOnMainThread = CopyOnWriteArrayList<Boolean>()
        val readConfiguredOnMainThread = CopyOnWriteArrayList<Boolean>()
        val registerOnMainThread = CopyOnWriteArrayList<Boolean>()
        val unregisterOnMainThread = CopyOnWriteArrayList<Boolean>()

        private val distributorsRef = AtomicReference(initialDistributors)
        private val configuredRef = AtomicReference<String?>(initialConfigured)

        override fun findInstalledDistributors(context: Context): List<String> {
            findDistributorsOnMainThread.add(Looper.getMainLooper().thread === Thread.currentThread())
            findDistributorsCalls.incrementAndGet()
            onFindDistributors?.invoke()
            return distributorsRef.get()
        }

        override fun readConfiguredDistributor(context: Context): String? {
            readConfiguredOnMainThread.add(Looper.getMainLooper().thread === Thread.currentThread())
            readConfiguredCalls.incrementAndGet()
            return configuredRef.get()
        }

        override fun registerDistributor(
            context: Context,
            machineId: String,
            distributorPackage: String?,
        ): Boolean {
            registerOnMainThread.add(Looper.getMainLooper().thread === Thread.currentThread())
            registerCalls.incrementAndGet()
            configuredRef.set(distributorPackage)
            return true
        }

        override fun unregisterDistributor(
            context: Context,
            distributorPackage: String?,
        ) {
            unregisterOnMainThread.add(Looper.getMainLooper().thread === Thread.currentThread())
            unregisterCalls.incrementAndGet()
            configuredRef.set(null)
        }
    }

    private class ControlledLifecycleOwner(
        initialState: Lifecycle.State = Lifecycle.State.RESUMED,
    ) : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle
            get() = registry

        init {
            registry.currentState = initialState
        }
    }

    @Test
    fun rememberInboxHubBindings_zeroMainThreadIpcAcross100Recompositions() {
        val spy = CountingPushTransportSpy(
            isSupported = true,
            initialDistributors = listOf("io.heckel.ntfy", "org.unifiedpush.example"),
            initialConfigured = "io.heckel.ntfy",
        )
        val detectBlockedCalls = AtomicInteger(0)
        val detectBlockedOnMainThread = CopyOnWriteArrayList<Boolean>()
        val recompositions = AtomicInteger(0)
        val latestBindings = AtomicReference<InboxHubBindings?>(null)

        var deckTick by mutableIntStateOf(0)
        var inboxState by mutableStateOf(HermesInboxUiState(machineId = "m-1", isPaired = true))

        composeTestRule.setContent {
            val tick = deckTick
            val state = inboxState
            recompositions.incrementAndGet()
            val bindings = rememberInboxHubBindings(
                uiState = state,
                viewModel = viewModel,
                pushTransport = spy,
                ioDispatcher = Dispatchers.IO,
                detectBlockedChannels = { ctx ->
                    detectBlockedOnMainThread.add(Looper.getMainLooper().thread === Thread.currentThread())
                    detectBlockedCalls.incrementAndGet()
                    InboxNotificationChannels.detectBlockedChannels(ctx)
                },
            )
            latestBindings.set(bindings)
            Text("tick=$tick query=${bindings.uiState.searchQuery} dist=${bindings.activeDistributor}")
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            latestBindings.get()?.activeDistributor == "io.heckel.ntfy"
        }

        assertEquals(
            "Expected exactly 1 initial findInstalledDistributors call",
            1,
            spy.findDistributorsCalls.get(),
        )
        assertEquals(1, spy.readConfiguredCalls.get())
        assertEquals(1, detectBlockedCalls.get())

        // Trigger 50 unrelated deckState recompositions + 50 Inbox search typing recompositions.
        for (i in 1..50) {
            composeTestRule.runOnIdle { deckTick = i }
        }
        for (i in 1..50) {
            composeTestRule.runOnIdle {
                inboxState = inboxState.copy(searchQuery = "query-$i")
            }
        }
        composeTestRule.waitForIdle()

        assertTrue("Expected at least 100 recompositions, got ${recompositions.get()}", recompositions.get() >= 100)
        assertEquals(
            "findInstalledDistributors must not re-run during recompositions",
            1,
            spy.findDistributorsCalls.get(),
        )
        assertEquals(
            "readConfiguredDistributor must not re-run during recompositions",
            1,
            spy.readConfiguredCalls.get(),
        )
        assertEquals(
            "detectBlockedChannels must not re-run during recompositions",
            1,
            detectBlockedCalls.get(),
        )

        // Background dispatcher verification: zero main-thread executions.
        assertTrue(spy.findDistributorsOnMainThread.all { !it })
        assertTrue(spy.readConfiguredOnMainThread.all { !it })
        assertTrue(detectBlockedOnMainThread.all { !it })
    }

    @Test
    fun rememberInboxHubBindings_refreshesOnResumeAndPushActionsOffMainThread() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        InboxNotificationChannels.registerAll(context)

        val spy = CountingPushTransportSpy(
            isSupported = true,
            initialDistributors = listOf("io.heckel.ntfy"),
            initialConfigured = null,
        )
        val lifecycleOwner = ControlledLifecycleOwner(Lifecycle.State.STARTED)
        val latestBindings = AtomicReference<InboxHubBindings?>(null)

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                val bindings = rememberInboxHubBindings(
                    uiState = HermesInboxUiState(machineId = "m-live", isPaired = true),
                    viewModel = viewModel,
                    pushTransport = spy,
                    ioDispatcher = Dispatchers.IO,
                )
                latestBindings.set(bindings)
                Text("blocked=${bindings.blockedChannels.size} active=${bindings.activeDistributor}")
            }
        }

        // Initial load completes while STARTED.
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            spy.findDistributorsCalls.get() >= 1 &&
                latestBindings.get()?.installedDistributors == listOf("io.heckel.ntfy")
        }
        assertTrue(latestBindings.get()!!.blockedChannels.isEmpty())
        assertNull(latestBindings.get()!!.activeDistributor)

        // Mutate DIGESTS channel to IMPORTANCE_NONE and transition lifecycle to ON_RESUME.
        val nm = context.getSystemService(NotificationManager::class.java)!!
        nm.createNotificationChannel(
            NotificationChannel(
                InboxNotificationChannels.DIGESTS,
                "Scheduled Digests",
                NotificationManager.IMPORTANCE_NONE,
            ),
        )
        composeTestRule.runOnIdle {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            latestBindings.get()?.blockedChannels?.any { it.id == InboxNotificationChannels.DIGESTS } == true
        }
        assertTrue(
            latestBindings.get()!!.blockedChannels.any { it.id == InboxNotificationChannels.DIGESTS },
        )

        // Select push distributor -> runs off main thread and refreshes activeDistributor.
        composeTestRule.runOnIdle {
            latestBindings.get()!!.onSelectPushDistributor("io.heckel.ntfy")
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            latestBindings.get()?.activeDistributor == "io.heckel.ntfy"
        }
        assertEquals(1, spy.registerCalls.get())
        assertTrue("registerDistributor must run off main thread", spy.registerOnMainThread.all { !it })

        // Disable push -> runs off main thread and clears activeDistributor.
        composeTestRule.runOnIdle {
            latestBindings.get()!!.onDisablePush()
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            spy.unregisterCalls.get() == 1 && latestBindings.get()?.activeDistributor == null
        }
        assertTrue("unregisterDistributor must run off main thread", spy.unregisterOnMainThread.all { !it })

        // Re-select then unpair -> runs off main thread and clears activeDistributor.
        composeTestRule.runOnIdle {
            latestBindings.get()!!.onSelectPushDistributor("io.heckel.ntfy")
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            latestBindings.get()?.activeDistributor == "io.heckel.ntfy"
        }
        composeTestRule.runOnIdle {
            latestBindings.get()!!.onUnpairServer()
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            spy.unregisterCalls.get() == 2 && latestBindings.get()?.activeDistributor == null
        }
        assertTrue(spy.unregisterOnMainThread.all { !it })
    }

    @Test
    fun rememberInboxHubBindings_preservesInstanceAndCallbackStabilityOnUnrelatedRecompositions() {
        val spy = CountingPushTransportSpy(
            isSupported = true,
            initialDistributors = listOf("io.heckel.ntfy"),
            initialConfigured = "io.heckel.ntfy",
        )
        var deckTick by mutableIntStateOf(0)
        var inboxState by mutableStateOf(HermesInboxUiState(machineId = "m-stable", isPaired = true))
        val captured = CopyOnWriteArrayList<InboxHubBindings>()

        composeTestRule.setContent {
            val tick = deckTick
            val bindings = rememberInboxHubBindings(
                uiState = inboxState,
                viewModel = viewModel,
                pushTransport = spy,
                onConsumePendingPairUri = { /* fresh lambda each recomposition */ },
                ioDispatcher = Dispatchers.IO,
            )
            captured.add(bindings)
            Text("tick=$tick")
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            captured.lastOrNull()?.activeDistributor == "io.heckel.ntfy"
        }

        val beforeDeckChange = captured.last()
        composeTestRule.runOnIdle { deckTick = 1 }
        composeTestRule.waitForIdle()
        val afterFirstDeckChange = captured.last()

        composeTestRule.runOnIdle { deckTick = 2 }
        composeTestRule.waitForIdle()
        val afterSecondDeckChange = captured.last()

        assertEquals(beforeDeckChange, afterFirstDeckChange)
        assertSame(
            "Expected zero new InboxHubBindings allocations when only deckState changes",
            beforeDeckChange,
            afterFirstDeckChange,
        )
        assertEquals(afterFirstDeckChange, afterSecondDeckChange)
        assertSame(afterFirstDeckChange, afterSecondDeckChange)

        // When uiState changes, callbacks must still be reused (not reallocated).
        composeTestRule.runOnIdle {
            inboxState = inboxState.copy(searchQuery = "hello")
        }
        composeTestRule.waitForIdle()
        val afterSearchChange = captured.last()
        assertEquals("hello", afterSearchChange.uiState.searchQuery)
        assertSame(beforeDeckChange.onSelectFilter, afterSearchChange.onSelectFilter)
        assertSame(beforeDeckChange.onSelectPushDistributor, afterSearchChange.onSelectPushDistributor)
        assertSame(beforeDeckChange.onDisablePush, afterSearchChange.onDisablePush)
        assertSame(beforeDeckChange.onUnpairServer, afterSearchChange.onUnpairServer)
        assertSame(beforeDeckChange.onConsumePendingPairUri, afterSearchChange.onConsumePendingPairUri)
    }

    @Test
    fun rememberInboxHubBindings_playFlavorSkipsDistributorQueriesAndStillLoadsBlockedChannels() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        InboxNotificationChannels.registerAll(context)
        val nm = context.getSystemService(NotificationManager::class.java)!!
        nm.createNotificationChannel(
            NotificationChannel(
                InboxNotificationChannels.SYNC_HEALTH,
                "Inbox & Sync Health",
                NotificationManager.IMPORTANCE_NONE,
            ),
        )

        val playSpy = CountingPushTransportSpy(isSupported = false)
        val latestBindings = AtomicReference<InboxHubBindings?>(null)

        composeTestRule.setContent {
            val bindings = rememberInboxHubBindings(
                uiState = HermesInboxUiState(machineId = "m-play", isPaired = true),
                viewModel = viewModel,
                pushTransport = playSpy,
                ioDispatcher = Dispatchers.IO,
            )
            latestBindings.set(bindings)
            Text("play blocked=${bindings.blockedChannels.size}")
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            latestBindings.get()?.blockedChannels?.any { it.id == InboxNotificationChannels.SYNC_HEALTH } == true
        }

        val bindings = latestBindings.get()!!
        assertFalse(bindings.isFossFlavor)
        assertTrue(bindings.installedDistributors.isEmpty())
        assertNull(bindings.activeDistributor)
        assertEquals(0, playSpy.findDistributorsCalls.get())
        assertEquals(0, playSpy.readConfiguredCalls.get())
        assertTrue(bindings.blockedChannels.any { it.id == InboxNotificationChannels.SYNC_HEALTH })
    }

    @Test
    fun rememberInboxHubBindings_cancelsInFlightRefreshOnDisposal() {
        val enteredIo = CountDownLatch(1)
        val releaseIo = CountDownLatch(1)
        val completedAfterDispose = AtomicBoolean(false)
        val latestBindings = AtomicReference<InboxHubBindings?>(null)
        var mounted by mutableStateOf(true)

        val slowSpy = CountingPushTransportSpy(
            isSupported = true,
            initialDistributors = listOf("io.heckel.ntfy"),
            onFindDistributors = {
                enteredIo.countDown()
                releaseIo.await(5, TimeUnit.SECONDS)
            },
        )

        composeTestRule.setContent {
            if (mounted) {
                val bindings = rememberInboxHubBindings(
                    uiState = HermesInboxUiState(machineId = "m-cancel", isPaired = true),
                    viewModel = viewModel,
                    pushTransport = slowSpy,
                    ioDispatcher = Dispatchers.IO,
                )
                latestBindings.set(bindings)
                if (bindings.installedDistributors.isNotEmpty()) {
                    completedAfterDispose.set(true)
                }
                Text("mounted")
            } else {
                Text("unmounted")
            }
        }

        assertTrue("Expected IO refresh to start", enteredIo.await(5, TimeUnit.SECONDS))
        composeTestRule.runOnIdle { mounted = false }
        composeTestRule.waitForIdle()
        releaseIo.countDown()
        composeTestRule.waitForIdle()

        assertNotNull(latestBindings.get())
        assertFalse(
            "Disposed composition must not receive snapshot updates from cancelled IO refresh",
            completedAfterDispose.get(),
        )
    }

    @Test
    fun microbenchmark_baselineVsRememberInboxHubBindingsAcross100Recompositions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        InboxNotificationChannels.registerAll(context)
        val channelsPerCheck = InboxNotificationChannels.ALL.size + 1 // areNotificationsEnabled + 5 channels

        val baselineSpy = CountingPushTransportSpy(
            isSupported = true,
            initialDistributors = listOf("io.heckel.ntfy"),
            initialConfigured = "io.heckel.ntfy",
        )
        val postFixSpy = CountingPushTransportSpy(
            isSupported = true,
            initialDistributors = listOf("io.heckel.ntfy"),
            initialConfigured = "io.heckel.ntfy",
        )
        val baselineNotificationIpc = AtomicInteger(0)
        val postFixNotificationIpc = AtomicInteger(0)
        val latestPostFixBindings = AtomicReference<InboxHubBindings?>(null)

        var usePostFix by mutableStateOf(false)
        var tick by mutableIntStateOf(0)

        // --- Baseline: simulating pre-fix synchronous IPC inside every root recomposition ---
        val baselineStartNs = System.nanoTime()
        composeTestRule.setContent {
            val currentTick = tick
            if (!usePostFix) {
                val snapshot = loadInboxSystemStatusSnapshot(
                    context = context,
                    pushTransport = baselineSpy,
                    detectBlockedChannels = { ctx ->
                        baselineNotificationIpc.addAndGet(channelsPerCheck)
                        InboxNotificationChannels.detectBlockedChannels(ctx)
                    },
                )
                val bindings = buildInboxHubBindings(
                    context = context,
                    uiState = HermesInboxUiState(machineId = "m-bench", searchQuery = "q$currentTick"),
                    viewModel = viewModel,
                    pushTransport = baselineSpy,
                    systemStatus = snapshot,
                )
                Text("baseline=$currentTick dist=${bindings.activeDistributor}")
            } else {
                val bindings = rememberInboxHubBindings(
                    uiState = HermesInboxUiState(machineId = "m-bench", searchQuery = "q$currentTick"),
                    viewModel = viewModel,
                    pushTransport = postFixSpy,
                    ioDispatcher = Dispatchers.IO,
                    detectBlockedChannels = { ctx ->
                        postFixNotificationIpc.addAndGet(channelsPerCheck)
                        InboxNotificationChannels.detectBlockedChannels(ctx)
                    },
                )
                latestPostFixBindings.set(bindings)
                Text("postfix=$currentTick dist=${bindings.activeDistributor}")
            }
        }
        for (i in 1..99) {
            composeTestRule.runOnIdle { tick = i }
        }
        composeTestRule.waitForIdle()
        val baselineElapsedMs = (System.nanoTime() - baselineStartNs) / 1_000_000.0

        // --- Post-fix: rememberInboxHubBindings with off-main-thread cached snapshot ---
        val postFixStartNs = System.nanoTime()
        composeTestRule.runOnIdle {
            tick = 0
            usePostFix = true
        }
        composeTestRule.waitForIdle()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            latestPostFixBindings.get()?.activeDistributor == "io.heckel.ntfy"
        }
        for (i in 1..99) {
            composeTestRule.runOnIdle { tick = i }
        }
        composeTestRule.waitForIdle()
        val postFixElapsedMs = (System.nanoTime() - postFixStartNs) / 1_000_000.0

        println(
            "INBOX_BINDINGS_BENCHMARK: " +
                "baseline(nmIpc=${baselineNotificationIpc.get()}, pmQueries=${baselineSpy.findDistributorsCalls.get()}, " +
                "prefsReads=${baselineSpy.readConfiguredCalls.get()}, elapsedMs=${"%.2f".format(baselineElapsedMs)}) vs " +
                "postFix(nmIpc=${postFixNotificationIpc.get()}, pmQueries=${postFixSpy.findDistributorsCalls.get()}, " +
                "prefsReads=${postFixSpy.readConfiguredCalls.get()}, elapsedMs=${"%.2f".format(postFixElapsedMs)})",
        )

        assertEquals(100 * channelsPerCheck, baselineNotificationIpc.get())
        assertEquals(100, baselineSpy.findDistributorsCalls.get())
        assertEquals(100, baselineSpy.readConfiguredCalls.get())

        assertEquals(channelsPerCheck, postFixNotificationIpc.get())
        assertEquals(1, postFixSpy.findDistributorsCalls.get())
        assertEquals(1, postFixSpy.readConfiguredCalls.get())
        assertTrue(postFixSpy.findDistributorsOnMainThread.all { !it })
        assertTrue(postFixSpy.readConfiguredOnMainThread.all { !it })
    }

    @Test
    fun rememberInboxHubBindings_keepsNewSwitchboardCallbacksReferentiallyStable() {
        var tick by mutableIntStateOf(0)
        val captured = CopyOnWriteArrayList<InboxHubBindings>()

        composeTestRule.setContent {
            val currentTick = tick
            val bindings = rememberInboxHubBindings(
                uiState = HermesInboxUiState(isPaired = true, unreadInboxCount = currentTick),
                viewModel = viewModel,
                pushTransport = null,
                ioDispatcher = Dispatchers.IO,
                detectBlockedChannels = { emptyList() },
            )
            captured.add(bindings)
            Text("tick=$currentTick")
        }

        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { tick = 1 }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { tick = 2 }
        composeTestRule.waitForIdle()

        assertTrue("Expected multiple recompositions", captured.size >= 2)
        val first = captured.first()
        val last = captured.last()
        assertSame(first.onSetGroupByJob, last.onSetGroupByJob)
        assertSame(first.onSetSortOrder, last.onSetSortOrder)
        assertSame(first.onToggleGroupExpanded, last.onToggleGroupExpanded)
        assertSame(first.onEnterSelectionMode, last.onEnterSelectionMode)
        assertSame(first.onBulkSetArchived, last.onBulkSetArchived)
        assertSame(first.onBulkSnooze, last.onBulkSnooze)
    }
}
