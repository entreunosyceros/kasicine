package com.shieldstream.tv.data.update

import com.shieldstream.tv.domain.AppUpdate
import com.shieldstream.tv.domain.UpdateDistribution
import com.shieldstream.tv.domain.UpdateProblem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

internal class UpdateException(val problem: UpdateProblem) : IOException(problem.name)
internal fun requireUpdate(condition: Boolean, problem: UpdateProblem) {
    if (!condition) throw UpdateException(problem)
}

internal object ReleaseContract {
    const val MAX_APK = 512L * 1024 * 1024
    const val MAX_RELEASE = 1024 * 1024
    const val MAX_METADATA = 16 * 1024
    private val versionPattern = Regex("[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}")
    private val hashPattern = Regex("[a-fA-F0-9]{64}")
    private val cdnHosts = setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com")

    data class Release(val version: String, val tag: String, val notes: String, val assets: JsonArray) {
        fun asset(name: String): JsonObject {
            val candidates = assets.filterIsInstance<JsonObject>().filter { it.text("name") == name }
            requireUpdate(candidates.size == 1, if (name == UpdateDistribution.METADATA_FILENAME) UpdateProblem.INVALID_METADATA else UpdateProblem.NO_APK)
            return candidates.single()
        }
        fun url(asset: JsonObject, name: String): String {
            val expected = "${UpdateDistribution.REPOSITORY_URL}/releases/download/$tag/$name"
            requireUpdate(asset.text("browser_download_url") == expected && asset.text("state") == "uploaded", UpdateProblem.INVALID_METADATA)
            return expected
        }
    }

    fun parseRelease(json: Json, body: String): Release {
        val release = parseObject(json, body)
        requireUpdate(release.boolean("draft") == false && release.boolean("prerelease") == false, UpdateProblem.NO_RELEASE)
        val tag = release.text("tag_name").orEmpty()
        val version = tag.drop(1)
        requireUpdate(tag.firstOrNull() in listOf('v', 'V') && versionPattern.matches(version), UpdateProblem.INVALID_METADATA)
        val assets = release["assets"] as? JsonArray ?: throw UpdateException(UpdateProblem.INVALID_METADATA)
        return Release(version, tag, release.text("body").orEmpty().take(12_000), assets)
    }

    fun parseUpdate(json: Json, release: Release, metadata: String): AppUpdate {
        val manifest = parseObject(json, metadata)
        requireUpdate(manifest.number("schemaVersion") == 1L, UpdateProblem.INVALID_METADATA)
        requireUpdate(manifest.text("applicationId") == UpdateDistribution.APPLICATION_ID, UpdateProblem.PACKAGE)
        val version = manifest.text("versionName")
        requireUpdate(version == release.version, UpdateProblem.VERSION)
        val code = manifest.number("versionCode") ?: 0L
        requireUpdate(code in 1..Long.MAX_VALUE, UpdateProblem.INVALID_METADATA)
        val filename = "KasiCine-${release.version}-debug.apk"
        requireUpdate(manifest.text("apkFileName") == filename, UpdateProblem.NO_APK)
        val size = manifest.number("sizeBytes") ?: 0L
        val hash = manifest.text("sha256").orEmpty()
        requireUpdate(size in 1..MAX_APK && hashPattern.matches(hash), UpdateProblem.INVALID_METADATA)
        val apk = release.asset(filename)
        requireUpdate(apk.number("size") == size, UpdateProblem.INVALID_METADATA)
        val digest = apk.text("digest")
        if (digest != null) requireUpdate(digest.equals("sha256:$hash", ignoreCase = true), UpdateProblem.INTEGRITY)
        return AppUpdate(release.version, code, release.notes, release.url(apk, filename), size, hash.lowercase(), release.tag)
    }

    fun redirectAllowed(url: HttpUrl): Boolean = url.isHttps && url.port == 443 &&
        url.username.isEmpty() && url.password.isEmpty() && url.host in cdnHosts && url.fragment == null

