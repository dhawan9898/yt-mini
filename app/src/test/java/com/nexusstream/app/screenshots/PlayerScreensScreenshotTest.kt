package com.nexusstream.app.screenshots

import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.NightMode
import com.nexusstream.app.media.MediaPlaybackService
import com.nexusstream.app.media.PlaybackState
import com.nexusstream.app.model.MediaContentType
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.model.PlaybackMode
import com.nexusstream.app.ui.player.MusicPlayerScreen
import com.nexusstream.app.ui.theme.DarkPalette
import com.nexusstream.app.ui.theme.LightPalette
import com.nexusstream.app.ui.theme.NexusTheme
import com.nexusstream.app.ui.theme.ThemeState
import com.nexusstream.app.ui.youtube.VideoWatchScreen
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The watch page and the music player, rendered mid-playback for design review:
 * `./gradlew recordPaparazziDebug`. The playback service is not started here; it gets an idle
 * player and its state is set directly, so the screens draw everything but the moving picture.
 * Details, comments and lyrics need YouTube, so they show their loading or error state.
 */
@UnstableApi
class PlayerScreensScreenshotTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6.copy(softButtons = false),
        theme = "android:Theme.Material.NoActionBar"
    )

    /** Players made by this test, released afterwards so their threads don't pile up across tests. */
    private val players = mutableListOf<ExoPlayer>()

    private companion object {
        val playbackLooper: Looper by lazy {
            val thread = android.os.HandlerThread("ScreenshotPlayback").apply { start() }
            var looper: Looper? = thread.looper
            var tries = 0
            while (looper == null && tries++ < 100) { Thread.sleep(10); looper = thread.looper }
            checkNotNull(looper) { "playback thread did not start" }
        }
    }

    @org.junit.After
    fun tearDown() {
        players.forEach { runCatching { it.release() } }
        players.clear()
    }

    @Before
    fun setUp() {
        // Shared app-wide: one test's sampled colour must not leak into the next.
        com.nexusstream.app.ui.components.FrameGrabber.ambient.value = null
        com.nexusstream.app.ui.components.FrameGrabber.ambientFrame.value = null
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(paparazzi.context)
                .placeholder(android.graphics.drawable.ColorDrawable(0xFF4A7A3A.toInt()))
                .error(android.graphics.drawable.ColorDrawable(0xFF4A7A3A.toInt()))
                .build()
        )
    }

    private fun theme(dark: Boolean, fontScale: Float = 1f) {
        paparazzi.unsafeUpdateConfig(
            DeviceConfig.PIXEL_6.copy(softButtons = false, fontScale = fontScale, nightMode = if (dark) NightMode.NIGHT else NightMode.NOTNIGHT)
        )
        ThemeState.palette = if (dark) DarkPalette else LightPalette
        ThemeState.clearGlass = true
    }

    /** A 10" tablet (Pixel C), held sideways or upright. */
    private fun tablet(landscape: Boolean, dark: Boolean = true) {
        paparazzi.unsafeUpdateConfig(tabletConfig(landscape, dark))
        ThemeState.palette = if (dark) DarkPalette else LightPalette
        ThemeState.clearGlass = true
    }

    private fun snap(content: @Composable () -> Unit) = paparazzi.snapshot {
        // Preview mode: views that need a real device (the video surface) draw a stand-in instead.
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) {
            NexusTheme(dominantColor = Color(0xFF3FA34D), secondaryColor = Color(0xFFE0A030), musicSide = false) { content() }
        }
    }

    /** A playback service object (not started) showing [state], with an idle player for the surfaces. */
    private fun serviceShowing(state: PlaybackState): MediaPlaybackService {
        val service = MediaPlaybackService()
        // Only a metadata renderer: nothing plays or outputs audio here, the screens only need a player to draw from.
        // Services the renderer lacks are reported as missing, which the player handles.
        val context = object : android.content.ContextWrapper(paparazzi.context) {
            override fun getSystemService(name: String): Any? =
                if (name == "media_metrics" || name == "captioning" || name == "phone") null else super.getSystemService(name)
            override fun getApplicationContext(): android.content.Context = this
        }
        val player = ExoPlayer.Builder(context, androidx.media3.exoplayer.RenderersFactory { handler, _, _, _, metadata -> arrayOf(androidx.media3.exoplayer.metadata.MetadataRenderer(metadata, handler.looper)) })
            .setLooper(Looper.getMainLooper())
            // One shared, already-running playback thread: a fresh per-player HandlerThread's looper
            // sometimes came back null under layoutlib, failing a random screenshot test.
            .setPlaybackLooper(playbackLooper)
            // Explicit parameters: the defaults read the phone's caption settings, a service the renderer lacks.
            .setTrackSelector(
                @Suppress("DEPRECATION")
                androidx.media3.exoplayer.trackselection.DefaultTrackSelector(
                    androidx.media3.exoplayer.trackselection.DefaultTrackSelector.Parameters.DEFAULT_WITHOUT_CONTEXT,
                    androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection.Factory()
                )
            )
            .setUsePlatformDiagnostics(false)
            // A fixed estimate: the default one asks the phone service for the country code.
            .setBandwidthMeter(object : androidx.media3.exoplayer.upstream.BandwidthMeter {
                override fun getBitrateEstimate(): Long = 5_000_000L
                override fun getTransferListener(): androidx.media3.datasource.TransferListener? = null
                override fun addEventListener(
                    eventHandler: android.os.Handler,
                    eventListener: androidx.media3.exoplayer.upstream.BandwidthMeter.EventListener
                ) = Unit
                override fun removeEventListener(eventListener: androidx.media3.exoplayer.upstream.BandwidthMeter.EventListener) = Unit
            })
            .build()
        players += player
        MediaPlaybackService::class.java.getDeclaredField("exoPlayer").apply { isAccessible = true }.set(service, player)
        @Suppress("UNCHECKED_CAST")
        val flow = MediaPlaybackService::class.java.getDeclaredField("_playbackState")
            .apply { isAccessible = true }.get(service) as MutableStateFlow<PlaybackState>
        flow.value = state
        // The live position is published on its own flow (the seek bars and time labels read it).
        @Suppress("UNCHECKED_CAST")
        val position = MediaPlaybackService::class.java.getDeclaredField("_position")
            .apply { isAccessible = true }.get(service) as MutableStateFlow<com.nexusstream.app.media.PlaybackPosition>
        position.value = com.nexusstream.app.media.PlaybackPosition(state.currentPositionMs, state.bufferedPositionMs)
        return service
    }

    private val video = MediaItemModel(
        id = "aaaaaaaaaa1", title = "Campfire Cooking in Another World - Episode 21 (S2E09) [English Sub]",
        artistOrChannel = "Muse Asia", audioUrl = "", videoUrl = "",
        artworkUrl = "https://i.ytimg.com/vi/aaaaaaaaaa1/hqdefault.jpg", durationMs = 1_435_000L,
        viewsOrPlays = "977K views", publishDate = "11 months ago",
        sourceUrl = "https://www.youtube.com/watch?v=aaaaaaaaaa1",
        channelUrl = "https://www.youtube.com/channel/UCaaaaaaaaaaaaaaaaaaaaaa",
        dominantColor = Color(0xFF3FA34D)
    )

    private val song = MediaItemModel(
        id = "bbbbbbbbbb1", title = "Blinding Lights", artistOrChannel = "The Weeknd",
        audioUrl = "", videoUrl = "", artworkUrl = "https://lh3.googleusercontent.com/song", durationMs = 200_000L,
        contentType = MediaContentType.MUSIC_TRACK, albumName = "After Hours",
        sourceUrl = "https://music.youtube.com/watch?v=bbbbbbbbbb1",
        dominantColor = Color(0xFFB23A48), secondaryColor = Color(0xFF3A2B6B)
    )

    private fun watchState() = PlaybackState(
        currentItem = video, isPlaying = true, currentPositionMs = 802_000L, bufferedPositionMs = 900_000L,
        durationMs = 1_435_000L, playbackMode = PlaybackMode.VIDEO, queue = listOf(video),
        availableVideoHeights = listOf(1080, 720, 480, 360), selectedVideoHeight = 720
    )

    private fun musicState() = PlaybackState(
        currentItem = song, isPlaying = true, currentPositionMs = 74_000L, bufferedPositionMs = 120_000L,
        durationMs = 200_000L, playbackMode = PlaybackMode.AUDIO_ONLY, queue = listOf(song)
    )

    @Test fun watchPageDark() {
        theme(dark = true)
        val service = serviceShowing(watchState())
        snap { VideoWatchScreen(playbackService = service, onCollapse = {}, onSelectVideo = {}, onOpenChannel = {}, onClose = {}) }
    }

    @Test fun watchPageLight() {
        theme(dark = false)
        val service = serviceShowing(watchState())
        snap { VideoWatchScreen(playbackService = service, onCollapse = {}, onSelectVideo = {}, onOpenChannel = {}, onClose = {}) }
    }

    @Test fun musicPlayer() {
        theme(dark = true)
        val service = serviceShowing(musicState())
        snap { MusicPlayerScreen(playbackService = service, onCollapse = {}, onOpenPlaylist = { _, _ -> }, onOpenArtist = { _, _, _ -> }) }
    }

    // Large text (Settings > Display > Font size) on the watch page and the music player.
    @Test fun watchPageFont130() {
        theme(dark = true, fontScale = 1.3f)
        val service = serviceShowing(watchState())
        snap { VideoWatchScreen(playbackService = service, onCollapse = {}, onSelectVideo = {}, onOpenChannel = {}, onClose = {}) }
    }

    @Test fun watchPageFont200() {
        theme(dark = true, fontScale = 2.0f)
        val service = serviceShowing(watchState())
        snap { VideoWatchScreen(playbackService = service, onCollapse = {}, onSelectVideo = {}, onOpenChannel = {}, onClose = {}) }
    }

    @Test fun musicPlayerFont130() {
        theme(dark = true, fontScale = 1.3f)
        val service = serviceShowing(musicState())
        snap { MusicPlayerScreen(playbackService = service, onCollapse = {}, onOpenPlaylist = { _, _ -> }, onOpenArtist = { _, _, _ -> }) }
    }

    @Test fun musicPlayerFont200() {
        theme(dark = true, fontScale = 2.0f)
        val service = serviceShowing(musicState())
        snap { MusicPlayerScreen(playbackService = service, onCollapse = {}, onOpenPlaylist = { _, _ -> }, onOpenArtist = { _, _, _ -> }) }
    }

    // Tablets: two panes in landscape (video + Up next, art + Up next), the phone layout upright.
    @Test fun tabletWatchLandscape() {
        tablet(landscape = true)
        val service = serviceShowing(watchState())
        snap { VideoWatchScreen(playbackService = service, onCollapse = {}, onSelectVideo = {}, onOpenChannel = {}, onClose = {}) }
    }

    @Test fun tabletWatchCommentsLandscape() {
        tablet(landscape = true, dark = false)
        val service = serviceShowing(watchState())
        snap { VideoWatchScreen(playbackService = service, onCollapse = {}, onSelectVideo = {}, onOpenChannel = {}, onClose = {}, startWithComments = true) }
    }

    @Test fun tabletWatchPortrait() {
        tablet(landscape = false)
        val service = serviceShowing(watchState())
        snap { VideoWatchScreen(playbackService = service, onCollapse = {}, onSelectVideo = {}, onOpenChannel = {}, onClose = {}) }
    }

    @Test fun tabletMusicPlayerLandscape() {
        tablet(landscape = true)
        val service = serviceShowing(musicState().copy(queue = listOf(song, song.copy(id = "bbbbbbbbbb2", title = "Save Your Tears"), song.copy(id = "bbbbbbbbbb3", title = "In Your Eyes")), queueIndex = 0))
        snap { MusicPlayerScreen(playbackService = service, onCollapse = {}, onOpenPlaylist = { _, _ -> }, onOpenArtist = { _, _, _ -> }) }
    }

    @Test fun tabletMusicPlayerPortrait() {
        tablet(landscape = false)
        val service = serviceShowing(musicState())
        snap { MusicPlayerScreen(playbackService = service, onCollapse = {}, onOpenPlaylist = { _, _ -> }, onOpenArtist = { _, _, _ -> }) }
    }
}

/** A Pixel C (10.2", 1280 x 900 dp) in either orientation. */
internal fun tabletConfig(landscape: Boolean, dark: Boolean): DeviceConfig {
    val base = DeviceConfig.PIXEL_C.copy(softButtons = false, nightMode = if (dark) NightMode.NIGHT else NightMode.NOTNIGHT)
    return if (landscape) base.copy(
        screenWidth = maxOf(base.screenWidth, base.screenHeight),
        screenHeight = minOf(base.screenWidth, base.screenHeight),
        orientation = com.android.resources.ScreenOrientation.LANDSCAPE
    ) else base.copy(
        screenWidth = minOf(base.screenWidth, base.screenHeight),
        screenHeight = maxOf(base.screenWidth, base.screenHeight),
        orientation = com.android.resources.ScreenOrientation.PORTRAIT
    )
}
