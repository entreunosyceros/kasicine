package com.shieldstream.tv.player

import android.content.Context
import android.graphics.ImageFormat
import android.media.ImageReader
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.shieldstream.tv.media.Media3Factory
import com.shieldstream.tv.model.PlaybackPolicy
import com.shieldstream.tv.model.DeviceOptimization
import com.shieldstream.tv.model.MediaCodecMode
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.media.diagnostics.*
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real decoder/surface smoke tests on the available hardware. Optional codecs may be unsupported;
 * the diagnostic log records the observed outcome instead of making them universal requirements.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class PlaybackCompatibilityInstrumentedTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val factory = Media3Factory(context)
    private val settings = Proxy.newProxyInstance(
        SettingsRepository::class.java.classLoader, arrayOf(SettingsRepository::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "getDeviceOptimization" -> flowOf(DeviceOptimization.AUTOMATIC)
            "getLightweightUiEnabled" -> false
            else -> error("Unexpected settings access: ${method.name}")
        }
    } as SettingsRepository
    private val report = PlaybackReport(context, settings)

    @Test
    fun playbackMatrixAndRecovery(): Unit = runBlocking {
        report.clear()
        report.setEnabled(false)
        repeat(3) { play("matrix/h264-aac.mp4") }
        report.setEnabled(true)
        repeat(3) { play("matrix/h264-aac.mp4") }

        val fixtures = context.assets.list("matrix").orEmpty().sorted()
        assertTrue("Synthetic fixtures are present", fixtures.size >= 15)
        val results = fixtures.associateWith { name -> play("matrix/$name") }
        val baseline = checkNotNull(results["h264-aac.mp4"])
        assertTrue("H264/AAC baseline: $baseline", baseline.firstFrame && baseline.positionMs > 300)
        // The known multi-track fixture exercises the same extractors without changing the app.
        play("multi-track.mkv")

        val invalid = File(context.cacheDir, "matrix-invalid.bin").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val failed = playFile("invalid.bin", invalid)
        assertTrue("Invalid source must fail", failed.errorCode != null)
        assertTrue("Player can recreate after failure", play("matrix/h264-aac.mp4").let { it.firstFrame && it.positionMs > 300 })
        invalid.delete()
        val exportedAt = SystemClock.elapsedRealtime()
        val export = report.export()
        assertTrue(export.text.contains("code=${failed.errorCode}"))
        assertTrue(export.text.contains("FIRST_FRAME"))
        assertFalse(export.text.contains("matrix-invalid.bin"))
        assertFalse(export.text.contains("h264-aac.mp4"))
        Log.i("KasiCineMatrix", "diagnostics events=${report.status.value.events} errors=${report.status.value.errors} exportBytes=${export.text.toByteArray().size} exportMs=${SystemClock.elapsedRealtime() - exportedAt}")
        report.clear()
        report.setEnabled(false)
    }

    @Test
    fun compareMediaCodecQueueingModes(): Unit = runBlocking {
        report.clear()
        report.setEnabled(true)
        val fixtures = context.assets.list("matrix-4k").orEmpty().sorted()
        assertTrue("720p, 1080p and UHD fixtures are present", fixtures.size >= 7)
        for (mode in MediaCodecMode.entries) {
            val results = fixtures.associateWith { play("matrix-4k/$it", mode) }
            val baseline = checkNotNull(results["720p-avc.mp4"])
            assertTrue("$mode 720p AVC: $baseline", baseline.firstFrame && baseline.positionMs > 300)
            assertTrue("$mode 1080p AVC", checkNotNull(results["1080p-avc.mp4"]).firstFrame)
            assertTrue("Recovery after each mode", play("matrix/h264-aac.mp4", mode).firstFrame)
        }
        val export = report.export()
        assertTrue(export.text.contains("codecModeRequested="))
        assertFalse(export.text.contains("2160p-hevc-main10.mkv"))
        Log.i("KasiCine4K", "events=${report.status.value.events} errors=${report.status.value.errors} bytes=${export.text.toByteArray().size}")
        report.clear()
        report.setEnabled(false)
    }

    private fun play(asset: String, mode: MediaCodecMode = MediaCodecMode.AUTOMATIC): Outcome {
        val file = File(context.cacheDir, asset.substringAfterLast('/'))
        context.assets.open(asset).use { input -> file.outputStream().use { input.copyTo(it) } }
        return try { playFile(asset.substringAfterLast('/'), file, mode) } finally { file.delete() }
    }

    private data class Outcome(val firstFrame: Boolean, val audioSelected: Boolean, val audioAdvancing: Boolean,
                               val positionMs: Long, val errorCode: Int?, val videoMime: String?, val audioMime: String?, val dropped: Int = 0)

    private fun playFile(label: String, file: File, mode: MediaCodecMode = MediaCodecMode.AUTOMATIC): Outcome {
        var player: ExoPlayer? = null
        var imageReader: ImageReader? = null
        var firstFrame = false
        var audioAdvancing = false
        var error: Int? = null
        var dropped = 0
        var result = Outcome(false, false, false, 0, null, null, null)
        val before = Debug.getPss()
        val detailed = report.enabled
        val session = DiagnosticSession()
        val diagnostics = PlaybackDiagnostics(report = report, session = session)
        diagnostics.event(DiagnosticPhase.INITIALIZE, DiagnosticDetail.initialization(com.shieldstream.tv.model.MemoryProfile.CONSTRAINED, false, mode, mode.effectiveOn(android.os.Build.VERSION.SDK_INT)), memory = true)
        var videoDecoder: String? = null
        var audioDecoder: String? = null
        try {
            instrumentation.runOnMainSync {
                val reader = ImageReader.newInstance(160, 96, ImageFormat.PRIVATE, 3)
                imageReader = reader
                reader.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(Looper.getMainLooper()))
                val exo = factory.createPlayer(PlaybackPolicy.automatic(256L * 1024 * 1024), codecMode = mode)
                player = exo
                exo.setVideoSurface(reader.surface)
                exo.addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() {
                        firstFrame = true
                        diagnostics.event(DiagnosticPhase.FIRST_FRAME, DiagnosticDetail.state(exo.currentPosition, exo.playbackState, true), memory = true)
                    }
                    override fun onPlayerError(failure: PlaybackException) {
                        error = failure.errorCode
                        val detail = if (detailed) DiagnosticDetail.error(failure, exo.currentPosition, exo.playbackState, firstFrame,
                            exo.videoFormat, exo.audioFormat, videoDecoder, audioDecoder) else DiagnosticDetail.errorCode(failure, firstFrame)
                        diagnostics.event(DiagnosticPhase.ERROR, detail, memory = true)
                    }
                })
                exo.addAnalyticsListener(object : AnalyticsListener {
                    override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                        videoDecoder = decoderName
                        if (detailed) diagnostics.event(DiagnosticPhase.VIDEO_DECODER, DiagnosticDetail.decoder(decoderName, initializationDurationMs))
                    }
                    override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                        audioDecoder = decoderName
                        if (detailed) diagnostics.event(DiagnosticPhase.AUDIO_DECODER, DiagnosticDetail.decoder(decoderName, initializationDurationMs))
                    }
                    override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) { dropped += droppedFrames }
                    override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) {
                        audioAdvancing = true
                    }
                })
                exo.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(file)))
                exo.prepare()
                exo.play()
            }
            val deadline = SystemClock.elapsedRealtime() + 8_000
            do {
                Thread.sleep(100)
                instrumentation.runOnMainSync {
                    val exo = checkNotNull(player)
                    result = Outcome(firstFrame, exo.audioFormat != null, audioAdvancing, exo.currentPosition,
                        error, exo.videoFormat?.sampleMimeType, exo.audioFormat?.sampleMimeType, dropped)
                }
            } while (result.errorCode == null && !(result.firstFrame && result.positionMs > 500) && SystemClock.elapsedRealtime() < deadline)
            Log.i("KasiCineMatrix", "$label mode=$mode detailed=$detailed $result pssBeforeKiB=$before pssPlayingKiB=${Debug.getPss()}")
            return result
        } finally {
            instrumentation.runOnMainSync {
                player?.clearVideoSurface()
                player?.release()
                imageReader?.close()
            }
            diagnostics.event(DiagnosticPhase.RELEASE, memory = true)
            Log.i("KasiCineMatrix", "$label mode=$mode detailed=$detailed released pssKiB=${Debug.getPss()}")
        }
    }
}
