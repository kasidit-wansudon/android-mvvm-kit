package com.oakstack.mvvmkit.domain

import kotlinx.coroutines.flow.Flow

interface SessionRepository {
    val state: Flow<SessionState>

    suspend fun signIn(email: String, password: String): Outcome<Unit>

    /** Works without a network. Removes everything that belongs to the user from the device. */
    suspend fun signOut()
}

interface ProfileRepository {
    /** What the device knows, also without a network. Null while nobody is signed in. */
    val profile: Flow<User?>

    /** Asks the server. A new profile arrives through [profile]. */
    suspend fun refresh(): Outcome<Unit>

    suspend fun update(name: String, email: String): Outcome<Unit>
}

interface SettingsRepository {
    val theme: Flow<Theme>

    suspend fun setTheme(theme: Theme)
}