    private fun parseObject(json: Json, text: String): JsonObject = try {
        json.parseToJsonElement(text) as? JsonObject ?: throw UpdateException(UpdateProblem.INVALID_METADATA)
    } catch (e: IllegalArgumentException) {
        throw UpdateException(UpdateProblem.INVALID_METADATA)
    }
    private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.number(name: String): Long? = (this[name] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
    private fun JsonObject.boolean(name: String): Boolean? = (this[name] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
}

/** No automatic redirects; each destination is constrained before a connection is opened. */
internal class GitHubUpdates(private val client: OkHttpClient, private val json: Json, private val userAgent: String) {
    fun latest(checkpoint: () -> Unit = {}): AppUpdate {
        checkpoint()
        val latest = api("${UpdateDistribution.API_URL}/releases/latest").use { response ->
            if (response.code == 404) null else {
                checkStatus(response)
                readText(response, ReleaseContract.MAX_RELEASE)
            }
        }
        if (latest == null) {
            checkpoint()
            api(UpdateDistribution.API_URL).use { response ->
                if (response.code == 404) throw UpdateException(UpdateProblem.REPOSITORY_UNAVAILABLE)
                checkStatus(response)
                throw UpdateException(UpdateProblem.NO_RELEASE)
            }
        }
        val release = ReleaseContract.parseRelease(json, latest)
        val manifest = release.asset(UpdateDistribution.METADATA_FILENAME)
        val manifestUrl = release.url(manifest, UpdateDistribution.METADATA_FILENAME)
        val text = asset(manifestUrl, checkpoint).use { response ->
            checkStatus(response)
            readText(response, ReleaseContract.MAX_METADATA)
        }
        return ReleaseContract.parseUpdate(json, release, text)
    }

    fun download(update: AppUpdate, file: File, checkpoint: () -> Unit, progress: (Long) -> Unit) {
        requireUpdate(update.releaseTag == "v${update.version}" || update.releaseTag == "V${update.version}", UpdateProblem.UNSAFE_REDIRECT)
        requireUpdate(update.apkUrl == "${UpdateDistribution.REPOSITORY_URL}/releases/download/${update.releaseTag}/KasiCine-${update.version}-debug.apk", UpdateProblem.UNSAFE_REDIRECT)
        asset(update.apkUrl, checkpoint).use { response ->
            checkStatus(response)
            val body = response.body ?: throw UpdateException(UpdateProblem.INCOMPLETE_DOWNLOAD)
            requireUpdate(body.contentLength() == -1L || body.contentLength() == update.sizeBytes, UpdateProblem.INCOMPLETE_DOWNLOAD)
            file.outputStream().use { output ->
                body.byteStream().use { input -> verifyCopy(input, output, update, checkpoint, progress) }
            }
        }
    }

    private fun api(url: String): Response = execute(url, "application/vnd.github+json")

    private fun asset(url: String, checkpoint: () -> Unit): Response {
        var next = url
        repeat(5) {
            checkpoint()
            val response = execute(next, "application/octet-stream")
            if (response.code !in listOf(301, 302, 303, 307, 308)) return response
            val target = response.use { r -> r.header("Location")?.toHttpUrlOrNull() }
            requireUpdate(target != null && ReleaseContract.redirectAllowed(target), UpdateProblem.UNSAFE_REDIRECT)
            next = checkNotNull(target).toString()
        }
        throw UpdateException(UpdateProblem.UNSAFE_REDIRECT)
    }

    private fun execute(url: String, accept: String): Response = client.newCall(Request.Builder().url(url)
        .header("Accept", accept).header("User-Agent", userAgent).header("X-GitHub-Api-Version", "2022-11-28")
        .header("Accept-Encoding", "identity").build()).execute()

    internal companion object {
        fun checkStatus(response: Response) {
            if (response.isSuccessful) return
            throw UpdateException(when {
                response.code == 429 || response.code == 403 && (response.header("X-RateLimit-Remaining") == "0" || response.header("Retry-After") != null) -> UpdateProblem.RATE_LIMIT
                response.code == 404 -> UpdateProblem.NO_APK
                response.isRedirect -> UpdateProblem.UNSAFE_REDIRECT
                else -> UpdateProblem.NETWORK
            })
        }

        private fun readText(response: Response, max: Int): String {
            val body = response.body ?: throw UpdateException(UpdateProblem.INVALID_METADATA)
            requireUpdate(body.contentLength() <= max, UpdateProblem.INVALID_METADATA)
            return body.byteStream().use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count == -1) break
                    requireUpdate(out.size() + count <= max, UpdateProblem.INVALID_METADATA)
                    out.write(buffer, 0, count)
                }
                out.toString(Charsets.UTF_8.name())
            }
        }

        fun verifyCopy(input: InputStream, output: OutputStream, update: AppUpdate, checkpoint: () -> Unit, progress: (Long) -> Unit) {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            var bytes = 0L
            while (true) {
                checkpoint()
                val n = input.read(buffer)
                if (n == -1) break
                bytes += n
                requireUpdate(bytes <= update.sizeBytes, UpdateProblem.INCOMPLETE_DOWNLOAD)
                digest.update(buffer, 0, n)
                output.write(buffer, 0, n)
                progress(bytes)
            }
            checkpoint()
            requireUpdate(bytes == update.sizeBytes, UpdateProblem.INCOMPLETE_DOWNLOAD)
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            requireUpdate(hash == update.sha256, UpdateProblem.INTEGRITY)
        }
    }
}
