package com.shieldstream.tv.data.repository

import com.shieldstream.tv.domain.TraktCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

data class TraktResponse(
    val code: Int,
    val body: JsonElement?,
    /** `X-Pagination-Page-Count`, cuando Trakt pagina la respuesta. */
    val pageCount: Int? = null,
    /** `X-Pagination-Limit`: el tamaño de página que Trakt aplicó (puede ser menor que el pedido). */
    val pageLimit: Int? = null,
) {
    val ok: Boolean get() = code in 200..299
}

@Singleton
class TraktClient @Inject constructor(
    base: OkHttpClient,
    private val json: Json,
    private val credentials: TraktCredentials,
) {
    private val client = base.newBuilder().build()

    suspend fun get(path: String, token: String?): TraktResponse = call(path, "GET", null, token)

    suspend fun post(path: String, body: JsonElement, token: String?): TraktResponse =
        call(
            path, "POST", json.encodeToString(JsonElement.serializer(), body), token,
            if (path.startsWith("/oauth/")) (body as? JsonObject)?.get("client_id")?.jsonPrimitive?.contentOrNull.orEmpty()
            else credentials.clientId,
        )

    suspend fun delete(path: String, token: String?): TraktResponse = call(path, "DELETE", null, token)

    suspend fun checkClientId(clientId: String): TraktResponse = call("/movies/trending?limit=1", "GET", null, null, clientId)

    private suspend fun call(path: String, method: String, body: String?, token: String?, clientId: String = credentials.clientId): TraktResponse =
        withContext(Dispatchers.IO) {
            if (clientId.isBlank() || clientId.any { it.code !in 33..126 }) return@withContext TraktResponse(401, null)
            val request = Request.Builder()
                .url((if (path.startsWith("/oauth/")) AUTH else BASE) + path)
                .header("trakt-api-key", clientId)
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("User-Agent", "KasiCine/0.1.2")
                .method(method, body?.toRequestBody(JSON_TYPE))
                .apply { if (token != null) header("Authorization", "Bearer $token") }
                .build()
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val parsed = if (text.isBlank()) null else runCatching { json.parseToJsonElement(text) }.getOrNull()
                TraktResponse(
                    response.code,
                    parsed,
                    response.header("X-Pagination-Page-Count")?.trim()?.toIntOrNull(),
                    response.header("X-Pagination-Limit")?.trim()?.toIntOrNull(),
                )
            }
        }

    companion object {
        private const val AUTH = "https://auth.trakt.tv"
        private const val BASE = "https://api.trakt.tv"
        private val JSON_TYPE = "application/json".toMediaType()

        fun parseDate(raw: String?): Long? {
            if (raw.isNullOrBlank()) return null
            for (pattern in listOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")) {
                val format = SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                runCatching { return format.parse(raw)?.time }
            }
            return null
        }

        fun formatDate(ms: Long): String =
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
                .apply { timeZone = TimeZone.getTimeZone("UTC") }
                .format(ms)
    }
}

@Serializable
data class TraktSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val username: String,
    val clientId: String? = null,
) {
    companion object {
        fun storeKey(profileId: String) = "trakt_$profileId"
    }
}

class TraktHttpException(code: Int) : IOException("Trakt HTTP $code")
