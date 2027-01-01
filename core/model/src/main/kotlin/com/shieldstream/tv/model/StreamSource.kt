package com.shieldstream.tv.model

data class StreamSource(
    val id: String,
    val title: String,
    val infoHash: String,
    val fileIdx: Int?,
    val magnet: String,
    val quality: Quality,
    val hdrType: HdrType,
    val sizeBytes: Long,
    val seeders: Int?,
    val isCached: Boolean,
    val directUrl: String? = null,
    val fileName: String? = null,
    val languages: List<String> = emptyList(),
    val videoCodec: VideoCodec? = null,
    val audioCodecs: Set<AudioCodec> = emptySet(),
    val softwareDecode: Boolean = false,
    val resolveUrl: String? = null,
    val debrid: String? = null,
    val provider: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    /** Pack de temporada de un buscador que solo dice lo que ocupa entero: [sizeBytes] no es lo del capítulo. */
    val seasonPack: Boolean = false,
    val providerLanguageEvidence: SourceLanguageEvidence? = null,
) {
    /** Lo que ocupa más o menos un capítulo de este pack, sabiendo cuántos tiene la temporada; lo demás, igual. */
    fun withEpisodeSize(seasonEpisodes: Int?): StreamSource =
        if (seasonPack && seasonEpisodes != null && seasonEpisodes > 1) copy(sizeBytes = sizeBytes / seasonEpisodes) else this

    val displayLabel: String
        get() = buildString {
            append(quality.label)
            if (hdrType != HdrType.SDR) append(" · ").append(hdrType.label)
        }

    val isHdr: Boolean get() = hdrType != HdrType.SDR

    val languageEvidence: SourceLanguageEvidence by lazy(LazyThreadSafetyMode.PUBLICATION) {
        providerLanguageEvidence ?: SpanishAudio.classify(title + " " + fileName.orEmpty(), languages)
    }

    val spanishAudioScore: Int get() = languageEvidence.spanishScore

    val advertisesSpanishAudio: Boolean get() = spanishAudioScore >= SpanishAudio.CASTELLANO_MIN
}

enum class LanguageConfidence { DECLARED, INFERRED, UNKNOWN, CONFLICT }

data class SourceLanguageEvidence(
    val spanishScore: Int,
    val audio: List<String>,
    val spanishSubtitles: Boolean,
    val multiAudio: Boolean,
    val confidence: LanguageConfidence,
) {
    /** Ranking for the explicit Spanish-first preference; never treats subtitles as Spanish audio. */
    val spanishPriority: Int get() = when {
        spanishScore >= 3 -> 6
        spanishScore == 2 -> 5
        spanishSubtitles -> 4
        "LAT" in audio -> 3
        audio.isNotEmpty() -> 2
        else -> 1
    }

    /** Only for duplicate observations of the same candidate, retaining regional declarations. */
    fun merge(other: SourceLanguageEvidence): SourceLanguageEvidence {
        if (this == other) return this
        val contradictory = (spanishScore == 3 && "LAT" in other.audio) || (other.spanishScore == 3 && "LAT" in audio)
        val preferred = when {
            contradictory && confidence == LanguageConfidence.DECLARED && other.confidence != LanguageConfidence.DECLARED -> this
            contradictory && other.confidence == LanguageConfidence.DECLARED && confidence != LanguageConfidence.DECLARED -> other
            spanishPriority >= other.spanishPriority -> this
            else -> other
        }
        return preferred.copy(
            audio = (preferred.audio + (if (preferred === this) other.audio else audio)).distinct(),
            spanishSubtitles = spanishSubtitles || other.spanishSubtitles,
            multiAudio = multiAudio || other.multiAudio,
            confidence = if (contradictory) LanguageConfidence.CONFLICT else preferred.confidence,
        )
    }

    val labels: List<String> get() = buildList {
        addAll(audio.map { if (confidence == LanguageConfidence.DECLARED) it else "$it~" })
        if (spanishSubtitles) add("VOSE~")
        if (multiAudio) add("MULTI")
    }
}

/** Release text and provider language flags, never confirmation of actual audio tracks. */
object SpanishAudio {
    const val CASTELLANO_MIN = 2

    // Límites por letras (no \b): "Spanish_English", "_castellano_" o "E05esp" también valen.
    private const val L = """(?<!\p{L})"""
    private const val R = """(?!\p{L})"""

    /** Castellano sin duda. */
    private val castellano = Regex(
        """(?i)$L(castellano|castellan|castilian|espa[ñn]ol[ ._-]+de[ ._-]+(espa[ñn]a|esp)|spanish[ ._(-]*(spain|castilian|esp)|esp?[-_]es)$R|[\[(]\s*cast\s*[\])]""",
    )
    /** "CAST" en mayúsculas ("Peli.2023.1080p.CAST.mkv"); en minúsculas sería "Cast Away" o el reparto. */
    private val castUpper = Regex("""(?<![A-Za-z])CAST(?![A-Za-z])(?![ ._-]*AWAY)""")
    /** "Español", "ESP": de webs españolas es castellano (si no dice también latino). */
    private val spanishLocal = Regex("""(?i)$L(espa[ñn]ol|esp)$R""")
    /** "SPA" / "spa" como código; "Spa" con mayúscula inicial es una palabra de un título ("Spa Night"). */
    private val spaCode = Regex("""$L(SPA|spa)$R""")
    /** "Spanish" a secas, "ES-EN", "[ES]": español, sin saber si castellano o latino. */
    private val spanishWord = Regex(
        """(?i)${L}spanish$R|(?<![\p{L}\p{N}])es[+/&-](en|eng|ing)$R|[\[(]\s*es\s*[\])]""",
    )
    private val latino = Regex("""(?i)$L(latino|latam|latinoam[eé]rica\w*|es[-_]?(la|mx|ar|co|cl|419)|spanish[ ._-]*(la|latin\w*)|latin[ ._-]+spanish)$R""")
    private val latUpper = Regex("""$L(LAT)$R""")
    /** Portugués de Brasil ("Dublado", "Legendado"): no es español aunque diga "Dual". */
    private val portuguese = Regex("""(?i)$L(dublado|legendado|portugu[eê]s\w*)$R""")
    /** Varios audios ("MULTi"): a menudo incluye español. No vale "Multi-Subs" ni el MULTi francés (VFF, TRUEFRENCH). */
    private val multiAudio = Regex("""(?i)${L}(multi|multiaudio|dual)$R(?![ ._-]*sub)""")
    private val french = Regex("""(?i)$L(vff|vfq|vf2|vfi|vof|truefrench|french|vostfr)$R""")

