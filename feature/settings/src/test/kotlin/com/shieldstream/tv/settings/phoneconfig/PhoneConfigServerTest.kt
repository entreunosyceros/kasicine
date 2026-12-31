package com.shieldstream.tv.settings.phoneconfig

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.shieldstream.tv.domain.ApiService
import com.shieldstream.tv.domain.DebridService
import com.shieldstream.tv.domain.SourceProvider
import com.shieldstream.tv.strings.Texts
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import java.io.IOException
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhoneConfigServerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val controller = mockk<PhoneConfigController>()
    private val playbackReport = mockk<com.shieldstream.tv.media.diagnostics.PlaybackReport>()
    private val server = PhoneConfigServer(context, controller, Json { ignoreUnknownKeys = true }, mockk<Texts>(relaxed = true), playbackReport)
    private val client = OkHttpClient.Builder().connectTimeout(2, TimeUnit.SECONDS).build()
    private var clock = 1_000_000L
    private val pins = ArrayDeque(listOf("000123", "654321"))
    private val manualServer = PhoneConfigServer(context, controller, Json { ignoreUnknownKeys = true }, mockk<Texts>(relaxed = true),
        now = { clock }, pinGenerator = { if (pins.isEmpty()) "000123" else pins.removeFirst() }, globalPinAttempts = PinAttemptLimiter(), playbackReport = playbackReport)

    @After
    fun stopServer() {
        server.stop()
        manualServer.stop()
    }

    @Test
    fun `diagnostic download uses same report and requires a live bearer`() {
        val content = "KasiCine — diagnóstico UTF-8"
        coEvery { playbackReport.export() } returns com.shieldstream.tv.media.diagnostics.DiagnosticExport(
            "kasicine-diagnostico-20261230-120000.txt", content,
        )
        val connection = manualServer.start("127.0.0.1")
        val url = connection.displayUrl + "/api/diagnostic"
        val token = connection.url.substringAfter('#')
        client.newCall(Request.Builder().url(url).build()).execute().use { assertEquals(401, it.code) }
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        client.newCall(request).execute().use {
            assertEquals(200, it.code)
            assertEquals(content, it.body!!.string())
            assertEquals("no-store", it.header("Cache-Control"))
            assertTrue(it.header("Content-Disposition")!!.contains(".txt"))
        }
        clock = connection.expiresAt
        client.newCall(request).execute().use { assertEquals(410, it.code) }
    }

    @Test
    fun `page is public but configuration requires the QR bearer token`() {
        coEvery { controller.snapshot() } returns config()
        val connection = server.start("127.0.0.1")
        val token = connection.url.substringAfter('#')

        client.newCall(Request.Builder().url(connection.displayUrl).build()).execute().use { response ->
            assertEquals(200, response.code)
            val html = response.body!!.string()
            assertTrue(html.contains("KasiCine"))
            assertTrue(html.contains("src=\"/logo.png\""))
        }
        client.newCall(Request.Builder().url("${connection.displayUrl}/logo.png").build()).execute().use { response ->
            assertEquals(200, response.code)
            assertEquals("image/png", response.header("Content-Type"))
            val body = response.body!!.bytes()
            assertTrue(body.isNotEmpty())
            assertEquals(
                "The page background is #101119, so the logo must be transparent (RGBA) " +
                    "instead of an opaque dark tile that disappears into it",
                6,
                body.pngColorType(),
            )
        }
        client.newCall(Request.Builder().url("${connection.displayUrl}/api/config").build()).execute().use { response ->
            assertEquals(401, response.code)
        }
        client.newCall(
            Request.Builder()
                .url("${connection.displayUrl}/api/config")
                .header("Authorization", "Bearer $token")
                .build(),
        ).execute().use { response ->
            assertEquals(200, response.code)
            val body = response.body!!.string()
            assertTrue(body.contains("TMDB"))
            assertFalse(body.contains("complete-secret"))
            assertEquals("no-store", response.header("Cache-Control"))
        }
    }

    @Test
    fun `authorized put accepts a JSON configuration update`() {
        coEvery { controller.update(any()) } returns PhoneConfigUpdateResult.Success(config())
        val connection = server.start("127.0.0.1")
        val token = connection.url.substringAfter('#')
        val body = """{"debrid":"ALLDEBRID","providers":["TORRENTIO"],"lightweightUi":false,"experimentalSubtitleSync":true,"autoNextEpisode":true,"keys":[]}"""
            .toRequestBody("application/json".toMediaType())

        client.newCall(
            Request.Builder()
                .url("${connection.displayUrl}/api/config")
                .header("Authorization", "Bearer $token")
                .put(body)
                .build(),
        ).execute().use { response ->
            val responseBody = response.body!!.string()
            assertEquals(responseBody, 200, response.code)
            assertTrue(responseBody.contains("debridOptions"))
        }
        assertTrue(server.lastSavedConfig.value != null)
    }

    @Test
    fun `setup get publishes completion state for the TV finish action`() {
        coEvery { controller.snapshot(PhoneConfigMode.SETUP) } returns config().copy(
            setup = PhoneSetupDto(audio = "ORIGINAL", subtitles = "OFF", complete = true),
        )
        val connection = server.start("127.0.0.1", PhoneConfigMode.SETUP)
        val token = connection.url.substringAfter('#')

        client.newCall(
            Request.Builder()
                .url("${connection.displayUrl}/api/config")
                .header("Authorization", "Bearer $token")
                .build(),
        ).execute().use { response ->
            assertEquals(200, response.code)
        }
        assertTrue(server.lastConfig.value?.setup?.complete == true)
    }

    @Test
    fun `base address offers manual authentication without revealing any session credential`() {
        val connection = manualServer.start("127.0.0.1")
        client.newCall(Request.Builder().url(connection.displayUrl).build()).execute().use { response ->
            val html = response.body!!.string()
            assertEquals(200, response.code)
            assertTrue(html.contains("id=\"pairing-form\""))
            assertTrue(html.contains("inputmode=\"numeric\""))
            assertTrue(html.contains("/api/pair"))
            assertTrue(html.contains("sessionStorage"))
            assertFalse(html.contains(connection.pin))
            assertFalse(html.contains(connection.url.substringAfter('#')))
            assertEquals("no-store", response.header("Cache-Control"))
            assertNull(response.header("Set-Cookie"))
        }
        coVerify(exactly = 0) { controller.snapshot(any()) }
    }

    @Test
    fun `leading zero PIN authorizes the same API as QR and reload remains authorized`() {
        coEvery { controller.snapshot(PhoneConfigMode.EDIT) } returns config()
        val connection = manualServer.start("127.0.0.1")
        assertEquals("000123", connection.pin)
        val token = pairedToken(connection, connection.pin, "Desktop test browser")
        assertEquals(connection.url.substringAfter('#'), token)
        getConfig(connection, token, "Desktop test browser").use { assertEquals(200, it.code) }
        client.newCall(Request.Builder().url(connection.displayUrl).build()).execute().use { assertEquals(200, it.code) }
        getConfig(connection, token, "Mobile test browser").use { assertEquals(200, it.code) }
        pair(connection, connection.pin).use { assertEquals(409, it.code) }
        getConfig(connection, connection.url.substringAfter('#')).use { assertEquals(200, it.code) }
    }

    @Test
    fun `incorrect PIN never returns a token or reads preferences`() {
        val connection = manualServer.start("127.0.0.1")
        pair(connection, "111111").use { response ->
            val body = response.body!!.string()
            assertEquals(401, response.code)
            assertTrue(body.contains("invalid_pin"))
            assertFalse(body.contains(connection.pin))
            assertFalse(body.contains(connection.url.substringAfter('#')))
            assertFalse(body.contains("complete-secret"))
            assertEquals("no-store", response.header("Cache-Control"))
        }
        coVerify(exactly = 0) { controller.snapshot(any()) }
    }

    @Test
    fun `expired PIN and bearer are both denied`() {
        val connection = manualServer.start("127.0.0.1")
        clock += 10 * 60 * 1000L
        pair(connection, connection.pin).use { assertEquals(410, it.code) }
        getConfig(connection, connection.url.substringAfter('#')).use { assertEquals(410, it.code) }
        coVerify(exactly = 0) { controller.snapshot(any()) }
    }

    @Test
    fun `manual access locks after five failed attempts but QR is still available`() {
        coEvery { controller.snapshot(any()) } returns config()
        val connection = manualServer.start("127.0.0.1")
        repeat(4) { pair(connection, "111111").use { assertEquals(401, it.code) } }
        pair(connection, "111111").use { assertEquals(429, it.code) }
        pair(connection, connection.pin).use { assertEquals(429, it.code) }
        getConfig(connection, connection.url.substringAfter('#')).use { assertEquals(200, it.code) }
    }

    @Test
    fun `global failure limit survives session renewal and expires after ten minutes`() {
        repeat(4) {
            val connection = manualServer.start("127.0.0.1")
            repeat(5) { attempt -> pair(connection, "999999").use { assertEquals(if (attempt == 4) 429 else 401, it.code) } }
        }
        val blocked = manualServer.start("127.0.0.1")
        pair(blocked, blocked.pin).use { assertEquals(429, it.code) }
        clock += 10 * 60 * 1000L
        val renewed = manualServer.start("127.0.0.1")
        assertEquals(renewed.url.substringAfter('#'), pairedToken(renewed, renewed.pin))
    }

    @Test
    fun `renewal provides new PIN and invalidates previous session token`() {
        coEvery { controller.snapshot(any()) } returns config()
        val first = manualServer.start("127.0.0.1")
        val previousToken = pairedToken(first, first.pin)
        val next = manualServer.start("127.0.0.1")
        assertNotEquals(first.pin, next.pin)
        assertNotEquals(previousToken, next.url.substringAfter('#'))
        getConfig(next, previousToken).use { assertEquals(401, it.code) }
        pair(next, first.pin).use { assertEquals(401, it.code) }
        getConfig(next, pairedToken(next, next.pin)).use { assertEquals(200, it.code) }
    }

    @Test
    fun `closing server stops endpoint and reopening does not authorize old token`() {
        val connection = manualServer.start("127.0.0.1")
        val token = pairedToken(connection, connection.pin)
        manualServer.stop()
        assertThrows(IOException::class.java) { getConfig(connection, token).close() }
        val renewed = manualServer.start("127.0.0.1")
        getConfig(renewed, token).use { assertEquals(401, it.code) }
    }

    @Test
    fun `unauthenticated get and put cannot read or modify settings`() {
        val connection = manualServer.start("127.0.0.1")
        getConfig(connection).use { response ->
            assertEquals(401, response.code)
            assertFalse(response.body!!.string().contains("cret"))
        }
        putConfig(connection, null).use { response ->
            assertEquals(401, response.code)
            assertFalse(response.body!!.string().contains("synthetic-secret"))
        }
        coVerify(exactly = 0) { controller.snapshot(any()) }
        coVerify(exactly = 0) { controller.update(any(), any()) }
    }

    @Test
    fun `cross-origin pairing and authenticated writes are denied without ambient cookie access`() {
        val connection = manualServer.start("127.0.0.1")
        pair(connection, connection.pin, origin = "http://untrusted.invalid").use { assertEquals(403, it.code) }
        val token = pairedToken(connection, connection.pin)
        putConfig(connection, token, "http://untrusted.invalid").use { assertEquals(403, it.code) }
        client.newCall(Request.Builder().url("${connection.displayUrl}/api/config").header("Cookie", "token=$token").build()).execute().use { assertEquals(401, it.code) }
        coVerify(exactly = 0) { controller.update(any(), any()) }
    }

    @Test
    fun `pairing rejects form submissions and direct get requests`() {
        val connection = manualServer.start("127.0.0.1")
        client.newCall(Request.Builder().url("${connection.displayUrl}/api/pair").build()).execute().use { assertEquals(405, it.code) }
        val body = "pin=${connection.pin}".toRequestBody("application/x-www-form-urlencoded".toMediaType())
        client.newCall(Request.Builder().url("${connection.displayUrl}/api/pair").post(body).build()).execute().use { assertEquals(415, it.code) }
        assertEquals(connection.url.substringAfter('#'), pairedToken(connection, connection.pin))
    }

    @Test
    fun `manual browser can modify preferences and QR reads the saved state`() {
        var saved = config()
        coEvery { controller.snapshot(PhoneConfigMode.EDIT) } coAnswers { saved }
        coEvery { controller.update(any(), PhoneConfigMode.EDIT) } coAnswers {
            val update = firstArg<PhoneConfigUpdateDto>()
            saved = saved.copy(preferences = saved.preferences.copy(lightweightUi = update.lightweightUi))
            PhoneConfigUpdateResult.Success(saved)
        }
        val connection = manualServer.start("127.0.0.1")
        val token = pairedToken(connection, connection.pin)
        putConfig(connection, token, connection.displayUrl).use { assertEquals(200, it.code) }
        getConfig(connection, connection.url.substringAfter('#')).use { response ->
            assertEquals(200, response.code)
            assertTrue(response.body!!.string().contains("\"lightweightUi\":true"))
        }
        assertTrue(manualServer.lastSavedConfig.value?.preferences?.lightweightUi == true)
        coVerify(exactly = 1) { controller.update(any(), PhoneConfigMode.EDIT) }
    }

    @Test
    fun `manual pairing also accesses the existing initial setup mode`() {
        coEvery { controller.snapshot(PhoneConfigMode.SETUP) } returns config().copy(setup = PhoneSetupDto(audio = "ORIGINAL", subtitles = "OFF", complete = false))
        val connection = manualServer.start("127.0.0.1", PhoneConfigMode.SETUP)
        getConfig(connection, pairedToken(connection, connection.pin)).use { response ->
            assertEquals(200, response.code)
            assertTrue(response.body!!.string().contains("\"setup\""))
        }
    }

    private fun pair(connection: PhoneConfigConnection, pin: String, userAgent: String = "Test browser", origin: String = connection.displayUrl): okhttp3.Response =
        client.newCall(Request.Builder().url("${connection.displayUrl}/api/pair")
            .header("Origin", origin).header("User-Agent", userAgent)
            .post("""{"pin":"$pin"}""".toRequestBody("application/json".toMediaType())).build()).execute()

    private fun pairedToken(connection: PhoneConfigConnection, pin: String, userAgent: String = "Test browser"): String =
        pair(connection, pin, userAgent).use { response ->
            assertEquals(200, response.code)
            assertEquals("no-store", response.header("Cache-Control"))
            assertNull(response.header("Set-Cookie"))
            Json.parseToJsonElement(response.body!!.string()).jsonObject.getValue("token").jsonPrimitive.content
        }

    private fun getConfig(connection: PhoneConfigConnection, token: String? = null, userAgent: String = "Test browser"): okhttp3.Response {
        val request = Request.Builder().url("${connection.displayUrl}/api/config").header("User-Agent", userAgent)
        token?.let { request.header("Authorization", "Bearer $it") }
        return client.newCall(request.build()).execute()
    }

    private fun putConfig(connection: PhoneConfigConnection, token: String?, origin: String = connection.displayUrl): okhttp3.Response {
        val body = """{"debrid":"ALLDEBRID","providers":["TORRENTIO"],"lightweightUi":true,"experimentalSubtitleSync":true,"autoNextEpisode":true,"keys":[]}"""
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url("${connection.displayUrl}/api/config").header("Origin", origin).put(body)
        token?.let { request.header("Authorization", "Bearer $it") }
        return client.newCall(request.build()).execute()
    }

    private fun config() = PhoneConfigDto(
        language = "en",
        debrid = DebridService.ALLDEBRID.name,
        debridOptions = listOf(PhoneOptionDto(DebridService.ALLDEBRID.name, "AllDebrid")),
        keys = listOf(
            PhoneKeyDto(
                service = ApiService.TMDB.name,
                title = "TMDB",
                keyLabel = "API key",
                helpUrl = ApiService.TMDB.url,
                configured = true,
                last4 = "cret",
                required = true,
            ),
        ),
        providerGroups = listOf(PhoneProviderGroupDto("Torrentio", listOf(SourceProvider.TORRENTIO.name), true)),
        preferences = PhonePreferencesDto(lightweightUi = false, experimentalSubtitleSync = true, autoNextEpisode = true),
        addons = emptyList(),
    )
}

/** PNG IHDR colour type: 6 means truecolour with alpha. Read from byte 25 of the file. */
private fun ByteArray.pngColorType(): Int = this[25].toInt() and 0xFF
