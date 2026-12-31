package com.shieldstream.tv.settings.phoneconfig

import android.content.Context
import android.util.Base64
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.Texts
import com.shieldstream.tv.media.diagnostics.PlaybackReport
import dagger.hilt.android.qualifiers.ApplicationContext
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Response
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.ArrayDeque
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val SESSION_DURATION_MS = 10 * 60 * 1000L
private const val MAX_BODY_BYTES = 64 * 1024L
private const val MAX_PIN_BODY_BYTES = 128L
private const val MAX_SESSION_PIN_FAILURES = 5
private const val MAX_GLOBAL_PIN_FAILURES = 20

/** Shared, bounded failure window across local configuration sessions in this process. */
internal class PinAttemptLimiter(private val maxFailures: Int = MAX_GLOBAL_PIN_FAILURES) {
    private val failures = ArrayDeque<Long>(maxFailures)

    @Synchronized
    fun allow(now: Long, correct: Boolean): Boolean {
        while (failures.isNotEmpty() && now - failures.first >= SESSION_DURATION_MS) failures.removeFirst()
        if (failures.size >= maxFailures) return false
        if (!correct) failures.addLast(now)
        return true
    }
}

@Serializable
private data class PinRequest(val pin: String)

class PhoneConfigConnection(
    val url: String,
    val displayUrl: String,
    val expiresAt: Long,
    val pin: String,
)

