package cz.kuclab.hertzchat.di

import cz.kuclab.hertzchat.network.agent.GerinAgentApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AgentModule {
    @Provides
    @Singleton
    fun provideGerinAgentApi(): GerinAgentApi = GerinAgentApi.production()
}
