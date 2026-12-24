package com.nexusstream.app.ui

import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.model.MediaItemModel
import org.json.JSONObject

/** Pages that open on top of the YouTube home screen (a back stack of these is kept in [NexusApp]). */
sealed interface Route {
    /** Search; [query] runs straight away (a tapped #hashtag), empty opens the keyboard. */
    data class Search(val query: String = "") : Route
    data class Channel(val url: String, val name: String, val avatarUrl: String, val music: Boolean = false) : Route
    data class Playlist(val url: String, val title: String, val music: Boolean = false) : Route
    data object AllSubscriptions : Route
    data object History : Route
    data object WatchLater : Route
    data object Liked : Route
    data object Downloads : Route
    data object Playlists : Route
    data class LocalPlaylist(val id: String) : Route
    data object Notifications : Route
    data object NotificationSettings : Route
    data object Settings : Route
    data object SignIn : Route
    data object Upload : Route
    data object TimeWatched : Route
    /** Your clips: clips saved on this device, plus a link to the account's own clips. */
    data object Clips : Route
    /** Several live streams at once (up to four), one of them audible. */
    data class Multiview(val items: List<MediaItemModel>) : Route
    /** An account page YouTube serves by browse id (Your clips "FEclips", Your movies "FEstorefront"). */
    data class AccountFeed(val browseId: String, val title: String, val emptyMessage: String) : Route
    /**
     * A YT Music page (artist "UC…", album "MPREb…", playlist "VL…", Explore, charts, moods...).
     * [fallback] is the YouTube-backed page shown if YT Music can't load it.
     */
    data class MusicBrowse(val browseId: String, val title: String, val params: String = "", val fallback: Route? = null) : Route
}

/** A page as text, so the open pages survive the activity being recreated. See [decodeRoute]. */
internal fun encodeRoute(route: Route): String = routeJson(route).toString()

private fun routeJson(route: Route): JSONObject {
    fun json(type: String) = JSONObject().put("t", type)
    return when (route) {
        is Route.Search -> json("search").put("query", route.query)
        is Route.Channel -> json("channel").put("url", route.url).put("name", route.name)
            .put("avatar", route.avatarUrl).put("music", route.music)
        is Route.Playlist -> json("playlist").put("url", route.url).put("title", route.title).put("music", route.music)
        Route.AllSubscriptions -> json("subscriptions")
        Route.History -> json("history")
        Route.WatchLater -> json("watchLater")
        Route.Liked -> json("liked")
        Route.Downloads -> json("downloads")
        Route.Playlists -> json("playlists")
        is Route.LocalPlaylist -> json("localPlaylist").put("id", route.id)
        Route.Notifications -> json("notifications")
        Route.NotificationSettings -> json("notificationSettings")
        Route.Settings -> json("settings")
        Route.SignIn -> json("signIn")
        Route.Upload -> json("upload")
        Route.TimeWatched -> json("timeWatched")
        Route.Clips -> json("clips")
        is Route.Multiview -> json("multiview").put("items", LibraryRepository.encodeItems(route.items))
        is Route.AccountFeed -> json("accountFeed").put("browseId", route.browseId).put("title", route.title)
            .put("empty", route.emptyMessage)
        is Route.MusicBrowse -> json("musicBrowse").put("browseId", route.browseId).put("title", route.title)
            .put("params", route.params).apply { route.fallback?.let { put("fallback", routeJson(it)) } }
    }
}

/** The page [encodeRoute] wrote, or null when the text is not one. */
internal fun decodeRoute(text: String): Route? = runCatching { routeFrom(JSONObject(text)) }.getOrNull()

private fun routeFrom(o: JSONObject): Route? = when (o.getString("t")) {
    "search" -> Route.Search(o.getString("query"))
    "channel" -> Route.Channel(o.getString("url"), o.getString("name"), o.getString("avatar"), o.getBoolean("music"))
    "playlist" -> Route.Playlist(o.getString("url"), o.getString("title"), o.getBoolean("music"))
    "subscriptions" -> Route.AllSubscriptions
    "history" -> Route.History
    "watchLater" -> Route.WatchLater
    "liked" -> Route.Liked
    "downloads" -> Route.Downloads
    "playlists" -> Route.Playlists
    "localPlaylist" -> Route.LocalPlaylist(o.getString("id"))
    "notifications" -> Route.Notifications
    "notificationSettings" -> Route.NotificationSettings
    "settings" -> Route.Settings
    "signIn" -> Route.SignIn
    "upload" -> Route.Upload
    "timeWatched" -> Route.TimeWatched
    "clips" -> Route.Clips
    "multiview" -> Route.Multiview(LibraryRepository.decodeItems(o.getString("items")))
    "accountFeed" -> Route.AccountFeed(o.getString("browseId"), o.getString("title"), o.getString("empty"))
    "musicBrowse" -> Route.MusicBrowse(
        o.getString("browseId"), o.getString("title"), o.getString("params"),
        o.optJSONObject("fallback")?.let { routeFrom(it) }
    )
    else -> null
}

/** Navigation actions handed to YouTube screens. */
class YouTubeNav(
    val openSearch: () -> Unit,
    val openChannel: (url: String, name: String, avatarUrl: String) -> Unit,
    val openPlaylist: (url: String, title: String) -> Unit,
    val openAllSubscriptions: () -> Unit,
    /** YT Music: an artist page / an album or playlist page whose tracks play as audio. */
    val openMusicChannel: (url: String, name: String, avatarUrl: String) -> Unit,
    val openMusicPlaylist: (url: String, title: String) -> Unit,
    /** Opens any other page (library lists, downloads, local playlists). */
    val open: (Route) -> Unit,
    val back: () -> Unit
) {
    fun openMusicPage(browseId: String, title: String, params: String = "") = open(Route.MusicBrowse(browseId, title, params))

    /** Opens the channel an item belongs to; does nothing when its channel URL is unknown. */
    fun openChannelOf(item: MediaItemModel) {
        if (item.channelUrl.isNotBlank()) openChannel(item.channelUrl, item.artistOrChannel, item.channelAvatarUrl)
    }
}

/**
 * The YT Music page for a channel / playlist / album link, or null when the link has no id
 * YT Music can browse. Artists open as artist pages, albums as album pages.
 */
internal fun musicRouteFor(url: String, title: String): Route.MusicBrowse? {
    Regex("""music\.youtube\.com/browse/([\w-]+)""").find(url)?.let {
        return Route.MusicBrowse(it.groupValues[1], title)
    }
    Regex("""/channel/(UC[\w-]{22})""").find(url)?.let {
        return Route.MusicBrowse(it.groupValues[1], title)
    }
    Regex("""[?&]list=([\w-]+)""").find(url)?.let {
        val id = it.groupValues[1]
        // Radio / mix lists ("RD…") have no playlist page on YT Music other than the mix itself.
        return Route.MusicBrowse("VL$id", title)
    }
    return null
}

/** The YouTube playlist page for a link that names a playlist ("list=…"), used when YT Music can't open it. */
internal fun playlistFallbackFor(url: String, title: String): Route.Playlist? =
    Regex("""[?&]list=([\w-]+)""").find(url)?.let {
        Route.Playlist("https://www.youtube.com/playlist?list=${it.groupValues[1]}", title, music = true)
    }
