package com.shieldstream.tv.data.update

import com.shieldstream.tv.domain.UpdateDistribution
import com.shieldstream.tv.domain.UpdateProblem
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.CancellationException

class GitHubUpdatesTest {
    private val json = Json
    private val data = "synthetic APK bytes".toByteArray()
    private val digest = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    private val url = "${UpdateDistribution.REPOSITORY_URL}/releases/download/v0.1.10/KasiCine-0.1.10-debug.apk"
    private val manifestUrl = "${UpdateDistribution.REPOSITORY_URL}/releases/download/v0.1.10/kasicine-update.json"
    private val release = """{"draft":false,"prerelease":false,"tag_name":"v0.1.10","body":"<script>plain text</script>","assets":[{"name":"KasiCine-0.1.10-debug.apk","state":"uploaded","size":${data.size},"browser_download_url":"$url"},{"name":"kasicine-update.json","state":"uploaded","size":300,"browser_download_url":"$manifestUrl"}]}"""
    private val manifest = """{"schemaVersion":1,"applicationId":"com.entreunosyceros.kasicine","versionName":"0.1.10","versionCode":11,"apkFileName":"KasiCine-0.1.10-debug.apk","sizeBytes":${data.size},"sha256":"$digest"}"""

    private fun parse(releaseBody: String = release, metadata: String = manifest) = ReleaseContract.parseUpdate(json, ReleaseContract.parseRelease(json, releaseBody), metadata)
    private fun rejects(problem: UpdateProblem, action: () -> Unit) {
        val actual = runCatching(action).exceptionOrNull() as? UpdateException
        assertEquals(problem, actual?.problem)
    }

    @Test fun `stable 0 1 9 release is accepted by the existing three component contract`() {
        val update = parse(release.replace("0.1.10", "0.1.9"), manifest.replace("0.1.10", "0.1.9").replace("\"versionCode\":11", "\"versionCode\":10"))
        assertEquals("0.1.9", update.version)
        assertEquals(10L, update.versionCode)
        rejects(UpdateProblem.INVALID_METADATA) { parse(release.replace("0.1.10", "0.1.8.1")) }
    }

    @Test fun `valid stable release identifies the precise APK and numeric version`() {
        val update = parse()
        assertEquals(11L, update.versionCode)
        assertEquals("0.1.10", update.version)
        assertEquals(url, update.apkUrl)
        assertEquals(digest, update.sha256)
        assertTrue(update.notes.contains("<script>"))
    }
    @Test fun `uppercase tag uses the actual published asset paths`() {
        val update = parse(release.replace("v0.1.10", "V0.1.10"))
        assertEquals("V0.1.10", update.releaseTag)
        assertEquals(url.replace("v0.1.10", "V0.1.10"), update.apkUrl)
        rejects(UpdateProblem.INVALID_METADATA) { parse(release.replace("\"tag_name\":\"v0.1.10\"", "\"tag_name\":\"V0.1.10\"")) }
    }
    @Test fun `draft and prerelease are excluded`() {
        rejects(UpdateProblem.NO_RELEASE) { parse(release.replace("\"draft\":false", "\"draft\":true")) }
        rejects(UpdateProblem.NO_RELEASE) { parse(release.replace("\"prerelease\":false", "\"prerelease\":true")) }
    }
    @Test fun `invalid manifest version code and schema are rejected`() {
        rejects(UpdateProblem.INVALID_METADATA) { parse(metadata = manifest.replace("\"versionCode\":11", "\"versionCode\":0")) }
        rejects(UpdateProblem.INVALID_METADATA) { parse(metadata = manifest.replace("\"versionCode\":11", "\"versionCode\":\"11\"")) }
        rejects(UpdateProblem.INVALID_METADATA) { parse(metadata = manifest.replace("\"schemaVersion\":1", "\"schemaVersion\":2")) }
        rejects(UpdateProblem.INVALID_METADATA) { parse(metadata = "[]") }
    }
    @Test fun `incorrect application and version are rejected`() {
        rejects(UpdateProblem.PACKAGE) { parse(metadata = manifest.replace("com.entreunosyceros.kasicine", "other.package")) }
        rejects(UpdateProblem.VERSION) { parse(metadata = manifest.replace("\"versionName\":\"0.1.10\"", "\"versionName\":\"0.1.9\"")) }
    }
    @Test fun `missing APK and path injection are rejected`() {
        rejects(UpdateProblem.NO_APK) { parse(release.replace("\"name\":\"KasiCine-0.1.10-debug.apk\"", "\"name\":\"Bambi.apk\"")) }
        rejects(UpdateProblem.NO_APK) { parse(metadata = manifest.replace("KasiCine-0.1.10-debug.apk", "../KasiCine-0.1.10-debug.apk")) }
    }
    @Test fun `missing manifest and untrusted repository are rejected`() {
        val missing = ReleaseContract.parseRelease(json, release.replace("\"name\":\"kasicine-update.json\"", "\"name\":\"missing.json\""))
        rejects(UpdateProblem.INVALID_METADATA) { missing.asset(UpdateDistribution.METADATA_FILENAME) }
        rejects(UpdateProblem.INVALID_METADATA) { parse(release.replace(url, url.replace("entreunosyceros", "other"))) }
    }
    @Test fun `invalid size and hash are rejected`() {
        rejects(UpdateProblem.INVALID_METADATA) { parse(metadata = manifest.replace(digest, "")) }
        rejects(UpdateProblem.INVALID_METADATA) { parse(metadata = manifest.replace("\"sizeBytes\":${data.size}", "\"sizeBytes\":0")) }
        rejects(UpdateProblem.INVALID_METADATA) { parse(metadata = manifest.replace("\"sizeBytes\":${data.size}", "\"sizeBytes\":${data.size+1}")) }
    }
    @Test fun `only documented HTTPS download hosts are accepted`() {
        assertTrue(ReleaseContract.redirectAllowed("https://release-assets.githubusercontent.com/path?token=redacted".toHttpUrl()))
        assertTrue(ReleaseContract.redirectAllowed("https://objects.githubusercontent.com/path".toHttpUrl()))
        listOf("http://release-assets.githubusercontent.com/path", "https://release-assets.githubusercontent.com.evil.example/path", "https://127.0.0.1/path", "https://192.168.1.1/path", "https://name:password@objects.githubusercontent.com/path", "https://objects.githubusercontent.com:8443/path").forEach {
            assertFalse(ReleaseContract.redirectAllowed(it.toHttpUrl()))
        }
    }
    @Test fun `incremental copy validates length and hash`() {
        val update = parse(); val output = ByteArrayOutputStream()
        GitHubUpdates.verifyCopy(data.inputStream(), output, update, {}, {})
        assertArrayEquals(data, output.toByteArray())
        rejects(UpdateProblem.INCOMPLETE_DOWNLOAD) { GitHubUpdates.verifyCopy(data.dropLast(1).toByteArray().inputStream(), ByteArrayOutputStream(), update, {}, {}) }
        rejects(UpdateProblem.INCOMPLETE_DOWNLOAD) { GitHubUpdates.verifyCopy((data + 0.toByte()).inputStream(), ByteArrayOutputStream(), update, {}, {}) }
        rejects(UpdateProblem.INTEGRITY) { GitHubUpdates.verifyCopy(data.inputStream(), ByteArrayOutputStream(), update.copy(sha256 = "0".repeat(64)), {}, {}) }
    }
    @Test fun `copy cancellation stops before writing`() {
        val output = ByteArrayOutputStream()
        val failure = runCatching { GitHubUpdates.verifyCopy(data.inputStream(), output, parse(), { throw CancellationException() }, {}) }.exceptionOrNull()
        assertTrue(failure is CancellationException)
        assertEquals(0, output.size())
    }

