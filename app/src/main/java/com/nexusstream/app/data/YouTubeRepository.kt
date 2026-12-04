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
 * One page of results. [next] loads the following page; it is null when there are no more.
 * Pages are immutable, so a cached [Paged] can be paged again from its first page.
 */
class Paged<T>(
    val items: List<T>,
    internal val loadMore: (suspend () -> Result<Paged<T>>)?
) {
    val hasMore: Boolean get() = loadMore != null
    suspend fun next(): Result<Paged<T>> = loadMore?.invoke() ?: Result.success(Paged(emptyList(), null))
}

/** What a search can be narrowed to. */
enum class SearchType(val label: String, val filter: String, val isMusic: Boolean = false) {
    ALL("All", YoutubeSearchQueryHandlerFactory.ALL),
    VIDEOS("Videos", YoutubeSearchQueryHandlerFactory.VIDEOS),
    CHANNELS("Channels", YoutubeSearchQueryHandlerFactory.CHANNELS),
    PLAYLISTS("Playlists", YoutubeSearchQueryHandlerFactory.PLAYLISTS),
    SONGS("Songs", YoutubeSearchQueryHandlerFactory.MUSIC_SONGS, true),
    ALBUMS("Albums", YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS, true),
    ARTISTS("Artists", YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS, true),
    MUSIC_PLAYLISTS("Playlists", YoutubeSearchQueryHandlerFactory.MUSIC_PLAYLISTS, true);

    companion object {
        /** Filters shown on the YouTube search screen. */
        val video: List<SearchType> = listOf(ALL, VIDEOS, CHANNELS, PLAYLISTS)
        /** Filters shown on the YT Music search screen. */
        val music: List<SearchType> = listOf(SONGS, ALBUMS, ARTISTS, MUSIC_PLAYLISTS)
    }
}

data class ChannelResult(
    val name: String,
    val url: String,
    val avatarUrl: String,
    val subscribers: String,
    val description: String
)

data class PlaylistResult(
    val title: String,
    val url: String,
    val thumbnailUrl: String,
    val owner: String,
    val videoCount: Long
)

/** One search hit. */
sealed interface SearchResult {
    data class Video(val item: MediaItemModel) : SearchResult
    data class Channel(val channel: ChannelResult) : SearchResult
    data class Playlist(val playlist: PlaylistResult) : SearchResult
}

/** A channel's header info plus its first page of videos. Playlists load on demand. */
data class ChannelPage(
    val name: String,
    val url: String,
    val avatarUrl: String,
    val bannerUrl: String,
    val subscribers: String,
    val description: String,
    val videos: Paged<MediaItemModel>,
    val loadPlaylists: suspend () -> Result<Paged<PlaylistResult>>
)

data class PlaylistPage(
    val title: String,
    val owner: String,
    val videoCount: Long,
    val thumbnailUrl: String,
    val videos: Paged<MediaItemModel>
)

/** A titled row of tracks for the YT Music home screen. */
data class MusicShelf(val title: String, val subtitle: String, val items: List<MediaItemModel>)

/** Extra information shown on the watch page. Unknown numbers are negative. */
data class VideoDetails(
    val likes: Long,
    val views: Long,
    val uploadedText: String,
    val description: String,
    val subscribers: Long,
    val tags: List<String>,
    val related: List<MediaItemModel>,
    val chapters: List<Chapter> = emptyList(),
    val storyboard: Storyboard? = null,
    /** The uploader's channel picture, for the row under the video when the item did not carry one. */
    val channelAvatarUrl: String = ""
)

/** Sprite-sheet thumbnails shown while scrubbing the seek bar. */
class Storyboard(
    val urls: List<String>,
    private val frames: org.schabi.newpipe.extractor.stream.Frameset
) {
    /** (sprite page index, left, top, right, bottom) of the frame for [positionMs]. */
    fun boundsAt(positionMs: Long): IntArray? =
        runCatching { frames.getFrameBoundsAt(positionMs) }.getOrNull()?.takeIf { it.size >= 5 && it[0] in urls.indices }
}

/** Comments plus the video's total count (negative when unknown). [paged] loads further pages. */
class CommentsPage(
    val totalCount: Int,
    val paged: Paged<CommentModel>,
    /** Set when the signed-in account can post a top-level comment. */
    val createParams: String? = null,
    /** True when the list came from YouTube's own API (sorting, likes and replies work). */
    val interactive: Boolean = false
) {
    val items: List<CommentModel> get() = paged.items
}

/** A top-level comment (or a reply). [loadReplies] is null when there are no replies to fetch. */
data class CommentModel(
    val author: String,
    val avatarUrl: String,
    val text: String,
    val likes: Int,
    val date: String,
    val pinned: Boolean,
    val replyCount: Int = 0,
    val loadReplies: (suspend () -> Result<List<CommentModel>>)? = null,
    val id: String = "",
    val isLiked: Boolean = false,
    /** The creator hearted the comment. */
    val isHearted: Boolean = false,
    /** Toolbar actions for the signed-in account (null when signed out). */
    val likeAction: String? = null,
    val unlikeAction: String? = null,
    val replyParams: String? = null,
    val authorIsCreator: Boolean = false,
    val authorChannelId: String = ""
)

/** One selectable video rendition (video-only stream). */
data class VideoOption(val height: Int, val url: String)

/**
 * One video-only or audio-only stream with the byte ranges of its init segment and index
 * (`sidx` / WebM cues), which is what a DASH manifest needs to play it adaptively.
 */
data class DashTrack(
    val itag: Int,
    val mimeType: String,
    val codecs: String,
    val bitrate: Int,
    val url: String,
    val initStart: Int,
    val initEnd: Int,
    val indexStart: Int,
    val indexEnd: Int,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val audioTrackId: String? = null,
    val language: String = ""
) {
    val isAudio: Boolean get() = mimeType.startsWith("audio")
    /** The "1080p" number: the shorter side, so vertical videos are labelled like YouTube does. */
    val qualityHeight: Int get() = if (width > 0 && height > 0) minOf(width, height) else height
}

/**
 * One selectable audio rendition. [trackId] / [trackName] identify the language track
 * (null for single-track videos); [isOriginal] is false for auto-dubbed and descriptive tracks.
 */
data class AudioOption(
    val kbps: Int,
    val url: String,
    val trackId: String? = null,
    val trackName: String = "",
    val isOriginal: Boolean = true
)

/** A language / audio track of a video. */
data class AudioTrack(val id: String?, val name: String, val isOriginal: Boolean)

/** A stream URL (and its media type) that can be sent to a Cast receiver. */
data class CastTarget(val url: String, val mimeType: String)

/** A caption track. [mimeType] is a media type ExoPlayer can load (WebVTT or TTML). */
data class SubtitleOption(
    val languageTag: String,
    val label: String,
    val url: String,
    val mimeType: String,
    val autoGenerated: Boolean
)

/** A video chapter. */
data class Chapter(val title: String, val startMs: Long)

private val CHAPTER_LINE = Regex("""^\s*[\[(]?((?:\d{1,2}:)?\d{1,2}:\d{2})[\])]?\s*[-–—:|.]*\s*(.+?)\s*$""")

/**
 * Chapters written as timestamps in the description, YouTube's own rule: the first one is at
 * 0:00, there are at least three, and they go up. HTML (as NewPipe returns it) is stripped first.
 */
internal fun chaptersFromDescription(description: String, durationMs: Long = 0L): List<Chapter> {
    val text = description
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
    val found = text.lines().mapNotNull { line ->
        val match = CHAPTER_LINE.find(line) ?: return@mapNotNull null
        val parts = match.groupValues[1].split(':').map { it.toLong() }
        val seconds = parts.fold(0L) { total, part -> total * 60 + part }
        Chapter(match.groupValues[2], seconds * 1000L)
    }
    if (found.size < 3 || found.first().startMs != 0L) return emptyList()
    if (found.zipWithNext().any { (a, b) -> b.startMs <= a.startMs }) return emptyList()
    if (durationMs > 0 && found.last().startMs >= durationMs) return emptyList()
    return found
}

private val HTML_ANCHOR = Regex("""(?is)<a\s[^>]*?href\s*=\s*"([^"]*)"[^>]*>(.*?)</a>""")
private val HTML_BREAK = Regex("""(?i)<br\s*/?>""")
private val HTML_BLOCK_END = Regex("""(?i)</(p|div|li)>""")
private val HTML_TAG = Regex("""<[^>]+>""")
private val HTML_NUMERIC_ENTITY = Regex("""&#(x?)([0-9a-fA-F]+);""")

/** Decodes the HTML entities YouTube descriptions use (`&amp;`, `&quot;`, `&#39;`, `&#x2F;`, ...). */
internal fun decodeHtmlEntities(text: String): String = HTML_NUMERIC_ENTITY.replace(text) { m ->
    val code = m.groupValues[2].toIntOrNull(if (m.groupValues[1].isEmpty()) 10 else 16)
    if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
}
    .replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")
    .replace("&nbsp;", " ").replace("&amp;", "&")

/**
 * A video description as plain text with real line breaks. NewPipe hands the watch page's
 * description over as HTML (`<br>`, `<a href>`, entities), which the watch page showed raw.
 * A link whose text is a URL, or is cut short with "...", becomes its full target URL, so the
 * watch page's link detection can make it tappable (YouTube's redirect links are unwrapped to
 * where they lead). Other links (hashtags, timestamps, @mentions) keep their text, so timestamps
 * still seek. Plain-text descriptions pass through with only entities decoded.
 */
internal fun descriptionToPlainText(html: String): String {
    if (!html.contains('<') && !html.contains('&')) return html
    var text = HTML_ANCHOR.replace(html) { m ->
        val href = decodeHtmlEntities(m.groupValues[1]).trim()
        val label = decodeHtmlEntities(m.groupValues[2].replace(HTML_TAG, "")).trim()
        val target = redirectTarget(href)
        val absolute = if (target.startsWith("/")) "https://www.youtube.com$target" else target
        val labelIsUrl = label.startsWith("http://") || label.startsWith("https://") || label.startsWith("www.")
        val truncated = label.endsWith("...") || label.endsWith("…")
        when {
            label.isEmpty() -> absolute
            (labelIsUrl || truncated) && absolute.startsWith("http") -> absolute
            else -> label
        }
    }
    text = text.replace(HTML_BREAK, "\n").replace(HTML_BLOCK_END, "\n").replace(HTML_TAG, "")
    return decodeHtmlEntities(text).trim()
}

/** youtube.com/redirect?...&q=<real url> leads to the real url. */
private fun redirectTarget(href: String): String {
    if (!href.contains("youtube.com/redirect")) return href
    val q = Regex("""[?&]q=([^&]+)""").find(href)?.groupValues?.get(1) ?: return href
    return runCatching { java.net.URLDecoder.decode(q, "UTF-8") }.getOrDefault(href)
}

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

/**
 * Live YouTube / YouTube Music data (search, feeds) and stream URL resolution,
 * backed by NewPipeExtractor. All calls are main-safe suspend functions returning [Result].
 */
object YouTubeRepository {

    private val youtube get() = ServiceList.YouTube

    private var appliedCountry: String = "US"

    private val initialized: Boolean by lazy {
        val country = AppSettings.contentCountry.value
        appliedCountry = country + "|" + AppSettings.appLanguage.value
        NewPipe.init(
            NewPipeDownloader.instance,
            Localization(ContentRegions.languageFor(country), country),
            ContentCountry(country)
        )
        // The official API (stable second source). Without a key it stays off.
        YouTubeDataApi.configure(
            key = BuildConfig.YT_API_KEY,
            quotaTracker = QuotaTracker(AppSettings.quotaStore()),
            packageName = BuildConfig.APPLICATION_ID,
            certSha1 = AppSettings.signingCertSha1,
            // Answers survive Android killing the app, so a cold start does not buy them again.
            persistent = true
        )
        true
    }

