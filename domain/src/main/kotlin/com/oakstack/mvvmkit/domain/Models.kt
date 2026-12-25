package com.oakstack.mvvmkit.domain

import kotlin.time.Instant

data class User(val uuid: String, val name: String, val email: String, val role: String, val createdAt: Instant)

sealed interface SessionState {
    data object SignedIn : SessionState

    /** [byServer]: the user did not leave himself, so the login screen should say why he is there. */
    data class SignedOut(val byServer: Boolean) : SessionState
}

enum class Theme { System, Light, Dark }

/** What comes back from everything that can fail. An exception would be forgotten by some caller; this is not. */
sealed interface Outcome<out T> {
    data class Success<out T>(val value: T) : Outcome<T>
    data class Failure(val problem: Problem) : Outcome<Nothing>
}

sealed interface Problem {
    /** No answer from the server. Trying again later may help. */
    data object Offline : Problem

    data object WrongCredentials : Problem

    /** The user has to sign in again. The app goes to the login screen by itself. */
    data object SessionEnded : Problem

    data class Invalid(val fields: Map<Field, Fault>) : Problem

    /** An answer that nobody can do anything with, for example status 500. */
    data class Server(val status: Int) : Problem
}

enum class Field { Name, Email, Password }

enum class Fault { Missing, Malformed, Taken }
