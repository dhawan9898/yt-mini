package com.nexusstream.app.screenshots

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.YouTubeNav
import com.nexusstream.app.ui.components.MiniPlayerHooks
import com.nexusstream.app.ui.components.OriginalEmptyState
import com.nexusstream.app.ui.components.OriginalError
import com.nexusstream.app.ui.components.OriginalFilterChips
import com.nexusstream.app.ui.components.OriginalColors
import com.nexusstream.app.ui.theme.DarkPalette
import com.nexusstream.app.ui.theme.LightPalette
import com.nexusstream.app.ui.theme.ThemeState
import com.nexusstream.app.ui.youtube.HistoryScreen
import com.nexusstream.app.ui.youtube.SettingsScreen
import com.nexusstream.app.ui.youtube.WatchLaterScreen
import com.nexusstream.app.ui.youtube.YouTubeVideoCard
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The app's real screens (Settings, Watch later, History, feed cards, empty and error states) in
 * both themes, for design review without a device: `./gradlew recordPaparazziDebug`.
 * Thumbnails can't load here, so every picture is the same colourful placeholder.
 */
class ScreensScreenshotTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6.copy(softButtons = false),
        theme = "android:Theme.Material.NoActionBar"
    )

    /** Renders [content] inside the app's own theme (colours, typography, touch feel), as on a device. */
    private fun snap(content: @androidx.compose.runtime.Composable () -> Unit) = paparazzi.snapshot {
        com.nexusstream.app.ui.theme.NexusTheme(
            dominantColor = androidx.compose.ui.graphics.Color(0xFF6C5CE7),
            secondaryColor = androidx.compose.ui.graphics.Color(0xFFFF7675),
            musicSide = false
        ) { content() }
    }

    @Before
    fun setUp() {
        LibraryRepository.resetForTest()
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(paparazzi.context)
                .placeholder(GradientDrawable())
                .error(GradientDrawable())
                .build()
        )
    }

    private fun theme(dark: Boolean, clear: Boolean = true, fontScale: Float = 1f) {
        // The app follows the phone's theme: render on a phone in night or day mode.
        paparazzi.unsafeUpdateConfig(
            DeviceConfig.PIXEL_6.copy(softButtons = false, fontScale = fontScale, nightMode = if (dark) com.android.resources.NightMode.NIGHT else com.android.resources.NightMode.NOTNIGHT)
        )
        ThemeState.palette = if (dark) DarkPalette else LightPalette
        ThemeState.clearGlass = clear
        ThemeState.windowBlur = true
    }

    @Test fun settingsDark() { theme(dark = true); snap { WithActivityResults { SettingsScreen(nav, noMini) } } }
    @Test fun settingsLight() { theme(dark = false); snap { WithActivityResults { SettingsScreen(nav, noMini) } } }

    @Test fun apiKeyDialogDark() { theme(dark = true); snap { com.nexusstream.app.ui.youtube.ApiKeyDialog(hasKey = true, onDismiss = {}) } }

    @Test fun watchLaterDark() {
        theme(dark = true)
        sampleVideos.forEach { LibraryRepository.toggleSave(it) }
        snap { WatchLaterScreen(nav, { _, _ -> }, playingMini) }
    }

    @Test fun historyLight() {
        theme(dark = false)
        sampleVideos.forEach { LibraryRepository.recordPlayed(it) }
        snap { HistoryScreen(nav, { _, _ -> }, noMini) }
    }

    // One of your playlists (drag handles, no arrows), with the notice a removal leaves behind.
    @Test fun playlistWithUndoDark() { theme(dark = true); playlistWithUndo() }
    @Test fun playlistWithUndoLight() { theme(dark = false); playlistWithUndo() }

    private fun playlistWithUndo() {
        val id = LibraryRepository.createPlaylist("Weekend", sampleVideos).id
        snap {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                com.nexusstream.app.ui.youtube.LocalPlaylistScreen(com.nexusstream.app.ui.Route.LocalPlaylist(id), nav, { _, _ -> }, playingMini)
                com.nexusstream.app.ui.components.NoticePill(
                    com.nexusstream.app.ui.components.Notices.Notice("Removed from \"Weekend\"", "Undo") {},
                    Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
                        .padding(bottom = com.nexusstream.app.ui.components.noticeClearance(tabs = false, nowPlaying = true))
                )
            }
        }
    }

    // Half-watched videos come back as a shelf under the first video, with how much is left.
    @Test fun phoneHomeContinueDark() {
        theme(dark = true)
        com.nexusstream.app.data.WatchPositions.clear()
        sampleVideos.forEach { LibraryRepository.recordPlayed(it) }
        com.nexusstream.app.data.WatchPositions.save(sampleVideos[1].id, 400_000L, sampleVideos[1].durationMs)
        com.nexusstream.app.data.WatchPositions.save(sampleVideos[2].id, 2_000_000L, sampleVideos[2].durationMs)
        phoneHome(tab = 0)
        com.nexusstream.app.data.WatchPositions.clear()
    }

    // The whole phone Home and You tab: header, content and the bottom dock with something playing.
    @Test fun phoneHomeDark() { theme(dark = true); phoneHome(tab = 0) }
    @Test fun phoneHomeLight() { theme(dark = false); phoneHome(tab = 0) }
    @Test fun phoneYouDark() {
        theme(dark = true)
        sampleVideos.forEach { LibraryRepository.recordPlayed(it); LibraryRepository.toggleSave(it) }
        phoneHome(tab = 3)
    }

    private fun phoneHome(tab: Int) {
        com.nexusstream.app.data.YouTubeRepository.seedVideoFeedForTest("All", manyVideos)
        com.nexusstream.app.LaunchRequests.homeTab.value = tab
        paparazzi.snapshot {
            com.nexusstream.app.ui.theme.NexusTheme { WithActivityResults {
                com.nexusstream.app.ui.youtube.YouTubeHomeScreen(
                    currentPlayingItem = sampleVideos[0], isPlaying = true, onSelectVideo = { _, _ -> }, onExpandPlayer = {},
                    onTogglePlayPause = {}, onClosePlayer = {}, nav = nav, playbackService = null
                )
            } }
        }
    }

    // Tablets: Home with the side rail and a grid of cards, and a page of rows centred.
    @Test fun tabletHomeLandscape() {
        paparazzi.unsafeUpdateConfig(tabletConfig(landscape = true, dark = true))
        ThemeState.palette = DarkPalette
        ThemeState.clearGlass = true
        com.nexusstream.app.data.YouTubeRepository.seedVideoFeedForTest("All", manyVideos)
        snap {
            com.nexusstream.app.ui.youtube.YouTubeHomeScreen(
                currentPlayingItem = null, isPlaying = false, onSelectVideo = { _, _ -> }, onExpandPlayer = {},
                onTogglePlayPause = {}, onClosePlayer = {}, nav = nav, playbackService = null
            )
        }
    }

    @Test fun tabletHomePortrait() {
        paparazzi.unsafeUpdateConfig(tabletConfig(landscape = false, dark = false))
        ThemeState.palette = LightPalette
        ThemeState.clearGlass = true
        com.nexusstream.app.data.YouTubeRepository.seedVideoFeedForTest("All", manyVideos)
        snap {
            com.nexusstream.app.ui.youtube.YouTubeHomeScreen(
                currentPlayingItem = null, isPlaying = false, onSelectVideo = { _, _ -> }, onExpandPlayer = {},
                onTogglePlayPause = {}, onClosePlayer = {}, nav = nav, playbackService = null
            )
        }
    }

    @Test fun tabletHistoryLandscape() {
        paparazzi.unsafeUpdateConfig(tabletConfig(landscape = true, dark = true))
        ThemeState.palette = DarkPalette
        ThemeState.clearGlass = true
        sampleVideos.forEach { LibraryRepository.recordPlayed(it) }
        snap { HistoryScreen(nav, { _, _ -> }, playingMini) }
    }

    @Test fun feedCardsDark() { theme(dark = true); snap { Feed() } }
    @Test fun feedCardsLight() { theme(dark = false); snap { Feed() } }

    // Large text (Settings > Display > Font size): titles wrap and nothing overlaps or is cut off.
    @Test fun feedCardsFont130() { theme(dark = true, fontScale = 1.3f); snap { Feed() } }
    @Test fun feedCardsFont200() { theme(dark = true, fontScale = 2.0f); snap { Feed() } }

    @Test fun emptyAndErrorDark() {
        theme(dark = true)
        snap {
            Column(Modifier.fillMaxSize().background(OriginalColors.YouTubeBackground)) {
                OriginalEmptyState("Nothing saved", "Videos you save for later will be listed here.", Modifier.weight(1f))
                OriginalError("YouTube is blocking video playback from this network right now.", onRetry = {}, modifier = Modifier.weight(1f))
            }
        }
    }

    /** What a list looks like while it loads: card-shaped placeholders, not a lone spinner. */
    @Test fun loadingSkeletonsDark() {
        theme(dark = true)
        snap {
            Column(Modifier.fillMaxSize().background(OriginalColors.YouTubeBackground)) {
                com.nexusstream.app.ui.components.VideoFeedSkeleton(Modifier.weight(1f), cards = 2)
                com.nexusstream.app.ui.components.ListSkeleton(Modifier.weight(1f), rows = 4, round = true)
            }
        }
    }
}

