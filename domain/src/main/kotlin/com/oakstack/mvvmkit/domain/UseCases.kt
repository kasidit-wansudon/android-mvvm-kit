package com.oakstack.mvvmkit.domain

import javax.inject.Inject

// Only for what more than one screen or repository would have to know. A use case that just calls a
// repository is a detour; the view models call those directly.

class SignIn @Inject constructor(private val sessions: SessionRepository) {
    suspend operator fun invoke(email: String, password: String): Outcome<Unit> {
        val address = email.trim()
        val faults = buildMap {
            emailFault(address)?.let { put(Field.Email, it) }
            // Nothing more: rules for the length belong to registration, old passwords may be shorter.
            if (password.isEmpty()) put(Field.Password, Fault.Missing)
        }
        return if (faults.isEmpty()) sessions.signIn(address, password) else Outcome.Failure(Problem.Invalid(faults))
    }
}

class UpdateProfile @Inject constructor(private val profiles: ProfileRepository) {
    suspend operator fun invoke(name: String, email: String): Outcome<Unit> {
        val cleanName = name.trim().replace(WHITESPACE, " ")
        val address = email.trim()
        val faults = buildMap {
            if (cleanName.isEmpty()) put(Field.Name, Fault.Missing)
            emailFault(address)?.let { put(Field.Email, it) }
        }
        return if (faults.isEmpty()) profiles.update(cleanName, address) else Outcome.Failure(Problem.Invalid(faults))
    }
}

/** Finds typing mistakes. Whether the address exists, only a mail to it can tell. */
private fun emailFault(address: String): Fault? = when {
    address.isEmpty() -> Fault.Missing
    !EMAIL.matches(address) -> Fault.Malformed
    else -> null
}

private val EMAIL = Regex("""[^\s@]+@[^\s@.]+(\.[^\s@.]+)+""")
private val WHITESPACE = Regex("""\s+""")