    /**
     * Only for the few screens where the API is the better source (the 1-unit trending chart) and
     * for last-resort fallbacks; everything else uses [webFirst]. [api] is tried first. When it is switched off, its
     * budget for the day is spent, or it fails or has nothing, [scrape] (the extractor / InnerTube)
     * answers instead. Cancellation is never swallowed. If scraping then fails too, its error is
     * what the caller sees.
     */
    private inline fun <T> apiFirst(api: () -> T?, scrape: () -> T): T {
        if (YouTubeDataApi.isAvailable) {
            try {
                api()?.let { return it }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Falls through to scraping below.
            }
        }
        return scrape()
    }

    /**
     * The website (InnerTube / NewPipeExtractor, no quota) answers first; the official API is the
     * fallback when scraping fails or finds nothing. This is the order for everything the website
     * serves well, so the day's 10,000 API units go to the few screens where the API is the better
     * source (the trending chart) and to rescuing screens when YouTube changes its pages.
     * [api] runs only while the API is available; it may return null for "no answer". When both
     * fail, the website's error is what the caller sees (it is the more telling one).
     */
    private inline fun <T> webFirst(web: () -> T, isUsable: (T) -> Boolean = { true }, api: () -> T?): T {
        val webError: Throwable = try {
            val value = web()
            if (isUsable(value)) return value
            IllegalStateException("No results")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            e
        }
        if (YouTubeDataApi.isAvailable) {
            try {
                api()?.let { return it }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                // The website's error below is reported instead.
            }
        }
        throw webError
    }

    /** Loads the extractor in the background so the first screen does not pay for it. */
    suspend fun warmUp() {
        io {
            initialized
            // At most one small request a day: keeps the website client version current.
            InnerTube.refreshClientVersion()
        }
    }

    /** Switches the content country / language (Settings) and drops caches filled for the old one. */
    suspend fun applyRegion(country: String): Result<Unit> = io {
        check(initialized)
        val key = country + "|" + AppSettings.appLanguage.value
        if (key != appliedCountry) {
            appliedCountry = key
            NewPipe.setupLocalization(
                Localization(ContentRegions.languageFor(country), country),
                ContentCountry(country)
            )
            feedCache.clear()
            shelfCache.clear()
            subFeedCache = null
            cachedInfo = null
        }
    }

    /** The most recent StreamInfo, shared by playback, downloads and the watch page. */
    @Volatile
    private var cachedInfo: Pair<String, StreamInfo>? = null
    @Volatile
    private var cachedInfoAtMs = 0L
    // Its stream links stop working after about six hours; past this age it is fetched again
    // instead of handing the player links that are about to (or already did) expire.
    private const val INFO_TTL_MS = 60 * 60_000L

    private val infoInFlight = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.CompletableFuture<StreamInfo>>()

    /**
     * The extractor's full info for a video. The watch page and the player ask for the same video
     * at the same moment; the second caller waits for the first request instead of making its own.
     */
    private fun streamInfo(watchUrl: String, forceRefresh: Boolean = false): StreamInfo {
        if (!forceRefresh) {
            cachedInfo?.takeIf { it.first == watchUrl && System.currentTimeMillis() - cachedInfoAtMs < INFO_TTL_MS }?.let { return it.second }
        } else {
            if (cachedInfo?.first == watchUrl) cachedInfo = null
        }
        val mine = java.util.concurrent.CompletableFuture<StreamInfo>()
        val running = if (!forceRefresh) infoInFlight.putIfAbsent(watchUrl, mine) else null
        if (running != null) {
            return try {
                running.get()
            } catch (e: java.util.concurrent.ExecutionException) {
                throw e.cause ?: e
            }
        }
        try {
            val info = StreamInfo.getInfo(youtube, watchUrl)
            cachedInfo = watchUrl to info
            cachedInfoAtMs = System.currentTimeMillis()
            mine.complete(info)
            return info
        } catch (e: Throwable) {
            mine.completeExceptionally(e)
            throw e
        } finally {
            // Only our own entry: a forced refresh must not drop another caller's request.
            infoInFlight.remove(watchUrl, mine)
        }
    }

    // Caches live in process memory: they last until the app is fully closed (process killed),
    // and are only replaced by an explicit refresh (Retry / pull-to-refresh).
    private const val SHORTS_BATCH = 4
    private const val SHORTS_PER_CHANNEL = 12
    private class Cached<T>(val at: Long, val value: T)
    private class LruStore<K, V>(private val maxEntries: Int) {
        private val map = object : java.util.LinkedHashMap<K, V>(maxEntries + 1, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > maxEntries
        }
        @Synchronized operator fun get(key: K): V? = map[key]
        @Synchronized operator fun set(key: K, value: V) { map[key] = value }
        @Synchronized fun clear() { map.clear() }
    }
    private val feedCache = LruStore<String, Cached<Paged<MediaItemModel>>>(maxEntries = 12)
    private val shelfCache = LruStore<String, Cached<List<MusicShelf>>>(maxEntries = 12)

    /** Cached home feed for [category], if loaded earlier in this process. */
    fun cachedVideoFeed(category: String): Paged<MediaItemModel>? =
        feedCache[category]?.value

    /**
     * True when the cached feed for [category] is older than [maxAgeMs]. YouTube's own Home changes
     * through the day, so a feed kept since yesterday is refreshed when the app comes back.
     */
    fun isVideoFeedStale(category: String, maxAgeMs: Long = HOME_MAX_AGE_MS): Boolean =
        feedCache[category]?.let { System.currentTimeMillis() - it.at > maxAgeMs } ?: false

    private const val HOME_MAX_AGE_MS = 20 * 60_000L

    /** How old a disk snapshot may be and still be shown while the fresh copy loads. */
    private const val SNAPSHOT_MAX_AGE_MS = 3 * 24 * 60 * 60_000L

    private fun homeSnapshotKey(category: String) = "home_" + (if (GoogleAccount.isSignedIn()) "in_" else "out_") + category

    /**
     * The last Home feed saved on disk for [category] (only "All" is saved), to show at once on a
     * cold start while the fresh feed loads. It can't be paged; the fresh feed replaces it.
     */
    fun homeSnapshot(category: String): List<MediaItemModel>? {
        if (category != "All") return null
        return LibraryRepository.itemsFromJson(DiskCache.read(homeSnapshotKey(category), SNAPSHOT_MAX_AGE_MS))
            .takeIf { it.size >= 4 }
    }

    private fun saveHomeSnapshot(category: String, items: List<MediaItemModel>) {
        if (category != "All" || items.size < 4) return
        DiskCache.write(homeSnapshotKey(category), LibraryRepository.itemsToJson(items.take(40)))
    }

    /** The last subscriptions feed saved on disk for exactly these channels (see [homeSnapshot]). */
    fun subscriptionSnapshot(subs: List<LibraryRepository.ChannelSub>): List<MediaItemModel>? {
        val raw = DiskCache.read("subs_feed", SNAPSHOT_MAX_AGE_MS) ?: return null
        val key = raw.substringBefore('\n')
        if (key != subKey(subs).hashCode().toString()) return null
        return LibraryRepository.itemsFromJson(raw.substringAfter('\n')).takeIf { it.isNotEmpty() }
    }

    private fun saveSubscriptionSnapshot(subs: List<LibraryRepository.ChannelSub>, items: List<MediaItemModel>) {
        if (items.isEmpty()) return
        DiskCache.write("subs_feed", subKey(subs).hashCode().toString() + "\n" + LibraryRepository.itemsToJson(items.take(60)))
    }

    /** Cached music shelves for [mood], if loaded earlier in this process. */
    fun cachedMusicShelves(mood: String): List<MusicShelf>? =
        shelfCache[mood]?.value

    /** Last video feed loaded, used for "Up next" suggestions on the watch screen. */
    @Volatile
    var lastVideoFeed: List<MediaItemModel> = emptyList()
        private set

    /**
     * Home feed (category "All") or a topic feed. For "All", recent uploads from
     * [personalChannels] (subscriptions / most-watched) are mixed in with trending videos.
     */
    suspend fun videoFeedPaged(
        category: String,
        personalChannels: List<String>,
        refresh: Boolean = false
    ): Result<Paged<MediaItemModel>> = loadVideoFeed(category, personalChannels, refresh).onSuccess {
        // Off the main thread: the result is already back on the caller's dispatcher here.
        withContext(Dispatchers.IO) { saveHomeSnapshot(category, it.items) }
    }

    private suspend fun loadVideoFeed(
        category: String,
        personalChannels: List<String>,
        refresh: Boolean
    ): Result<Paged<MediaItemModel>> = io {
        if (!refresh) cachedVideoFeed(category)?.let { cached ->
            lastVideoFeed = cached.items
            return@io cached
        }
        if (category == "All" && GoogleAccount.isSignedIn()) {
            personalHome()?.let { personal ->
                lastVideoFeed = personal.items
                feedCache[category] = Cached(System.currentTimeMillis(), personal)
                return@io personal
            }
        }
        // A topic chip from the signed-in Home feed: YouTube's own feed for that topic.
        _homeChips.value.firstOrNull { it.first == category && it.second.isNotEmpty() }?.let { (_, token) ->
            runCatching { webFeed(YouTubeWeb.continuation(token)) }.getOrNull()?.takeIf { it.items.isNotEmpty() }?.let {
                lastVideoFeed = it.items
                feedCache[category] = Cached(System.currentTimeMillis(), it)
                return@io it
            }
        }
        // Explore destinations: the topic's own YouTube page (free). A topic's official chart
        // (1 unit, kept an hour on disk) is only asked below when this page can't be read.
        YouTubeWeb.exploreDestinations.firstOrNull { it.first == category }?.let { (_, browseId) ->
            runCatching { webFeed(YouTubeWeb.explore(browseId)) }.getOrNull()?.takeIf { it.items.size >= 4 }?.let {
                lastVideoFeed = it.items
                feedCache[category] = Cached(System.currentTimeMillis(), it)
                return@io it
            }
        }
        val query = if (category == "All") "trending videos today" else category
        val region = AppSettings.contentCountry.value
        // The official most-popular chart (1 unit) is the feed's source; a search for "trending"
        // is only the fallback.
        val base = apiFirst(
            // Only for "All" and topics with an official category: the general chart is no answer for "Live".
            api = { if (category == "All" || YouTubeApiFallback.categoryIdFor(category) != null) YouTubeApiFallback.trendingFeed(region, category).takeIf { it.items.size >= 8 } else null },
            scrape = { searchPaged(query, YoutubeSearchQueryHandlerFactory.VIDEOS) { videoOnly(it) } }
        )
        // Your channels' newest videos come from their public feeds (no API units), so this works
        // with or without the API.
        val forYou = if (category == "All") runCatching { forYouBlend(base.items) }.getOrNull() else null
        val first = if (forYou != null) {
            forYou
        } else if (category == "All" && personalChannels.isNotEmpty()) {
            val personal = coroutineScope {
                personalChannels.take(3).map { name ->
                    async {
                        runCatching {
                            searchItems(name, YoutubeSearchQueryHandlerFactory.VIDEOS, minSeconds = 61)
                                .filter { it.artistOrChannel.equals(name, ignoreCase = true) }
                                .take(3)
                        }.getOrDefault(emptyList())
                    }
                }.awaitAll()
            }
            interleave(personal + listOf(base.items)).distinctBy { it.id }
        } else {
            base.items
        }
        Paged(first, base.loadMore).also {
            lastVideoFeed = it.items
            feedCache[category] = Cached(System.currentTimeMillis(), it)
        }
    }

