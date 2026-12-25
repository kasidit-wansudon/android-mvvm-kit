package com.oakstack.mvvmkit.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.oakstack.mvvmkit.domain.ProfileRepository
import com.oakstack.mvvmkit.domain.SessionRepository
import com.oakstack.mvvmkit.domain.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlin.time.Clock
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.create

/** Address of the server with a slash at the end. The app provides it. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApiUrl

@Module
@InstallIn(SingletonComponent::class)
internal abstract class DataModule {
    @Binds abstract fun sessions(it: DefaultSessionRepository): SessionRepository
    @Binds abstract fun profiles(it: DefaultProfileRepository): ProfileRepository
    @Binds abstract fun settings(it: DefaultSettingsRepository): SettingsRepository
    @Binds abstract fun vault(it: KeystoreVault): Vault

    companion object {
        @Provides fun clock(): Clock = Clock.System

        @Provides @Singleton fun json() = Json { ignoreUnknownKeys = true } // the server may learn new fields before the app

        @Provides @Singleton fun database(@ApplicationContext context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "app.db").setDriver(AndroidSQLiteDriver()).build()

        @Provides fun sessionDao(database: AppDatabase): SessionDao = database.sessions()

        @Provides @Singleton fun preferences(@ApplicationContext context: Context) =
            PreferenceDataStoreFactory.create(ReplaceFileCorruptionHandler { emptyPreferences() }) { context.preferencesDataStoreFile("settings") }

        @Provides @Singleton fun authApi(@ApiUrl url: String, json: Json): AuthApi = retrofit(url, json, OkHttpClient())

        /**
         * Not the client of [authApi] with an interceptor added: such a copy shares its dispatcher, which lets
         * only five requests to one server run. Five that wait for a new token would keep the request that
         * fetches it from ever starting.
         */
        @Provides @Singleton fun userApi(@ApiUrl url: String, json: Json, interceptor: SessionInterceptor): UserApi =
            retrofit(url, json, OkHttpClient.Builder().addInterceptor(interceptor).build())

        private inline fun <reified T : Any> retrofit(url: String, json: Json, client: OkHttpClient): T = Retrofit.Builder()
            .baseUrl(url)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create()
    }
}
