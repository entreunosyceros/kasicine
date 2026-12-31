package com.shieldstream.tv.data.update

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import com.shieldstream.tv.domain.AppUpdate
import com.shieldstream.tv.domain.AppVersion
import com.shieldstream.tv.domain.UpdateDistribution
import com.shieldstream.tv.domain.UpdateProblem
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ApkVerificationTest {
    private val context = mockk<Context>()
    private val pm = mockk<PackageManager>()
    private val installed = AppVersion("0.1.5", 6, UpdateDistribution.APPLICATION_ID)
    private lateinit var file: File
    private lateinit var candidate: PackageInfo
    private lateinit var update: AppUpdate

    @Before fun setup() {
        file = File.createTempFile("fake-archive", ".apk")
        ZipOutputStream(file.outputStream()).use { zip ->
            listOf("AndroidManifest.xml", "classes.dex").forEach { name ->
                zip.putNextEntry(ZipEntry(name)); zip.write(byteArrayOf(1,2)); zip.closeEntry()
            }
        }
        update = AppUpdate("0.1.6", 7, "", "", file.length(), "0".repeat(64))
        candidate = info("0.1.6", 7, "abcd")
        every { context.packageName } returns installed.applicationId
        every { context.packageManager } returns pm
        every { pm.getPackageInfo(installed.applicationId, PackageManager.GET_SIGNING_CERTIFICATES) } returns info("0.1.5", 6, "abcd")
        every { pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES) } answers { candidate }
    }

    @After fun cleanup() { file.delete() }

    private fun info(name: String, code: Long, signature: String): PackageInfo = PackageInfo().apply {
        packageName = UpdateDistribution.APPLICATION_ID
        versionName = name
        setLongVersionCode(code)
        applicationInfo = ApplicationInfo().apply { minSdkVersion = 21 }
        signingInfo = mockk<SigningInfo> { every { apkContentsSigners } returns arrayOf(Signature(signature)) }
    }

    private fun rejects(problem: UpdateProblem) {
        val error = runCatching { ApkVerification.verify(context, file, update, installed) }.exceptionOrNull() as? UpdateException
        assertEquals(problem, error?.problem)
    }

    @Test fun `matching package metadata and signing identity pass preflight`() = ApkVerification.verify(context, file, update, installed)
    @Test fun `different signing identity cannot be installed`() { candidate = info("0.1.6", 7, "efab"); rejects(UpdateProblem.SIGNATURE) }
    @Test fun `different package is rejected`() { candidate.packageName = "other.app"; rejects(UpdateProblem.PACKAGE) }
    @Test fun `different version name is rejected`() { candidate.versionName = "0.1.7"; rejects(UpdateProblem.VERSION) }
    @Test fun `different version code is rejected`() { candidate.setLongVersionCode(8); rejects(UpdateProblem.VERSION) }
    @Test fun `same or lower version code is rejected`() {
        candidate.setLongVersionCode(6); update = update.copy(versionCode = 6); rejects(UpdateProblem.VERSION)
        candidate.setLongVersionCode(5); update = update.copy(versionCode = 5); rejects(UpdateProblem.VERSION)
    }
    @Test fun `incompatible Android version is rejected`() { candidate.applicationInfo!!.minSdkVersion = 99; rejects(UpdateProblem.ANDROID_VERSION) }
    @Test fun `corrupt APK is rejected even when metadata matches size`() { file.writeText("invalid zip"); update = update.copy(sizeBytes = file.length()); rejects(UpdateProblem.INTEGRITY) }
}
