package com.shieldstream.tv.data.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.shieldstream.tv.domain.AppUpdate
import com.shieldstream.tv.domain.AppVersion
import com.shieldstream.tv.domain.UpdateDiagnostics
import com.shieldstream.tv.domain.UpdateDistribution
import com.shieldstream.tv.domain.UpdateEvent
import com.shieldstream.tv.domain.UpdateProblem
import com.shieldstream.tv.domain.UpdateRepository
import com.shieldstream.tv.domain.UpdateState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.Json
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.io.File
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UpdateRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    base: OkHttpClient,
    json: Json,
    private val version: AppVersion,
    private val diagnostics: UpdateDiagnostics,
) : UpdateRepository {
    private val client = base.newBuilder().dispatcher(Dispatcher())
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .proxy(Proxy.NO_PROXY)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = base.dns.lookup(hostname).filter(::publicAddress)
                .ifEmpty { throw UnknownHostException("No public address") }
        })
        .readTimeout(30, TimeUnit.SECONDS).callTimeout(10, TimeUnit.MINUTES).build()
    private val github = GitHubUpdates(client, json, "KasiCine/${version.name}")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir = File(context.cacheDir, "updates")
    private val _state = MutableStateFlow<UpdateState>(if (version.applicationId == UpdateDistribution.APPLICATION_ID) UpdateState.Idle else UpdateState.Unsupported)
    override val state: StateFlow<UpdateState> = _state.asStateFlow()
    private val _promptDismissed = MutableStateFlow(true)
    override val promptDismissed: StateFlow<Boolean> = _promptDismissed.asStateFlow()
    private var job: Job? = null
    private var sessionId: Int? = null
    private var verifiedApk: File? = null

    init {
        UpdateInstallReceiver.onResult = ::installResult
    }

    @Synchronized
    override fun check(manual: Boolean) {
        if (!manual || _state.value == UpdateState.Unsupported || job?.isCompleted == false || sessionId != null) return
        verifiedApk?.delete()
        verifiedApk = null
        _promptDismissed.value = false
        _state.value = UpdateState.Checking
        record(UpdateEvent.CHECK_STARTED)
        job = scope.launch {
            try {
                val ctx = currentCoroutineContext()
                val latest = github.latest { ctx.ensureActive() }
                ctx.ensureActive()
                record(UpdateEvent.CHECK_RESULT, latest)
                _state.value = if (latest.versionCode > version.code) UpdateState.Available(version.name, latest) else UpdateState.UpToDate(version.name)
            } catch (e: Exception) {
                if (e is CancellationException || !isActive) {
                    _state.value = UpdateState.Cancelled(null)
                } else fail(e, null)
            }
        }
    }

    @Synchronized
    override fun downloadAndInstall() {
        val update = when (val s = _state.value) {
            is UpdateState.Available -> s.update
            is UpdateState.NeedsPermission -> s.update
            is UpdateState.Cancelled -> s.update ?: return
            is UpdateState.Failed -> s.update ?: return
            else -> return
        }
        if (job?.isCompleted == false || sessionId != null) return
        _promptDismissed.value = false
        if (!hasPermission()) {
            _state.value = UpdateState.NeedsPermission(update)
            return
        }
        _state.value = UpdateState.Downloading(update, 0)
        record(UpdateEvent.DOWNLOAD_STARTED, update)
        job = scope.launch {
            var apk: File? = null
            try {
                dir.mkdirs()
                dir.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
                requireUpdate(dir.isDirectory && dir.usableSpace >= update.sizeBytes * 2 + 16 * 1024 * 1024, UpdateProblem.INSUFFICIENT_SPACE)
                val downloaded = File.createTempFile("kasicine-", ".apk", dir)
                apk = downloaded
                val ctx = currentCoroutineContext()
                var lastShown = 0L
                github.download(update, downloaded, { ctx.ensureActive() }) { bytes ->
                    if (bytes == update.sizeBytes || bytes - lastShown >= 256 * 1024) {
                        lastShown = bytes
                        _state.value = UpdateState.Downloading(update, bytes)
                    }
                }
                record(UpdateEvent.DOWNLOAD_COMPLETED, update)
                record(UpdateEvent.HASH_VERIFIED, update)
                ApkVerification.verify(context, downloaded, update, version)
                record(UpdateEvent.PACKAGE_VERIFIED, update)
                ctx.ensureActive()
                if (!hasPermission()) {
                    _state.value = UpdateState.NeedsPermission(update)
                    return@launch
                }
                synchronized(this@UpdateRepositoryImpl) {
                    ctx.ensureActive()
                    verifiedApk = apk
                    apk = null // ownership passes to confirmation or cancellation
                    _state.value = UpdateState.ReadyToInstall(update)
                }
            } catch (e: Exception) {
                if (e is CancellationException || !isActive) {
                    record(UpdateEvent.DOWNLOAD_CANCELLED, update)
                    _state.value = UpdateState.Cancelled(update)
                } else fail(e, update)
            } finally {
                apk?.delete()
            }
        }
    }

    @Synchronized
    override fun confirmInstall() {
        val update = (_state.value as? UpdateState.ReadyToInstall)?.update ?: return
        if (sessionId != null) return
        val apk = verifiedApk ?: return
        verifiedApk = null
        if (!hasPermission()) {
            apk.delete()
            _state.value = UpdateState.NeedsPermission(update)
            return
        }
        _state.value = UpdateState.Installing(update)
        job = scope.launch {
            try {
                val ctx = currentCoroutineContext()
                ApkVerification.verify(context, apk, update, version)
                install(apk, update) { ctx.ensureActive() }
            } catch (e: Exception) {
                if (e is CancellationException || !isActive) {
                    _state.value = UpdateState.Cancelled(update)
                } else fail(UpdateException((e as? UpdateException)?.problem ?: UpdateProblem.INSTALL_FAILED), update)
            } finally {
                apk.delete()
            }
        }
        job?.invokeOnCompletion { apk.delete() }
    }

    override fun resumeAfterPermission() {
        if (_state.value is UpdateState.NeedsPermission && hasPermission()) downloadAndInstall()
    }

    @Synchronized
    override fun cancel() {
        if (sessionId != null) return // Android owns the committed session and its confirmation.
        job?.cancel()
        client.dispatcher.cancelAll()
        verifiedApk?.delete()
        verifiedApk = null
        when (val state = _state.value) {
            is UpdateState.Downloading -> _state.value = UpdateState.Cancelled(state.update)
            is UpdateState.NeedsPermission -> _state.value = UpdateState.Cancelled(state.update)
            is UpdateState.ReadyToInstall -> _state.value = UpdateState.Cancelled(state.update)
            is UpdateState.Installing -> _state.value = UpdateState.Cancelled(state.update)
            UpdateState.Checking -> _state.value = UpdateState.Cancelled(null)
            else -> Unit
        }
    }

    override fun dismissPrompt() {
        cancel()
        _promptDismissed.value = true
    }

    private fun hasPermission(): Boolean = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    private fun install(apk: File, update: AppUpdate, checkpoint: () -> Unit) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(UpdateDistribution.APPLICATION_ID)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        var committed = false
        try {
            installer.openSession(id).use { session ->
                apk.inputStream().use { input ->
                    session.openWrite("base.apk", 0, apk.length()).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            checkpoint()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                        }
                        session.fsync(output)
                    }
                }
                synchronized(this) {
                    checkpoint()
                    sessionId = id
                    _state.value = UpdateState.Installing(update)
                    val intent = Intent(context, UpdateInstallReceiver::class.java)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    val callback = PendingIntent.getBroadcast(context, id, intent, flags)
                    session.commit(callback.intentSender)
                    committed = true
                    record(UpdateEvent.INSTALL_REQUESTED, update)
                }
            }
        } finally {
            if (!committed) {
                synchronized(this) { if (sessionId == id) sessionId = null }
                runCatching { installer.abandonSession(id) }
            }
        }
    }

    @Synchronized
    private fun installResult(id: Int, status: Int) {
        if (id != sessionId) return
        val update = (_state.value as? UpdateState.Installing)?.update ?: return
        sessionId = null
        if (status == PackageInstaller.STATUS_SUCCESS) {
            record(UpdateEvent.INSTALL_RESULT, update)
            _state.value = UpdateState.Idle // successful package replacement normally restarts this process
            _promptDismissed.value = true
        } else {
            val problem = if (status == PackageInstaller.STATUS_FAILURE_ABORTED) UpdateProblem.INSTALL_CANCELLED else UpdateProblem.INSTALL_FAILED
            record(UpdateEvent.INSTALL_RESULT, update, problem)
            _state.value = UpdateState.Failed(problem, update)
            runCatching { context.packageManager.packageInstaller.abandonSession(id) }
        }
    }

    private fun fail(e: Exception, update: AppUpdate?) {
        val problem = (e as? UpdateException)?.problem ?: if (_state.value is UpdateState.Installing) UpdateProblem.INSTALL_FAILED else UpdateProblem.NETWORK
        record(UpdateEvent.ERROR, update, problem)
        _state.value = UpdateState.Failed(problem, update)
    }

    private fun record(event: UpdateEvent, update: AppUpdate? = null, problem: UpdateProblem? = null) {
        diagnostics.record(event, version.code, update?.versionCode, problem)
    }

    private fun publicAddress(address: InetAddress): Boolean {
        val bytes = address.address
        val uniqueLocal = bytes.size == 16 && bytes[0].toInt() and 0xfe == 0xfc
        val carrierNat = bytes.size == 4 && bytes[0].toInt() and 0xff == 100 && bytes[1].toInt() and 0xc0 == 64
        return !address.isAnyLocalAddress && !address.isLoopbackAddress && !address.isLinkLocalAddress &&
            !address.isSiteLocalAddress && !address.isMulticastAddress && !uniqueLocal && !carrierNat
    }
}
