package com.nexusstream.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The open pages are saved as text when the activity is recreated; each must come back as it was. */
class RouteSaveTest {

    @Test fun everyPageSurvivesSaving() {
        val pages = listOf(
            Route.Search("#tag"),
            Route.Channel("https://www.youtube.com/channel/UC1", "A \"name\"", "", music = true),
            Route.Playlist("https://www.youtube.com/playlist?list=PL1", "Mix"),
            Route.AllSubscriptions, Route.History, Route.WatchLater, Route.Liked, Route.Downloads,
            Route.Playlists, Route.LocalPlaylist("p1"), Route.Notifications, Route.NotificationSettings,
            Route.Settings, Route.SignIn, Route.Upload, Route.TimeWatched, Route.Clips,
            Route.AccountFeed("FEclips", "Your clips", "Nothing yet"),
            Route.MusicBrowse("VLPL1", "Album", "p", fallback = Route.Playlist("u", "Album", music = true))
        )
        assertEquals(pages, pages.map { decodeRoute(encodeRoute(it)) })
    }

    @Test fun textThatIsNotAPageIsDropped() {
        assertNull(decodeRoute(""))
        assertNull(decodeRoute("{\"t\":\"nope\"}"))
        assertNull(decodeRoute("{\"t\":\"channel\"}"))
    }
}
