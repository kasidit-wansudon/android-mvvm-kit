package com.oakstack.mvvmkit.data

import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Interceptor
import okhttp3.Response
import retrofit2.HttpException

/** A sign-in on this device with its current tokens. */
internal class Session(val id: Long, val accessToken: String, val refreshToken: String, val expiresAt: Instant)

/** Keeps the session in the database. Everybody asks here, so there is no second copy that could be out of date. */
@Singleton
internal class SessionStore @Inject constructor(
    private val dao: SessionDao,
    private val vault: Vault,
    private val clock: Clock,
) {
    /** True from the moment the server or a lost key has ended a session until the next sign-in. */
    val endedByServer = MutableStateFlow(false)

    val id = dao.sessionId()
    val user = dao.user()

    // Decrypting takes the Keystore some milliseconds, and every request needs the token.
    @Volatile private var lastRead: Pair<ByteArray, Session>? = null

    suspend fun current(): Session? {
        val row = dao.session() ?: return null
        lastRead?.let { (sealed, session) -> if (session.id == row.id && sealed.contentEquals(row.accessToken)) return session }
        val accessToken = vault.open(row.accessToken)
        val refreshToken = vault.open(row.refreshToken)
        if (accessToken == null || refreshToken == null) {
            end(row.id)
            return null
        }
        return Session(row.id, accessToken, refreshToken, Instant.fromEpochMilliseconds(row.expiresAt))
            .also { lastRead = row.accessToken to it }
    }

    suspend fun begin(user: UserResponse, tokens: TokenResponse) {
        val row = UserRow(0, user.id, user.name, user.email, user.role, user.createdAt.toEpochMilliseconds())
        dao.begin(row) { userId ->
            SessionRow(0, userId, vault.seal(tokens.accessToken), vault.seal(tokens.refreshToken), tokens.expiresAt())
        }
        endedByServer.value = false
    }

    /** False if the session has ended in the meantime. */
    suspend fun renew(id: Long, tokens: TokenResponse): Boolean =
        dao.renew(id, vault.seal(tokens.accessToken), vault.seal(tokens.refreshToken), tokens.expiresAt()) > 0

    /** The user did not want this. */
    suspend fun end(id: Long) {
        if (dao.end(id) > 0) endedByServer.value = true
    }

    suspend fun signOut() {
        dao.deleteUsers()
        lastRead = null
    }

    private fun TokenResponse.expiresAt() = (clock.now() + expiresIn.seconds).toEpochMilliseconds()
}

/**
 * Hands out access tokens and gets new ones, never two at the same time.
 *
 * A refresh token works once. If five requests find out together that their token has expired and each asks
 * for a new one, the server sees a used refresh token four times, takes it for stolen and ends the session.
 */
@Singleton
internal class Tokens @Inject constructor(
    private val store: SessionStore,
    private val api: AuthApi,
    private val clock: Clock,
) {
    private val refreshing = Mutex()

    /**
     * @param sessionId only a token of this session is any good. Somebody else may have signed in meanwhile.
     * @param rejected a token that the server did not accept, although it should still be valid here
     * @throws SessionEndedException if the user has to sign in again
     * @throws IOException if no new token could be fetched now. The session stays.
     */
    suspend fun valid(sessionId: Long, rejected: String? = null): String {
        usable(session(sessionId), rejected)?.let { return it }
        return refreshing.withLock {
            // Whoever had the lock before may have brought a new token already.
            val session = session(sessionId)
            usable(session, rejected) ?: refresh(session)
        }
    }

    private suspend fun session(id: Long): Session = store.current()?.takeIf { it.id == id } ?: throw SessionEndedException()

    private fun usable(session: Session, rejected: String?): String? =
        session.accessToken.takeIf { it != rejected && clock.now() < session.expiresAt - ON_THE_WAY }

    private suspend fun refresh(session: Session): String {
        val tokens = try {
            api.refresh(RefreshRequest(session.refreshToken))
        } catch (e: HttpException) {
            // Only a clear no ends the session. A broken server must not sign out everybody.
            if (e.code() != 400 && e.code() != 401) throw IOException("The server cannot refresh now", e)
            store.end(session.id)
            throw SessionEndedException()
        }
        if (!store.renew(session.id, tokens)) throw SessionEndedException()
        return tokens.accessToken
    }

    private companion object {
        /** A token that expires while the request is under way is of no use. */
        val ON_THE_WAY = 5.seconds
    }
}

/**
 * Puts the token into every request, and repeats a request once if the server does not accept it.
 *
 * It blocks a thread of OkHttp, not of the app. That has a welcome effect: when a screen is closed and its
 * request cancelled, a refresh that has begun still ends and its new refresh token is stored. Otherwise the
 * old one would be used up, the new one lost, and the user signed out.
 */
internal class SessionInterceptor @Inject constructor(private val tokens: Tokens) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val session = checkNotNull(chain.request().tag(Session::class.java)) { "The call needs a @Tag parameter with the session" }
        val token = token(session)
        val response = chain.proceedWith(token)
        if (response.code != 401) return response
        response.close()
        return chain.proceedWith(token(session, rejected = token))
    }

    private fun token(session: Session, rejected: String? = null): String = try {
        runBlocking { tokens.valid(session.id, rejected) }
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        // OkHttp passes on only an IOException. Anything else, like an answer that is no JSON, would end the process.
        throw IOException("No token", e)
    }

    private fun Interceptor.Chain.proceedWith(token: String) =
        proceed(request().newBuilder().header("Authorization", "Bearer $token").build())
}
