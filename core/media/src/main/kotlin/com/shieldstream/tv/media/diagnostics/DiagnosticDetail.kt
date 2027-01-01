package com.shieldstream.tv.media.diagnostics

import android.media.MediaCodec
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.video.MediaCodecVideoDecoderException
import com.shieldstream.tv.model.MemoryProfile
import com.shieldstream.tv.model.MediaCodecMode

/** Only allowlisted multimedia metadata and numeric measurements. No arbitrary exception messages or URIs. */
@OptIn(UnstableApi::class)
class DiagnosticDetail private constructor(internal val text: String, internal val essential: String = "") {
    fun withAttempt(candidate: Int, attempt: Int, limit: Int, count: Int = 0, reason: String = "unknown"): DiagnosticDetail {
        val context = "candidate=$candidate attempt=$attempt limit=$limit candidates=$count reason=${symbol(reason)}"
        return DiagnosticDetail("$context $text", "$context $essential")
    }

    companion object {
        val Empty = DiagnosticDetail("unknown")

        fun update(event: com.shieldstream.tv.domain.UpdateEvent, installed: Long, available: Long?, problem: com.shieldstream.tv.domain.UpdateProblem?) =
            DiagnosticDetail("event=${event.name} installedCode=$installed availableCode=${available ?: "unknown"} result=${problem?.name ?: "ok"}")

        fun state(position: Long, state: Int, firstFrame: Boolean) =
            DiagnosticDetail("positionMs=$position state=$state firstFrame=$firstFrame")

        fun sourceAttempt(index: Int, attempt: Int = index, limit: Int = 0, count: Int = 0, reason: String = "unknown"): DiagnosticDetail {
            val summary = "candidate=$index attempt=$attempt limit=$limit candidates=$count reason=${symbol(reason)}"
            return DiagnosticDetail(summary, summary)
        }

        fun sourceResolution(index: Int, attempt: Int, limit: Int, total: Int, language: Int, result: String, durationMs: Long): DiagnosticDetail {
            val summary = "candidate=$index attempt=$attempt limit=$limit candidates=$total languagePriority=$language result=${symbol(result)} durationMs=$durationMs"
            return DiagnosticDetail(summary, summary)
        }

        fun initialization(profile: MemoryProfile, softwareAudio: Boolean, requested: MediaCodecMode = MediaCodecMode.AUTOMATIC, effective: MediaCodecMode = requested) =
            DiagnosticDetail("memoryProfile=${profile.name} preferSoftwareAudio=$softwareAudio codecModeRequested=${requested.name} codecModeEffective=${effective.name}")

        fun decoder(name: String?, initializationMs: Long): DiagnosticDetail =
            DiagnosticDetail("decoder=${decoderName(name)} acceleration=${acceleration(name)} initializationMs=$initializationMs")

        fun format(format: Format?): DiagnosticDetail = DiagnosticDetail(formatText(format))

        fun errorCode(error: PlaybackException, firstFrame: Boolean): DiagnosticDetail {
            val summary = "code=${error.errorCode} name=${error.errorCodeName} category=${category(error.errorCode)} firstFrame=$firstFrame"
            return DiagnosticDetail(summary, summary)
        }

        fun error(error: PlaybackException, position: Long, state: Int, firstFrame: Boolean,
                  video: Format?, audio: Format?, videoDecoder: String?, audioDecoder: String?,
                  requested: MediaCodecMode = MediaCodecMode.AUTOMATIC, effective: MediaCodecMode = requested, detailed: Boolean = true): DiagnosticDetail {
            val exo = error as? ExoPlaybackException
            val essential = "code=${error.errorCode} name=${error.errorCodeName} category=${category(error.errorCode)} type=${symbol(error.javaClass.name)} firstFrame=$firstFrame positionMs=$position state=$state " +
                "codecModeRequested=${requested.name} codecModeEffective=${effective.name} rendererIndex=${exo?.rendererIndex ?: -1} " +
                "rendererFormat=${formatText(exo?.rendererFormat)} video=${formatText(video)} audio=${formatText(audio)} " +
                "videoDecoder=${decoderName(videoDecoder)} audioDecoder=${decoderName(audioDecoder)} cause=${codecCause(error)}"
            if (!detailed) return DiagnosticDetail(essential, essential)
            val causes = generateSequence<Throwable>(error) { it.cause?.takeUnless { cause -> cause === it } }
                .take(5).joinToString(" | ") { cause ->
                    val codec = when (cause) {
                        is MediaCodecVideoDecoderException -> " decoder=${decoderName(cause.codecInfo?.name)} surfaceValid=${cause.isSurfaceValid} diagnostic=${codecDiagnostic(cause.diagnosticInfo)}"
                        is MediaCodecDecoderException -> " decoder=${decoderName(cause.codecInfo?.name)} diagnostic=${codecDiagnostic(cause.diagnosticInfo)}"
                        is MediaCodec.CodecException -> " codecError=${if (Build.VERSION.SDK_INT >= 23) cause.errorCode else "unknown"} recoverable=${cause.isRecoverable} transient=${cause.isTransient}"
                        else -> ""
                    }
                    val frames = cause.stackTrace.take(6).joinToString(",") { frame ->
                        // Use class/method/line only. Source filenames and raw Throwable.toString() can contain private data.
                        "${symbol(frame.className)}.${symbol(frame.methodName)}:${frame.lineNumber}"
                    }
                    "${symbol(cause.javaClass.name)}$codec [$frames]"
                }
            return DiagnosticDetail(
                "$essential positionMs=$position state=$state rendererIndex=${exo?.rendererIndex ?: -1} renderer=${exo?.rendererName?.let(::symbol) ?: "unknown"} " +
                    "rendererFormat=${formatText(exo?.rendererFormat)} video=${formatText(video)} audio=${formatText(audio)} " +
                    "videoDecoder=${decoderName(videoDecoder)} audioDecoder=${decoderName(audioDecoder)} causes=$causes",
                essential,
            )
        }

        private fun codecCause(error: PlaybackException): String = generateSequence<Throwable>(error) { it.cause?.takeUnless { cause -> cause === it } }
            .take(5).firstNotNullOfOrNull { cause ->
                when (cause) {
                    is MediaCodecDecoderException -> "decoder=${decoderName(cause.codecInfo?.name)} diagnostic=${codecDiagnostic(cause.diagnosticInfo)}"
                    is MediaCodec.CodecException -> "codecError=${if (Build.VERSION.SDK_INT >= 23) cause.errorCode else "unknown"} recoverable=${cause.isRecoverable} transient=${cause.isTransient}"
                    else -> null
                }
            } ?: "unknown"

        private fun category(code: Int): String = when (code) {
            in 2000..2999 -> "transport"
            in 3000..3999 -> "container/parser"
            in 4000..5999 -> "multimedia"
            else -> "unknown"
        }

        private fun codecDiagnostic(value: String?): String =
            value?.takeIf { it.matches(Regex("android\\.media\\.MediaCodec\\.error_(?:neg_)?[0-9]{1,12}")) } ?: "unknown"

        private fun formatText(format: Format?): String {
            if (format == null) return "unknown"
            val profile = runCatching { MediaCodecUtil.getCodecProfileAndLevel(format) }.getOrNull()
            return "mime=${mime(format.sampleMimeType)} container=${mime(format.containerMimeType)} " +
                "width=${format.width} height=${format.height} fps=${format.frameRate} " +
                "profile=${profile?.first ?: "unknown"} level=${profile?.second ?: "unknown"} " +
                "bitDepth=${format.colorInfo?.lumaBitdepth ?: -1} colorSpace=${format.colorInfo?.colorSpace ?: -1} colorTransfer=${format.colorInfo?.colorTransfer ?: -1} colorRange=${format.colorInfo?.colorRange ?: -1} channels=${format.channelCount} sampleRate=${format.sampleRate}"
        }

        private fun mime(raw: String?): String = raw?.takeIf { it in KNOWN_MIMES } ?: "unknown"

        private fun symbol(value: String): String = value.takeIf {
            it.length <= 160 && it.matches(Regex("[A-Za-z0-9_.$<>]+"))
        } ?: "unknown"

        private fun decoderName(raw: String?): String {
            val name = raw ?: return "unknown"
            return if (name.length <= 100 && name.matches(Regex("[A-Za-z0-9._-]+")) &&
                (name.startsWith("OMX.", true) || name.startsWith("c2.", true) ||
                    name.startsWith("ffmpeg", true) || name.startsWith("dav1d", true) || name.startsWith("libgav1", true))
            ) name else "unknown"
        }

        private fun acceleration(raw: String?): String {
            val name = decoderName(raw).lowercase()
            return when {
                name == "unknown" -> "unknown"
                name.startsWith("ffmpeg") || name.contains("dav1d") || name.contains("gav1") ||
                    name.startsWith("omx.google.") || name.startsWith("c2.android.") || name.startsWith("c2.lib") -> "software"
                else -> "unknown" // A vendor name alone does not establish hardware acceleration.
            }
        }

        private val KNOWN_MIMES = setOf(
            "video/avc", "video/hevc", "video/av01", "video/x-vnd.on2.vp9", "video/x-vnd.on2.vp8", "video/mp4v-es",
            "video/mpeg2", "video/dolby-vision", "video/x-matroska", "video/mp4", "video/webm", "video/avi", "video/mp2t",
            "audio/mp4a-latm", "audio/mpeg", "audio/ac3", "audio/eac3", "audio/eac3-joc", "audio/opus", "audio/vnd.dts",
            "audio/vnd.dts.hd", "audio/true-hd", "audio/flac", "audio/raw", "audio/vorbis", "audio/mp4", "audio/webm",
            "application/x-subrip", "text/vtt", "application/ttml+xml", "application/pgs", "application/x-matroska",
        )
    }
}