    /**
     * Subtítulos en español, que NO son audio: se quitan del texto antes de puntuar, así
     * "Castellano-Inglés Subt Castellano" sigue contando y "Inglés Sub Español" no.
     */
    private val subtitlePhrases = listOf(
        Regex("""(?i)$L(vose|v\.o\.s\.e\.?|subesp)$R"""),
        Regex("""(?i)$L(subs?|subt|subt[ií]tulos?|subtitles?|subtitulad[oa]s?)[\s._:-]*(en[\s._-]+)?(espa[ñn]ol|esp|spanish|spa|castellano|es)$R"""),
        Regex("""(?i)$L(espa[ñn]ol|esp|spanish|spa)[\s._-]*(subs?|subt|subt[ií]tulos?|subtitles?|subbed)$R"""),
        Regex("""(?i)${L}subtitulad[oa]s?$R"""),
    )

    private val castContext = Regex("""(?i)(1080p|720p|2160p|4k|bluray|web[-_. ]?dl|hdtv|audio|mkv|\[cast])""")
    private val otherAudio = mapOf(
        "EN" to Regex("""(?i)$L(english|ingl[eé]s|eng|en[-_]us|en[-_]gb)$R"""),
        "FR" to Regex("""(?i)$L(french|franc[eé]s|fra|vff|truefrench)$R"""),
        "DE" to Regex("""(?i)$L(german|deutsch|alem[aá]n|deu|ger)$R"""),
        "IT" to Regex("""(?i)$L(italian|italiano|ita)$R"""),
        "PT" to Regex("""(?i)$L(portuguese|portugu[eê]s|por)$R"""),
        "JA" to Regex("""(?i)$L(japanese|jpn)$R"""),
    )
    private val regionalLatinCodes = setOf("LAT", "ES-MX", "ES-AR", "ES-CO", "ES-CL", "ES-419", "ES-LA")
    private val spanishAndMultiCodes = regionalLatinCodes + setOf("ES", "CAST", "ES-ES", "MULTI")
    private val spanishSubtitle = Regex("""(?i)(vose|v\.o\.s\.e|subesp|espa[ñn]ol|spanish|esp|spa|castellano|\bes\b)""")

    fun score(source: StreamSource): Int = source.spanishAudioScore
    fun score(text: String, languages: List<String> = emptyList()): Int = classify(text, languages).spanishScore

    fun classify(text: String, languages: List<String> = emptyList()): SourceLanguageEvidence {
        var subtitled = false
        var audio = text
        for (phrase in subtitlePhrases) {
            if (phrase.containsMatchIn(audio)) {
                subtitled = subtitled || phrase.findAll(audio).any { spanishSubtitle.containsMatchIn(it.value) }
                audio = phrase.replace(audio, " ")
            }
        }
        val cast = castellano.containsMatchIn(audio) || (castUpper.containsMatchIn(audio) && castContext.containsMatchIn(audio))
        val latin = latino.containsMatchIn(audio) || latUpper.containsMatchIn(audio)
        val generic = spanishLocal.containsMatchIn(audio) || spaCode.containsMatchIn(audio) || spanishWord.containsMatchIn(audio)
        val declared = languages.map { it.uppercase().replace('_', '-') }
        val declaredCast = "ES-ES" in declared || "CAST" in declared
        val declaredLatin = declared.any { it in regionalLatinCodes }
        val conflict = (declaredCast && latin && !cast) || (declaredLatin && cast && !latin)
        val score = when {
            declaredCast -> 3
            declaredLatin && !declaredCast -> 1
            cast -> 3
            latin -> 1
            generic -> 2
            subtitled -> 0
            "ES" in declared && declared.size <= 2 -> 2
            "ES" in declared -> 1
            else -> 0
        }
        val inferred = buildList {
            if (score == 3) add("ES-ES")
            if (declaredLatin || (!declaredCast && latin)) add("LAT")
            if (score == 2) add("ES")
            addAll(declared.filter { it !in spanishAndMultiCodes })
            otherAudio.forEach { (code, regex) -> if (code !in this && regex.containsMatchIn(audio)) add(code) }
        }
        val confidence = when {
            conflict -> LanguageConfidence.CONFLICT
            cast || latin || generic || subtitled || inferred.any { it !in declared } -> LanguageConfidence.INFERRED
            inferred.isNotEmpty() -> LanguageConfidence.DECLARED
            else -> LanguageConfidence.UNKNOWN
        }
        return SourceLanguageEvidence(score, inferred, subtitled, multiAudio.containsMatchIn(audio) || "MULTI" in declared, confidence)
    }
}
