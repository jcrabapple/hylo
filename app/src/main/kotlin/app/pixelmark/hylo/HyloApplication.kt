package app.pixelmark.hylo

import android.app.Activity
import android.app.Application
import android.os.Bundle
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import app.pixelmark.hylo.coil.HardenedCoilImageLoader
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.di.GatewayEngineScope
import app.pixelmark.hylo.security.AppLockController
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.system.network.HyloNetworkMonitor
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import kotlinx.coroutines.delay
import app.pixelmark.hylo.system.notifications.InboxNotificationChannels
import app.pixelmark.hylo.system.sync.HyloBackgroundSyncScheduler
import app.pixelmark.hylo.system.sync.HyloTeammateKeepAliveService
import app.pixelmark.hylo.system.widget.HyloWidgetUpdater
import app.pixelmark.hylo.ui.chat.HyloBubbleChatActivity
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Provider

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidApp
class HyloApplication : Application(), SingletonImageLoader.Factory {

    @Inject
    lateinit var okHttpClientProvider: Provider<OkHttpClient>

    @Inject
    lateinit var machineDaoProvider: Provider<MachineDao>

    @Inject
    lateinit var sessionSummaryDaoProvider: Provider<SessionSummaryDao>

    @Inject
    lateinit var liveUpdateManagerProvider: Provider<HyloLiveUpdateManager>

    @Inject
    lateinit var preferencesRepositoryProvider: Provider<HyloPreferencesRepository>

    @Inject
    lateinit var demoModeStateProvider: Provider<app.pixelmark.hylo.core.network.demo.DemoModeState>

    @Inject
    lateinit var gatewaySessionEngineProvider: Provider<GatewaySessionEngine>

    @Inject
    lateinit var appLockControllerProvider: Provider<AppLockController>

    @Inject
    @GatewayEngineScope
    lateinit var engineScope: CoroutineScope

    private val allowPrivateCleartextFlag = AtomicBoolean(false)
    private val pairedOriginRef = AtomicReference<HttpUrl?>(null)
    @Volatile
    private var keepAliveReconcileJob: Job? = null
    @Volatile
    private var networkReconnectJob: Job? = null
    private var networkMonitor: HyloNetworkMonitor? = null

    override fun onCreate() {
        super.onCreate()
        InboxNotificationChannels.registerAll(this)
        registerActivityLifecycleCallbacks(
            ForegroundActivityTracker { inForeground ->
                if (::appLockControllerProvider.isInitialized) {
                    if (inForeground) {
                        appLockControllerProvider.get().onAppForegrounded()
                    } else {
                        appLockControllerProvider.get().onAppBackgrounded()
                    }
                }
                if (::liveUpdateManagerProvider.isInitialized) {
                    liveUpdateManagerProvider.get().setAppInForeground(inForeground)
                }
                if (inForeground && BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
                    reconcileKeepAliveFromPreferences()
                }
            },
        )
        if (::liveUpdateManagerProvider.isInitialized) {
            liveUpdateManagerProvider.get().startObserving()
        }
        if (::engineScope.isInitialized) {
            HyloSystemIntents.warmInternalTokenAsync(this, engineScope)
            if (::gatewaySessionEngineProvider.isInitialized) {
                networkMonitor = HyloNetworkMonitor(this) { networkSwitched ->
                    if (::demoModeStateProvider.isInitialized && demoModeStateProvider.get().isActive) {
                        return@HyloNetworkMonitor
                    }
                    networkReconnectJob?.cancel()
                    networkReconnectJob = engineScope.launch {
                        delay(350L)
                        gatewaySessionEngineProvider.get().onNetworkAvailable(networkSwitched)
                    }
                }.also { it.start() }
            }
        }
        if (::engineScope.isInitialized && ::preferencesRepositoryProvider.isInitialized) {
            if (::appLockControllerProvider.isInitialized) {
                engineScope.launch {
                    try {
                        preferencesRepositoryProvider.get().preferences
                            .distinctUntilChanged { a, b ->
                                a.appLockEnabled == b.appLockEnabled &&
                                    a.appLockTimeout == b.appLockTimeout
                            }
                            .collectLatest { prefs ->
                                appLockControllerProvider.get().syncPreferences(
                                    appLockEnabled = prefs.appLockEnabled,
                                    appLockTimeout = prefs.appLockTimeout,
                                )
                            }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        // Best-effort preference sync on app boot.
                    }
                }
            }
            engineScope.launch {
                try {
                    val isDemo = ::demoModeStateProvider.isInitialized && demoModeStateProvider.get().isActive
                    val prefs = preferencesRepositoryProvider.get().preferences.first()
                    if (isDemo || prefs.isDemoModeActive) {
                        HyloBackgroundSyncScheduler.cancel(this@HyloApplication)
                    } else {
                        HyloBackgroundSyncScheduler.reconcile(
                            this@HyloApplication,
                            prefs.backgroundPeriodicSyncEnabled,
                        )
                    }
                } catch (_: SecurityException) {
                    // WorkManager permission blocked; app boot must never crash.
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    // Best-effort background reconciliation on app boot.
                }
            }
            reconcileKeepAliveFromPreferences()
        }
        if (::engineScope.isInitialized && ::machineDaoProvider.isInitialized) {
            engineScope.launch {
                machineDaoProvider.get().observePrimaryMachine().collectLatest { primary ->
                    allowPrivateCleartextFlag.set(primary?.allowPrivateCleartext == true)
                    pairedOriginRef.set(primary?.baseUrl?.trim()?.toHttpUrlOrNull())
                    HyloWidgetUpdater.refreshAllWidgetsAsync(this@HyloApplication)
                }
            }
            if (::sessionSummaryDaoProvider.isInitialized) {
                engineScope.launch {
                    machineDaoProvider.get().observePrimaryMachine()
                        .distinctUntilChanged { a, b ->
                            a?.machineId == b?.machineId && a?.activeProfileName == b?.activeProfileName
                        }
                        .flatMapLatest { primary ->
                            if (primary == null) {
                                flowOf(emptyList())
                            } else {
                                val profile = primary.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                                sessionSummaryDaoProvider.get().observeActiveRoster(primary.machineId, profile)
                            }
                        }
                        .collectLatest {
                            HyloWidgetUpdater.refreshAllWidgetsAsync(this@HyloApplication)
                        }
                }
            }
        }
    }

