package app.pixelmark.hylo.core.security.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.core.security.KeystoreCredentialVault
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {

    @Binds
    @Singleton
    abstract fun bindCredentialVault(
        impl: KeystoreCredentialVault,
    ): CredentialVault
}