class PhoneConfigServer internal constructor(
    private val context: Context,
    private val controller: PhoneConfigController,
    private val json: Json,
    private val texts: Texts,
    private val now: () -> Long,
    private val pinGenerator: () -> String,
    private val globalPinAttempts: PinAttemptLimiter,
    private val playbackReport: PlaybackReport? = null,
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        controller: PhoneConfigController,
        json: Json,
        texts: Texts,
        playbackReport: PlaybackReport,
    ) : this(context, controller, json, texts, System::currentTimeMillis, ::securePin, processPinAttempts, playbackReport)

    private companion object {
        val random = SecureRandom()
        val processPinAttempts = PinAttemptLimiter()
        fun securePin(): String = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000))
    }

    private var server: LocalServer? = null
    private val _lastConfig = MutableStateFlow<PhoneConfigDto?>(null)
    val lastConfig: StateFlow<PhoneConfigDto?> = _lastConfig.asStateFlow()
    private val _lastSavedConfig = MutableStateFlow<PhoneConfigDto?>(null)
    val lastSavedConfig: StateFlow<PhoneConfigDto?> = _lastSavedConfig.asStateFlow()

    @Synchronized
    internal fun start(
        advertisedAddress: String? = null,
        mode: PhoneConfigMode = PhoneConfigMode.EDIT,
        stillActive: () -> Boolean = { true },
    ): PhoneConfigConnection {
        if (!stillActive()) throw CancellationException()
        stop()
        _lastConfig.value = null
        _lastSavedConfig.value = null
        val token = ByteArray(32).also(random::nextBytes).toUrlToken()
        val pin = pinGenerator()
        val expiresAt = now() + SESSION_DURATION_MS
        val html = context.assets.open("phone_config.html").bufferedReader().use { it.readText() }
        val logo = context.assets.open("phone_config_logo.png").use { it.readBytes() }
        val address = advertisedAddress ?: localIpv4Address() ?: throw IOException(texts.get(StringsR.string.settings_phone_config_no_network))
        val localServer = LocalServer(address, html, logo, token, pin, expiresAt, mode)
        try {
            localServer.start(5_000)
            if (!stillActive()) throw CancellationException()
            server = localServer
            val displayUrl = "http://$address:${localServer.listeningPort}"
            return PhoneConfigConnection("$displayUrl/#$token", displayUrl, expiresAt, pin)
        } catch (e: Exception) {
            localServer.invalidate()
            localServer.stop()
            throw e
        }
    }

    @Synchronized
    fun stop() {
        server?.invalidate()
        server?.stop()
        server = null
    }

    private inner class LocalServer(
        address: String,
        private val html: String,
        private val logo: ByteArray,
        private val token: String,
        private val pin: String,
        private val expiresAt: Long,
        private val mode: PhoneConfigMode,
    ) : NanoHTTPD(address, 0) {
        @Volatile private var active = true
        private var pinUsed = false
        private var failedPinAttempts = 0

        @Synchronized
        fun invalidate() { active = false }

        private fun expired(): Boolean = !active || now() >= expiresAt

        override fun serve(session: IHTTPSession): Response {
            if (expired()) return errorResponse(Response.Status.GONE, "expired")
            if (session.method == Method.GET && (session.uri == "/" || session.uri == "/index.html")) {
                return response(Response.Status.OK, "text/html; charset=utf-8", html)
            }
            if (session.method == Method.GET && session.uri == "/logo.png") {
                return imageResponse(logo)
            }
            if (session.uri == "/api/pair") return pair(session)
            if (session.uri == "/api/diagnostic") {
                if (!authorized(session.headers["authorization"])) return errorResponse(Response.Status.UNAUTHORIZED, "unauthorized")
                if (session.method != Method.GET) return errorResponse(Response.Status.METHOD_NOT_ALLOWED, "method_not_allowed")
                return try {
                    val report = runBlocking { checkNotNull(playbackReport).export() }
                    if (expired()) return errorResponse(Response.Status.GONE, "expired")
                    response(Response.Status.OK, "text/plain; charset=utf-8", report.text).apply {
                        addHeader("Content-Disposition", "attachment; filename=\"${report.filename}\"")
                    }
                } catch (_: Exception) {
                    errorResponse(Response.Status.INTERNAL_ERROR, "diagnostic_unavailable")
                }
            }
            if (session.uri != "/api/config") return errorResponse(Response.Status.NOT_FOUND, "not_found")
            if (!authorized(session.headers["authorization"])) return errorResponse(Response.Status.UNAUTHORIZED, "unauthorized")
            if (session.method == Method.PUT && !sameOrigin(session)) return errorResponse(Response.Status.FORBIDDEN, "forbidden_origin")
            return when (session.method) {
                Method.GET -> {
                    val config = runBlocking { controller.snapshot(mode) }
                    _lastConfig.value = config
                    jsonResponse(Response.Status.OK, config)
                }
                Method.PUT -> update(session)
                else -> errorResponse(Response.Status.METHOD_NOT_ALLOWED, "method_not_allowed")
            }
        }

        private fun pair(session: IHTTPSession): Response {
            if (session.method != Method.POST) return errorResponse(Response.Status.METHOD_NOT_ALLOWED, "method_not_allowed")
            if (!sameOrigin(session)) return errorResponse(Response.Status.FORBIDDEN, "forbidden_origin")
            val contentType = session.headers["content-type"]?.substringBefore(';')?.trim()
            if (contentType != "application/json") return errorResponse(Response.Status.UNSUPPORTED_MEDIA_TYPE, "invalid_request")
            val length = session.headers["content-length"]?.toLongOrNull()
                ?: return errorResponse(Response.Status.LENGTH_REQUIRED, "length_required")
            if (length !in 1..MAX_PIN_BODY_BYTES) return errorResponse(Response.Status.PAYLOAD_TOO_LARGE, "invalid_request")
            val supplied = try {
                val body = HashMap<String, String>()
                session.parseBody(body)
                json.decodeFromString(PinRequest.serializer(), body["postData"].orEmpty()).pin
            } catch (_: Exception) {
                return errorResponse(Response.Status.BAD_REQUEST, "invalid_request")
            }
            return exchangePin(supplied)
        }

        @Synchronized
        private fun exchangePin(supplied: String): Response {
            if (expired()) return errorResponse(Response.Status.GONE, "expired")
            if (pinUsed) return errorResponse(Response.Status.CONFLICT, "pin_used")
            if (failedPinAttempts >= MAX_SESSION_PIN_FAILURES) return errorResponse(Response.Status.TOO_MANY_REQUESTS, "too_many_attempts")
            val correct = supplied.length == 6 && MessageDigest.isEqual(supplied.toByteArray(Charsets.UTF_8), pin.toByteArray(Charsets.UTF_8))
            if (!globalPinAttempts.allow(now(), correct)) return errorResponse(Response.Status.TOO_MANY_REQUESTS, "too_many_attempts")
            if (!correct) {
                failedPinAttempts++
                return if (failedPinAttempts >= MAX_SESSION_PIN_FAILURES) {
                    errorResponse(Response.Status.TOO_MANY_REQUESTS, "too_many_attempts")
                } else {
                    errorResponse(Response.Status.UNAUTHORIZED, "invalid_pin")
                }
            }
            pinUsed = true
            // Both pairing methods use the existing bearer. No cookies or ambient authorization.
            return jsonResponse(Response.Status.OK, mapOf("token" to token))
        }

        /** Require an IPv4 origin on the listening port; browser cross-origin writes are rejected. */
        private fun sameOrigin(session: IHTTPSession): Boolean {
            val host = session.headers["host"] ?: return false
            val octets = host.substringBeforeLast(':', "").split('.')
            if (host.substringAfterLast(':', "").toIntOrNull() != listeningPort || octets.size != 4 ||
                octets.any { part -> part.length !in 1..3 || part.any { it !in '0'..'9' } || part.toIntOrNull()?.let { it in 0..255 } != true }
            ) return false
            return session.headers["origin"]?.let { it == "http://$host" } ?: true
        }

        private fun update(session: IHTTPSession): Response {
            val length = session.headers["content-length"]?.toLongOrNull()
                ?: return errorResponse(Response.Status.LENGTH_REQUIRED, "length_required")
            if (length !in 1..MAX_BODY_BYTES) return errorResponse(Response.Status.PAYLOAD_TOO_LARGE, "too_large")
            return try {
                val body = HashMap<String, String>()
                session.parseBody(body)
                val rawJson = body["postData"] ?: body["content"]?.let(::File)?.readText().orEmpty()
                val request = json.decodeFromString(PhoneConfigUpdateDto.serializer(), rawJson)
                when (val result = runBlocking { controller.update(request, mode) }) {
                    is PhoneConfigUpdateResult.Success -> {
                        _lastConfig.value = result.config
                        _lastSavedConfig.value = result.config
                        jsonResponse(Response.Status.OK, result.config)
                    }
                    is PhoneConfigUpdateResult.ValidationFailed -> jsonResponse(Response.Status.BAD_REQUEST, mapOf("errors" to result.errors))
                }
            } catch (_: SerializationException) {
                errorResponse(Response.Status.BAD_REQUEST, "invalid_request")
            } catch (e: IllegalArgumentException) {
                jsonResponse(Response.Status.BAD_REQUEST, mapOf("error" to (e.message ?: texts.get(StringsR.string.settings_phone_config_invalid_request))))
            } catch (_: Exception) {
                jsonResponse(Response.Status.INTERNAL_ERROR, mapOf("error" to texts.get(StringsR.string.settings_phone_config_save_failed)))
            }
        }

        private fun authorized(header: String?): Boolean {
            if (expired() || header == null || !header.startsWith("Bearer ")) return false
            val supplied = header.removePrefix("Bearer ").toByteArray(Charsets.UTF_8)
            return MessageDigest.isEqual(supplied, token.toByteArray(Charsets.UTF_8))
        }
    }

    private fun imageResponse(body: ByteArray): Response =
        NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "image/png", ByteArrayInputStream(body), body.size.toLong()).apply {
            addHeader("Cache-Control", "no-store")
            addHeader("X-Content-Type-Options", "nosniff")
        }

    private fun errorResponse(status: Response.Status, code: String): Response =
        jsonResponse(status, mapOf("error" to code)).apply {
            // Some rejected requests still have an unread body. Never reuse that socket.
            closeConnection(true)
        }

    private inline fun <reified T> jsonResponse(status: Response.Status, value: T): Response =
        response(status, "application/json; charset=utf-8", json.encodeToString(value))

    private fun response(status: Response.Status, mimeType: String, body: String): Response =
        NanoHTTPD.newFixedLengthResponse(status, mimeType, body).apply {
            addHeader("Cache-Control", "no-store")
            addHeader("X-Content-Type-Options", "nosniff")
            addHeader("Referrer-Policy", "no-referrer")
            addHeader("Content-Security-Policy", "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; img-src 'self'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'")
        }

    private fun ByteArray.toUrlToken(): String = Base64.encodeToString(this, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}

/** Dirección de la tele en la red de casa (wifi primero). */
internal fun localIpv4Address(): String? = NetworkInterface.getNetworkInterfaces().toList()
    .sortedBy { iface -> if (iface.name == "wlan0") 0 else if (iface.name == "eth0") 1 else 2 }
    .flatMap { iface -> iface.inetAddresses.toList() }
    .firstOrNull { address -> address is Inet4Address && !address.isLoopbackAddress && !address.isLinkLocalAddress }
    ?.hostAddress
    ?.substringBefore('%')