/** Screens that start other activities (file pickers, voice) need a result registry; this one does nothing. */
@Composable
private fun WithActivityResults(content: @Composable () -> Unit) {
    val owner = androidx.compose.runtime.remember {
        object : androidx.activity.result.ActivityResultRegistryOwner {
            override val activityResultRegistry = object : androidx.activity.result.ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: androidx.activity.result.contract.ActivityResultContract<I, O>,
                    input: I,
                    options: androidx.core.app.ActivityOptionsCompat?
                ) = Unit
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.activity.compose.LocalActivityResultRegistryOwner provides owner,
        content = content
    )
}

@Composable
private fun Feed() {
    Column(Modifier.fillMaxSize().background(OriginalColors.YouTubeBackground).padding(top = 32.dp)) {
        OriginalFilterChips(
            labels = listOf("All", "Music", "Gaming", "News", "Live"),
            selected = "All",
            onSelect = {},
            unselectedColor = OriginalColors.Chip
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items(sampleVideos.take(3), key = { it.id }) { video ->
                YouTubeVideoCard(item = video, onClick = {}, onChannelClick = {})
            }
        }
    }
}

private val nav = YouTubeNav(
    openSearch = {}, openChannel = { _, _, _ -> }, openPlaylist = { _, _ -> }, openAllSubscriptions = {},
    openMusicChannel = { _, _, _ -> }, openMusicPlaylist = { _, _ -> }, open = {}, back = {}
)

