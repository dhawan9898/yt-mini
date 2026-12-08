package com.nexusstream.app.data

/**
 * Picks the music video of a song from search results when YT Music itself doesn't pair one with
 * it (common for film songs, whose "song" is an audio-only art track uploaded by the label).
 */
object MusicVideoMatch {
    data class Candidate(val id: String, val title: String, val durationMs: Long)

    private val BRACKETS = Regex("""[(\[][^)\]]*[)\]]""")
    private val FROM_FILM = Regex("""[(\[]\s*from\s+["“']?([^"”')\]]+)["”']?\s*[)\]]""", RegexOption.IGNORE_CASE)
    private val WORD = Regex("""[\p{L}\p{N}]+""")
    private val STOP = setOf("the", "a", "an", "of", "and", "song", "theme", "from", "feat", "ft", "official", "video", "audio", "full", "lyrical", "lyric", "lyrics")

    /** "Anjanadri Theme Song (From "HanuMan") [Telugu]" -> "Anjanadri Theme Song". */
    fun cleanTitle(title: String): String = title.replace(BRACKETS, " ").replace(Regex("""\s+"""), " ").trim().ifEmpty { title.trim() }

    /** The film a song comes from, when its title says so ("From "HanuMan""). */
    fun film(title: String): String? = FROM_FILM.find(title)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    /** What to search for: the song's own title, its film and its first artist. */
    fun query(title: String, artist: String): String = listOfNotNull(
        cleanTitle(title),
        film(title),
        artist.split(',', '&').firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    ).joinToString(" ")

    private val LANGUAGES = setOf("telugu", "tamil", "hindi", "kannada", "malayalam", "marathi", "bengali", "punjabi", "gujarati", "english", "spanish", "korean", "japanese")

    /** The language a song's title names ("[Telugu]"), so the dubbed versions' videos lose. */
    fun language(title: String): String? = words(title).firstOrNull { it in LANGUAGES }

    private fun words(text: String): Set<String> = WORD.findAll(text.lowercase()).map { it.value }.toSet()

    /**
     * The best candidate, or null. A candidate must share the song title's distinctive words and be
     * about as long as the song; real videos ("video song", "official video") beat lyric videos and
     * audio uploads, and earlier search results win ties.
     */
    fun pick(candidates: List<Candidate>, songId: String, title: String, durationMs: Long): Candidate? {
        val key = words(cleanTitle(title)) - STOP
        val needed = if (key.isEmpty()) words(cleanTitle(title)) else key
        if (needed.isEmpty()) return null
        return candidates.withIndex()
            .filter { (_, c) -> c.id != songId && c.id.length == 11 }
            .filter { (_, c) -> words(c.title).containsAll(needed) }
            .filter { (_, c) ->
                durationMs <= 0L || c.durationMs <= 0L ||
                    kotlin.math.abs(c.durationMs - durationMs) <= maxOf(45_000L, durationMs / 3)
            }
            .maxByOrNull { (index, c) -> (score(c.title) + languageScore(c.title, language(title))) * 100 - index }
            ?.value
    }

    private fun languageScore(candidate: String, language: String?): Int {
        if (language == null) return 0
        val named = words(candidate).filter { it in LANGUAGES }
        return when {
            language in named -> 2
            named.isNotEmpty() -> -3
            else -> 0
        }
    }

    private fun score(title: String): Int {
        val t = title.lowercase()
        var s = 0
        if ("video song" in t || "full video" in t || "official video" in t || "music video" in t || "official music video" in t) s += 3
        else if ("video" in t) s += 1
        if ("lyric" in t) s -= 2
        if ("audio" in t || "jukebox" in t) s -= 3
        if ("cover" in t || "karaoke" in t || "instrumental" in t || "reaction" in t) s -= 4
        return s
    }
}
