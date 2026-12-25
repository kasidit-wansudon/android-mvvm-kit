package com.oakstack.mvvmkit.data

import android.app.Application
import com.oakstack.mvvmkit.domain.Fault
import com.oakstack.mvvmkit.domain.Field
import com.oakstack.mvvmkit.domain.Outcome
import com.oakstack.mvvmkit.domain.Problem
import com.oakstack.mvvmkit.domain.SessionState
import com.oakstack.mvvmkit.server.DevServer
import java.security.SecureRandom
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private const val MALI = "mali@example.com"
private const val REFRESH = "POST /api/v1/auth/refresh"

/** The data layer with its real clients and database against the real rules of [DevServer]. */
@RunWith(RobolectricTestRunner::class)
class SessionTest {
    private class MovableClock : Clock {
        @Volatile var now = Instant.fromEpochSeconds(1_800_000_000)
        override fun now() = now
    }

    /** The Android Keystore does not exist outside of Android. The same cipher with a key in memory. */
    private class TestVault : Vault {
        var key = ByteArray(32).also(SecureRandom()::nextBytes)
        override fun seal(text: String) = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
            iv + doFinal(text.encodeToByteArray())
        }
        override fun open(sealed: ByteArray) = runCatching {
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed, 0, 12))
                doFinal(sealed, 12, sealed.size - 12).decodeToString()
            }
        }.getOrNull()
    }

    private val context: Application = RuntimeEnvironment.getApplication()
    private val clock = MovableClock()
    private val vault = TestVault()
    private val server = DevServer(accessTokenLife = 60.seconds, clock = clock)
    private val json = DataModule.json()
    private val database = DataModule.database(context)
    private val dao = database.sessions()
    private val authApi = DataModule.authApi(server.url, json)
    private val store = SessionStore(dao, vault, clock)
    private val userApi = DataModule.userApi(server.url, json, SessionInterceptor(Tokens(store, authApi, clock)))
    private val sessions = DefaultSessionRepository(store, authApi, json)
    private val profiles = DefaultProfileRepository(store, dao, userApi, json)

    init {
        server.addAccount("Mali", MALI, "pw")
        server.addAccount("Somchai", "somchai@example.com", "pw")
    }

    // An exception on a thread of OkHttp ends an Android app, but a test does not notice it by itself.
    private val crashes = ConcurrentLinkedQueue<Throwable>()

    @BeforeTest fun watchThreads() = Thread.setDefaultUncaughtExceptionHandler { _, e -> crashes += e }

    @AfterTest fun close() {
        server.close()
        database.close()
        Thread.setDefaultUncaughtExceptionHandler(null)
        assertEquals(emptyList(), crashes.toList())
    }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(20.seconds) { block() } }

    private suspend fun signIn(email: String = MALI) = assertEquals(OK, sessions.signIn(email, "pw"))
    private fun refreshes() = server.requests.count { it.startsWith(REFRESH) }

    /** Holds back the first answer to this request until the test says go. */
    private inner class Hold(private val request: String) {
        private val ready = CountDownLatch(1)
        private val go = CountDownLatch(1)
        init {
            server.beforeSending = {
                if (it == request && ready.count > 0) {
                    ready.countDown()
                    go.await(15, TimeUnit.SECONDS)
                }
            }
        }
        fun awaitAnswer() = assertTrue(ready.await(15, TimeUnit.SECONDS))
        fun release() = go.countDown()
    }

    // Refreshing

    @Test fun `twenty requests with an expired token refresh it once`() = test {
        signIn()
        val session = store.current()!!
        server.expireAccessTokens() // only the server knows
        (1..20).map { async(Dispatchers.IO) { userApi.me(session) } }.awaitAll()
        assertEquals(1, refreshes())

        clock.now += 56.seconds // both know that it is about to end
        (1..20).map { async(Dispatchers.IO) { userApi.me(session) } }.awaitAll()
        assertEquals(2, refreshes())
        assertEquals(SessionState.SignedIn, sessions.state.first())
    }

    @Test fun `a token is used as long as it is valid`() = test {
        signIn()
        clock.now += 54.seconds
        assertEquals(OK, profiles.refresh())
        assertEquals(0, refreshes())
        assertEquals(1, server.requests.count { it == "GET /api/v1/users/me 200" } - 1, "one from signing in, one now")
    }

    @Test fun `closing the screen during a refresh does not sign out`() = test {
        signIn()
        server.expireAccessTokens()
        val hold = Hold(REFRESH)
        val request = async(Dispatchers.IO) { profiles.refresh() }
        hold.awaitAnswer()
        request.cancel()
        hold.release()
        assertEquals(OK, profiles.refresh())
        assertEquals(1, refreshes())
    }

    @Test fun `a broken server or network does not sign out`() = test {
        signIn()
        server.expireAccessTokens()
        for (status in listOf(500, 503, 429, 200)) {
            server.brokenWith = status
            clock.now += 60.seconds // otherwise the first answer would be the 401 of the profile
            assertEquals(Outcome.Failure(Problem.Offline), profiles.refresh(), "refresh answered with $status")
        }
        assertEquals(SessionState.SignedIn, sessions.state.first())
        server.brokenWith = null
        assertEquals(OK, profiles.refresh())
    }

    @Test fun `when the server ends the session, everything is removed`() = test {
        signIn()
        server.endAllSessions()
        assertEquals(Outcome.Failure(Problem.SessionEnded), profiles.refresh())
        assertEquals(SessionState.SignedOut(byServer = true), sessions.state.first())
        assertNull(profiles.profile.first())
        assertEquals(Outcome.Failure(Problem.SessionEnded), profiles.refresh())
        signIn()
        sessions.signOut()
        assertEquals(SessionState.SignedOut(byServer = false), sessions.state.first())
    }

    // Answers that come too late

    @Test fun `signing out during a refresh is final`() = test {
        signIn()
        server.expireAccessTokens()
        val hold = Hold(REFRESH)
        val request = async(Dispatchers.IO) { profiles.refresh() }
        hold.awaitAnswer()
        sessions.signOut()
        hold.release()
        assertEquals(Outcome.Failure(Problem.SessionEnded), request.await())
        assertNull(dao.session())
        assertEquals(SessionState.SignedOut(byServer = false), sessions.state.first())
        assertEquals("$REFRESH 200", server.requests.last(), "nothing more is sent in the name of the user")
    }

    @Test fun `the new tokens of the last user do not go to the next`() = test {
        signIn()
        server.expireAccessTokens()
        val hold = Hold(REFRESH)
        val request = async(Dispatchers.IO) { profiles.refresh() }
        hold.awaitAnswer()
        signIn("somchai@example.com") // without signing out, which has to be enough
        hold.release()
        assertEquals(Outcome.Failure(Problem.SessionEnded), request.await())
        assertEquals(OK, profiles.refresh())
        assertEquals("Somchai", profiles.profile.first()?.name)
    }

    @Test fun `the profile of the last user does not land in the account of the next`() = test {
        signIn()
        val hold = Hold("GET /api/v1/users/me")
        val request = async(Dispatchers.IO) { profiles.refresh() }
        hold.awaitAnswer()
        val waiting = async(Dispatchers.IO) { profiles.update("Mali Srisuk", MALI) } // until the first request is done
        withTimeoutOrNull(500) { waiting.join() }
        sessions.signOut()
        signIn("somchai@example.com")
        hold.release()
        assertEquals(List(2) { Outcome.Failure(Problem.SessionEnded) }, awaitAll(request, waiting))
        assertEquals(0, server.requests.count { it.startsWith("PUT") })
        assertEquals("Somchai", profiles.profile.first()?.name)
    }

    @Test fun `a change of the last user is not repeated in the name of the next`() = test {
        signIn()
        server.expireAccessTokens()
        val hold = Hold("PUT /api/v1/users/me")
        val request = async(Dispatchers.IO) { profiles.update("Mali Srisuk", MALI) }
        hold.awaitAnswer() // it is 401, so the app will try once more
        signIn("somchai@example.com")
        hold.release()
        assertEquals(Outcome.Failure(Problem.SessionEnded), request.await())
        assertEquals(OK, profiles.refresh())
        assertEquals("Somchai", profiles.profile.first()?.name)
        assertEquals(1, server.requests.count { it.startsWith("PUT") })
    }

    @Test fun `an old profile does not overwrite a change`() = test {
        signIn()
        val hold = Hold("GET /api/v1/users/me")
        val refresh = async(Dispatchers.IO) { profiles.refresh() }
        hold.awaitAnswer()
        val update = async(Dispatchers.IO) { profiles.update("Mali Srisuk", MALI) }
        withTimeoutOrNull(500) { update.join() } // it could overtake the old answer now
        hold.release()
        assertEquals(listOf(OK, OK), awaitAll(refresh, update))
        assertEquals("Mali Srisuk", profiles.profile.first()?.name)
    }

    // Signing in and changing

    @Test fun `signing in is all or nothing`() = test {
        assertEquals(Outcome.Failure(Problem.WrongCredentials), sessions.signIn(MALI, "wrong"))
        server.beforeSending = { if ("login" in it) server.brokenWith = 500 }
        assertEquals(Outcome.Failure(Problem.Server(500)), sessions.signIn(MALI, "pw"))
        assertEquals(SessionState.SignedOut(byServer = false), sessions.state.first())
        server.beforeSending = {}
        server.brokenWith = 200 // the login page of a hotel
        assertEquals(Outcome.Failure(Problem.Server(200)), sessions.signIn(MALI, "pw"))
        server.close()
        assertEquals(Outcome.Failure(Problem.Offline), sessions.signIn(MALI, "pw"))
    }

    @Test fun `the profile is there without a network`() = test {
        signIn()
        server.close()
        assertEquals(Outcome.Failure(Problem.Offline), profiles.refresh())
        assertEquals("Mali" to MALI, profiles.profile.first()?.let { it.name to it.email })
    }

    @Test fun `the server's objections reach the right field and change nothing`() = test {
        signIn()
        val outcome = profiles.update("Mali", "somchai@example.com")
        assertEquals(Outcome.Failure(Problem.Invalid(mapOf(Field.Email to Fault.Taken))), outcome)
        assertEquals(MALI, profiles.profile.first()?.email)
    }

    // On the disk

    @Test fun `no token is readable in the files of the database`() = test {
        signIn()
        val session = assertNotNull(store.current())
        val files = context.getDatabasePath("app.db").parentFile!!.listFiles()!!.filter { it.name.startsWith("app.db") }
        val content = files.joinToString("") { it.readBytes().toString(Charsets.ISO_8859_1) }
        assertTrue(MALI in content, "looks at the right files")
        assertFalse(session.accessToken in content)
        assertFalse(session.refreshToken in content)
    }

    @Test fun `without the key the user signs in again`() = test {
        signIn()
        vault.key = ByteArray(32)
        val afterRestart = SessionStore(dao, vault, clock)
        assertNull(afterRestart.current())
        assertTrue(afterRestart.endedByServer.value)
        assertNull(dao.session())
        signIn()
    }

    private companion object {
        val OK = Outcome.Success(Unit)
    }
}
