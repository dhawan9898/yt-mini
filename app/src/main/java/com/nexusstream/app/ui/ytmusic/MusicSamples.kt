package com.nexusstream.app.ui.ytmusic

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.nexusstream.app.ui.theme.glassTile
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.data.YourMix
import com.nexusstream.app.data.YouTubeRepository
import com.nexusstream.app.media.MediaPlaybackService
import com.nexusstream.app.media.PlaybackState
import com.nexusstream.app.model.MediaContentType
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.model.PlaybackMode
import com.nexusstream.app.model.StreamRepeatMode
import com.nexusstream.app.ui.components.FeedState
import com.nexusstream.app.ui.components.OriginalColors
import com.nexusstream.app.ui.components.OriginalError
import com.nexusstream.app.ui.components.OriginalLoading
import com.nexusstream.app.ui.components.VideoSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** How long a sample plays before it loops, and where in the song it starts (a share of its length). */
private const val SAMPLE_MS = 30_000L
private const val SAMPLE_START_SHARE = 0.3f

/**
 * Where you are in Samples for this run of the app, so leaving the tab and coming back
 * continues with the same song.
 */
internal object SamplesSession {
    var items: List<MediaItemModel>? = null
    var page = 0
    /** The song being sampled, so leaving the tab only stops a sample and never someone else's playback. */
    var playingId: String? = null
    /** What was loaded before the first sample replaced it; given back, paused, on leaving the tab. */
    var previous: Previous? = null

    class Previous(
        val queue: List<MediaItemModel>,
        val index: Int,
        val positionMs: Long,
        val video: Boolean,
        val repeat: StreamRepeatMode
    )

    /** Call before a sample takes over the player. */
    fun keep(state: PlaybackState, positionMs: Long) {
        val current = state.currentItem
        when {
            current == null -> previous = null
            // Samples are marked as shorts: one of them playing means there is nothing new to keep.
            !current.isShort -> previous = Previous(
                state.queue, state.queueIndex, positionMs,
                state.playbackMode == PlaybackMode.VIDEO, state.repeatMode
            )
        }
    }
}

/**
 * Samples, as in YT Music: a vertical feed of 30-second music-video previews, picked from your own
 * taste (the same blend as Your Mix, or the trending songs when you have no history yet). Swipe up
 * for the next song, tap to pause, like it, or open the full song. Samples stay out of your history
 * and never play in the background.
 */
@Composable
fun MusicSamplesScreen(
    playbackService: MediaPlaybackService?,
    onPlayFull: (MediaItemModel, List<MediaItemModel>) -> Unit,
    topInset: Dp,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
    /** A page lies over the tab: the sample waits, and goes on when the page closes. */
    covered: Boolean = false
) {
    var feed by remember {
        mutableStateOf<FeedState<List<MediaItemModel>>>(SamplesSession.items?.let { FeedState.Data(it) } ?: FeedState.Loading)
    }
    var reloadKey by remember { mutableStateOf(0) }
    LaunchedEffect(reloadKey) {
        if (reloadKey == 0 && feed is FeedState.Data) return@LaunchedEffect
        feed = FeedState.Loading
        val mine = YourMix.build().getOrNull().orEmpty()
        val songs = mine.ifEmpty {
            YouTubeRepository.musicShelves("").getOrNull().orEmpty()
                .flatMap { it.items }
                .filter { it.contentType == MediaContentType.MUSIC_TRACK && !it.isCollection }
                .distinctBy { it.id }
        }
        if (songs.isEmpty()) {
            feed = FeedState.Error("Couldn't load Samples. Check your connection and try again.")
        } else {
            SamplesSession.items = songs
            SamplesSession.page = 0
            feed = FeedState.Data(songs)
        }
    }

    // Only a sample is ever paused here: the tab stays open under the player, and the full song (or
    // anything else) playing by then is not ours to stop.
    fun samplePlayer() = playbackService
        ?.takeIf { SamplesSession.playingId != null && it.playbackState.value.currentItem?.id == SamplesSession.playingId }
        ?.getPlayer()
    var resumeSample by remember { mutableStateOf(false) }
    LaunchedEffect(covered) {
        val player = samplePlayer()
        if (covered) {
            resumeSample = player?.playWhenReady == true
            player?.pause()
        } else if (resumeSample) {
            resumeSample = false
            player?.play()
        }
    }

    // Leaving the tab stops the sample; leaving the app pauses it (and it stays paused).
    DisposableEffect(playbackService) {
        onDispose {
            val service = playbackService ?: return@onDispose
            val id = SamplesSession.playingId
            if (id != null && service.playbackState.value.currentItem?.id == id) {
                val before = SamplesSession.previous
                if (before == null) {
                    service.closePlayback()
                } else {
                    service.playQueue(
                        before.queue, before.index, startInVideoMode = before.video,
                        resumeAtMs = before.positionMs, autoPlay = false
                    )
                    while (service.playbackState.value.repeatMode != before.repeat) service.toggleRepeatMode()
                }
            }
            SamplesSession.playingId = null
            SamplesSession.previous = null
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, playbackService) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) samplePlayer()?.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        when (val state = feed) {
            is FeedState.Loading -> OriginalLoading()
            is FeedState.Error -> OriginalError(state.message, onRetry = { reloadKey++ })
            is FeedState.Data -> SamplesPager(state.value, playbackService, onPlayFull, topInset, bottomInset)
        }
    }
}

