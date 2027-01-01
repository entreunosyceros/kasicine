package com.shieldstream.tv.domain

import com.shieldstream.tv.model.HdrType
import com.shieldstream.tv.model.PreferredQuality
import com.shieldstream.tv.model.withInferredQuality
import com.shieldstream.tv.model.StreamSource
import com.shieldstream.tv.model.VideoCodec

class PrioritizeSourcesUseCase {

    /** Language groups precede the existing quality and cache criteria when Spanish-first is enabled. */
    operator fun invoke(
        sources: List<StreamSource>,
        supportedHdr: Set<HdrType>,
        hardwareVideoCodecs: Set<VideoCodec> = emptySet(),
        preferCached: Boolean = true,
        preferSpanish: Boolean = false,
        preferred: PreferredQuality = PreferredQuality.DV_4K,
    ): List<StreamSource> {
        return sources
            .filterNot {
                it.videoCodec == VideoCodec.AV1 && AV1_4K.containsMatchIn(it.title) &&
                    !it.title.contains("1080p", ignoreCase = true) && VideoCodec.AV1 !in hardwareVideoCodecs
            }
            .map { source ->
                val normalized = source.withInferredQuality()
                val software = source.softwareDecode && (source.videoCodec == null || source.videoCodec !in hardwareVideoCodecs)
                if (normalized.softwareDecode == software) normalized else normalized.copy(softwareDecode = software)
            }
            .sortedWith(
                compareByDescending<StreamSource> { if (preferSpanish) it.languageEvidence.spanishPriority else 0 }
                    .thenByDescending { if (preferCached) it.isCached else true }
                    .thenBy { it.softwareDecode }
                    .thenByDescending { preferred.allows(it) }
                    .thenByDescending { it.quality.rank }
                    .thenByDescending { effectiveHdrRank(it.hdrType, supportedHdr) }
                    .thenByDescending { it.spanishAudioScore }
                    .thenByDescending { it.seeders ?: 0 }
                    .thenByDescending { it.sizeBytes },
            )
    }

    private companion object {
        val AV1_4K = Regex("(?<![a-z0-9])(2160p?|4k|uhd)(?![a-z0-9])", RegexOption.IGNORE_CASE)
    }

    private fun effectiveHdrRank(sourceHdr: HdrType, supported: Set<HdrType>): Int {
        if (supported.isEmpty()) return sourceHdr.rank
        return supported
            .filter { it.rank <= sourceHdr.rank }
            .maxOfOrNull { it.rank }
            ?: 0
    }
}
