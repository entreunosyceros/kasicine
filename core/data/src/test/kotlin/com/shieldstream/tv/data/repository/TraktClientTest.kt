package com.shieldstream.tv.data.repository

import com.shieldstream.tv.domain.TraktCredentials
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class TraktClientTest {
    @Test
    fun `API and OAuth requests use current identity and correct hosts`() = runBlocking {
        var configured: String? = null
        val requests = mutableListOf<Request>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body("{}".toResponseBody()).build()
        }.build()
        val credentials = TraktCredentials("fallback") { configured }
        val client = TraktClient(http, Json, credentials)
        client.get("/movies/trending", null)
        configured = "personal-id"
        client.post("/oauth/device/code", buildJsonObject { put("client_id", credentials.clientId) }, null)
        client.get("/movies/trending", null)
        client.checkClientId("candidate-id")
        assertEquals(listOf("api.trakt.tv", "auth.trakt.tv", "api.trakt.tv", "api.trakt.tv"),
            requests.map { it.url.host })
        assertEquals(listOf("fallback", "personal-id", "personal-id", "candidate-id"),
            requests.map { it.header("trakt-api-key") })
    }
}
