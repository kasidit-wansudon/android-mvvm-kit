package com.oakstack.mvvmkit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.oakstack.mvvmkit.domain.Outcome
import com.oakstack.mvvmkit.domain.Problem
import com.oakstack.mvvmkit.domain.ProfileRepository
import com.oakstack.mvvmkit.domain.SessionRepository
import com.oakstack.mvvmkit.domain.SessionState
import com.oakstack.mvvmkit.domain.SettingsRepository
import com.oakstack.mvvmkit.domain.SignIn
import com.oakstack.mvvmkit.domain.Theme
import com.oakstack.mvvmkit.domain.UpdateProfile
import com.oakstack.mvvmkit.domain.User
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Where a request of a screen stands. */
data class Request(val running: Boolean = false, val problem: Problem? = null, val done: Boolean = false)

/** Runs one request at a time. A second tap on the button while it runs does nothing. */
private fun MutableStateFlow<Request>.launchIn(model: ViewModel, block: suspend () -> Outcome<Unit>) {
    if (value.running) return
    value = Request(running = true)
    model.viewModelScope.launch {
        value = when (val outcome = block()) {
            is Outcome.Success -> Request(done = true)
            is Outcome.Failure -> Request(problem = outcome.problem)
        }
    }
}

// The database goes on for five seconds after the last screen has left, which bridges a rotation.
private fun <T> Flow<T>.stateIn(model: ViewModel, initial: T): StateFlow<T> =
    stateIn(model.viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

@HiltViewModel
class AppViewModel @Inject constructor(sessions: SessionRepository, settings: SettingsRepository) : ViewModel() {
    /** Null until the database has answered. Showing the login screen in the meantime would be a lie. */
    val session: StateFlow<SessionState?> = sessions.state.stateIn(this, null)
    val theme: StateFlow<Theme> = settings.theme.stateIn(this, Theme.System)
}

@HiltViewModel
class LoginViewModel @Inject constructor(private val signIn: SignIn, private val saved: SavedStateHandle) : ViewModel() {
    /** Survives the end of the process. The password does not, it would be written to the disk. */
    val email: StateFlow<String> = saved.getStateFlow("email", "")
    val password = MutableStateFlow("")
    private val _request = MutableStateFlow(Request())
    val request = _request.asStateFlow()

    fun setEmail(email: String) = saved.set("email", email)

    fun submit() = _request.launchIn(this) { signIn(email.value, password.value) }
}

data class ProfileState(val user: User? = null, val refresh: Request = Request(), val theme: Theme = Theme.System)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val sessions: SessionRepository,
    private val profiles: ProfileRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val refresh = MutableStateFlow(Request())
    val state = combine(profiles.profile, refresh, settings.theme, ::ProfileState).stateIn(this, ProfileState())

    init {
        refresh()
    }

    fun refresh() = refresh.launchIn(this) { profiles.refresh() }

    fun signOut() {
        viewModelScope.launch { sessions.signOut() }
    }

    fun setTheme(theme: Theme) {
        viewModelScope.launch { settings.setTheme(theme) }
    }
}

@HiltViewModel
class EditProfileViewModel @Inject constructor(
    profiles: ProfileRepository,
    private val updateProfile: UpdateProfile,
    private val saved: SavedStateHandle,
) : ViewModel() {
    /** Null until the profile is read. From then on it belongs to the user, whatever a refresh brings. */
    val name: StateFlow<String?> = saved.getStateFlow("name", null)
    val email: StateFlow<String?> = saved.getStateFlow("email", null)
    private val _request = MutableStateFlow(Request())
    val request = _request.asStateFlow()

    init {
        if (name.value == null) {
            viewModelScope.launch {
                val user = profiles.profile.filterNotNull().first()
                saved["name"] = user.name
                saved["email"] = user.email
            }
        }
    }

    fun setName(name: String) = saved.set("name", name)

    fun setEmail(email: String) = saved.set("email", email)

    fun submit() = _request.launchIn(this) { updateProfile(name.value.orEmpty(), email.value.orEmpty()) }
}
