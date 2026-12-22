package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.network.agent.features.GerinVaultApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object VaultModule {
    @Provides
    @Singleton
    fun provideGerinVaultApi(): GerinVaultApi = GerinVaultApi.production()
}
