package com.shieldstream.tv.player

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import com.shieldstream.tv.domain.ResolveState
import com.shieldstream.tv.domain.ResolveStreamUseCase
import com.shieldstream.tv.model.StreamSource
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.Texts
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

internal sealed interface SourceResolutionEvent {
    data class Attempt(val index: Int, val language: Int, val changing: Boolean) : SourceResolutionEvent
    data class Outcome(val index: Int, val language: Int, val kind: String, val durationMs: Long) : SourceResolutionEvent
    data class Resolving(val message: String, val attempt: Int, val total: Int) : SourceResolutionEvent
    data class Ready(val url: String, val index: Int, val source: StreamSource) : SourceResolutionEvent
    data class Fallback(val index: Int, val notice: String) : SourceResolutionEvent
    data class Error(val message: String, val limitReached: Boolean = false, val terminal: Boolean = false) : SourceResolutionEvent
}

internal sealed interface SourceFailoverAction {
    data object Ignored : SourceFailoverAction
    data object AudioAccepted : SourceFailoverAction
    data class Notice(val message: String) : SourceFailoverAction
    data class FatalError(val message: String) : SourceFailoverAction
    data class SwitchSource(val index: Int, val notice: String? = null) : SourceFailoverAction
}

internal class SourceFailoverController(
    private val queue: List<StreamSource>,
    private val resolveStreamUseCase: ResolveStreamUseCase,
    private val texts: Texts,
    private val spanishOnly: Boolean,
    private val spanishFirst: Boolean,
) {
    var queueIndex = 0
        private set
    var everPlayed = false
    var slateChecked = false
        private set
    var spanishChecked = false
        private set
    private var spanishSkips = 0
    private var spanishFallback: Int? = null
    private var lastQueueError = ""
    private var allNotCached = true
    private var terminalFailure = false
    private val attempted = mutableSetOf<String>()
    private val rejected = mutableSetOf<String>()
    var attempts = 0
        private set
    var attemptLimit = MAX_ATTEMPTS
        private set

    fun configure(limit: Int) { attemptLimit = limit.coerceIn(1, 10) }

    private fun key(source: StreamSource): String =
        source.infoHash.lowercase().ifBlank { source.id } + ":" + (source.fileIdx ?: -1)

    fun nextEligibleIndex(): Int? = if (terminalFailure || attempts >= attemptLimit) null else
        (queueIndex + 1 until queue.size).firstOrNull { key(queue[it]) !in attempted }

    fun canRetry(): Boolean = !terminalFailure && attempts < attemptLimit && queue.getOrNull(queueIndex) != null

    /** Decoding failed for the current candidate. A callback can never advance back to a rejected source. */
    fun rejectDecoderError(): Int? {
        val source = queue.getOrNull(queueIndex) ?: return null
        rejected.add(key(source))
        allNotCached = false
        lastQueueError = texts.get(StringsR.string.player_recovery_decode)
        return nextEligibleIndex()
    }

    fun resolve(from: Int, allowAlternatives: Boolean = true, revisit: Boolean = false, reuseAttempt: Boolean = false, recovering: Boolean = false): Flow<SourceResolutionEvent> = flow {
        val end = if (allowAlternatives) queue.size else minOf(from + 1, queue.size)
        for (index in from until end) {
            val source = queue[index]
            val id = key(source)
            val repeat = index == from && revisit
            val reuse = repeat && reuseAttempt && id in attempted
            if (attempts >= attemptLimit && !reuse) break
            if (!repeat && id in attempted) continue
            if (repeat) rejected.remove(id)
            attempted.add(id)
            if (!reuse) attempts++
            queueIndex = index
            val language = source.languageEvidence.spanishPriority
            val started = System.nanoTime()
            emit(SourceResolutionEvent.Attempt(index, language, index != from))
            var outcome: ResolveState? = null
            resolveStreamUseCase(source).collect { state ->
                when (state) {
                    is ResolveState.Progress -> {
                        val prefix = if (index > 0) texts.get(StringsR.string.player_queue_source, index + 1, queue.size) else ""
                        emit(SourceResolutionEvent.Resolving(prefix + state.message, index + 1, queue.size))
                    }
                    is ResolveState.Ready, is ResolveState.Failed -> outcome = state
                }
            }
            val duration = (System.nanoTime() - started) / 1_000_000L
            when (val result = outcome) {
                is ResolveState.Ready -> {
                    emit(SourceResolutionEvent.Outcome(index, language, "ready", duration))
                    queueIndex = index
                    everPlayed = false
                    slateChecked = false
                    spanishChecked = false
                    emit(SourceResolutionEvent.Ready(result.url, index, source))
                    return@flow
                }
                is ResolveState.Failed -> {
                    val kind = when {
                        result.terminal -> "account_or_access"
                        result.notCached -> "not_immediately_available"
                        result.blocked -> "blocked"
                        result.candidateInvalid -> "invalid_candidate"
                        else -> "resolution_failed"
                    }
                    emit(SourceResolutionEvent.Outcome(index, language, kind, duration))
                    if (result.blocked && !reuse) attempts--
                    rejected.add(id)
                    lastQueueError = result.message
                    if (!result.notCached) allNotCached = false
                    // A service failure without a typed availability result cannot safely be retried as part of decoder recovery.
                    if (result.terminal || (recovering && !result.notCached && !result.blocked && !result.candidateInvalid)) {
                        terminalFailure = result.terminal
                        emit(SourceResolutionEvent.Error(lastQueueError, terminal = result.terminal))
                        return@flow
                    }
                }
                else -> {
                    allNotCached = false
                    emit(SourceResolutionEvent.Outcome(index, language, "no_result", duration))
                }
            }
        }
        spanishFallback?.takeIf { allowAlternatives && attempts < attemptLimit && key(queue[it]) !in rejected }?.let { back ->
            spanishFallback = null
            spanishSkips = MAX_SPANISH_SKIPS
            emit(
                SourceResolutionEvent.Fallback(
                    back,
                    texts.get(StringsR.string.player_no_other_working_spanish_source_back_to),
                ),
            )
            return@flow
        }
        emit(
            SourceResolutionEvent.Error(
                if (allNotCached) {
                    texts.get(StringsR.string.player_none_of_the_sources_tried_is_cached) +
                        "${queue.firstNotNullOfOrNull { it.debrid } ?: "Real-Debrid"}.\n$lastQueueError"
                } else {
                    texts.get(StringsR.string.player_none_of_the_sources_tried_worked) + "\n$lastQueueError"
                },
                limitReached = allowAlternatives && attempts >= attemptLimit && (queueIndex + 1 until queue.size).any { key(queue[it]) !in attempted },
            ),
        )
    }

    fun checkSpanishAudio(playbackState: Int, tracks: Tracks): SourceFailoverAction {
        if (spanishChecked || !spanishFirst) return SourceFailoverAction.Ignored
        val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            .flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { g.getTrackFormat(it).language?.lowercase() } }
        if (audio.isEmpty() && playbackState != Player.STATE_READY) return SourceFailoverAction.Ignored
        spanishChecked = true
        val source = queue.getOrNull(queueIndex) ?: return SourceFailoverAction.Ignored
        if (!spanishOnly && source.spanishAudioScore == 0) return SourceFailoverAction.Ignored
        val known = audio.filterNotNull().filter { it != "und" && it != "mul" }
        if (known.any { it == "es" || it.startsWith("es-") || it == "spa" } || (!spanishOnly && known.isEmpty())) {
            return SourceFailoverAction.AudioAccepted
        }
        Log.i("PlayerVM", "Sin audio en castellano (${known.distinct()})")
        // Primero una que diga castellano de verdad; si no hay, cualquiera que apunte a español.
        val candidates = (queueIndex + 1 until queue.size).filter { key(queue[it]) !in attempted }
        val next = if (attempts >= attemptLimit) null else candidates.firstOrNull { queue[it].advertisesSpanishAudio }
            ?: candidates.firstOrNull { queue[it].spanishAudioScore > 0 }
        if (next == null || spanishSkips >= MAX_SPANISH_SKIPS) {
            return if (spanishOnly) {
                SourceFailoverAction.FatalError(texts.get(StringsR.string.player_no_sources_with_verified_spanish_audio_available))
            } else {
                SourceFailoverAction.Notice(texts.get(StringsR.string.player_this_source_has_no_spanish_audio))
            }
        }
        spanishSkips++
        if (!spanishOnly && spanishFallback == null) spanishFallback = queueIndex
        return SourceFailoverAction.SwitchSource(
            next,
            texts.get(StringsR.string.player_no_spanish_audio_trying_another_source),
        )
    }

    fun checkErrorSlate(duration: Long): SourceFailoverAction? {
        if (slateChecked) return null
        if (duration == C.TIME_UNSET || duration <= 0) return null
        slateChecked = true
        val source = queue.getOrNull(queueIndex) ?: return null
        if (source.resolveUrl == null || duration >= SLATE_MAX_MS || source.sizeBytes < SLATE_MIN_BYTES) return null
        val next = nextEligibleIndex()
        val hasNext = next != null
        // Sin otra a la que pasar solo se descarta si es imposible que sea lo que dice (un corto de verdad se puede ver).
        if (!hasNext && source.sizeBytes / duration < IMPOSSIBLE_BYTES_PER_MS) return null
        Log.i("PlayerVM", "Vídeo de error del addon (${duration / 1000} s, dice ${source.sizeBytes / 1_000_000} MB)")
        lastQueueError = texts.get(StringsR.string.player_the_addon_couldn_t_find_this_source)
        allNotCached = false
        if (!hasNext) return SourceFailoverAction.FatalError(lastQueueError)
        return SourceFailoverAction.SwitchSource(
            checkNotNull(next),
            texts.get(StringsR.string.player_that_source_doesn_t_have_the_episode),
        )
    }

    fun onSourceOpenError(errorCodeName: String): SourceFailoverAction.SwitchSource? {
        if (everPlayed) return null
        val next = nextEligibleIndex() ?: return null
        queue.getOrNull(queueIndex)?.let { rejected.add(key(it)) }
        lastQueueError = texts.get(StringsR.string.player_source_open_error, errorCodeName)
        allNotCached = false
        return SourceFailoverAction.SwitchSource(next)
    }

    fun onPlayerCreated() {
        spanishChecked = false
    }

    private companion object {
        const val MAX_ATTEMPTS = 8
        const val MAX_SPANISH_SKIPS = 3
        const val SLATE_MAX_MS = 4 * 60_000L
        const val SLATE_MIN_BYTES = 150_000_000L

        /** 400 Mb/s: ningún vídeo pesa tanto. */
        const val IMPOSSIBLE_BYTES_PER_MS = 50_000L
    }
}
