package com.oakstack.mvvmkit.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.oakstack.mvvmkit.domain.Theme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SettingsTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun `the theme is remembered, and one from another version of the app is ignored`() = runTest {
        val preferences = PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "settings.preferences_pb") }
        val settings = DefaultSettingsRepository(preferences)
        assertEquals(Theme.System, settings.theme.first())
        settings.setTheme(Theme.Dark)
        assertEquals(Theme.Dark, DefaultSettingsRepository(preferences).theme.first())
        preferences.edit { it[stringPreferencesKey("theme")] = "HighContrast" }
        assertEquals(Theme.System, settings.theme.first())
    }

    @Test fun `a damaged file does not keep the app from starting`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        context.preferencesDataStoreFile("settings").run {
            parentFile!!.mkdirs()
            writeText("power went out")
        }
        val settings = DefaultSettingsRepository(DataModule.preferences(context))
        assertEquals(Theme.System, settings.theme.first())
        settings.setTheme(Theme.Dark)
        assertEquals(Theme.Dark, settings.theme.first())
    }
}
