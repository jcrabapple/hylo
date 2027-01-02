package app.pixelmark.hylo.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.core.network.di.HyloAppVersion
import app.pixelmark.hylo.ui.chat.voice.HyloLocalTtsController
import app.pixelmark.hylo.ui.chat.voice.TtsEngine
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    /**
     * The installed app version, announced to the gateway in `client.hello` next to the client
     * name and kind (`W2-D2`). `BuildConfig` only exists in `:app`, so the binding lives here.
     */
    @Provides
    @Singleton
    @HyloAppVersion
    fun provideHyloAppVersion(): String = BuildConfig.VERSION_NAME

    @Provides
    @Singleton
    fun provideLocalTtsEngine(
        @ApplicationContext context: Context,
    ): TtsEngine = HyloLocalTtsController(context)
}
