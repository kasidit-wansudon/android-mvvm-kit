package com.oakstack.mvvmkit.server

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse.BodyHandlers
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The rules that the app is tested against have to be the right ones. */
class DevServerTest {
    private var now = Instant.fromEpochSeconds(1_800_000_000)
    private val server = DevServer(accessTokenLife = 60.seconds, clock = object : Clock { override fun now() = now })
    private val http = HttpClient.newHttpClient()

    init {
        server.addAccount("Mali", "mali@example.com", "pw")
        server.addAccount("Somchai", "somchai@example.com", "pw")
    }

    @AfterTest fun stop() = server.close()

    private fun call(method: String, path: String, body: String = "", token: String? = null): Pair<Int, Map<String, String>> {
        val request = HttpRequest.newBuilder(URI(server.url + "api/v1/" + path)).method(method, BodyPublishers.ofString(body))
        if (token != null) request.header("Authorization", "Bearer $token")
        val response = http.send(request.build(), BodyHandlers.ofString())
        val json = if (response.body().isEmpty()) emptyMap() else {
            Json.parseToJsonElement(response.body()).jsonObject.mapValues { (_, v) -> runCatching { v.jsonPrimitive.content }.getOrDefault("$v") }
        }
        return response.statusCode() to json
    }

    private fun login() = call("POST", "auth/login", """{"email":"Mali@example.com","password":"pw"}""").second
    private fun refresh(token: String?) = call("POST", "auth/refresh", """{"refresh_token":"$token"}""")
    private fun me(token: String?) = call("GET", "users/me", token = token).first

    @Test fun `access tokens expire`() {
        val token = login()["access_token"]
        now += 59.seconds
        assertEquals(200, me(token))
        now += 1.seconds
        assertEquals(401, me(token))
        assertEquals(401, me(null))
    }

    @Test fun `a refresh token works once, and using it again ends the session`() {
        val first = login()
        val (status, second) = refresh(first["refresh_token"])
        assertEquals(200, status)
        assertEquals(401, me(first["access_token"]), "the old access token is replaced too")
        assertEquals(200, me(second["access_token"]))

        val otherDevice = login()
        assertEquals(401, refresh(first["refresh_token"]).first)
        assertEquals(401, me(second["access_token"]))
        assertEquals(401, refresh(second["refresh_token"]).first)
        assertEquals(200, me(otherDevice["access_token"]))
    }

    @Test fun `bad input is refused`() {
        assertEquals(401, call("POST", "auth/login", """{"email":"mali@example.com","password":"no"}""").first)
        for (body in listOf("", "no json", "[]", "{}", """{"email":1,"password":"pw"}""")) {
            assertEquals(400, call("POST", "auth/login", body).first, body)
        }
        val token = login()["access_token"]
        val (status, answer) = call("PUT", "users/me", """{"name":" ","email":"SOMCHAI@example.com"}""", token)
        assertEquals(422 to """{"name":"missing","email":"taken"}""", status to answer["errors"])
        assertEquals("mali@example.com", call("GET", "users/me", token = token).second["email"])
    }
}
