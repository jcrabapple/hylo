package app.pixelmark.hylo.core.network.di

import android.util.Log
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.network.BrowserStreamClientFactory
import app.pixelmark.hylo.core.network.CleartextEnforcingDns
import app.pixelmark.hylo.core.network.ConnectionDiagnosticsRunner
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.NousPortalClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.demo.DemoAwareWebSocketFactory
import app.pixelmark.hylo.core.network.demo.DemoBlockingDns
import app.pixelmark.hylo.core.network.demo.DemoGatewayBackend
import app.pixelmark.hylo.core.network.demo.DemoInboxBackend
import app.pixelmark.hylo.core.network.demo.DemoModeOkHttpInterceptor
import app.pixelmark.hylo.core.network.demo.DemoModeState
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.CanonicalClientIdentity
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GatewayEngineScope

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideEndpointSecurityValidator(
        demoModeState: DemoModeState,
    ): EndpointSecurityValidator = EndpointSecurityValidator.withNetworkBlockGuard(
        isNetworkBlocked = { demoModeState.isActive },
    )

    @Provides
    @Singleton
    fun provideOkHttpClient(
        endpointSecurityValidator: EndpointSecurityValidator,
        demoModeState: DemoModeState,
        demoGatewayBackend: DemoGatewayBackend,
        demoInboxBackend: DemoInboxBackend,
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(endpointSecurityValidator)
            .dns(
                DemoBlockingDns(
                    demoModeState = demoModeState,
                    delegate = CleartextEnforcingDns(endpointSecurityValidator),
                ),
            )
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
        builder.interceptors().add(
            0,
            DemoModeOkHttpInterceptor(
                demoModeState = demoModeState,
                demoGatewayBackend = demoGatewayBackend,
                demoInboxBackend = demoInboxBackend,
            ),
        )
        return builder.build()
    }

    fun provideOkHttpClient(
        endpointSecurityValidator: EndpointSecurityValidator,
    ): OkHttpClient = provideOkHttpClient(
        endpointSecurityValidator = endpointSecurityValidator,
        demoModeState = DemoModeState(initialActive = false),
        demoGatewayBackend = DemoGatewayBackend(),
        demoInboxBackend = DemoInboxBackend(),
    )

    @Provides
    @Singleton
    @GatewayEngineScope
    fun provideGatewayEngineScope(): CoroutineScope = CoroutineScope(
        SupervisorJob() +
            Dispatchers.IO +
            CoroutineExceptionHandler { _, throwable ->
                // Root application-scope uncaught exception guard for background gateway jobs.
                Log.w("NetworkModule", "Uncaught gateway scope error: ${throwable::class.java.simpleName}")
            },
    )

    @Provides
    @Singleton
    fun provideNousPortalClient(
        okHttpClient: OkHttpClient,
        credentialVault: CredentialVault,
        endpointSecurityValidator: EndpointSecurityValidator,
    ): NousPortalClient = NousPortalClient(
        okHttpClient = okHttpClient,
        credentialVault = credentialVault,
        endpointSecurityValidator = endpointSecurityValidator,
    )

    @Provides
    @Singleton
    fun provideTokenRefreshCoordinator(
        okHttpClient: OkHttpClient,
        credentialVault: CredentialVault,
        endpointSecurityValidator: EndpointSecurityValidator,
        nousPortalClient: NousPortalClient,
    ): TokenRefreshCoordinator = TokenRefreshCoordinator(
        okHttpClient = okHttpClient,
        credentialVault = credentialVault,
        endpointSecurityValidator = endpointSecurityValidator,
        cloudPassMinter = { cloudAgentId ->
            nousPortalClient.mintCloudAgentPassForRefresh(cloudAgentId)
        },
    )

    @Provides
    @Singleton
    fun provideHermesGatewayRestClient(
        okHttpClient: OkHttpClient,
        credentialVault: CredentialVault,
        endpointSecurityValidator: EndpointSecurityValidator,
        tokenRefreshCoordinator: TokenRefreshCoordinator,
    ): HermesGatewayRestClient = HermesGatewayRestClient(
        okHttpClient = okHttpClient,
        credentialVault = credentialVault,
        endpointSecurityValidator = endpointSecurityValidator,
        tokenRefreshCoordinator = tokenRefreshCoordinator,
    )

    @Provides
    @Singleton
    fun provideGatewaySessionEngine(
        okHttpClient: OkHttpClient,
        restClient: HermesGatewayRestClient,
        tokenRefreshCoordinator: TokenRefreshCoordinator,
        endpointSecurityValidator: EndpointSecurityValidator,
        credentialVault: CredentialVault,
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        @GatewayEngineScope scope: CoroutineScope,
        @HyloAppVersion appVersion: String,
        demoModeState: DemoModeState,
        demoGatewayBackend: DemoGatewayBackend,
    ): GatewaySessionEngine {
        val demoWsFactory: WebSocket.Factory = DemoAwareWebSocketFactory(
            realFactory = okHttpClient,
            demoState = demoModeState,
            demoGatewayBackend = demoGatewayBackend,
            scope = scope,
        )
        return GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = tokenRefreshCoordinator,
            endpointSecurityValidator = endpointSecurityValidator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = scope,
            // The handshake announces the same client identity (name, kind, version) as `session.create`.
            clientIdentity = CanonicalClientIdentity.hylo(version = appVersion),
            webSocketFactory = demoWsFactory,
        )
    }

    @Provides
    @Singleton
    fun provideBrowserStreamClientFactory(
        okHttpClient: OkHttpClient,
        restClient: HermesGatewayRestClient,
        endpointSecurityValidator: EndpointSecurityValidator,
        credentialVault: CredentialVault,
    ): BrowserStreamClientFactory = BrowserStreamClientFactory(
        okHttpClient = okHttpClient,
        restClient = restClient,
        endpointSecurityValidator = endpointSecurityValidator,
        credentialVault = credentialVault,
    )

    @Provides
    @Singleton
    fun provideConnectionDiagnosticsRunner(
        okHttpClient: OkHttpClient,
        restClient: HermesGatewayRestClient,
        credentialVault: CredentialVault,
        endpointSecurityValidator: EndpointSecurityValidator,
        @GatewayEngineScope scope: CoroutineScope,
        demoModeState: DemoModeState,
        demoGatewayBackend: DemoGatewayBackend,
    ): ConnectionDiagnosticsRunner {
        val isolatedRealClient = okHttpClient.newBuilder()
            .enforceCleartextEndpointSecurity(endpointSecurityValidator)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val demoWsFactory: WebSocket.Factory = DemoAwareWebSocketFactory(
            realFactory = isolatedRealClient,
            demoState = demoModeState,
            demoGatewayBackend = demoGatewayBackend,
            scope = scope,
        )
        return ConnectionDiagnosticsRunner(
            okHttpClient = isolatedRealClient,
            restClient = restClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = endpointSecurityValidator,
            webSocketFactory = demoWsFactory,
        )
    }
}

/** The installed Hylo version (`BuildConfig.VERSION_NAME`), bound by `:app`. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class HyloAppVersion
