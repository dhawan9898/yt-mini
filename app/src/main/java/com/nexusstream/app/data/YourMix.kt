package com.nexusstream.app.data

import com.nexusstream.app.model.MediaContentType
import com.nexusstream.app.model.MediaItemModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.random.Random

/**
 * "Your Mix": an endless-feeling queue built from your own taste. A few songs you liked or played
 * lately (from different artists) each start a YT Music radio, and the radios are woven together
 * so the mix moves between them instead of staying with one artist.
 */
object YourMix {
    private const val SEEDS = 3
    private const val LIMIT = 50

    private fun List<MediaItemModel>.songs() =
        filter { it.contentType == MediaContentType.MUSIC_TRACK && !it.isCollection && it.id.isNotBlank() }

    /** Up to [count] songs, from different artists, favouring likes and then recent plays. */
    internal fun pickSeeds(
        liked: List<MediaItemModel>,
        history: List<MediaItemModel>,
        count: Int = SEEDS,
        random: Random = Random.Default
    ): List<MediaItemModel> {
        val pool = liked.songs().shuffled(random).take(12) + history.songs().take(12)
        val seen = HashSet<String>()
        val picked = ArrayList<MediaItemModel>()
        for (song in pool) {
            if (picked.size >= count) break
            if (picked.any { it.id == song.id }) continue
            val artist = song.artistOrChannel.trim().lowercase()
            if (artist.isNotEmpty() && !seen.add(artist)) continue
            picked += song
        }
        return picked
    }

    /** Round-robins the [lists], dropping repeats and the ids in [exclude]. */
    internal fun interleave(lists: List<List<MediaItemModel>>, exclude: Set<String> = emptySet(), limit: Int = LIMIT): List<MediaItemModel> {
        val out = ArrayList<MediaItemModel>()
        val seen = HashSet<String>(exclude)
        var index = 0
        while (out.size < limit && lists.any { index < it.size }) {
            for (list in lists) {
                val track = list.getOrNull(index) ?: continue
                if (out.size < limit && seen.add(track.id)) out += track
            }
            index++
        }
        return out
    }

    /** The mix, or a failure that says how to get one. */
    suspend fun build(
        liked: List<MediaItemModel> = LibraryRepository.liked.value,
        history: List<MediaItemModel> = LibraryRepository.history.value
    ): Result<List<MediaItemModel>> {
        val seeds = pickSeeds(liked, history)
        if (seeds.isEmpty()) {
            return Result.failure(IllegalStateException("Play or like a few songs and Your Mix will learn what you enjoy."))
        }
        val radios = coroutineScope {
            seeds.map { seed -> async { runCatching { YouTubeRepository.startRadio(seed).getOrNull()?.tracks }.getOrNull().orEmpty().songs() } }.awaitAll()
        }
        val mix = interleave(listOf(seeds) + radios)
        return if (mix.size >= 2) Result.success(mix)
        else Result.failure(IllegalStateException("Couldn't build your mix right now. Check your connection and try again."))
    }
}