    /**
     * Home for "you": the newest videos of the channels you subscribe to, like and watch most,
     * mixed with the chart, minus what you already watched. Null when there is nothing personal yet.
     */
    private suspend fun forYouBlend(chart: List<MediaItemModel>): List<MediaItemModel>? {
        val history = LibraryRepository.watchHistory()
        val channels = ForYou.channelsToFollow(
            subscribed = LibraryRepository.subscriptions.value.map { it.channelUrl },
            history = history,
            liked = LibraryRepository.liked.value
        )
        if (channels.isEmpty()) return null
        val personal = coroutineScope {
            channels.map { url -> async { channelRecent(url, take = 4) } }.awaitAll()
        }
        if (personal.all { it.isEmpty() }) return null
        return ForYou.blend(personal, chart, seen = history.map { it.id }.toSet()).takeIf { it.size >= 8 }
    }

    /**
     * A channel's newest regular videos for the personal part of Home. The channel's public feed
     * of long uploads (the "UULF" playlist, which leaves Shorts out) costs no API units; the API
     * (3 units) is only asked when the feed can't be read, e.g. for an @handle without a channel id.
     */
    private fun channelRecent(channelUrl: String, take: Int): List<MediaItemModel> {
        // Handles are resolved to their id once (remembered on disk), so they get the free feed too.
        (FeedParsing.channelId(channelUrl) ?: runCatching { AccountApi.channelId(channelUrl) }.getOrNull())?.let { id ->
            val viaFeed = runCatching {
                rssItems(FeedParsing.longUploadsFeedUrl(id), fallbackName = "", avatar = ChannelAvatars.get(channelUrl).orEmpty(), channelUrl = channelUrl)
            }.getOrNull().orEmpty()
            if (viaFeed.isNotEmpty()) return viaFeed.take(take)
        }
        if (!YouTubeDataApi.isAvailable) return emptyList()
        return runCatching { YouTubeApiFallback.channelRecent(channelUrl, take) }.getOrDefault(emptyList())
    }

    /** The signed-in account's own Home feed; null when it is empty or the request fails. */
    private fun personalHome(): Paged<MediaItemModel>? {
        val first = runCatching { YouTubeWeb.home() }.getOrNull() ?: return null
        if (first.chips.size > 1) _homeChips.value = first.chips
        return if (first.items.size >= 4) webFeed(first) else null
    }

    private fun webFeed(feed: YouTubeWeb.Feed): Paged<MediaItemModel> = Paged(feed.items, feed.continuation?.let { token ->
        { withContext(Dispatchers.IO) { runCatching { webFeed(YouTubeWeb.continuation(token)) } } }
    })

    private val _homeChips = kotlinx.coroutines.flow.MutableStateFlow<List<Pair<String, String>>>(emptyList())
    /** Topic chips of the signed-in Home feed (label to feed token); empty when signed out. */
    val homeChips: kotlinx.coroutines.flow.StateFlow<List<Pair<String, String>>> = _homeChips

    private val _searchCorrection = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, YouTubeWeb.Correction>?>(null)
    /** The spelling fix of the latest search (its query to the fix); null when there was none. */
    val searchCorrection: kotlinx.coroutines.flow.StateFlow<Pair<String, YouTubeWeb.Correction>?> = _searchCorrection

    /** Search inside one channel (the channel page's magnifier). */
    suspend fun channelSearch(channelUrl: String, query: String): Result<YouTubeWeb.TabPage> = io {
        val id = Regex("""/channel/(UC[\w-]{22})""").find(channelUrl)?.groupValues?.get(1)
            ?: AccountApi.channelId(channelUrl) ?: error("Channel not found")
        YouTubeWeb.channelSearch(id, query.trim())
    }

    /** Live streams on now (YouTube search with its Live filter), for Home's "Live now" shelf and Multiview. */
    suspend fun liveNow(): Result<List<MediaItemModel>> = io {
        liveCache?.takeIf { System.currentTimeMillis() - it.first < 10 * 60_000L }?.let { return@io it.second }
        YouTubeWeb.search("live", YouTubeWeb.SearchFilters(features = setOf(YouTubeWeb.Feature.LIVE)), videosOnly = true)
            .results.mapNotNull { (it as? SearchResult.Video)?.item }
            .map { it.copy(isLive = true) }
            .also { check(it.isNotEmpty()) { "No live streams right now" } }
            .also { liveCache = System.currentTimeMillis() to it }
    }
    @Volatile private var liveCache: Pair<Long, List<MediaItemModel>>? = null

    /** Recent community posts of the channels you follow (a few channels, newest first), for Home. */
    suspend fun subscriptionPosts(channelUrls: List<String>): Result<List<YouTubeWeb.Post>> = io {
        coroutineScope {
            channelUrls.filter { it.isNotBlank() }.take(4).map { url ->
                async { runCatching { channelTab(url, YouTubeWeb.ChannelTab.POSTS).getOrThrow().posts.take(2) }.getOrDefault(emptyList()) }
            }.awaitAll()
        }.let { interleave(it) }.distinctBy { it.id }.take(8)
    }

    /** Search with YouTube's filters (sort, upload date, length, features). */
    suspend fun filteredSearch(query: String, type: SearchType, filters: YouTubeWeb.SearchFilters): Result<Paged<SearchResult>> = io {
        fun page(p: YouTubeWeb.ResultPage): Paged<SearchResult> = Paged(p.results, p.continuation?.let { token ->
            { io { page(YouTubeWeb.searchMore(token)) } }
        })
        val viaWeb = runCatching {
            page(YouTubeWeb.search(query, filters, videosOnly = type == SearchType.VIDEOS).also { r ->
                _searchCorrection.value = r.correction?.let { query to it }
            }).also {
                check(it.items.isNotEmpty()) { "No results" }
            }
        }
        // The extractor's filters failed (or found nothing): the official API can still sort and limit by length.
        viaWeb.getOrNull() ?: (if (YouTubeDataApi.canSearch) {
            runCatching { YouTubeApiFallback.filteredSearch(query, filters, AppSettings.contentCountry.value) }
                .getOrNull()?.takeIf { it.items.isNotEmpty() }
        } else null) ?: viaWeb.getOrThrow()
    }

    /** One channel tab (Home, Shorts, Live, Releases, Posts...), or a sort chip / next page via [continuation]. */
    suspend fun channelTab(channelUrl: String, tab: YouTubeWeb.ChannelTab, continuation: String? = null): Result<YouTubeWeb.TabPage> = io {
        if (continuation != null) return@io YouTubeWeb.channelTabMore(continuation)
        val id = Regex("""/channel/(UC[\w-]{22})""").find(channelUrl)?.groupValues?.get(1)
            ?: AccountApi.channelId(channelUrl) ?: error("Channel not found")
        YouTubeWeb.channelTab(id, tab)
    }

    /** Title and channel of a short that came from the Shorts sequence without them. */
    suspend fun shortInfo(videoId: String): Result<MediaItemModel> = io {
        YouTubeWeb.reelInfo(videoId) ?: error("No details for this short")
    }

    /** Forget cached feeds, e.g. after signing in or out. */
    fun clearFeedCaches() {
        // Signing in or out: the saved snapshots belong to the old account.
        DiskCache.clear("home_")
        DiskCache.clear("subs_")
        feedCache.clear()
        subFeedCache = null
        shortsCache.set(null)
    }

    suspend fun search(query: String, type: SearchType): Result<Paged<SearchResult>> = io {
        webFirst(
            web = { skipEmptyFirstPage(searchPaged(query, type.filter) { toSearchResult(it, type.isMusic) }) },
            isUsable = { it.items.isNotEmpty() || !it.hasMore },
            // Search is the one expensive call (100 units): only when the website failed, and only
            // while the day's search budget allows it.
            api = { if (YouTubeDataApi.canSearch) YouTubeApiFallback.search(query, type, AppSettings.contentCountry.value)?.takeIf { it.items.isNotEmpty() } else null }
        )
    }

    /**
     * A first page whose every item was filtered out (all Shorts, say) but that has more: the
     * website's second page is tried before the search counts as empty, which would otherwise
     * fall back to the 100-unit API search.
     */
    internal suspend fun <T> skipEmptyFirstPage(first: Paged<T>): Paged<T> {
        if (first.items.isNotEmpty() || !first.hasMore) return first
        return first.next().getOrNull()?.takeIf { it.items.isNotEmpty() } ?: first
    }

    private val shortsCache = java.util.concurrent.atomic.AtomicReference<Paged<MediaItemModel>?>(null)

    /** The cached Shorts feed, if loaded earlier in this process. */
    fun cachedShorts(): Paged<MediaItemModel>? = shortsCache.get()

    /**
     * The Shorts feed: YouTube's own Shorts sequence (recommended Shorts, personal when signed in)
     * started from a popular short, with a few Shorts from your channels mixed in now and then.
     * When the sequence ends or fails, "#shorts" search pages continue it.
     */
    suspend fun shortsFeed(
        seedChannels: List<String> = emptyList(),
        refresh: Boolean = false
    ): Result<Paged<MediaItemModel>> = io {
        if (!refresh) shortsCache.get()?.let { return@io it }
        // One load at a time: opening the tab while the background warm-up is still loading the
        // feed waits for it instead of starting the same work again.
        shortsLock.withLock {
            if (!refresh) shortsCache.get()?.let { return@withLock it }
            loadShortsFeed(seedChannels)
        }
    }

    private val shortsLock = kotlinx.coroutines.sync.Mutex()

    private suspend fun loadShortsFeed(seedChannels: List<String>): Paged<MediaItemModel> {
        // YouTube's own recommendation sequence first, as in the app and the website (personal when
        // signed in, and started from a short by a channel you follow). When that fails, your
        // channels' public Shorts feeds (free), and only then the official API's search (100 units).
        val viaSequence = runCatching { sequenceShortsFeed(seedChannels) }
        viaSequence.getOrNull()?.let { return it }
        val viaFeeds = runCatching { feedShorts(seedChannels) }.getOrDefault(emptyList())
        if (viaFeeds.size >= MIN_FREE_SHORTS || (viaFeeds.isNotEmpty() && !YouTubeDataApi.canSearch)) {
            val paged = withReelSequence(Paged(viaFeeds, null))
            shortsCache.set(paged)
            return paged
        }
        if (YouTubeDataApi.isAvailable) {
            val viaApi = runCatching { apiShortsFeed(viaFeeds) }.getOrNull()
            if (viaApi != null && viaApi.items.isNotEmpty()) {
                shortsCache.set(viaApi)
                return viaApi
            }
        }
        if (viaFeeds.isNotEmpty()) return withReelSequence(Paged(viaFeeds, null)).also { shortsCache.set(it) }
        throw viaSequence.exceptionOrNull() ?: IllegalStateException("No Shorts available right now")
    }

    /** Below this many Shorts from your channels' free feeds, the API search tops the feed up. */
    private const val MIN_FREE_SHORTS = 8

    /**
     * The newest Shorts of up to eight of your channels, from each channel's public Shorts feed
     * (the "UUSH" playlist). Costs no API units, unlike looking them up through the API.
     */
    private suspend fun feedShorts(seedChannels: List<String>): List<MediaItemModel> = coroutineScope {
        val channels = seedChannels.filter { it.isNotBlank() }.distinct().shuffled().take(8)
        val lists = channels.map { url ->
            async {
                runCatching {
                    val id = FeedParsing.channelId(url) ?: AccountApi.channelId(url) ?: return@runCatching emptyList()
                    rssItems(FeedParsing.shortsFeedUrl(id), fallbackName = "", avatar = ChannelAvatars.get(url).orEmpty(), channelUrl = url, shorts = true)
                        .shuffled().take(4)
                }.getOrDefault(emptyList())
            }
        }.awaitAll()
        interleave(lists).distinctBy { it.id }
    }

