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
