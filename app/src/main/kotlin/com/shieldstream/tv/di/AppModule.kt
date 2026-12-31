package com.shieldstream.tv.di

import com.shieldstream.tv.BuildConfig
import com.shieldstream.tv.data.security.TokenStore
import com.shieldstream.tv.domain.ApiService
import com.shieldstream.tv.domain.SelectedContentHolder
import com.shieldstream.tv.domain.TraktCredentials
import com.shieldstream.tv.domain.AppVersion
import com.shieldstream.tv.domain.UpdateDiagnostics
import com.shieldstream.tv.media.diagnostics.PlaybackReport
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideSelectedContentHolder(): SelectedContentHolder = SelectedContentHolder()

    @Provides
    @Singleton
    fun provideAppVersion(): AppVersion =
        AppVersion(
            name = BuildConfig.VERSION_NAME,
            code = BuildConfig.VERSION_CODE.toLong(),
            applicationId = BuildConfig.APPLICATION_ID,
        )

    @Provides
    @Singleton
    fun provideUpdateDiagnostics(report: dagger.Lazy<PlaybackReport>): UpdateDiagnostics =
        UpdateDiagnostics { event, installed, available, problem -> report.get().recordUpdate(event, installed, available, problem) }

    @Provides
    @Singleton
    fun provideTraktCredentials(store: TokenStore): TraktCredentials =
        TraktCredentials(BuildConfig.TRAKT_CLIENT_ID, BuildConfig.TRAKT_REDIRECT_URI) {
            store.getSecret(TokenStore.keyNameFor(ApiService.TRAKT))
        }
}