@Composable
private fun SamplesPager(
    songs: List<MediaItemModel>,
    playbackService: MediaPlaybackService?,
    onPlayFull: (MediaItemModel, List<MediaItemModel>) -> Unit,
    topInset: Dp,
    bottomInset: Dp
) {
    val pagerState = rememberPagerState(initialPage = SamplesSession.page.coerceIn(0, songs.lastIndex), pageCount = { songs.size })
    val lifecycleOwner = LocalLifecycleOwner.current
    // Only the fields the pages show; the position ticks would otherwise recompose the pager.
    val playbackHolder = playbackService?.playbackState?.collectAsState()
    val playbackSnapshot by remember(playbackHolder) {
        androidx.compose.runtime.derivedStateOf {
            playbackHolder?.value?.let {
                it.copy(currentPositionMs = 0L, bufferedPositionMs = 0L, durationMs = if (it.durationMs > 0) 1L else 0L)
            }
        }
    }

    // The song that settled on screen plays from the middle of the song, 30 seconds, on a loop.
    LaunchedEffect(pagerState.settledPage, playbackService) {
        val service = playbackService ?: return@LaunchedEffect
        val song = songs.getOrNull(pagerState.settledPage) ?: return@LaunchedEffect
        SamplesSession.page = pagerState.settledPage
        SamplesSession.keep(service.playbackState.value, service.position.value.positionMs)
        SamplesSession.playingId = song.id
        // Marked as a short so it never lands in the history or enters picture-in-picture.
        // Loaded paused if the app was left in the meantime: Samples never play in the background.
        service.playQueue(
            listOf(song.copy(isShort = true)), 0, startInVideoMode = true,
            autoPlay = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
        service.setLoopOne(false)
        service.setAutoplayQueue(emptyList())
        val ready = service.playbackState.first { it.currentItem?.id == song.id && !it.isResolving && it.durationMs > 0 }
        val length = ready.durationMs
        val start = (length * SAMPLE_START_SHARE).toLong().coerceAtMost((length - SAMPLE_MS - 2_000L).coerceAtLeast(0L))
        service.getPlayer().seekTo(start)
        while (true) {
            delay(500)
            // Something else plays now (the full song, a voice request): not ours to loop.
            if (SamplesSession.playingId != song.id || service.playbackState.value.currentItem?.id != song.id) break
            val position = service.getPlayer().currentPosition
            if (position >= start + SAMPLE_MS && service.getPlayer().isPlaying) service.getPlayer().seekTo(start)
        }
    }

    VerticalPager(state = pagerState, beyondViewportPageCount = 1, modifier = Modifier.fillMaxSize()) { page ->
        // The list can shrink (a refresh) while the pager still lays out an old page.
        val song = songs.getOrNull(page) ?: return@VerticalPager
        val active = page == pagerState.settledPage
        val playback = playbackSnapshot
        val current = playback?.currentItem?.id == song.id
        SamplePage(
            song = song,
            active = active,
            playing = active && current && playback?.isPlaying == true && playback.isBuffering.not() && !playback.isResolving,
            loading = active && (!current || playback?.isResolving == true || playback?.isBuffering == true),
            error = if (active && current && playback?.hasError == true) playback.errorMessage ?: "Couldn't play this sample" else null,
            playbackService = playbackService,
            onRetry = { playbackService?.retryPlayback() },
            onPlayFull = {
                // The full song takes over: the sample loop stops and leaving the tab leaves it playing.
                SamplesSession.playingId = null
                SamplesSession.previous = null
                onPlayFull(song, songs.drop(page))
            },
            topInset = topInset,
            bottomInset = bottomInset
        )
    }
}

@Composable
private fun SamplePage(
    song: MediaItemModel,
    active: Boolean,
    playing: Boolean,
    loading: Boolean,
    error: String?,
    playbackService: MediaPlaybackService?,
    onRetry: () -> Unit,
    onPlayFull: () -> Unit,
    topInset: Dp,
    bottomInset: Dp
) {
    val liked by LibraryRepository.liked.collectAsState()
    val isLiked = liked.any { it.id == song.id }
    var started by remember(song.id) { mutableStateOf(false) }
    LaunchedEffect(playing) { if (playing) started = true }
    LaunchedEffect(active) { if (!active) started = false }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (active) playbackService?.togglePlayPause()
            }
    ) {
        AsyncImage(
            model = song.artworkUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = if (started) 0.35f else 1f,
            modifier = Modifier.fillMaxSize()
        )
        if (active && playbackService != null && started) {
            VideoSurface(
                player = playbackService.getPlayer(),
                fill = false,
                modifier = Modifier.fillMaxSize().padding(top = topInset, bottom = bottomInset)
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(280.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
        )
        if (error != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(16.dp)
            ) {
                Text(error, color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                Text(
                    "Retry", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White)
                        .clickable(onClick = onRetry).padding(horizontal = 18.dp, vertical = 8.dp)
                )
            }
        } else if (active && loading) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.align(Alignment.Center).size(36.dp))
        }

        Row(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 16.dp, end = 12.dp, bottom = bottomInset + 20.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(song.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = com.nexusstream.app.ui.theme.DisplayFamily, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(song.artistOrChannel, color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.White)
                        .clickable(onClick = onPlayFull)
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Play full song", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Box(
                modifier = Modifier
                    .padding(start = 12.dp)
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .clickable { LibraryRepository.toggleLike(song) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (isLiked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                    contentDescription = if (isLiked) "Unlike" else "Like",
                    tint = if (isLiked) OriginalColors.Accent else Color.White
                )
            }
        }
    }
}

/**
 * Your Mix, at the top of Home: one tap builds a queue from songs you like and play (see
 * [YourMix]) and starts it. It says so when there is nothing to learn from yet.
 */
@Composable
fun YourMixCard(onPlay: (MediaItemModel, List<MediaItemModel>) -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var building by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(12.dp))
            .glassTile(RoundedCornerShape(12.dp))
            .clickable(enabled = !building) {
                building = true
                scope.launch {
                    try {
                        YourMix.build().fold(
                            onSuccess = { mix -> mix.firstOrNull()?.let { onPlay(it, mix) } },
                            onFailure = { android.widget.Toast.makeText(context, it.message ?: "Couldn't build your mix.", android.widget.Toast.LENGTH_LONG).show() }
                        )
                    } finally {
                        // Also when the screen is left mid-build, so the tile never stays disabled.
                        building = false
                    }
                }
            }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFFF5F6D), Color(0xFF7B5CFF)))),
            contentAlignment = Alignment.Center
        ) {
            if (building) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            else Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("Your Mix", color = OriginalColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("Made from songs you like and play", color = OriginalColors.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
