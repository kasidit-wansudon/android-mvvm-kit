package com.oakstack.mvvmkit.server

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * The API of the README, in memory. For trying the app and for the tests; not for the internet.
 *
 * It is as strict as a good server should be: an access token lives for a short time, and a refresh token
 * works once. If one comes a second time it may have been stolen, and the whole session ends. An app that
 * refreshes twice at the same moment is thrown out here, and not only in production.
 */
class DevServer(
    port: Int = 0,
    private val accessTokenLife: Duration = 1.minutes,
    private val clock: Clock = Clock.System,
    private val log: (String) -> Unit = {},
) : AutoCloseable {

    private class Account(val uuid: String, var name: String, var email: String, val password: String, val role: String, val createdAt: Instant)
    private class Session(val account: Account) {
        var accessToken = ""
        var expiresAt = Instant.DISTANT_PAST
        var refreshToken = ""
        val usedRefreshTokens = mutableSetOf<String>()
    }
    private class Answer(val status: Int, val body: JsonObject? = null)

    private val accounts = mutableListOf<Account>()
    private val sessions = mutableListOf<Session>()
    private val executor = Executors.newCachedThreadPool()
    private val http = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0) // this computer only

    /** For example `GET /api/v1/users/me 200`, in the order of the answers. */
    val requests = ConcurrentLinkedQueue<String>()

    /** While set, everything is answered with this status and an empty body. */
    @Volatile var brokenWith: Int? = null

    /** Runs when the answer to a request like `GET /api/v1/users/me` is ready. Blocking here delays it on its way. */
    @Volatile var beforeSending: (request: String) -> Unit = {}

    val url: String get() = "http://127.0.0.1:${http.address.port}/"

    init {
        http.createContext("/", ::handle)
        http.executor = executor
        http.start()
    }

    fun addAccount(name: String, email: String, password: String, role: String = "user") = synchronized(this) {
        accounts += Account(UUID.randomUUID().toString(), name, email, password, role, clock.now())
    }

    /** As if their time was over, although the app still believes in them. */
    fun expireAccessTokens() = synchronized(this) { sessions.forEach { it.expiresAt = Instant.DISTANT_PAST } }

    /** What an administrator does who signs somebody out everywhere. */
    fun endAllSessions() = synchronized(this) { sessions.clear() }

    override fun close() {
        http.stop(0)
        executor.shutdownNow()
    }

    private fun handle(exchange: HttpExchange) = exchange.use {
        val route = "${exchange.requestMethod} ${exchange.requestURI.path}"
        val body = exchange.requestBody.readBytes().decodeToString()
        val token = exchange.requestHeaders.getFirst("Authorization")?.removePrefix("Bearer ")
        val answer = brokenWith?.let { status -> Answer(status) } ?: try {
            synchronized(this) { answer(route, body, token) }
        } catch (_: SerializationException) {
            Answer(400)
        } catch (_: IllegalArgumentException) {
            Answer(400)
        }
        "$route ${answer.status}".let {
            requests += it
            log(it)
        }
        beforeSending(route)
        val bytes = answer.body?.toString()?.encodeToByteArray()
        exchange.responseHeaders["Content-Type"] = "application/json"
        exchange.sendResponseHeaders(answer.status, bytes?.size?.toLong() ?: -1)
        bytes?.let(exchange.responseBody::write)
    }

    private fun answer(route: String, body: String, token: String?): Answer = when (route) {
        "POST /api/v1/auth/login" -> {
            val input = Json.parseToJsonElement(body).jsonObject
            val account = accounts.find { it.email.equals(input.text("email"), ignoreCase = true) }
            if (account == null || account.password != input.text("password")) {
                Answer(401)
            } else {
                Answer(200, Session(account).also(sessions::add).newTokens())
            }
        }

        "POST /api/v1/auth/refresh" -> {
            val given = Json.parseToJsonElement(body).jsonObject.text("refresh_token")
            val session = sessions.find { it.refreshToken == given }
            if (session == null) {
                if (sessions.removeAll { given in it.usedRefreshTokens }) log("  refresh token used twice, session ended")
                Answer(401)
            } else {
                Answer(200, session.newTokens())
            }
        }

        "GET /api/v1/users/me" -> withAccount(token) { Answer(200, it.toJson()) }

        "PUT /api/v1/users/me" -> withAccount(token) { account ->
            val input = Json.parseToJsonElement(body).jsonObject
            val name = input.text("name").trim()
            val email = input.text("email").trim()
            val errors = buildJsonObject {
                if (name.isEmpty()) put("name", "missing")
                when {
                    "@" !in email -> put("email", "malformed")
                    accounts.any { it !== account && it.email.equals(email, ignoreCase = true) } -> put("email", "taken")
                }
            }
            if (errors.isNotEmpty()) return@withAccount Answer(422, buildJsonObject { put("errors", errors) })
            account.name = name
            account.email = email
            Answer(200, account.toJson())
        }

        else -> Answer(404)
    }

    private fun withAccount(token: String?, block: (Account) -> Answer): Answer {
        val session = sessions.find { it.accessToken == token && clock.now() < it.expiresAt }
        return if (session == null) Answer(401) else block(session.account)
    }

    private fun Session.newTokens(): JsonObject {
        if (refreshToken.isNotEmpty()) usedRefreshTokens += refreshToken
        accessToken = "access-${UUID.randomUUID()}"
        refreshToken = "refresh-${UUID.randomUUID()}"
        expiresAt = clock.now() + accessTokenLife
        return buildJsonObject {
            put("access_token", accessToken)
            put("refresh_token", refreshToken)
            put("expires_in", accessTokenLife.inWholeSeconds)
        }
    }

    private fun Account.toJson() = buildJsonObject {
        put("id", uuid)
        put("name", name)
        put("email", email)
        put("role", role)
        put("created_at", createdAt.toString())
    }

    private fun JsonObject.text(key: String): String =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw IllegalArgumentException("$key is missing")
}
