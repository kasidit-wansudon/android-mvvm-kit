package com.oakstack.mvvmkit.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.oakstack.mvvmkit.domain.Outcome
import com.oakstack.mvvmkit.domain.Problem
import com.oakstack.mvvmkit.domain.ProfileRepository
import com.oakstack.mvvmkit.domain.SessionRepository
import com.oakstack.mvvmkit.domain.SessionState
import com.oakstack.mvvmkit.domain.SettingsRepository
import com.oakstack.mvvmkit.domain.Theme
import com.oakstack.mvvmkit.domain.User
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Instant
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

internal class DefaultSessionRepository @Inject constructor(
    private val store: SessionStore,
    private val api: AuthApi,
    private val json: Json,
) : SessionRepository {
    override val state = combine(store.id, store.endedByServer) { id, endedByServer ->
        if (id != null) SessionState.SignedIn else SessionState.SignedOut(endedByServer)
    }.distinctUntilChanged()

    override suspend fun signIn(email: String, password: String): Outcome<Unit> {
        val outcome = outcomeOf(json) {
            val tokens = api.login(Credentials(email, password))
            // A session without its user would leave the first screen empty when the network fails here.
            store.begin(api.me("Bearer ${tokens.accessToken}"), tokens)
        }
        return if (outcome == Outcome.Failure(Problem.Server(401))) Outcome.Failure(Problem.WrongCredentials) else outcome
    }

    override suspend fun signOut() = store.signOut()
}

@Singleton
internal class DefaultProfileRepository @Inject constructor(
    private val store: SessionStore,
    private val dao: SessionDao,
    private val api: UserApi,
    private val json: Json,
) : ProfileRepository {
    // One after the other. An answer to refresh() that was made before an update() but arrives after it
    // would bring the old name back.
    private val oneAtATime = Mutex()

    override val profile = store.user.map { row ->
        row?.run { User(uuid, name, email, role, Instant.fromEpochMilliseconds(createdAt)) }
    }.distinctUntilChanged()

    override suspend fun refresh() = fetch { api.me(it) }

    override suspend fun update(name: String, email: String) = fetch { api.update(it, ProfileRequest(name, email)) }

    private suspend fun fetch(call: suspend (Session) -> UserResponse): Outcome<Unit> = outcomeOf(json) {
        // Before the lock: whoever has signed in while this waited for its turn did not ask for it.
        val session = store.current() ?: throw SessionEndedException()
        oneAtATime.withLock {
            val user = call(session)
            if (dao.updateUser(session.id, user.name, user.email, user.role) == 0) throw SessionEndedException()
        }
    }
}

internal class DefaultSettingsRepository @Inject constructor(private val preferences: DataStore<Preferences>) : SettingsRepository {
    override val theme = preferences.data
        .map { stored -> Theme.entries.find { it.name == stored[THEME] } ?: Theme.System }
        .distinctUntilChanged()

    override suspend fun setTheme(theme: Theme) {
        preferences.edit { it[THEME] = theme.name }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme")
    }
}
