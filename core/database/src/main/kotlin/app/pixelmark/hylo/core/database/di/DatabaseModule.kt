package app.pixelmark.hylo.core.database.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.ChatOrganizationDao
import app.pixelmark.hylo.core.database.dao.HermesInboxDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.PendingSubmissionDao
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.dao.SessionTranscriptCacheDao
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ChatDraftsDataStore

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class RoutineTemplatesDataStore

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class QuickPhrasesDataStore

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MessageFavoritesDataStore

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    private const val PREFERENCES_STORE_NAME = "hylo_user_preferences"
    private const val CHAT_DRAFTS_STORE_NAME = "hylo_chat_drafts"
    private const val ROUTINE_TEMPLATES_STORE_NAME = "hylo_routine_templates"
    private const val QUICK_PHRASES_STORE_NAME = "hylo_quick_phrases"
    private const val MESSAGE_FAVORITES_STORE_NAME = "hylo_message_favorites"

    @Provides
    @Singleton
    fun provideHyloDatabase(
        @ApplicationContext context: Context,
    ): HyloDatabase = HyloDatabase.build(context)

    @Provides
    fun provideMachineDao(
        database: HyloDatabase,
    ): MachineDao = database.machineDao()

    @Provides
    fun provideAgentProfileDao(
        database: HyloDatabase,
    ): AgentProfileDao = database.agentProfileDao()

    @Provides
    fun provideSessionSummaryDao(
        database: HyloDatabase,
    ): SessionSummaryDao = database.sessionSummaryDao()

    @Provides
    fun providePendingSubmissionDao(
        database: HyloDatabase,
    ): PendingSubmissionDao = database.pendingSubmissionDao()

    @Provides
    fun provideHermesInboxDao(
        database: HyloDatabase,
    ): HermesInboxDao = database.hermesInboxDao()

    @Provides
    fun provideSessionTranscriptCacheDao(
        database: HyloDatabase,
    ): SessionTranscriptCacheDao = database.sessionTranscriptCacheDao()

    @Provides
    fun provideChatOrganizationDao(
        database: HyloDatabase,
    ): ChatOrganizationDao = database.chatOrganizationDao()

    @Provides
    @Singleton
    fun provideUserPreferencesDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        produceFile = { context.preferencesDataStoreFile(PREFERENCES_STORE_NAME) },
    )

    @Provides
    @Singleton
    @ChatDraftsDataStore
    fun provideChatDraftsDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        produceFile = { context.preferencesDataStoreFile(CHAT_DRAFTS_STORE_NAME) },
    )

    @Provides
    @Singleton
    @RoutineTemplatesDataStore
    fun provideRoutineTemplatesDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        produceFile = { context.preferencesDataStoreFile(ROUTINE_TEMPLATES_STORE_NAME) },
    )

    @Provides
    @Singleton
    @QuickPhrasesDataStore
    fun provideQuickPhrasesDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        produceFile = { context.preferencesDataStoreFile(QUICK_PHRASES_STORE_NAME) },
    )

    @Provides
    @Singleton
    @MessageFavoritesDataStore
    fun provideMessageFavoritesDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        produceFile = { context.preferencesDataStoreFile(MESSAGE_FAVORITES_STORE_NAME) },
    )
}