    private suspend fun sequenceShortsFeed(seedChannels: List<String>): Paged<MediaItemModel> {
        return coroutineScope {
            // The slow search is only started when it is needed (nothing of yours to start from).
            val search = async(start = kotlinx.coroutines.CoroutineStart.LAZY) { runCatching { fetchShortsSearchPaged("#shorts") }.getOrNull() }
            // Only a couple of your channels, one short each: the feed is recommendations first.
            val channels = seedChannels.filter { it.isNotBlank() }.distinct().shuffled().take(3)
            val fromChannels = channels.map { url ->
                async { runCatching { channelShorts(url).shuffled().take(1) }.getOrDefault(emptyList()) }
            }
            val mine = fromChannels.awaitAll().flatten()
            var searchPaged = if (mine.isEmpty()) search.await() else null
            // Started from something you follow, YouTube's sequence leans towards your taste.
            val seed = mine.firstOrNull() ?: searchPaged?.items.orEmpty().shuffled().firstOrNull()
            val sequence = seed?.let { runCatching { YouTubeWeb.reelSequence(it.id, null) }.getOrNull() }
            val recommended = sequence?.first.orEmpty().map(::bareShort)
            if (recommended.isEmpty() && searchPaged == null) searchPaged = search.await()
            val searchItems = searchPaged?.items.orEmpty().shuffled()
            // A search that was never needed must not keep this scope waiting.
            search.cancel()

            val base = (listOfNotNull(seed) + recommended.ifEmpty { searchItems.drop(1) }).distinctBy { it.id }
            val initial = mixIn(base, mine.filter { it.id != seed?.id }, every = 5)
            check(initial.isNotEmpty()) { "No Shorts available right now" }

            val fallback = searchPaged?.loadMore
            val token = sequence?.second
            val paged = if (token != null) {
                Paged(initial, reelPages(token, fallback))
            } else {
                withReelSequence(Paged(initial, fallback))
            }
            shortsCache.set(paged)
            paged
        }
    }

    /** The official search for Shorts (100 units a page), with [mine] (from the free feeds) mixed in. */
    private fun apiShortsFeed(mine: List<MediaItemModel>): Paged<MediaItemModel> {
        val search = if (YouTubeDataApi.canSearch) runCatching { YouTubeApiFallback.shortsSearch(AppSettings.contentCountry.value) }.getOrNull() else null
        val base = search?.items.orEmpty().shuffled()
        val items = mixIn(base, mine, every = 5).distinctBy { it.id }
        // When the API pages run out, the Shorts player's own sequence keeps the feed going.
        val tail = items.lastOrNull()?.id
        val more: (suspend () -> Result<Paged<MediaItemModel>>)? = search?.loadMore ?: tail?.let { seed ->
            suspend { io { withReelSequence(Paged(listOf(bareShort(seed)), null)).let { Paged(emptyList(), it.loadMore) } } }
        }
        return Paged(items, more)
    }

    private fun bareShort(id: String): MediaItemModel =
        InnerTube.build(id, "", "", "https://i.ytimg.com/vi/$id/oar2.jpg", "", 0, "", "", "", false).copy(isShort = true)

    /** [extra] spread through [base], one after every [every] items. */
    internal fun <T> mixIn(base: List<T>, extra: List<T>, every: Int): List<T> {
        if (extra.isEmpty()) return base
        val step = every.coerceAtLeast(1) // 0 or less would divide by zero
        val out = ArrayList<T>(base.size + extra.size)
        var next = 0
        base.forEachIndexed { i, item ->
            out += item
            if ((i + 1) % step == 0 && next < extra.size) out += extra[next++]
        }
        while (next < extra.size) out += extra[next++]
        return out
    }

    /** Following pages of the Shorts sequence from [token], then [fallback] when it runs out. */
    private fun reelPages(token: String, fallback: (suspend () -> Result<Paged<MediaItemModel>>)?): suspend () -> Result<Paged<MediaItemModel>> = {
        io {
            val (ids, more) = runCatching { YouTubeWeb.reelSequence(null, token) }.getOrDefault(emptyList<String>() to null)
            if (ids.isEmpty()) {
                fallback?.invoke()?.getOrThrow() ?: Paged(emptyList(), null)
            } else {
                Paged(ids.map(::bareShort), if (more != null) reelPages(more, fallback) else fallback)
            }
        }
    }

    /**
     * Continues the feed with the Shorts player's own sequence (what YouTube plays after a short),
     * falling back to more search pages when the sequence ends or fails.
     */
    private fun withReelSequence(base: Paged<MediaItemModel>): Paged<MediaItemModel> {
        val seed = base.items.firstOrNull()?.id ?: return base
        fun next(token: String?, fallback: (suspend () -> Result<Paged<MediaItemModel>>)?): suspend () -> Result<Paged<MediaItemModel>> = {
            io {
                val (ids, more) = runCatching { YouTubeWeb.reelSequence(if (token == null) seed else null, token) }.getOrDefault(emptyList<String>() to null)
                if (ids.isEmpty()) {
                    fallback?.invoke()?.getOrThrow() ?: Paged(emptyList(), null)
                } else {
                    val items = ids.map { id -> InnerTube.build(id, "", "", "https://i.ytimg.com/vi/$id/oar2.jpg", "", 0, "", "", "", false).copy(isShort = true) }
                    Paged(items, if (more != null) next(more, fallback) else fallback)
                }
            }
        }
        return Paged(base.items, next(null, base.loadMore))
    }

