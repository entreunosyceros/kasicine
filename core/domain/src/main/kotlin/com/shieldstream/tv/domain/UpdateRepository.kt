package com.shieldstream.tv.domain

import kotlinx.coroutines.flow.StateFlow

object UpdateDistribution {
    const val REPOSITORY = "entreunosyceros/kasicine"
    const val REPOSITORY_URL = "https://github.com/$REPOSITORY"
    const val API_URL = "https://api.github.com/repos/$REPOSITORY"
    const val APPLICATION_ID = "com.entreunosyceros.kasicine"
    const val METADATA_FILENAME = "kasicine-update.json"
}

data class AppVersion(val name: String, val code: Long, val applicationId: String)

data class AppUpdate(
    val version: String,
    val versionCode: Long,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val sha256: String,
    val releaseTag: String = "v$version",
)

enum class UpdateProblem {
    REPOSITORY_UNAVAILABLE, NO_RELEASE, NO_APK, INVALID_METADATA, NETWORK, RATE_LIMIT,
    INSUFFICIENT_SPACE, INCOMPLETE_DOWNLOAD, INTEGRITY, PACKAGE, VERSION, SIGNATURE,
    ANDROID_VERSION, ABI, UNSAFE_REDIRECT, INSTALL_FAILED, INSTALL_CANCELLED,
}

enum class UpdateEvent {
    CHECK_STARTED, CHECK_RESULT, DOWNLOAD_STARTED, DOWNLOAD_COMPLETED, DOWNLOAD_CANCELLED,
    HASH_VERIFIED, PACKAGE_VERIFIED, INSTALL_REQUESTED, INSTALL_RESULT, ERROR,
}

fun interface UpdateDiagnostics {
    fun record(event: UpdateEvent, installedCode: Long, availableCode: Long?, problem: UpdateProblem?)
}

sealed interface UpdateState {
    data object Unsupported : UpdateState
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val current: String) : UpdateState
    data class Available(val current: String, val update: AppUpdate) : UpdateState
    data class Downloading(val update: AppUpdate, val bytes: Long) : UpdateState {
        val progress: Float get() = (bytes.toDouble() / update.sizeBytes).toFloat().coerceIn(0f, 1f)
    }
    data class Cancelled(val update: AppUpdate?) : UpdateState
    data class NeedsPermission(val update: AppUpdate) : UpdateState
    data class ReadyToInstall(val update: AppUpdate) : UpdateState
    data class Installing(val update: AppUpdate) : UpdateState
    data class Failed(val problem: UpdateProblem, val update: AppUpdate?) : UpdateState
}

interface UpdateRepository {
    val state: StateFlow<UpdateState>
    val promptDismissed: StateFlow<Boolean>
    fun check(manual: Boolean)
    fun downloadAndInstall()
    fun confirmInstall()
    fun resumeAfterPermission()
    fun cancel()
    fun dismissPrompt()
}