    internal fun reconcileKeepAliveFromPreferences(): Job? {
        if (!BuildConfig.ENABLE_KEEP_ALIVE_FGS) return null
        if (!::engineScope.isInitialized || !::preferencesRepositoryProvider.isInitialized) return null
        val genAtStart = HyloTeammateKeepAliveService.reconcileGeneration()
        keepAliveReconcileJob?.cancel()
        val job = engineScope.launch {
            try {
                val isDemo = ::demoModeStateProvider.isInitialized && demoModeStateProvider.get().isActive
                val prefs = preferencesRepositoryProvider.get().preferences.first()
                HyloTeammateKeepAliveService.reconcileIfUnchanged(
                    context = this@HyloApplication,
                    enabled = prefs.keepTeammateAlertsLiveEnabled && !isDemo && !prefs.isDemoModeActive,
                    expectedGeneration = genAtStart,
                )
            } catch (_: SecurityException) {
                // Foreground-service permission blocked; app boot must never crash.
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Best-effort keep-alive reconciliation.
            }
        }
        keepAliveReconcileJob = job
        return job
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        HardenedCoilImageLoader.build(
            context = context,
            sharedOkHttpClientProvider = { okHttpClientProvider.get() },
            allowPrivateCleartextProvider = { allowPrivateCleartextFlag.get() },
            pairedOriginProvider = { pairedOriginRef.get() },
        )
}

internal class ForegroundActivityTracker(
    private val isIgnoredActivity: (Activity) -> Boolean = { it is HyloBubbleChatActivity },
    private val onForegroundChanged: (Boolean) -> Unit,
) : Application.ActivityLifecycleCallbacks {
    private var startedActivities: Int = 0
    private var isChangingConfigurations: Boolean = false

    val isForeground: Boolean
        get() = startedActivities > 0 || isChangingConfigurations

    override fun onActivityStarted(activity: Activity) {
        if (isIgnoredActivity(activity)) return
        val wasChangingConfigs = isChangingConfigurations
        isChangingConfigurations = false
        startedActivities++
        if (startedActivities == 1 && !wasChangingConfigs) {
            onForegroundChanged(true)
        }
    }

    override fun onActivityStopped(activity: Activity) {
        if (isIgnoredActivity(activity)) return
        val changingConfigs = activity.isChangingConfigurations
        isChangingConfigurations = changingConfigs
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        if (startedActivities == 0 && !changingConfigs) {
            onForegroundChanged(false)
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