    private fun fetchShortsSearchPaged(query: String): Paged<MediaItemModel> {
        val handler = youtube.searchQHFactory.fromQuery(query, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), "")
        val first = SearchInfo.getInfo(youtube, handler)
        fun mapShort(item: InfoItem): MediaItemModel? {
            if (item !is StreamInfoItem) return null
            val isShort = item.isShortFormContent || item.duration in 1..90 || item.name.contains("#short", ignoreCase = true)
            if (!isShort && item.duration > 90) return null
            return toModel(item, false)?.copy(isShort = true)
        }
        return pagedOf(
            first.relatedItems.mapNotNull { mapShort(it) },
            if (first.hasNextPage()) first.nextPage else null
        ) { page ->
            val more = SearchInfo.getMoreItems(youtube, handler, page)
            more.items.mapNotNull { mapShort(it) } to (if (more.hasNextPage()) more.nextPage else null)
        }
    }

    /** The first page of one channel's Shorts tab. */
    private fun channelShorts(channelUrl: String): List<MediaItemModel> {
        val info = ChannelInfo.getInfo(youtube, channelUrl)
        val tab = info.tabs.firstOrNull { ChannelTabs.SHORTS in it.contentFilters } ?: return emptyList()
        val avatar = bestImage(info.avatars)
        val canonical = "https://www.youtube.com/channel/${info.id}"
        return ChannelTabInfo.getInfo(youtube, tab).relatedItems
            .filterIsInstance<StreamInfoItem>()
            .take(SHORTS_PER_CHANNEL)
            .mapNotNull { toModel(it, false, info.name, avatar, canonical)?.copy(isShort = true) }
    }

    /** A radio queue plus the token for its next page (null when it cannot be extended). */
    class Radio(val tracks: List<MediaItemModel>, val continuation: String?)

    // YT Music's `next` answer for a track, shared by the UP NEXT, LYRICS and RELATED tabs.
    private val musicWatchCache = java.util.concurrent.ConcurrentHashMap<String, YTMusicApi.WatchInfo>()

    private fun musicWatch(videoId: String): YTMusicApi.WatchInfo =
        musicWatchCache[videoId] ?: YTMusicApi.watch(videoId).also {
            if (musicWatchCache.size > 50) musicWatchCache.clear()
            musicWatchCache[videoId] = it
        }

    /** "Start radio": songs related to [item], for a music queue. */
    suspend fun radio(item: MediaItemModel): Result<List<MediaItemModel>> = startRadio(item).map { it.tracks }

    /**
     * The official YT Music radio for [item] ("RDAMVM" + id), falling back to the YouTube radio and
     * then to the watch page's related videos.
     */
    suspend fun startRadio(item: MediaItemModel): Result<Radio> = io {
        val music = runCatching { musicWatch(item.id) }.getOrNull()
        val musicTracks = music?.queue.orEmpty().filter { it.id != item.id }
        if (musicTracks.isNotEmpty()) return@io Radio(musicTracks.map(::withColors), music?.continuation)
        val innerTubeRadio = runCatching { InnerTube.radio(item.id).items }.getOrNull().orEmpty()
        if (innerTubeRadio.isNotEmpty()) {
            return@io Radio(innerTubeRadio.filter { it.id != item.id }, null)
        }
        val related = details(item.watchUrlOrSource()).getOrThrow().related
        Radio(related.map { it.copy(contentType = MediaContentType.MUSIC_TRACK) }, null)
            .also { check(it.tracks.isNotEmpty()) { "No related songs found" } }
    }

    /** The next page of a radio started with [startRadio]. */
    suspend fun moreRadio(continuation: String): Result<Radio> = io {
        val page = YTMusicApi.moreRadio(continuation)
        Radio(page.items.map(::withColors), page.continuation)
    }

    /** The RELATED tab: YT Music's shelves for [item], or its radio as a single shelf when unavailable. */
    suspend fun musicRelated(item: MediaItemModel): Result<List<YTMusicApi.Section>> = io {
        val sections = runCatching {
            musicWatch(item.id).relatedBrowseId?.let { YTMusicApi.related(it) }
        }.getOrNull().orEmpty().map { section ->
            section.copy(cards = section.cards.map { card -> card.copy(track = card.track?.let(::withColors)) })
        }
        sections.ifEmpty {
            val tracks = radio(item).getOrThrow()
            listOf(YTMusicApi.Section("You might also like", tracks.map {
                YTMusicApi.Card(YTMusicApi.CardKind.SONG, it.title, it.artistOrChannel, it.artworkUrl, track = it)
            }, isSongList = true))
        }
    }

    /** Album, artists and credits id of a song, as the YT Music song menu shows them. */
    suspend fun musicTrackInfo(item: MediaItemModel): Result<YTMusicApi.TrackInfo> = io {
        musicWatch(item.id).trackInfo ?: error("YT Music has no details for this song")
    }

    // ---- YT Music pages (home, explore, artist, album, library) ----

    private val musicPageCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, YTMusicPages.Page>>()

    fun cachedMusicPage(browseId: String, params: String = ""): YTMusicPages.Page? =
        musicPageCache["$browseId|$params"]?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000L }?.second

    suspend fun musicPage(browseId: String, params: String = "", refresh: Boolean = false): Result<YTMusicPages.Page> = io {
        if (!refresh) cachedMusicPage(browseId, params)?.let { return@io it }
        YTMusicPages.browse(browseId, params).also {
            check(it.sections.isNotEmpty() || it.header != null) { "Nothing to show here yet" }
            // Bounded: browsing many artists / albums in one session must not grow memory forever.
            if (musicPageCache.size > 40) musicPageCache.clear()
            musicPageCache["$browseId|$params"] = System.currentTimeMillis() to it
        }
    }

    /** YT Music's own search, one result tab at a time. */
    suspend fun musicSearch(query: String, filter: YTMusicPages.SearchFilter): Result<YTMusicPages.Page> = io {
        YTMusicPages.search(query, filter).also { check(it.sections.isNotEmpty()) { "No results" } }
    }

    suspend fun musicPageMore(continuation: String): Result<YTMusicPages.Page> = io { YTMusicPages.more(continuation) }

    /** The tracks of an album, mix or radio playlist, ready to play. */
    suspend fun musicPlaylistTracks(playlistId: String): Result<List<MediaItemModel>> = io {
        YTMusicPages.watchPlaylist(playlistId).also { check(it.isNotEmpty()) { "This list has no playable songs" } }
    }

    /** "View song credits". */
    suspend fun songCredits(creditsBrowseId: String): Result<List<YTMusicApi.CreditSection>> = io {
        YTMusicApi.credits(creditsBrowseId).also { check(it.isNotEmpty()) { "No credits for this song" } }
    }

    /** The playlist page URL of a YT Music album ("MPREb_..."). */
    suspend fun albumPlaylistUrl(albumId: String): Result<String> = io {
        val id = YTMusicApi.albumPlaylistId(albumId) ?: error("Album not found")
        "https://www.youtube.com/playlist?list=$id"
    }

    /** YT Music's own (unsynced) lyrics for [videoId], or null when it has none. */
    fun musicTimedLyrics(videoId: String): Pair<List<com.nexusstream.app.model.LyricLine>, String>? = runCatching {
        musicWatch(videoId).lyricsBrowseId?.let { YTMusicApi.timedLyrics(it) }
    }.getOrNull()

    fun musicLyrics(videoId: String): YTMusicApi.PlainLyrics? = runCatching {
        musicWatch(videoId).lyricsBrowseId?.let { YTMusicApi.lyrics(it) }
    }.getOrNull()

    private fun withColors(item: MediaItemModel): MediaItemModel {
        val (primary, secondary) = colorsFor(item.id)
        return item.copy(dominantColor = primary, secondaryColor = secondary)
    }

    private fun MediaItemModel.watchUrlOrSource(): String = sourceUrl.ifEmpty { "https://www.youtube.com/watch?v=$id" }

    /** A single file a Cast receiver can play: the best combined video (up to 720p), else audio. */
    suspend fun castTarget(watchUrl: String, audioOnly: Boolean): Result<CastTarget> = io {
        val info = streamInfo(watchUrl)
        val video = if (audioOnly) null else info.videoStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotEmpty() && it.height in 1..720 }.maxByOrNull { it.height }


        if (video != null) {
            CastTarget(video.content, video.format?.mimeType ?: "video/mp4")
        } else {
            val audio = info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotEmpty() }
    
                .maxByOrNull(::audioScore)
                ?: error("Nothing this video offers can be cast")
            CastTarget(audio.content, audio.format?.mimeType ?: "audio/mp4")
        }
    }

    /** Autocomplete suggestions for a partially typed query. */
    suspend fun suggestions(query: String): Result<List<String>> = io {
        youtube.suggestionExtractor.suggestionList(query).orEmpty()
    }

    /**
     * Pictures of many channels at once (channel url to picture url). Up to 50 `/channel/UC...`
     * channels cost one API unit together, which is far lighter than loading 50 channel pages from
     * the website (each one a full page download); the rest, and everything when the API is off,
     * are looked up from the website one by one.
     */
    suspend fun channelAvatars(channelUrls: List<String>): Result<Map<String, String>> = io {
        val out = HashMap<String, String>()
        val urls = channelUrls.filter { it.isNotBlank() }.distinct()
        if (YouTubeDataApi.isAvailable) {
            // Handles join the batch through their id (resolved once, then remembered).
            val canonical = urls.associateWith { url ->
                ChannelIds.idInUrl(url)?.let { url }
                    ?: runCatching { AccountApi.channelId(url) }.getOrNull()?.let { "https://www.youtube.com/channel/$it" }
            }
            runCatching { YouTubeApiFallback.channelAvatars(canonical.values.filterNotNull()) }.getOrNull()?.let { byCanonical ->
                canonical.forEach { (url, id) -> id?.let { byCanonical[it] }?.let { out[url] = it } }
            }
        }
        urls.filter { it !in out }.forEach { url ->
            runCatching { bestImage(ChannelInfo.getInfo(youtube, url).avatars) }.getOrNull()
                ?.takeIf { it.isNotEmpty() }?.let { out[url] = it }
        }
        out
    }

    /** Channel header plus first page of videos. [channelUrl] is a youtube.com/channel/... URL. */
    suspend fun channelPage(channelUrl: String, music: Boolean = false): Result<ChannelPage> = io {
        webFirst(
            web = { extractorChannelPage(channelUrl, music) },
            api = { if (music) null else YouTubeApiFallback.channelPage(channelUrl) }
        )
    }

    private fun extractorChannelPage(channelUrl: String, music: Boolean): ChannelPage {
        val info = ChannelInfo.getInfo(youtube, channelUrl)
        val avatar = bestImage(info.avatars)
        val canonicalUrl = "https://www.youtube.com/channel/${info.id}"
        val videosTab = info.tabs.firstOrNull { ChannelTabs.VIDEOS in it.contentFilters }
        val playlistsTab = info.tabs.firstOrNull { ChannelTabs.PLAYLISTS in it.contentFilters }

        val videos = videosTab?.let { tab ->
            tabPaged(tab) { item ->
                (item as? StreamInfoItem)
                    ?.takeIf { it.duration > 0 && (music || !it.isShortFormContent) }
                    ?.let { toModel(it, music, info.name, avatar, canonicalUrl) }
            }
        } ?: Paged(emptyList(), null)

        return ChannelPage(
            name = info.name,
            url = canonicalUrl,
            avatarUrl = avatar,
            bannerUrl = info.banners.maxByOrNull { it.width }?.url.orEmpty(),
            subscribers = formatCount(info.subscriberCount),
            description = info.description.orEmpty(),
            videos = videos,
            loadPlaylists = {
                io {
                    playlistsTab?.let { tab ->
                        tabPaged(tab) { item -> (item as? PlaylistInfoItem)?.let { toPlaylistResult(it) } }
                    } ?: Paged(emptyList(), null)
                }
            }
        )
    }

    /** Playlist header plus first page of videos. */
    suspend fun playlistPage(playlistUrl: String, music: Boolean = false): Result<PlaylistPage> = io {
        webFirst(
            web = { extractorPlaylistPage(playlistUrl, music) },
            api = { if (music) null else YouTubeApiFallback.playlistPage(playlistUrl) }
        )
    }

    private fun extractorPlaylistPage(playlistUrl: String, music: Boolean): PlaylistPage {
        val info = PlaylistInfo.getInfo(youtube, playlistUrl)
        fun map(item: StreamInfoItem): MediaItemModel? = if (item.duration > 0) toModel(item, music) else null
        val videos = pagedOf(
            info.relatedItems.mapNotNull { map(it) },
            if (info.hasNextPage()) info.nextPage else null
        ) { page ->
            val more = PlaylistInfo.getMoreItems(youtube, playlistUrl, page)
            more.items.mapNotNull { map(it) } to (if (more.hasNextPage()) more.nextPage else null)
        }
        return PlaylistPage(
            title = info.name,
            owner = info.uploaderName.orEmpty(),
            videoCount = info.streamCount,
            thumbnailUrl = bestImage(info.thumbnails),
            videos = videos
        )
    }

    /**
     * Newest uploads from subscriptions. When signed in with Google, retrieves the authentic
     * personalized subscriptions feed from YouTube's InnerTube API. Otherwise falls back to
     * public RSS feeds of locally saved subscriptions.
     */
    suspend fun subscriptionFeed(
        subs: List<LibraryRepository.ChannelSub>,
        refresh: Boolean = false
    ): Result<List<MediaItemModel>> = io {
        if (!refresh) cachedSubscriptionFeed(subs)?.let { return@io it }

        if (GoogleAccount.isSignedIn()) {
            val googleFeed = runCatching { InnerTube.subscriptions().items }.getOrNull().orEmpty()
            if (googleFeed.isNotEmpty()) {
                // Sync subscribed channels in background
                runCatching {
                    val channels = InnerTube.channels()
                    if (channels.isNotEmpty()) {
                        LibraryRepository.syncGoogleSubscriptions(channels)
                    } else {
                        LibraryRepository.syncSubscriptionsFromFeed(googleFeed)
                    }
                }
                val sorted = googleFeed.distinctBy { it.id }.sortedByDescending { it.publishedAtMs }
                subFeedCache = subKey(subs) to sorted
                saveSubscriptionSnapshot(subs, sorted)
                return@io sorted
            }
        }

        if (subs.isEmpty()) {
            return@io emptyList()
        }

        coroutineScope {
            subs.take(30).map { sub ->
                async { runCatching { feedFor(sub) }.getOrDefault(emptyList()) }
            }.awaitAll().flatten()
        }.distinctBy { it.id }.sortedByDescending { it.publishedAtMs }
            .also {
                subFeedCache = subKey(subs) to it
                saveSubscriptionSnapshot(subs, it)
            }
    }

    /** Forces a refresh of subscribed channels from Google Account into LibraryRepository. */
    suspend fun refreshGoogleSubscriptions(): Result<List<LibraryRepository.ChannelSub>> = io {
        if (!GoogleAccount.isSignedIn()) return@io emptyList()
        val channels = runCatching { InnerTube.channels() }.getOrDefault(emptyList())
        if (channels.isNotEmpty()) {
            LibraryRepository.syncGoogleSubscriptions(channels)
            channels
        } else {
            val feed = runCatching { InnerTube.subscriptions().items }.getOrDefault(emptyList())
            LibraryRepository.syncSubscriptionsFromFeed(feed)
            LibraryRepository.subscriptions.value
        }
    }

    @Volatile private var subFeedCache: Pair<String, List<MediaItemModel>>? = null
    private fun subKey(subs: List<LibraryRepository.ChannelSub>) = subs.joinToString("|") { it.name + it.channelUrl }

    /** The subscriptions feed loaded earlier in this process for exactly these channels. */
    fun cachedSubscriptionFeed(subs: List<LibraryRepository.ChannelSub>): List<MediaItemModel>? =
        subFeedCache?.takeIf { it.first == subKey(subs) }?.second

    suspend fun searchSongs(query: String): Result<List<MediaItemModel>> = io {
        searchItems(query, YoutubeSearchQueryHandlerFactory.MUSIC_SONGS, minSeconds = 1)
    }

    /** Home shelves for YT Music; [mood] (blank for none) narrows every shelf to that mood. */
    suspend fun musicShelves(mood: String, refresh: Boolean = false): Result<List<MusicShelf>> = io {
        if (!refresh) cachedMusicShelves(mood)?.let { return@io it }
        val shelves = listOf(
            Triple("Quick Picks", "Songs trending right now", "top hits this week"),
            Triple("Top Charts", "Most played worldwide", "top 50 global songs"),
            Triple("Chill & Focus", "Easy listening", "chill focus songs")
        ).map { (title, subtitle, base) ->
            val query = if (mood.isBlank()) base else "$mood songs"
            Triple(title, subtitle, query)
        }
        coroutineScope {
            val songShelves = shelves.map { (title, subtitle, query) ->
                async {
                    MusicShelf(
                        title,
                        subtitle,
                        runCatching {
                            searchItems(query, YoutubeSearchQueryHandlerFactory.MUSIC_SONGS, minSeconds = 1)
                        }.getOrDefault(emptyList())
                    )
                }
            }
            val albums = async {
                val query = if (mood.isBlank()) "new albums ${java.time.Year.now().value}" else "$mood albums"
                MusicShelf(
                    "Albums for you",
                    "Fresh releases to explore",
                    runCatching { searchAlbums(query) }.getOrDefault(emptyList())
                )
            }
            songShelves.awaitAll() + albums.await()
        }.filter { it.items.isNotEmpty() }
            .also { check(it.isNotEmpty()) { "No music results" } }
            .also { shelfCache[mood] = Cached(System.currentTimeMillis(), it) }
    }

    /** Streams resolved ahead of time (the next Shorts), each used once and only while fresh. */
    private class Prefetch(val atMs: Long, val stream: kotlinx.coroutines.Deferred<ResolvedStream>)

    /**
     * The last streams resolved, kept (not consumed) so going back to a short, or replaying a
     * video, needs no new lookup. Direct links stay valid for hours; a failed link is refreshed
     * with forceRefresh as before.
     */
    private class Resolved(val atMs: Long, val stream: ResolvedStream)
    private val recentStreams = java.util.Collections.synchronizedMap(
        object : java.util.LinkedHashMap<String, Resolved>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Resolved>): Boolean = size > 24
        }
    )
    private const val RECENT_TTL_MS = 20 * 60_000L

    private fun recentStream(watchUrl: String): ResolvedStream? =
        recentStreams[watchUrl]?.takeIf { System.currentTimeMillis() - it.atMs < RECENT_TTL_MS }?.stream
    private val prefetched = java.util.concurrent.ConcurrentHashMap<String, Prefetch>()
    // Three at a time: enough to stay ahead while swiping through Shorts, few enough not to crowd
    // out the video you are about to watch.
    @kotlin.OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val prefetchScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO.limitedParallelism(3) + SafeCoroutines.handler("Prefetch"))
    private const val PREFETCH_TTL_MS = 30 * 60_000L

    /**
     * Starts resolving [watchUrl] in the background so playing it later starts at once. Does
     * nothing when it is already resolved or on the way.
     */
    fun prefetchStream(watchUrl: String) {
        if (!initialized || watchUrl.isBlank()) return
        if (recentStream(watchUrl) != null) return
        val now = System.currentTimeMillis()
        prefetched.entries.removeIf { now - it.value.atMs > PREFETCH_TTL_MS }
        // Full: make room by dropping the oldest (feed previews add one per card they play).
        while (prefetched.size > 12) {
            val oldest = prefetched.entries.minByOrNull { it.value.atMs }?.key ?: break
            if (oldest == watchUrl) break
            prefetched.remove(oldest)
        }
        prefetched.computeIfAbsent(watchUrl) {
            Prefetch(now, prefetchScope.async { fetchStream(watchUrl) })
        }
    }

    /**
     * Gets Shorts ready before the tab is opened: loads the feed and resolves the first two shorts,
     * so the first short starts at once instead of after the feed and its stream have loaded.
     */
    suspend fun warmUpShorts(seedChannels: List<String>) {
        val feed = shortsFeed(seedChannels).getOrNull() ?: return
        feed.items.take(2).forEach { prefetchStream(it.sourceUrl.ifBlank { it.watchUrl }) }
    }

    /** The preloaded streams of [watchUrl] (waiting for them if still loading), leaving them for playback. */
    suspend fun prefetchedStream(watchUrl: String): ResolvedStream? =
        recentStream(watchUrl) ?: prefetched[watchUrl]?.let { runCatching { it.stream.await() }.getOrNull() }

    /** Resolves fresh direct stream URLs for a watch URL. Call right before playback. */
    suspend fun resolveStream(watchUrl: String, forceRefresh: Boolean = false): Result<ResolvedStream> = io {
        if (forceRefresh) {
            prefetched.remove(watchUrl)
            recentStreams.remove(watchUrl)
            if (cachedInfo?.first == watchUrl) cachedInfo = null
        }
        if (!forceRefresh) recentStream(watchUrl)?.let { return@io it }
        val cached = if (!forceRefresh) {
            prefetched.remove(watchUrl)
            ?.takeIf { System.currentTimeMillis() - it.atMs < PREFETCH_TTL_MS }
            ?.let { runCatching { it.stream.await() }.getOrNull() }
        } else null
        cached ?: fetchStream(watchUrl, forceRefresh)
    }

    private fun fetchStream(watchUrl: String, forceRefresh: Boolean = false): ResolvedStream {
        val info = try {
            streamInfo(watchUrl, forceRefresh)
        } catch (e: org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException) {
            throw IllegalStateException("Age-restricted video: YouTube only serves it to signed-in adult accounts, which this app cannot do yet")
        } catch (e: org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException) {
            throw IllegalStateException("YouTube is blocking video playback from this network right now. Try again later or on another network (for example mobile data instead of Wi-Fi).")
        }
        try {
            return extractResolvedStream(info).also { recentStreams[watchUrl] = Resolved(System.currentTimeMillis(), it) }
        } catch (e: Throwable) {
            if (cachedInfo?.first == watchUrl) {
                cachedInfo = null
            }
            throw e
        }
    }

    internal fun extractResolvedStream(info: StreamInfo): ResolvedStream {
        // YouTube serves several language tracks (original, auto-dubbed, audio description).
        // Keep the best stream per (track, bitrate) and list the original track first.
        val progressiveAudio = info.audioStreams.filter { it.content.isNotEmpty() && (it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP || it.content.startsWith("http")) }

            .groupBy { it.audioTrackId to it.averageBitrate }
            .mapValues { (_, streams) -> streams.maxByOrNull(::audioScore)!! }
            .values
            .map { stream ->
                AudioOption(
                    kbps = stream.averageBitrate,
                    url = stream.content,
                    trackId = stream.audioTrackId,
                    trackName = trackLabel(stream),
                    isOriginal = isOriginalTrack(stream)
                )
            }
            .sortedWith(
                compareByDescending<AudioOption> { it.isOriginal }
                    .thenBy { it.trackId.orEmpty() }
                    .thenByDescending { it.kbps }
            )
        val progressiveMuxed = info.videoStreams.filter { it.content.isNotEmpty() && (it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP || it.content.startsWith("http")) }
        val muxed = progressiveMuxed.maxByOrNull { it.height }?.content


        val audio = if (progressiveAudio.isNotEmpty()) {
            progressiveAudio
        } else {
            // If no separate audio streams exist (common on Reels/Shorts), use muxed progressive streams as audio options.
            progressiveMuxed.map { stream ->
                AudioOption(
                    kbps = 128,
                    url = stream.content,
                    trackId = "muxed_${stream.height}p",
                    trackName = "Default",
                    isOriginal = true
                )
            }
        }.sortedWith(
            compareByDescending<AudioOption> { it.isOriginal }
                .thenBy { it.trackId.orEmpty() }
                .thenByDescending { it.kbps }
        )
        val videoOnly = info.videoOnlyStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotEmpty() && it.height > 0 }
            .groupBy { it.height }
            .mapValues { (_, streams) -> streams.maxByOrNull(::videoScore)!! }
            .values
            .sortedByDescending { it.height }
            .map { VideoOption(it.height, it.content) }
        val video = if (videoOnly.isNotEmpty()) {
            videoOnly
        } else {
            progressiveMuxed
                .filter { it.height > 0 }
                .sortedByDescending { it.height }
                .map { VideoOption(it.height, it.content) }
        }
        val hls = info.hlsUrl?.takeIf { it.isNotBlank() }
        check(audio.isNotEmpty() || muxed != null || hls != null) { "No playable audio stream" }




        val dashVideo = info.videoOnlyStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotEmpty() && hasIndex(it.initEnd, it.indexEnd) }
            .mapNotNull { v ->
                DashTrack(
                    itag = v.itag, mimeType = v.format?.mimeType ?: return@mapNotNull null, codecs = v.codec.orEmpty(),
                    bitrate = v.bitrate, url = v.content, initStart = v.initStart, initEnd = v.initEnd,
                    indexStart = v.indexStart, indexEnd = v.indexEnd, width = v.width, height = v.height, fps = v.fps
                )
            }
            .filter { it.codecs.isNotEmpty() && it.height > 0 }
        val dashAudio = info.audioStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotEmpty() && hasIndex(it.initEnd, it.indexEnd) }
            .mapNotNull { a ->
                DashTrack(
                    itag = a.itag, mimeType = a.format?.mimeType ?: return@mapNotNull null, codecs = a.codec.orEmpty(),
                    bitrate = a.bitrate.takeIf { it > 0 } ?: (a.averageBitrate * 1000), url = a.content,
                    initStart = a.initStart, initEnd = a.initEnd, indexStart = a.indexStart, indexEnd = a.indexEnd,
                    audioTrackId = a.audioTrackId, language = a.audioLocale?.toLanguageTag().orEmpty()
                )
            }
            .filter { it.codecs.isNotEmpty() }
        return ResolvedStream(
            audioOptions = audio, videoOptions = video, subtitles = subtitleOptions(info), hlsUrl = hls, muxedUrl = muxed,
            dashVideo = dashVideo, dashAudio = dashAudio, durationSec = info.duration
        )
    }

    /**
     * Every file that can be saved offline, best video first, then audio-only renditions.
     *
     * YouTube only serves a single-file (video + audio) stream up to 360p. Higher qualities come
     * as separate video-only and audio-only streams; those options carry [DownloadOption.audioUrl]
     * and are merged into one file after downloading (see [StreamMuxer]).
     */
    suspend fun downloadOptions(watchUrl: String): Result<List<DownloadOption>> = io {
        val info = streamInfo(watchUrl)
        val playableAudio = info.audioStreams

        // Save the original-language audio, not an auto-dub.
        val originalTrackId = (playableAudio.firstOrNull { isOriginalTrack(it) } ?: playableAudio.firstOrNull())?.audioTrackId
        val originalAudio = playableAudio.filter { it.audioTrackId == originalTrackId }
        val progressive = info.videoStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotEmpty() && it.height > 0 }
            .groupBy { it.height }
            .mapValues { (_, streams) -> streams.maxByOrNull(::videoScore)!! }
            .mapValues { (_, it) ->
                val size = bytesOf(it, info.duration)
                DownloadOption(videoLabel(it), it.content, it.format?.suffix ?: "mp4", true, sizeBytes = size.first, sizeExact = size.second)
            }
        val merged = mergedDownloadOptions(info.videoOnlyStreams, originalAudio, info.duration)
        // A ready-made single file beats merging at the same height.
        val videos = (merged + progressive).values.sortedByDescending { it.height }
        val audios = originalAudio
            .groupBy { it.averageBitrate }
            .mapValues { (_, streams) -> streams.maxByOrNull(::audioScore)!! }
            .values
            .sortedByDescending { it.averageBitrate }
            .map {
                val size = bytesOf(it, info.duration)
                DownloadOption("${it.averageBitrate} kbps audio", it.content, it.format?.suffix ?: "m4a", false, sizeBytes = size.first, sizeExact = size.second)
            }
        (videos + audios).also { check(it.isNotEmpty()) { "No downloadable streams" } }
    }

    /**
     * Pairs each video-only height with an audio stream the phone's muxer can put in the same
     * container: H.264 MP4 + AAC (m4a) into MP4, or VP9 WebM + Opus WebM into WebM. AV1-only
     * heights are skipped because MediaMuxer can't write AV1 into MP4 on older Android versions.
     */
    internal fun mergedDownloadOptions(videoOnly: List<VideoStream>, audio: List<AudioStream>, durationSec: Long = 0L): Map<Int, DownloadOption> {
        val m4a = audio.filter { it.format?.suffix == "m4a" }.maxByOrNull { it.averageBitrate }
        val webmAudio = audio.filter { it.format?.suffix == "webm" }.maxByOrNull { it.averageBitrate }
        return videoOnly
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotEmpty() && it.height > 0 }
            .mapNotNull { video ->
                val codec = video.codec.orEmpty()
                val suffix = video.format?.suffix
                when {
                    suffix == "mp4" && codec.startsWith("avc1") && m4a != null -> Triple(video, m4a, "mp4")
                    suffix == "webm" && (codec.startsWith("vp9") || codec.startsWith("vp09")) && webmAudio != null ->
                        Triple(video, webmAudio, "webm")
                    else -> null
                }
            }
            .groupBy { it.first.height }
            .mapValues { (_, pairs) ->
                // Prefer the higher frame rate, then H.264 (plays everywhere).
                val (video, audioStream, ext) = pairs.maxByOrNull { (v, _, e) -> v.fps * 10 + (if (e == "mp4") 1 else 0) }!!
                val size = sumBytes(bytesOf(video, durationSec), bytesOf(audioStream, durationSec))
                DownloadOption(videoLabel(video), video.content, ext, true, audioUrl = audioStream.content, sizeBytes = size.first, sizeExact = size.second)
            }
    }

    /** Bytes of one extractor stream (see [streamBytes]). */
    private fun bytesOf(stream: org.schabi.newpipe.extractor.stream.Stream, durationSec: Long): Pair<Long, Boolean> {
        val itag = runCatching { stream.itagItem }.getOrNull()
        val bitrate = itag?.bitrate?.toLong()?.takeIf { it > 0 }
            ?: (stream as? AudioStream)?.averageBitrate?.takeIf { it > 0 }?.let { it * 1000L }
            ?: 0L
        val duration = durationSec.takeIf { it > 0 } ?: ((itag?.approxDurationMs ?: 0L) / 1000)
        return streamBytes(stream.content, itag?.contentLength ?: -1L, bitrate, duration)
    }

    private fun videoLabel(s: VideoStream): String = if (s.fps > 30) "${s.height}p${s.fps} video" else "${s.height}p video"

    /** A full video item for a watch URL (used when a link or notification only gives the id). */
    suspend fun videoFromUrl(watchUrl: String): Result<MediaItemModel> = io {
        val id = VIDEO_ID.find(watchUrl)?.groupValues?.get(1) ?: error("Not a video link")
        // The extractor's info is what playback needs next anyway, so this also warms it up.
        webFirst(
            web = { extractorVideo(id, watchUrl) },
            api = { YouTubeApiFallback.toModel(YouTubeApiFallback.video(watchUrl)) }
        )
    }

    private fun extractorVideo(id: String, watchUrl: String): MediaItemModel {
        val info = streamInfo(watchUrl)
        val (primary, secondary) = colorsFor(id)
        return MediaItemModel(
            id = id,
            title = info.name,
            artistOrChannel = info.uploaderName.orEmpty(),
            audioUrl = "",
            videoUrl = "",
            artworkUrl = bestImage(info.thumbnails),
            durationMs = info.duration.coerceAtLeast(0) * 1000L,
            dominantColor = primary,
            secondaryColor = secondary,
            viewsOrPlays = formatCount(info.viewCount),
            channelAvatarUrl = bestImage(info.uploaderAvatars),
            publishDate = FeedParsing.uploadText(info.textualUploadDate),
            sourceUrl = watchUrl,
            channelUrl = info.uploaderUrl.orEmpty(),
            isLive = info.streamType == StreamType.LIVE_STREAM
        )
    }

    /**
     * YouTube's own "Up next" list for a video (what the website and app show beside or under it,
     * personalised when signed in). One quick request, so it is shown before [details] finishes.
     */
    suspend fun watchNext(videoId: String): Result<List<MediaItemModel>> = io {
        InnerTube.watchNext(videoId).items.also { check(it.isNotEmpty()) { "No suggestions" } }
    }

    /** Likes, views, description, tags and related videos for the watch page. */
    suspend fun details(watchUrl: String): Result<VideoDetails> = io {
        // The extractor's info is the same request playback makes (shared, de-duplicated), so the
        // watch page normally costs no extra request and no API units. The API stands in when the
        // extractor fails (YouTube changed its page, a request was blocked).
        webFirst(
            web = { extractorDetails(watchUrl) },
            api = { apiDetails(watchUrl) }
        )
    }

    /**
     * The watch page from the official API, used when the extractor failed: likes, views,
     * description, tags, subscribers and the chapters written in the description, with more videos
     * from the same channel in place of the related list (the API has no related videos and no
     * storyboard).
     */
    private fun apiDetails(watchUrl: String): VideoDetails {
        val video = YouTubeApiFallback.video(watchUrl)
        val base = YouTubeApiFallback.details(video)
        return base.copy(related = runCatching { YouTubeApiFallback.moreFromChannel(video) }.getOrDefault(emptyList()))
    }

    private fun extractorDetails(watchUrl: String): VideoDetails {
        val info = streamInfo(watchUrl)
        return VideoDetails(
            likes = info.likeCount,
            views = info.viewCount,
            uploadedText = FeedParsing.uploadText(info.textualUploadDate),
            description = descriptionToPlainText(info.description?.content.orEmpty()),
            subscribers = info.uploaderSubscriberCount,
            tags = info.tags.orEmpty(),
            related = relatedFor(info),
            channelAvatarUrl = bestImage(info.uploaderAvatars),
            storyboard = info.previewFrames
                .filter { it.frameWidth >= 100 }
                .maxByOrNull { it.frameWidth }
                ?.let { Storyboard(it.urls, it) },
            chapters = info.streamSegments.orEmpty()
                .filter { !it.title.isNullOrBlank() }
                .map { Chapter(it.title, it.startTimeSeconds * 1000L) }
                .ifEmpty { chaptersFromDescription(info.description?.content.orEmpty(), info.duration * 1000L) }
        )
    }

    /**
     * Suggestions: the extractor's related list (often short or generic) mixed with videos that
     * match this video's title and more from the same channel, so the list is relevant and long.
     */
    private fun relatedFor(info: StreamInfo): List<MediaItemModel> {
        val own = info.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .filter { it.duration > 60 && !it.isShortFormContent }
            .mapNotNull { toModel(it, isMusic = false) }
        // The watch page also shows YouTube's own Up next (one cached request), so extra searches
        // are only worth their time and requests when the extractor's list came back short.
        if (own.size >= RELATED_ENOUGH) return own.distinctBy { it.id }.filter { it.id != info.id }
        val byTitle = runCatching {
            searchItems(info.name.replace(Regex("[\\[(].*?[\\])]"), " ").take(70), YoutubeSearchQueryHandlerFactory.VIDEOS, 60)
        }.getOrDefault(emptyList())
        return interleave(listOf(own, byTitle))
            .distinctBy { it.id }
            .filter { it.id != info.id }
    }

    private const val RELATED_ENOUGH = 8

    /** Tracks of an album / playlist, as playable music items. */
    suspend fun playlistTracks(playlistUrl: String): Result<List<MediaItemModel>> = io {
        PlaylistInfo.getInfo(youtube, playlistUrl).relatedItems
            .filterIsInstance<StreamInfoItem>()
            .filter { it.duration > 0 }
            .mapNotNull { toModel(it, isMusic = true) }
            .distinctBy { it.id }
            .also { check(it.isNotEmpty()) { "This album has no playable tracks" } }
    }

    /**
     * Top-level comments for a video (paged), with the total count when YouTube reports it.
     * YouTube's own comments API comes first (Top / Newest, post, reply, like); NewPipe's
     * read-only comments stand in if it fails.
     */
    suspend fun comments(watchUrl: String, sort: CommentsApi.Sort = CommentsApi.Sort.TOP): Result<CommentsPage> = io {
        val videoId = Regex("""[?&]v=([\w-]{11})""").find(watchUrl)?.groupValues?.get(1)
        // The site's own comments API first, signed in or out: it costs no API units, sorts, shows
        // hearts and pins, and is the one that can like, reply and post. The official API (2 units
        // a page) and then NewPipe's read-only list stand in when it fails.
        if (videoId != null) {
            runCatching {
                val first = CommentsApi.load(videoId, sort)
                // The header's sort tokens are what the website uses; prefer them for Newest.
                val page = if (sort == CommentsApi.Sort.NEWEST) {
                    first.sortTokens[CommentsApi.Sort.NEWEST]?.let { CommentsApi.more(it, videoId) } ?: first
                } else first
                check(page.comments.isNotEmpty() || page.totalCount == 0) { "no comments parsed" }
                fun paged(r: CommentsApi.Result): Paged<CommentModel> = Paged(
                    r.comments,
                    r.continuation?.let { token -> suspend { io { paged(CommentsApi.more(token, videoId)) } } }
                )
                CommentsPage(
                    totalCount = first.totalCount.takeIf { it >= 0 } ?: page.totalCount,
                    paged = paged(page),
                    createParams = if (GoogleAccount.isSignedIn()) first.createParams ?: CommentsApi.createParams(videoId) else null,
                    interactive = true
                )
            }.onSuccess { return@io it }
        }
        apiFirst(
            api = {
                if (videoId != null) YouTubeApiFallback.comments(videoId, newest = sort == CommentsApi.Sort.NEWEST).takeIf { it.items.isNotEmpty() }
                else null
            },
            scrape = {
                val info = CommentsInfo.getInfo(youtube, watchUrl)
                val paged = pagedOf(
                    info.relatedItems.map { toComment(it, watchUrl, withReplies = true) },
                    if (info.hasNextPage()) info.nextPage else null
                ) { page ->
                    val more = CommentsInfo.getMoreItems(youtube, watchUrl, page)
                    more.items.map { toComment(it, watchUrl, withReplies = true) } to
                        (if (more.hasNextPage()) more.nextPage else null)
                }
                CommentsPage(totalCount = info.commentsCount, paged = paged)
            }
        )
    }

    private fun toComment(c: CommentsInfoItem, watchUrl: String, withReplies: Boolean): CommentModel {
        val repliesPage = c.replies
        return CommentModel(
            author = c.uploaderName.orEmpty(),
            avatarUrl = bestImage(c.uploaderAvatars),
            text = descriptionToPlainText(c.commentText?.content.orEmpty()),
            likes = c.likeCount,
            date = c.textualUploadDate.orEmpty(),
            pinned = c.isPinned,
            replyCount = c.replyCount,
            loadReplies = if (withReplies && repliesPage != null) {
                suspend {
                    io {
                        CommentsInfo.getMoreItems(youtube, watchUrl, repliesPage).items
                            .map { toComment(it, watchUrl, withReplies = false) }
                    }
                }
            } else {
                null
            }
        )
    }

    /** Caption tracks ExoPlayer can load (WebVTT / TTML), manual captions first. */
    private fun subtitleOptions(info: StreamInfo): List<SubtitleOption> = info.subtitles.orEmpty()
        .filter { it.content.isNotEmpty() }
        .mapNotNull { stream ->
            val mime = stream.format?.mimeType ?: return@mapNotNull null
            if (mime != "text/vtt" && mime != "application/ttml+xml") return@mapNotNull null
            SubtitleOption(
                languageTag = stream.languageTag.orEmpty(),
                label = stream.displayLanguageName.orEmpty().ifBlank { stream.languageTag.orEmpty() } +
                    if (stream.isAutoGenerated) " (auto-generated)" else "",
                url = stream.content,
                mimeType = mime,
                autoGenerated = stream.isAutoGenerated
            )
        }
        // Prefer WebVTT when a language is offered in both formats.
        .sortedBy { if (it.mimeType == "text/vtt") 0 else 1 }
        .distinctBy { it.languageTag to it.autoGenerated }
        .sortedWith(compareBy<SubtitleOption> { it.autoGenerated }.thenBy { it.label })

    // ---- internals ----

    private fun searchAlbums(query: String): List<MediaItemModel> {
        val handler = youtube.searchQHFactory.fromQuery(query, listOf(YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS), "")
        return SearchInfo.getInfo(youtube, handler).relatedItems
            .filterIsInstance<PlaylistInfoItem>()
            .map { album ->
                val key = album.url.hashCode().toString().removePrefix("-")
                val (primary, secondary) = colorsFor(key)
                MediaItemModel(
                    id = "pl_$key",
                    title = album.name,
                    artistOrChannel = album.uploaderName.orEmpty(),
                    audioUrl = "",
                    videoUrl = "",
                    artworkUrl = bestImage(album.thumbnails),
                    durationMs = 0L,
                    dominantColor = primary,
                    secondaryColor = secondary,
                    contentType = MediaContentType.MUSIC_TRACK,
                    sourceUrl = album.url,
                    isCollection = true
                )
            }
    }


    private suspend fun <T> io(block: suspend () -> T): Result<T> = withContext(Dispatchers.IO) {
        runCatching {
            check(initialized)
            try {
                block()
            } catch (e: Throwable) {
                // One more try after a dropped connection or timeout; anything else (a removed
                // video, a blocked request, cancellation) fails at once.
                if (!isTransientNetworkError(e)) throw e
                kotlinx.coroutines.delay(RETRY_DELAY_MS)
                block()
            }
        }
    }

    private const val RETRY_DELAY_MS = 500L

    /** A timeout or a dropped connection - worth one retry. Not "offline" and not a CAPTCHA. */
    internal fun isTransientNetworkError(e: Throwable): Boolean {
        if (e is kotlinx.coroutines.CancellationException) return false
        if (e is java.net.UnknownHostException) return false
        if (e is org.schabi.newpipe.extractor.exceptions.ReCaptchaException) return false
        return e is java.io.IOException || e.cause is java.io.IOException
    }

    private fun searchItems(query: String, filter: String, minSeconds: Long): List<MediaItemModel> {
        val handler = youtube.searchQHFactory.fromQuery(query, listOf(filter), "")
        val page = SearchInfo.getInfo(youtube, handler)
        val isMusic = filter != YoutubeSearchQueryHandlerFactory.VIDEOS
        return page.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .filter { it.duration >= minSeconds && !it.isShortFormContent }
            .mapNotNull { toModel(it, isMusic) }
            .distinctBy { it.id }
    }

    private fun <T> pagedOf(
        items: List<T>,
        next: Page?,
        fetchMore: (Page) -> Pair<List<T>, Page?>
    ): Paged<T> {
        val loader: (suspend () -> Result<Paged<T>>)? = next?.let { page ->
            suspend {
                io { fetchMore(page) }.map { (more, nextPage) -> pagedOf(more, nextPage, fetchMore) }
            }
        }
        return Paged(items, loader)
    }

    private fun <T> searchPaged(query: String, filter: String, map: (InfoItem) -> T?): Paged<T> {
        val handler = youtube.searchQHFactory.fromQuery(query, listOf(filter), "")
        val first = SearchInfo.getInfo(youtube, handler)
        // "Showing results for" / "Did you mean", as YouTube shows above the results.
        val suggestion = first.searchSuggestion?.takeIf { it.isNotBlank() && !it.equals(query, ignoreCase = true) }
        _searchCorrection.value = suggestion?.let { query to YouTubeWeb.Correction(it, applied = first.isCorrectedSearch) }
        return pagedOf(
            first.relatedItems.mapNotNull(map),
            if (first.hasNextPage()) first.nextPage else null
        ) { page ->
            val more = SearchInfo.getMoreItems(youtube, handler, page)
            more.items.mapNotNull(map) to (if (more.hasNextPage()) more.nextPage else null)
        }
    }

    private fun <T> tabPaged(tab: ListLinkHandler, map: (InfoItem) -> T?): Paged<T> {
        val first = ChannelTabInfo.getInfo(youtube, tab)
        return pagedOf(
            first.relatedItems.mapNotNull(map),
            if (first.hasNextPage()) first.nextPage else null
        ) { page ->
            val more = ChannelTabInfo.getMoreItems(youtube, tab, page)
            more.items.mapNotNull(map) to (if (more.hasNextPage()) more.nextPage else null)
        }
    }

    private fun videoOnly(item: InfoItem): MediaItemModel? =
        (item as? StreamInfoItem)
            ?.takeIf { it.duration > 60 && !it.isShortFormContent }
            ?.let { toModel(it, false) }

    private fun toSearchResult(item: InfoItem, music: Boolean = false): SearchResult? = when (item) {
        is StreamInfoItem ->
            if ((item.duration > 0 || item.streamType == StreamType.LIVE_STREAM) && (music || !item.isShortFormContent)) {
                toModel(item, music)?.let { SearchResult.Video(it) }
            } else {
                null
            }
        is ChannelInfoItem -> SearchResult.Channel(
            ChannelResult(
                name = item.name,
                url = item.url,
                avatarUrl = bestImage(item.thumbnails),
                subscribers = formatCount(item.subscriberCount),
                description = item.description.orEmpty()
            )
        )
        is PlaylistInfoItem -> SearchResult.Playlist(toPlaylistResult(item))
        else -> null
    }

    private fun toPlaylistResult(item: PlaylistInfoItem) = PlaylistResult(
        title = item.name,
        url = item.url,
        thumbnailUrl = bestImage(item.thumbnails),
        owner = item.uploaderName.orEmpty(),
        videoCount = item.streamCount
    )

    internal fun <T> interleave(lists: List<List<T>>): List<T> {
        val out = mutableListOf<T>()
        var index = 0
        while (lists.any { index < it.size }) {
            lists.forEach { if (index < it.size) out += it[index] }
            index++
        }
        return out
    }

    private fun feedFor(sub: LibraryRepository.ChannelSub): List<MediaItemModel> {
        val channelId = FeedParsing.channelId(sub.channelUrl)
            ?: return searchItems(sub.name, YoutubeSearchQueryHandlerFactory.VIDEOS, minSeconds = 61)
                .filter { it.artistOrChannel.equals(sub.name, ignoreCase = true) }
                .take(3)

        return rssItems(FeedParsing.feedUrl(channelId), sub.name, sub.avatarUrl, sub.channelUrl)
    }

    /**
     * The videos of a public YouTube feed (a channel's or a playlist's), Shorts left out by title,
     * or with [shorts] the entries of a Shorts feed, marked as Shorts.
     */
    private fun rssItems(feedUrl: String, fallbackName: String, avatar: String, channelUrl: String, shorts: Boolean = false): List<MediaItemModel> {
        val request = okhttp3.Request.Builder()
            .url(feedUrl)
            .header("User-Agent", NewPipeDownloader.USER_AGENT)
            .build()
        val xml = NewPipeDownloader.instance.client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "Feed HTTP ${response.code}" }
            response.body?.string().orEmpty()
        }
        val now = System.currentTimeMillis()
        return FeedParsing.parseFeed(xml)
            .filter { shorts || !it.title.contains("#shorts", ignoreCase = true) }
            .take(if (shorts) 15 else 10)
            .map { entry ->
                val (primary, secondary) = colorsFor(entry.videoId)
                MediaItemModel(
                    id = entry.videoId,
                    title = entry.title,
                    artistOrChannel = entry.channelName.ifBlank { fallbackName },
                    audioUrl = "",
                    videoUrl = "",
                    artworkUrl = "https://i.ytimg.com/vi/${entry.videoId}/hqdefault.jpg",
                    durationMs = 0L,
                    dominantColor = primary,
                    secondaryColor = secondary,
                    viewsOrPlays = formatCount(entry.views),
                    contentType = MediaContentType.YOUTUBE_VIDEO,
                    channelAvatarUrl = avatar,
                    publishDate = FeedParsing.relativeTime(entry.publishedAtMs, now),
                    sourceUrl = "https://www.youtube.com/watch?v=${entry.videoId}",
                    channelUrl = channelUrl,
                    publishedAtMs = entry.publishedAtMs
                ).let { if (shorts) it.copy(isShort = true, artworkUrl = "https://i.ytimg.com/vi/${entry.videoId}/oar2.jpg") else it }
            }
    }

    private fun toModel(
        item: StreamInfoItem,
        isMusic: Boolean,
        channelName: String? = null,
        channelAvatar: String? = null,
        channelUrl: String? = null
    ): MediaItemModel? {
        val id = VIDEO_ID.find(item.url)?.groupValues?.get(1) ?: return null
        val (primary, secondary) = colorsFor(id)
        return MediaItemModel(
            id = id,
            title = item.name,
            artistOrChannel = channelName ?: item.uploaderName.orEmpty(),
            audioUrl = "",
            videoUrl = "",
            artworkUrl = bestImage(item.thumbnails),
            durationMs = item.duration.coerceAtLeast(0) * 1000L,
            dominantColor = primary,
            secondaryColor = secondary,
            viewsOrPlays = formatCount(item.viewCount),
            contentType = if (isMusic) MediaContentType.MUSIC_TRACK else MediaContentType.YOUTUBE_VIDEO,
            channelAvatarUrl = channelAvatar ?: bestImage(item.uploaderAvatars),
            publishDate = FeedParsing.uploadText(item.textualUploadDate),
            sourceUrl = item.url,
            channelUrl = channelUrl ?: item.uploaderUrl.orEmpty(),
            isLive = item.streamType == StreamType.LIVE_STREAM
        )
    }

    private fun bestImage(images: List<Image>): String =
        images.maxByOrNull { it.height }?.url.orEmpty()

    /** Original-language audio: no track type reported (single track) or explicitly ORIGINAL. */
    private fun isOriginalTrack(s: AudioStream): Boolean =
        s.audioTrackType == null || s.audioTrackType == AudioTrackType.ORIGINAL

    private fun trackLabel(s: AudioStream): String =
        s.audioTrackName?.takeIf { it.isNotBlank() }
            ?: s.audioLocale?.displayLanguage?.takeIf { it.isNotBlank() }
            ?: "Audio"

    private fun hasIndex(initEnd: Int, indexEnd: Int) = initEnd > 0 && indexEnd > initEnd

    private fun audioScore(s: AudioStream): Int {
        // Prefer m4a (broadest codec support), then the highest bitrate.
        val m4a = if (s.format?.suffix == "m4a") 1_000_000 else 0
        return m4a + s.averageBitrate
    }

    private fun videoScore(s: VideoStream): Int {
        // H.264 plays on every phone (hardware decoder); VP9 on most; AV1 only on recent ones.
        val codec = s.codec.orEmpty()
        val preference = when {
            codec.startsWith("avc1") -> 3
            codec.startsWith("vp9") || codec.startsWith("vp09") -> 2
            codec.startsWith("av01") || codec.startsWith("av1") -> 1
            else -> 0
        }
        return preference * 10_000 + s.height
    }

    fun formatCount(n: Long): String = when {
        n < 0 -> ""
        // Locale.US: "1.2M" everywhere, never "1,2M" beside YouTube's own English labels.
        n >= 1_000_000_000 -> "%.1fB".format(java.util.Locale.US, n / 1_000_000_000.0)
        n >= 1_000_000 -> "%.1fM".format(java.util.Locale.US, n / 1_000_000.0)
        n >= 1_000 -> "%.1fK".format(java.util.Locale.US, n / 1_000.0)
        else -> n.toString()
    }

    /** Stable accent colors derived from the video id (artwork palette extraction not available). */
    internal fun colorsFor(id: String): Pair<Color, Color> {
        val h = abs(id.hashCode())
        val primary = Color.hsv((h % 360).toFloat(), 0.55f, 0.55f)
        val secondary = Color.hsv(((h / 360) % 360).toFloat(), 0.50f, 0.65f)
        return primary to secondary
    }

    private val VIDEO_ID = Regex("[?&]v=([\\w-]{11})")
}
