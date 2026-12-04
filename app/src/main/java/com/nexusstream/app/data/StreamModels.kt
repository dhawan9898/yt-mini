package com.nexusstream.app.data

import kotlinx.coroutines.sync.withLock
import androidx.compose.ui.graphics.Color
import com.nexusstream.app.BuildConfig
import com.nexusstream.app.model.MediaContentType
import com.nexusstream.app.model.MediaItemModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import kotlin.math.abs

/**
 * A downloadable file with a human label such as "720p video" or "128 kbps audio".
 * When [audioUrl] is set, [url] is a video-only stream and the two are merged after downloading.
 */
data class DownloadOption(
    val label: String,
    val url: String,
    val extension: String,
    val isVideo: Boolean,
    val audioUrl: String? = null,
    /** How much the download takes (video + audio when merged); -1 when unknown. */
    val sizeBytes: Long = -1L,
    /** False when [sizeBytes] is worked out from the bitrate and length rather than known exactly. */
    val sizeExact: Boolean = true
) {
    val height: Int get() = label.substringBefore('p').toIntOrNull() ?: 0

    /** "245 MB", "≈ 245 MB" for an estimate, or "" when unknown. */
    val sizeLabel: String get() = if (sizeBytes <= 0) "" else (if (sizeExact) "" else "≈ ") + formatBytes(sizeBytes)
}

/**
 * The size of one stream: its exact length from YouTube ([contentLength], or `clen` in the
 * [url]), else bitrate x duration. Returns the bytes and whether they are exact; -1 when unknown.
 */
internal fun streamBytes(url: String, contentLength: Long, bitrateBps: Long, durationSec: Long): Pair<Long, Boolean> {
    if (contentLength > 0) return contentLength to true
    Regex("""[?&]clen=(\d+)""").find(url)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { return it to true }
    if (bitrateBps > 0 && durationSec > 0) return bitrateBps * durationSec / 8 to false
    return -1L to false
}

/** Two streams downloaded together (video + audio, merged into one file). */
internal fun sumBytes(a: Pair<Long, Boolean>, b: Pair<Long, Boolean>): Pair<Long, Boolean> =
    if (a.first <= 0 || b.first <= 0) -1L to false else (a.first + b.first) to (a.second && b.second)

/**
 * Direct, short-lived stream URLs for one video, with every quality that is available.
 * Video options are sorted best-first. Audio options list the original track first
 * (best bitrate first), then other language tracks.
 */
data class ResolvedStream(
    val audioOptions: List<AudioOption>,
    val videoOptions: List<VideoOption>,
    val subtitles: List<SubtitleOption> = emptyList(),
    /** Set for live streams: the HLS playlist to play (the option lists are then empty). */
    val hlsUrl: String? = null,
    /** A single combined video + audio file (usually 360p): used when the merged streams will not play. */
    val muxedUrl: String? = null,
    /** Streams for adaptive (DASH) playback; empty when YouTube gave no index ranges. */
    val dashVideo: List<DashTrack> = emptyList(),
    val dashAudio: List<DashTrack> = emptyList(),
    val durationSec: Long = 0
) {
    /** Highest rendition not above [maxHeight]; null selects the default (720p cap, saves data). */
    fun pickVideo(maxHeight: Int?): VideoOption? {
        val cap = maxHeight ?: DEFAULT_MAX_HEIGHT
        return videoOptions.firstOrNull { it.height <= cap } ?: videoOptions.lastOrNull()
    }

    /** Distinct audio tracks, original first. */
    val audioTracks: List<AudioTrack>
        get() = audioOptions.distinctBy { it.trackId }
            .map { AudioTrack(it.trackId, it.trackName, it.isOriginal) }

    /** The track played by default: the original audio, never an auto-dub. */
    private fun defaultTrackId(): String? =
        (audioOptions.firstOrNull { it.isOriginal } ?: audioOptions.firstOrNull())?.trackId

    /** Bitrates (best first) offered by the given track; null means the default track. */
    fun kbpsFor(trackId: String?): List<Int> {
        val id = resolveTrack(trackId)
        return audioOptions.filter { it.trackId == id }.map { it.kbps }.distinct().sortedDescending()
    }

    private fun resolveTrack(trackId: String?): String? =
        trackId?.takeIf { wanted -> audioOptions.any { it.trackId == wanted } } ?: defaultTrackId()

    /**
     * Audio for the chosen [trackId] (null or unknown = original track) at the closest bitrate
     * at or below [kbps] (null = best).
     */
    fun pickAudio(kbps: Int?, trackId: String? = null): AudioOption? {
        val id = resolveTrack(trackId)
        val forTrack = audioOptions.filter { it.trackId == id }.ifEmpty { audioOptions }
            .sortedByDescending { it.kbps }
        if (kbps == null) return forTrack.firstOrNull()
        return forTrack.firstOrNull { it.kbps <= kbps } ?: forTrack.lastOrNull()
    }

    companion object {
        const val DEFAULT_MAX_HEIGHT = 720
    }
}
