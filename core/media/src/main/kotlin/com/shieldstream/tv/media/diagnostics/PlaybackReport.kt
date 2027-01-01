package com.shieldstream.tv.media.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import androidx.media3.common.MediaLibraryInfo
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.shieldstream.tv.domain.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class DiagnosticStatus(val enabled: Boolean, val events: Int = 0, val errors: Int = 0)
data class DiagnosticExport(val filename: String, val text: String)

enum class DiagnosticPhase {
    RESOLVE, RESOLVED, INITIALIZE, VIDEO_FORMAT, AUDIO_FORMAT, VIDEO_DECODER, AUDIO_DECODER,
    BUFFERING, READY, FIRST_FRAME, ERROR, RESOLUTION_ERROR, RELEASE, EXIT,
    RECOVERY_START, RECOVERY_NEXT, RECOVERY_SUCCESS, RECOVERY_EXHAUSTED, RECOVERY_CANCEL, UPDATE,
}

/** Opacity across playback attempts, independent of title, provider, account or device identity. */
class DiagnosticSession {
    internal val id = UUID.randomUUID().toString()
    private val start = SystemClock.elapsedRealtime()
    internal fun elapsed() = SystemClock.elapsedRealtime() - start
}

@Singleton
class PlaybackReport @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
) {
    private val prefs = context.getSharedPreferences("playback_diagnostics", Context.MODE_PRIVATE)
    private val history = DiagnosticHistory(File(context.noBackupFilesDir, "playback-diagnostics/events.txt"))
    private val _status = MutableStateFlow(DiagnosticStatus(runCatching { prefs.getBoolean("enabled", false) }.getOrDefault(false)))
    val status = _status.asStateFlow()
    val enabled: Boolean get() = status.value.enabled

    // A single IO consumer serializes records, export and deletion with bounded pending work.
    private val commands = Channel<() -> Unit>(32)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        scope.launch {
            runCatching { publish(history.prune()) }
            for (command in commands) runCatching { command() }
        }
    }

    fun record(session: DiagnosticSession, phase: DiagnosticPhase, detail: DiagnosticDetail = DiagnosticDetail.Empty, memory: Boolean = false) {
        val essential = phase in setOf(DiagnosticPhase.ERROR, DiagnosticPhase.RESOLUTION_ERROR, DiagnosticPhase.RESOLVE, DiagnosticPhase.RESOLVED, DiagnosticPhase.RECOVERY_START, DiagnosticPhase.RECOVERY_NEXT, DiagnosticPhase.RECOVERY_SUCCESS, DiagnosticPhase.RECOVERY_EXHAUSTED, DiagnosticPhase.RECOVERY_CANCEL)
        if (!enabled && !essential) return
        val detailed = enabled
        val timestamp = System.currentTimeMillis()
        val elapsed = session.elapsed()
        val safeDetail = (if (detailed) detail.text else detail.essential).take(6_000)
        commands.trySend {
            val snapshot = if (memory && detailed) memorySnapshot() else ""
            history.append("$timestamp\t${session.id}\t$phase\t$safeDetail\telapsedMs=$elapsed $snapshot")
            publish(history.read())
        }
    }

    fun recordUpdate(event: com.shieldstream.tv.domain.UpdateEvent, installed: Long, available: Long?, problem: com.shieldstream.tv.domain.UpdateProblem?) {
        if (!enabled) return
        val session = DiagnosticSession()
        record(session, DiagnosticPhase.UPDATE, DiagnosticDetail.update(event, installed, available, problem))
    }

    suspend fun setEnabled(value: Boolean): Boolean = submit {
        val saved = prefs.edit().putBoolean("enabled", value).commit()
        if (saved) _status.value = _status.value.copy(enabled = value)
        saved
    }

    suspend fun clear(): Boolean = submit {
        history.clear()
        publish(emptyList())
        true
    }

    @OptIn(UnstableApi::class)
    suspend fun export(): DiagnosticExport {
        val optimization = withTimeoutOrNull(1_000) { settings.deviceOptimization.first().name } ?: "unknown"
        return submit {
            val rows = history.prune()
            publish(rows)
            val date = Date()
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val versionCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
            val text = buildString {
                appendLine("KasiCine — Diagnóstico de reproducción / Playback diagnostics")
                appendLine("Version: ${info.versionName} ($versionCode)")
                appendLine("Date: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(date)}")
                appendLine("Device: ${safeDevice(Build.MANUFACTURER)} ${safeDevice(Build.MODEL)}")
                appendLine("Android: ${safeDevice(Build.VERSION.RELEASE)}, API ${Build.VERSION.SDK_INT}, ABI ${Build.SUPPORTED_ABIS.joinToString()}")
                appendLine("Media3 ${MediaLibraryInfo.VERSION}; FFmpeg Jellyfin 1.6.1+2; AV1 extension 1.6.0")
                appendLine("Device optimization: $optimization; lightweight UI: ${settings.lightweightUiEnabled}; detailed: $enabled")
                appendLine("Sessions: ${rows.map { it.split('\t', limit = 3)[1] }.distinct().size}; events: ${rows.size}; errors: ${status.value.errors}")
                appendLine("Unknown values: unavailable. Exception messages and file names are excluded.")
                appendLine()
                appendLine("[Playback events / memory]")
                val eventTime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.ROOT)
                rows.forEach { row ->
                    val parts = row.split('\t', limit = 5)
                    appendLine(eventTime.format(Date(parts[0].toLong())) + " | " + parts.drop(1).joinToString(" | "))
                }
                appendLine()
                appendLine("[Process exit history]")
                appendLine(exitHistory())
            }
            DiagnosticExport("kasicine-diagnostico-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(date)}.txt", text)
        }
    }

    private suspend fun <T> submit(action: () -> T): T {
        val result = CompletableDeferred<T>()
        commands.send { runCatching(action).fold(result::complete, result::completeExceptionally) }
        return result.await()
    }

    private fun publish(rows: List<String>) {
        _status.value = _status.value.copy(events = rows.size, errors = rows.count {
            it.split('\t', limit = 4).getOrNull(2) in setOf("ERROR", "RESOLUTION_ERROR")
        })
    }

    private fun safeDevice(value: String): String = value.take(80).filter { it.isLetterOrDigit() || it in " ._-()" }

    private fun memorySnapshot(): String = runCatching {
        val runtime = Runtime.getRuntime()
        val memory = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        val rss = File("/proc/self/status").useLines { lines -> lines.firstOrNull { it.startsWith("VmRSS:") } }
            ?.substringAfter(':')?.trim()?.substringBefore(' ')?.toLongOrNull()
        "pssKiB=${Debug.getPss()} rssKiB=${rss ?: "unknown"} javaUsed=${runtime.totalMemory() - runtime.freeMemory()} " +
            "javaAllocated=${runtime.totalMemory()} javaMax=${runtime.maxMemory()} nativeAllocated=${Debug.getNativeHeapAllocatedSize()} lowMemory=${memory.lowMemory}"
    }.getOrDefault("memory=unknown")

    private fun exitHistory(): String {
        if (Build.VERSION.SDK_INT < 30) return "Unavailable (API < 30)"
        return runCatching {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            manager.getHistoricalProcessExitReasons(context.packageName, 0, 5)
                .filter { it.timestamp >= System.currentTimeMillis() - DiagnosticHistory.MAX_AGE_MS }
                .joinToString("\n") {
                    "time=${it.timestamp} process=${if (it.processName == context.packageName) "main" else "auxiliary"} reason=${it.reason} status=${it.status} pssKiB=${it.pss} rssKiB=${it.rss}"
                }.ifEmpty { "No recent exit records" }
        }.getOrDefault("Unavailable")
    }
}
