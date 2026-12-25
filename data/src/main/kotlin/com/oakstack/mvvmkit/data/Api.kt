package com.oakstack.mvvmkit.data

import com.oakstack.mvvmkit.domain.Fault
import com.oakstack.mvvmkit.domain.Field
import com.oakstack.mvvmkit.domain.Outcome
import com.oakstack.mvvmkit.domain.Problem
import java.io.IOException
import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Tag

@Serializable internal class Credentials(val email: String, val password: String)

@Serializable internal class RefreshRequest(@SerialName("refresh_token") val refreshToken: String)

@Serializable
internal class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long,
)

@Serializable
internal class UserResponse(
    val id: String, val name: String, val email: String, val role: String = "user",
    @SerialName("created_at") val createdAt: Instant,
)

@Serializable internal class ProfileRequest(val name: String, val email: String)

@Serializable internal class ErrorResponse(val errors: Map<String, String> = emptyMap())

/** Calls without a session. They go through a client of their own, see [DataModule]. */
internal interface AuthApi {
    @POST("api/v1/auth/login")
    suspend fun login(@Body credentials: Credentials): TokenResponse

    @POST("api/v1/auth/refresh")
    suspend fun refresh(@Body request: RefreshRequest): TokenResponse

    @GET("api/v1/users/me")
    suspend fun me(@Header("Authorization") authorization: String): UserResponse
}

/**
 * Calls of the signed-in user. [SessionInterceptor] takes care of the token. All it needs is the session in
 * whose name a call is made; without it a call of one user could go out with the token of the next.
 */
internal interface UserApi {
    @GET("api/v1/users/me")
    suspend fun me(@Tag session: Session): UserResponse

    @PUT("api/v1/users/me")
    suspend fun update(@Tag session: Session, @Body profile: ProfileRequest): UserResponse
}

internal class SessionEndedException : IOException("There is no session any more")

/** The one place where exceptions of the network become a [Problem]. */
internal suspend fun <T> outcomeOf(json: Json, block: suspend () -> T): Outcome<T> = try {
    Outcome.Success(block())
} catch (_: SessionEndedException) {
    Outcome.Failure(Problem.SessionEnded)
} catch (_: IOException) {
    Outcome.Failure(Problem.Offline)
} catch (e: HttpException) {
    val faults = if (e.code() == 422) json.faults(e.response()?.errorBody()?.string().orEmpty()) else emptyMap()
    Outcome.Failure(if (faults.isEmpty()) Problem.Server(e.code()) else Problem.Invalid(faults))
} catch (_: SerializationException) {
    // Status 200, but not our server. Hotel WiFi likes to answer everything with its login page.
    Outcome.Failure(Problem.Server(200))
}

private fun Json.faults(body: String): Map<Field, Fault> = try {
    decodeFromString<ErrorResponse>(body).errors.mapNotNull { (name, code) ->
        val field = when (name) {
            "name" -> Field.Name
            "email" -> Field.Email
            else -> return@mapNotNull null
        }
        field to when (code) {
            "taken" -> Fault.Taken
            "missing" -> Fault.Missing
            else -> Fault.Malformed
        }
    }.toMap()
} catch (_: SerializationException) {
    emptyMap()
}
