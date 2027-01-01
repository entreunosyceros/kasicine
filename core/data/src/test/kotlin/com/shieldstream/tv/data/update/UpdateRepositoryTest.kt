package com.shieldstream.tv.data.update

import android.content.Context
import android.app.PendingIntent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.content.pm.PackageManager
import com.shieldstream.tv.domain.AppVersion
import com.shieldstream.tv.domain.UpdateDiagnostics
import com.shieldstream.tv.domain.UpdateDistribution
import com.shieldstream.tv.domain.UpdateState
import com.shieldstream.tv.domain.UpdateProblem
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateRepositoryTest {
    private val context = mockk<Context>()
    private val pm = mockk<PackageManager>()
    private val calls = AtomicInteger()
    private val downloads = AtomicInteger()
    private val bytes = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { zip ->
            listOf("AndroidManifest.xml", "classes.dex").forEach { name ->
                zip.putNextEntry(ZipEntry(name)); zip.write(byteArrayOf(1, 2)); zip.closeEntry()
            }
        }
    }.toByteArray()
    private val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private val version = AppVersion("0.1.5", 6, UpdateDistribution.APPLICATION_ID)
    private lateinit var cache: File
    private val downloaded = CountDownLatch(1)
    private val proceed = CountDownLatch(1)
    @Volatile private var permitted = false
    @Volatile private var holdDownload = false
    @Volatile private var installedCode = 7L

    @Before fun init() {
        cache = java.nio.file.Files.createTempDirectory("updater-fixture").toFile()
        every { context.cacheDir } returns cache
        every { context.packageName } returns version.applicationId
        every { context.packageManager } returns pm
        every { pm.canRequestPackageInstalls() } answers { permitted }
    }

    @After fun cleanup() { proceed.countDown(); cache.deleteRecursively() }

    private fun repository(): UpdateRepositoryImpl {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls.incrementAndGet()
            val name = chain.request().url.encodedPath
            val root = "${UpdateDistribution.REPOSITORY_URL}/releases/download/v0.1.6"
            val response = when {
                name.endsWith("/latest") -> """{"draft":false,"prerelease":false,"tag_name":"v0.1.6","assets":[{"name":"KasiCine-0.1.6-debug.apk","state":"uploaded","size":${bytes.size},"browser_download_url":"$root/KasiCine-0.1.6-debug.apk"},{"name":"kasicine-update.json","state":"uploaded","browser_download_url":"$root/kasicine-update.json"}]}""".toResponseBody()
                name.endsWith(".json") -> """{"schemaVersion":1,"applicationId":"${version.applicationId}","versionName":"0.1.6","versionCode":$installedCode,"apkFileName":"KasiCine-0.1.6-debug.apk","sha256":"$hash","sizeBytes":${bytes.size}}""".toResponseBody()
                else -> {
                    downloads.incrementAndGet()
                    downloaded.countDown()
                    if (holdDownload) proceed.await(5, TimeUnit.SECONDS)
                    bytes.toResponseBody()
                }
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("fixture").body(response).build()
        }.build()
        return UpdateRepositoryImpl(context, client, Json, version, UpdateDiagnostics { _, _, _, _ -> })
    }

    private fun awaitState(repo: UpdateRepositoryImpl, predicate: (UpdateState) -> Boolean) {
        repeat(400) { if (predicate(repo.state.value)) { Thread.sleep(25); return }; Thread.sleep(10) }
        error("Unexpected state ${repo.state.value::class.simpleName}")
    }

    @Test fun `automatic check is disabled and explicit check works on distribution package`() {
        val repo = repository(); repo.check(false); assertEquals(0, calls.get())
        repo.check(true); awaitState(repo) { it is UpdateState.Available }; assertEquals(2, calls.get())
        assertEquals(0, downloads.get())
    }
    @Test fun `same and lower version codes do not offer update`() {
        installedCode = 6; val repo = repository(); repo.check(true); awaitState(repo) { it is UpdateState.UpToDate }
        installedCode = 5; repo.check(true); awaitState(repo) { it is UpdateState.UpToDate }; assertEquals(0, downloads.get())
    }
    @Test fun `permission denied does not download and return with permission resumes one attempt`() {
        val repo = repository(); repo.check(true); awaitState(repo) { it is UpdateState.Available }
        repo.downloadAndInstall(); assertTrue(repo.state.value is UpdateState.NeedsPermission)
        repo.resumeAfterPermission(); assertEquals(0, downloads.get())
        permitted = true; holdDownload = true; repo.resumeAfterPermission()
        assertTrue(downloaded.await(5, TimeUnit.SECONDS)); repo.downloadAndInstall(); assertEquals(1, downloads.get())
        repo.cancel(); proceed.countDown(); awaitState(repo) { it is UpdateState.Cancelled }
        repeat(200) { if (File(cache, "updates").listFiles().orEmpty().isEmpty()) return; Thread.sleep(10) }
        fail("Cancelled download left temporary files")
    }
    @Test fun `verified download enters one installer session and cancellation is reported`() {
        permitted = true
        val installer = mockk<PackageInstaller>(relaxed = true)
        val session = mockk<PackageInstaller.Session>(relaxed = true)
        val output = ByteArrayOutputStream()
        fun identity(name: String, code: Long) = PackageInfo().apply {
            packageName = version.applicationId
            versionName = name
            setLongVersionCode(code)
            applicationInfo = ApplicationInfo().apply { minSdkVersion = 21 }
            signingInfo = mockk<SigningInfo> { every { apkContentsSigners } returns arrayOf(Signature("abcd")) }
        }
        every { pm.getPackageArchiveInfo(any(), PackageManager.GET_SIGNING_CERTIFICATES) } returns identity("0.1.6", 7)
        every { pm.getPackageInfo(version.applicationId, PackageManager.GET_SIGNING_CERTIFICATES) } returns identity("0.1.5", 6)
        every { pm.packageInstaller } returns installer
        every { installer.createSession(any()) } returns 42
        every { installer.openSession(42) } returns session
        every { session.openWrite("base.apk", 0, bytes.size.toLong()) } returns output
        val pending = mockk<PendingIntent>(relaxed = true)
        mockkStatic(PendingIntent::class)
        try {
            every { PendingIntent.getBroadcast(context, 42, any(), any()) } returns pending
            val repo = repository(); repo.check(true); awaitState(repo) { it is UpdateState.Available }
            repo.downloadAndInstall(); awaitState(repo) { it is UpdateState.ReadyToInstall }
            verify(exactly = 0) { session.commit(any()) }
            repo.confirmInstall(); awaitState(repo) { it is UpdateState.Installing }
            verify(timeout = 2_000, exactly = 1) { session.commit(any()) }
            assertArrayEquals(bytes, output.toByteArray())
            repo.downloadAndInstall(); assertEquals(1, downloads.get())
            UpdateInstallReceiver.onResult?.invoke(42, PackageInstaller.STATUS_FAILURE_ABORTED)
            assertEquals(UpdateProblem.INSTALL_CANCELLED, (repo.state.value as UpdateState.Failed).problem)
            verify(exactly = 1) { installer.abandonSession(42) }
        } finally {
            unmockkStatic(PendingIntent::class)
        }
    }

}