private val noMini = MiniPlayerHooks(item = null, isPlaying = false, onExpand = {}, onTogglePlay = {})

private val sampleVideos = listOf(
    video("aaaaaaaaaa1", "Campfire Cooking in Another World - Episode 21 (S2E09) [English Sub]", "Muse Asia", "977K views", "11 months ago", 1_288_000L),
    video("aaaaaaaaaa2", "Emergency at Microsoft? How 1 Small Update Took Down a \$4 Trillion Giant", "Anurag Bansal", "34K views", "14 hours ago", 1_003_000L),
    video("aaaaaaaaaa3", "Window Killswitch in Python", "Daniel Hirsch", "12K views", "2 months ago", 2_537_000L),
    video("aaaaaaaaaa4", "Amrutham Serial Remastered | Episode 313", "Amrutham Serial", "661K views", "6 months ago", 1_410_000L)
)

private val manyVideos = (1..9).map { i ->
    val v = sampleVideos[(i - 1) % sampleVideos.size]
    v.copy(id = "bbbbbbbbbb$i", sourceUrl = "https://www.youtube.com/watch?v=bbbbbbbbbb$i")
}

private val playingMini = MiniPlayerHooks(item = sampleVideos[0], isPlaying = true, onExpand = {}, onTogglePlay = {}, onClose = {})

private fun video(id: String, title: String, channel: String, views: String, date: String, duration: Long) = MediaItemModel(
    id = id, title = title, artistOrChannel = channel, audioUrl = "", videoUrl = "",
    artworkUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg", durationMs = duration,
    viewsOrPlays = views, publishDate = date, sourceUrl = "https://www.youtube.com/watch?v=$id",
    channelUrl = "https://www.youtube.com/channel/UC$id", dominantColor = Color(0xFF3FA34D)
)

/** A colourful stand-in picture for thumbnails, avatars and artwork. */
private class GradientDrawable : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(canvas: Canvas) {
        val b = bounds
        paint.shader = LinearGradient(
            b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
            intArrayOf(0xFF2E7D32.toInt(), 0xFFC0CA33.toInt(), 0xFF4FC3F7.toInt()), null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(b, paint)
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
