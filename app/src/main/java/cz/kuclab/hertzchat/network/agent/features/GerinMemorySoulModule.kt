package cz.kuclab.hertzchat.network.agent.features

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object GerinMemorySoulModule {
    @Provides
    @Singleton
    fun provideGerinMemorySoulApi(): GerinMemorySoulApi = GerinMemorySoulApi.production()
}
