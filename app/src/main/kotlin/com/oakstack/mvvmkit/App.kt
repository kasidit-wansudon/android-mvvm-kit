package com.oakstack.mvvmkit

import android.app.Application
import com.oakstack.mvvmkit.data.ApiUrl
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.components.SingletonComponent

@HiltAndroidApp
class App : Application()

@Module
@InstallIn(SingletonComponent::class)
object ApiUrlModule {
    @Provides @ApiUrl fun apiUrl(): String = BuildConfig.API_URL
}
