package app.pixelmark.hylo.system.notifications

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Play flavor stub implementation of [InboxPushTransport].
 *
 * Declares zero broadcast receivers, zero UnifiedPush `<queries>`, and `isSupported = false`
 * so the `play` distribution stays fully compliant with Play policy while sharing the exact
 * same Hilt injection contract as `foss`.
 */
@Singleton
class PlayInboxPushTransport @Inject constructor() : InboxPushTransport {

    override val isSupported: Boolean = false

    override fun findInstalledDistributors(context: Context): List<String> = emptyList()

    override fun readConfiguredDistributor(context: Context): String? = null

    override fun registerDistributor(
        context: Context,
        machineId: String,
        distributorPackage: String?,
    ): Boolean = false

    override fun unregisterDistributor(
        context: Context,
        distributorPackage: String?,
    ) = Unit
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PlayInboxPushTransportModule {

    @Binds
    @Singleton
    abstract fun bindInboxPushTransport(
        impl: PlayInboxPushTransport,
    ): InboxPushTransport
}
