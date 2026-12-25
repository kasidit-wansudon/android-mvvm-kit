package com.oakstack.mvvmkit.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest

class UseCasesTest {
    private val sent = mutableListOf<List<String>>()

    private val signIn = SignIn(object : SessionRepository {
        override val state = emptyFlow<SessionState>()
        override suspend fun signIn(email: String, password: String) = Outcome.Success(Unit).also { sent += listOf(email, password) }
        override suspend fun signOut() = Unit
    })

    private val updateProfile = UpdateProfile(object : ProfileRepository {
        override val profile = emptyFlow<User?>()
        override suspend fun refresh() = Outcome.Success(Unit)
        override suspend fun update(name: String, email: String) = Outcome.Success(Unit).also { sent += listOf(name, email) }
    })

    private fun faults(outcome: Outcome<Unit>) = ((outcome as Outcome.Failure).problem as Problem.Invalid).fields

    @Test fun `mistakes are reported together and before anything is sent`() = runTest {
        assertEquals(mapOf(Field.Email to Fault.Missing, Field.Password to Fault.Missing), faults(signIn(" ", "")))
        assertEquals(mapOf(Field.Name to Fault.Missing, Field.Email to Fault.Malformed), faults(updateProfile(" ", "a@b")))
        assertEquals(emptyList(), sent)
    }

    @Test fun `typing mistakes in addresses`() = runTest {
        for (address in listOf("mali", "mali@", "@example.com", "mali@example", "mali@example.", "ma li@example.com", "a@b@c.com")) {
            assertEquals(mapOf(Field.Email to Fault.Malformed), faults(signIn(address, "x")), address)
        }
    }

    @Test fun `spaces around are removed, but never from a password`() = runTest {
        signIn(" mali+app@mail.example.co.th ", " secret ")
        updateProfile("  Mali   Srisuk ", "mali@example.com ")
        assertEquals(
            listOf(listOf("mali+app@mail.example.co.th", " secret "), listOf("Mali Srisuk", "mali@example.com")), sent,
        )
    }
}
