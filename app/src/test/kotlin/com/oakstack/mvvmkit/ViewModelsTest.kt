package com.oakstack.mvvmkit

import androidx.lifecycle.SavedStateHandle
import com.oakstack.mvvmkit.domain.Fault
import com.oakstack.mvvmkit.domain.Field
import com.oakstack.mvvmkit.domain.Outcome
import com.oakstack.mvvmkit.domain.Problem
import com.oakstack.mvvmkit.domain.ProfileRepository
import com.oakstack.mvvmkit.domain.SessionRepository
import com.oakstack.mvvmkit.domain.SessionState
import com.oakstack.mvvmkit.domain.SignIn
import com.oakstack.mvvmkit.domain.UpdateProfile
import com.oakstack.mvvmkit.domain.User
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The view models know only interfaces, so no Android, no server and no Hilt are needed here. */
@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelsTest {
    private var answer = CompletableDeferred<Outcome<Unit>>()
    private val calls = mutableListOf<String>()

    private val sessions = object : SessionRepository {
        override val state = emptyFlow<SessionState>()
        override suspend fun signIn(email: String, password: String): Outcome<Unit> {
            calls += "$email/$password"
            return answer.await()
        }
        override suspend fun signOut() = Unit
    }
    private val profiles = object : ProfileRepository {
        override val profile = MutableStateFlow<User?>(null)
        override suspend fun refresh() = answer.await()
        override suspend fun update(name: String, email: String): Outcome<Unit> {
            calls += "$name/$email"
            return answer.await()
        }
    }
    private val mali = User("1", "Mali", "mali@example.com", "user", Instant.fromEpochSeconds(0))

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test fun `a second tap while signing in sends nothing`() {
        val model = LoginViewModel(SignIn(sessions), SavedStateHandle())
        model.setEmail("mali@example.com")
        model.password.value = "pw"
        model.submit()
        model.submit()
        assertTrue(model.request.value.running)
        assertEquals(listOf("mali@example.com/pw"), calls)

        answer.complete(Outcome.Failure(Problem.WrongCredentials))
        assertEquals(Request(problem = Problem.WrongCredentials), model.request.value)
        answer = CompletableDeferred(Outcome.Success(Unit))
        model.submit()
        assertEquals(Request(done = true), model.request.value)
    }

    @Test fun `the e-mail is kept when the process ends, the password is not`() {
        val saved = SavedStateHandle()
        LoginViewModel(SignIn(sessions), saved).run {
            setEmail("mali@example.com")
            password.value = "secret"
        }
        assertEquals(setOf("email"), saved.keys())
        assertEquals("mali@example.com", LoginViewModel(SignIn(sessions), saved).email.value)
    }

    @Test fun `what the user has typed is not replaced by a new profile`() {
        val saved = SavedStateHandle()
        val model = EditProfileViewModel(profiles, UpdateProfile(profiles), saved)
        assertNull(model.name.value)
        profiles.profile.value = mali
        assertEquals("Mali", model.name.value)
        model.setName("Mali S")
        profiles.profile.value = mali.copy(name = "Changed elsewhere")
        assertEquals("Mali S", model.name.value)
        val afterProcessDeath = EditProfileViewModel(profiles, UpdateProfile(profiles), saved)
        assertEquals("Mali S" to "mali@example.com", afterProcessDeath.name.value to afterProcessDeath.email.value)
    }

    @Test fun `a form with a mistake stays open and sends nothing`() {
        profiles.profile.value = mali
        val model = EditProfileViewModel(profiles, UpdateProfile(profiles), SavedStateHandle())
        model.setName(" ")
        model.submit()
        assertEquals(Problem.Invalid(mapOf(Field.Name to Fault.Missing)), model.request.value.problem)
        assertFalse(model.request.value.done)
        assertEquals(emptyList(), calls)
    }
}
