package com.shieldstream.tv.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.shieldstream.tv.domain.AppUpdate
import com.shieldstream.tv.domain.AppVersion
import com.shieldstream.tv.domain.UpdateDistribution
import com.shieldstream.tv.domain.UpdateProblem
import java.io.File
import java.util.zip.ZipFile

internal object ApkVerification {
    @Suppress("DEPRECATION")
    fun verify(context: Context, apk: File, update: AppUpdate, installed: AppVersion) {
        requireUpdate(apk.length() == update.sizeBytes, UpdateProblem.INTEGRITY)
        val abis = try {
            ZipFile(apk).use { zip ->
                requireUpdate(zip.getEntry("AndroidManifest.xml") != null && zip.getEntry("classes.dex") != null, UpdateProblem.INTEGRITY)
                zip.entries().asSequence().filter { it.name.startsWith("lib/") && it.name.endsWith(".so") }
                    .map { it.name.split('/')[1] }.toSet()
            }
        } catch (_: java.util.zip.ZipException) {
            throw UpdateException(UpdateProblem.INTEGRITY)
        }
        requireUpdate(abis.isEmpty() || Build.SUPPORTED_ABIS.any { it in abis }, UpdateProblem.ABI)
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val pm = context.packageManager
        val candidate = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: throw UpdateException(UpdateProblem.INTEGRITY)
        val current = pm.getPackageInfo(context.packageName, flags)
        requireUpdate(candidate.packageName == UpdateDistribution.APPLICATION_ID && candidate.packageName == current.packageName, UpdateProblem.PACKAGE)
        requireUpdate(code(candidate) == update.versionCode && candidate.versionName == update.version && code(candidate) > installed.code && code(candidate) > code(current), UpdateProblem.VERSION)
        if (Build.VERSION.SDK_INT >= 24) {
            requireUpdate((candidate.applicationInfo?.minSdkVersion ?: Int.MAX_VALUE) <= Build.VERSION.SDK_INT, UpdateProblem.ANDROID_VERSION)
        }
        // The system package parser also enforces compatibility on API 21–23; the installer rechecks signatures.
        val expected = signers(current)
        requireUpdate(expected.isNotEmpty() && signers(candidate) == expected, UpdateProblem.SIGNATURE)
    }

    @Suppress("DEPRECATION")
    private fun code(info: PackageInfo): Long = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        return signatures.orEmpty().map { it.toCharsString() }.toSet()
    }
}