    private fun client(handler: (String) -> Pair<Int, String>, headers: Map<String, String> = emptyMap()) = OkHttpClient.Builder()
        .followRedirects(false).addInterceptor { chain ->
            val (code, body) = handler(chain.request().url.toString())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
                .apply { for ((key, value) in headers) header(key, value) }.body(body.toResponseBody()).build()
        }.build()

    @Test fun `missing repository differs from repository without releases`() {
        rejects(UpdateProblem.REPOSITORY_UNAVAILABLE) { GitHubUpdates(client({ 404 to "" }), json, "test").latest() }
        rejects(UpdateProblem.NO_RELEASE) { GitHubUpdates(client({ if (it.endsWith("latest")) 404 to "" else 200 to "{}" }), json, "test").latest() }
    }
    @Test fun `HTTP errors and request limit are differentiated`() {
        rejects(UpdateProblem.NETWORK) { GitHubUpdates(client({ 403 to "" }), json, "test").latest() }
        rejects(UpdateProblem.RATE_LIMIT) { GitHubUpdates(client({ 403 to "" }, mapOf("X-RateLimit-Remaining" to "0")), json, "test").latest() }
        rejects(UpdateProblem.RATE_LIMIT) { GitHubUpdates(client({ 429 to "" }), json, "test").latest() }
        val error = runCatching { GitHubUpdates(client({ throw IOException("fixture") }), json, "test").latest() }.exceptionOrNull()
        assertTrue(error is IOException)
    }
    @Test fun `latest request retrieves exact release metadata`() {
        val requests = mutableListOf<String>()
        val github = GitHubUpdates(client({ requested -> requests += requested; 200 to if (requested.endsWith("latest")) release else manifest }), json, "test")
        assertEquals(parse(), github.latest())
        assertEquals(listOf("${UpdateDistribution.API_URL}/releases/latest", manifestUrl), requests)
    }
    @Test fun `insecure redirect is rejected before next request`() {
        val requests = mutableListOf<String>()
        val github = GitHubUpdates(client({ requested -> requests += requested; if (requested.endsWith("latest")) 200 to release else 302 to "" }, mapOf("Location" to "http://127.0.0.1/")), json, "test")
        rejects(UpdateProblem.UNSAFE_REDIRECT) { github.latest() }
        assertEquals(2, requests.size)
    }
    @Test fun `download refuses URL outside release even before network`() {
        val github = GitHubUpdates(client({ error("Unexpected request") }), json, "test")
        val file = File.createTempFile("update-test", ".apk")
        try { rejects(UpdateProblem.UNSAFE_REDIRECT) { github.download(parse().copy(apkUrl = "https://evil.example/a.apk"), file, {}, {}) } }
        finally { file.delete() }
    }
}
