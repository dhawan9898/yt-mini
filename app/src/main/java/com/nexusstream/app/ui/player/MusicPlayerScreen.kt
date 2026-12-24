package com.nexusstream.app.ui.player

import kotlinx.coroutines.ensureActive
import com.nexusstream.app.ui.theme.GlassTextButton as TextButton
import com.nexusstream.app.ui.theme.GlassIconButton as IconButton
import com.nexusstream.app.ui.theme.bouncyClickable
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.Share
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import com.nexusstream.app.ui.components.LiquidSeekBar
import com.nexusstream.app.ui.components.rememberSmoothPosition
import com.nexusstream.app.ui.theme.frostedGlass
import com.nexusstream.app.ui.theme.GlassMotion
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import com.nexusstream.app.model.MediaItemModel
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.nexusstream.app.cast.CastEffect
import com.nexusstream.app.cast.CastButton
import com.nexusstream.app.ui.components.toFeedState
import com.nexusstream.app.ui.components.FeedState
import com.nexusstream.app.data.YouTubeRepository
import com.nexusstream.app.data.YTMusicApi
import com.nexusstream.app.data.LyricsRepository
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import kotlin.math.roundToInt
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.media.MediaPlaybackService
import com.nexusstream.app.media.PlaybackState
import com.nexusstream.app.model.PlaybackMode
import com.nexusstream.app.model.StreamRepeatMode
import com.nexusstream.app.ui.theme.DarkPalette
import com.nexusstream.app.ui.theme.SystemBarIcons
import com.nexusstream.app.ui.components.PlayerOptionsSheet
import com.nexusstream.app.ui.ytmusic.SongMenuSheet

private enum class PlayerPanel { NONE, UP_NEXT, LYRICS, RELATED }

/**
 * Now-playing screen laid out like the YouTube Music app: Song / Video toggle on top,
 * square album art, title + artist, seek bar, transport controls and an
 * UP NEXT / LYRICS / RELATED tab row at the bottom.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@UnstableApi
@Composable
fun MusicPlayerScreen(
    playbackService: MediaPlaybackService,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenPlaylist: (url: String, title: String) -> Unit = { _, _ -> },
    onOpenArtist: (url: String, name: String, avatarUrl: String) -> Unit = { _, _, _ -> }
) {
    val state by playbackService.playbackState.collectAsState()
    val item = state.currentItem ?: return
    var panel by remember { mutableStateOf(PlayerPanel.NONE) }
    // Tablets in landscape (and unfolded foldables held sideways) get a two-pane player.
    val windowConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val twoPane = com.nexusstream.app.ui.components.isTwoPane(windowConfig.screenWidthDp, windowConfig.screenHeightDp, windowConfig.smallestScreenWidthDp)
    // A phone held sideways is too low for art, controls and tabs stacked: art goes beside them.
    val shortWide = !twoPane && com.nexusstream.app.ui.components.isShortWide(windowConfig.screenWidthDp, windowConfig.screenHeightDp)
    var showOptions by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    // Lyrics and Related are looked up the first time their tab is opened for a song.
    var lyrics by remember(item.id) { mutableStateOf<FeedState<LyricsRepository.Lyrics>?>(null) }
    var related by remember(item.id) { mutableStateOf<FeedState<List<YTMusicApi.Section>>?>(null) }
    // A failed lookup is tried again from its Retry button, or by opening the tab again.
    var retry by remember(item.id) { mutableIntStateOf(0) }
    LaunchedEffect(panel, item.id, retry) {
        if (panel == PlayerPanel.LYRICS && (lyrics == null || lyrics is FeedState.Loading || lyrics is FeedState.Error)) {
            lyrics = FeedState.Loading
            val found = LyricsRepository.fetch(item.title, item.artistOrChannel, item.durationMs, item.id).toFeedState()
            // Left before it arrived: still "Loading", so opening the tab again looks it up again.
            ensureActive()
            lyrics = found
        }
        if (panel == PlayerPanel.RELATED && (related == null || related is FeedState.Loading || related is FeedState.Error)) {
            related = FeedState.Loading
            val found = YouTubeRepository.musicRelated(item).toFeedState()
            ensureActive()
            related = found
        }
    }
    val savedItems by LibraryRepository.liked.collectAsState()
    val isLiked = savedItems.any { it.id == item.id }

    BackHandler(onBack = onCollapse)
    // An open Up next / Lyrics / Related panel closes first, like YT Music.
    BackHandler(enabled = panel != PlayerPanel.NONE) { panel = PlayerPanel.NONE }
    CastEffect(item = item, playbackService = playbackService, audioOnly = true)
    // The now-playing screen is always dark: keep light status / navigation icons.
    SystemBarIcons(lightIcons = true)

    var dragY by remember { mutableFloatStateOf(0f) }
    val animatedDragY by animateFloatAsState(
        targetValue = dragY,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "PlayerDrag"
    )
    var isDragging by remember { mutableStateOf(false) }

    val artScale by animateFloatAsState(
        targetValue = if (state.isPlaying) 1f else 0.86f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 260f),
        label = "ArtScale"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                // Follows the finger down, shrinking a little like an iOS card being dismissed.
                val d = if (isDragging) dragY else animatedDragY
                val progress = (d / size.height).coerceIn(0f, 1f)
                translationY = d
                val scale = 1f - 0.1f * progress
                scaleX = scale
                scaleY = scale
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
            }
            .pointerInput(panel, twoPane) {
                // Not on the two-pane tablet layout, where the panel's lists scroll vertically.
                if (panel == PlayerPanel.NONE && !twoPane) {
                    detectVerticalDragGestures(
                        onDragStart = { isDragging = true },
                        onDragEnd = {
                            isDragging = false
                            if (dragY > size.height * 0.15f) onCollapse()
                            // Either way the page returns under the finger: closing folds it away from there.
                            dragY = 0f
                        },
                        onDragCancel = {
                            isDragging = false
                            dragY = 0f
                        },
                        onVerticalDrag = { change, amount ->
                            change.consume()
                            dragY = (dragY + amount).coerceAtLeast(0f)
                        }
                    )
                }
            }
            .clip(RoundedCornerShape(topStart = cornerFor(isDragging, dragY), topEnd = cornerFor(isDragging, dragY)))
    ) {
    NowPlayingBackdrop(item)
    // Every part of the screen, so a tablet can arrange them in two panes.
    val panelContent: @Composable (PlayerPanel) -> Unit = { shownPanel ->
                when (shownPanel) {
                    PlayerPanel.UP_NEXT -> UpNextPanel(
                        queue = state.queue,
                        currentIndex = state.queueIndex,
                        autoplay = state.autoplayNext,
                        onSelect = { index -> playbackService.skipToQueueIndex(index) },
                        onMove = { from, to -> playbackService.moveQueueItem(from, to) },
                        onRemove = { index -> playbackService.removeQueueItem(index) },
                        onAutoplayChange = { playbackService.setAutoplayNext(it) },
                        onStartRadio = { playbackService.startRadio() }
                    )
                    PlayerPanel.LYRICS -> when (val l = lyrics) {
                        null, is FeedState.Loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(32.dp))
                        }
                        is FeedState.Error -> LyricsPanel(
                            lyrics = LyricsRepository.Lyrics(emptyList()),
                            message = "Couldn't load lyrics. ${l.message}",
                            position = playbackService.position,
                            onSeek = {},
                            onRetry = { retry++ }
                        )
                        is FeedState.Data -> LyricsPanel(
                            lyrics = l.value,
                            message = "Lyrics aren't available for this song",
                            position = playbackService.position,
                            onSeek = { playbackService.seekTo(it) },
                            isPlaying = state.isPlaying && !state.isBuffering
                        )
                    }
                    PlayerPanel.RELATED -> when (val r = related) {
                        null, is FeedState.Loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(32.dp))
                        }
                        is FeedState.Error -> Column(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("Couldn't load related music. ${r.message}", color = DarkPalette.textSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
                            TextButton(onClick = { retry++ }) { Text("Retry", color = Color.White, fontWeight = FontWeight.SemiBold) }
                        }
                        is FeedState.Data -> RelatedPanel(
                            sections = r.value,
                            onPlay = { tracks, index ->
                                playbackService.playQueue(
                                    tracks, index,
                                    startInVideoMode = state.playbackMode == PlaybackMode.VIDEO
                                )
                            },
                            onOpenPlaylist = onOpenPlaylist,
                            onOpenArtist = onOpenArtist
                        )
                    }
                    PlayerPanel.NONE -> Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        if (state.playbackMode == PlaybackMode.VIDEO) {
                            // The shared surface, so the picture hands over cleanly to the floating
                            // window and the watch page instead of staying stuck in this view.
                            com.nexusstream.app.ui.components.VideoSurface(
                                player = playbackService.getPlayer(),
                                fill = false,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(28.dp))
                                    .background(Color.Black)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .then(
                                        if (shortWide) Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true)
                                        else Modifier.fillMaxWidth().aspectRatio(1f)
                                    )
                                    .graphicsLayer { scaleX = artScale; scaleY = artScale }
                                    .shadow(28.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black, spotColor = Color.Black)
                                    .clip(RoundedCornerShape(28.dp))
                                    .background(item.dominantColor)
                            ) {
                                if (item.artworkUrl.isNotEmpty()) {
                                    // The list's small cover shows at once; the sharp one replaces it.
                                    val coverContext = androidx.compose.ui.platform.LocalContext.current
                                    AsyncImage(
                                        model = remember(item.artworkUrl) {
                                            coil.request.ImageRequest.Builder(coverContext)
                                                .data(com.nexusstream.app.data.FeedParsing.largeArtwork(item.artworkUrl))
                                                .placeholderMemoryCacheKey(item.artworkUrl)
                                                .crossfade(true)
                                                .build()
                                        },
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }
    }
    val topBar: @Composable () -> Unit = {
        // Top bar: minimize, Song | Video toggle, cast + more
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onCollapse) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Minimize", tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                SongVideoToggle(
                    isVideo = state.playbackMode == PlaybackMode.VIDEO,
                    onSelect = { playbackService.togglePlaybackMode(if (it) PlaybackMode.VIDEO else PlaybackMode.AUDIO_ONLY) }
                )
            }
            CastButton()
            IconButton(onClick = { showMenu = true }) {
                Icon(Icons.Rounded.MoreVert, "More options", tint = Color.White)
            }
        }

    }
    val controls: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
        // Title / artist / like
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = com.nexusstream.app.ui.theme.DisplayFamily,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.artistOrChannel,
                    fontSize = 14.sp,
                    color = DarkPalette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // YT Music's action pills, on frosted glass: like / dislike, share.
        val dislikedIds by LibraryRepository.disliked.collectAsState()
        val isDisliked = item.id in dislikedIds
        val shareContext = androidx.compose.ui.platform.LocalContext.current
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .height(36.dp)
                    .frostedGlass(CircleShape),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassPillButton(
                    icon = if (isLiked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                    label = if (isLiked) "Liked" else "Like",
                    onClick = { LibraryRepository.toggleLike(item) }
                )
                Box(Modifier.width(1.dp).height(18.dp).background(Color.White.copy(alpha = 0.25f)))
                GlassPillButton(
                    icon = if (isDisliked) Icons.Rounded.ThumbDown else Icons.Outlined.ThumbDown,
                    label = null,
                    state = if (isDisliked) "On" else "Off",
                    onClick = { LibraryRepository.toggleDislike(item) }
                )
            }
            Row(
                modifier = Modifier
                    .height(36.dp)
                    .frostedGlass(CircleShape),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassPillButton(
                    icon = Icons.Rounded.Share,
                    label = "Share",
                    onClick = {
                        val link = item.sourceUrl.ifBlank { "https://music.youtube.com/watch?v=${item.id}" }
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, link)
                        }
                        runCatching { shareContext.startActivity(android.content.Intent.createChooser(send, null)) }
                    }
                )
            }
        }

        if (state.hasError && !state.isResolving) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = state.errorMessage ?: "This song couldn't be played.",
                    fontSize = 12.sp,
                    color = com.nexusstream.app.ui.components.OriginalColors.Danger,
                    maxLines = 2,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { playbackService.retryPlayback() }) {
                    Text("Retry", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        LiveSeekBar(playbackService, state, Modifier.padding(horizontal = 12.dp))

        // Transport controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { playbackService.toggleShuffle() },
                modifier = Modifier.semantics { stateDescription = if (state.shuffleEnabled) "On" else "Off" }
            ) {
                Icon(
                    Icons.Rounded.Shuffle, "Shuffle",
                    tint = if (state.shuffleEnabled) Color.White else DarkPalette.textSecondary
                )
            }
            IconButton(onClick = { playbackService.skipToPrevious() }, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(38.dp))
            }
            Box(modifier = Modifier.size(68.dp), contentAlignment = Alignment.Center) {
                PlayPauseMorphButton(
                    isPlaying = state.isPlaying,
                    onClick = { playbackService.togglePlayPause() },
                    size = 68.dp,
                    tint = Color.Black,
                    glowColor = Color.Transparent,
                    flatBackground = Color.White
                )
                if (state.isResolving || state.isBuffering) {
                    CircularProgressIndicator(
                        color = Color.Black,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }
            IconButton(onClick = { playbackService.skipToNext() }, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(38.dp))
            }
            IconButton(
                onClick = { playbackService.toggleRepeatMode() },
                modifier = Modifier.semantics {
                    stateDescription = when (state.repeatMode) {
                        StreamRepeatMode.OFF -> "Off"
                        StreamRepeatMode.ONE -> "Repeat one"
                        else -> "Repeat all"
                    }
                }
            ) {
                Icon(
                    imageVector = if (state.repeatMode == StreamRepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = "Repeat",
                    tint = if (state.repeatMode == StreamRepeatMode.OFF) DarkPalette.textSecondary else Color.White
                )
            }
        }

        }
    }
    // On a tablet the panel is always open beside the art, Up next unless another tab is chosen.
    val activeTab = if (twoPane && panel == PlayerPanel.NONE) PlayerPanel.UP_NEXT else panel
    val selectTab: (PlayerPanel) -> Unit = { tab ->
        panel = if (twoPane) tab else if (panel == tab) PlayerPanel.NONE else tab
    }
    val tabs: @Composable () -> Unit = {
        // Bottom tabs: UP NEXT | LYRICS | RELATED (tap active tab to return to the art), on a glass bar.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp)
                .frostedGlass(RoundedCornerShape(percent = 50), strength = 0.8f),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            PanelTab("UP NEXT", activeTab == PlayerPanel.UP_NEXT) { selectTab(PlayerPanel.UP_NEXT) }
            PanelTab("LYRICS", activeTab == PlayerPanel.LYRICS) { selectTab(PlayerPanel.LYRICS) }
            PanelTab("RELATED", activeTab == PlayerPanel.RELATED) { selectTab(PlayerPanel.RELATED) }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            // A tablet held upright keeps the phone layout, but not stretched across the screen.
            .then(if (twoPane || shortWide) Modifier else Modifier.wrapContentWidth().widthIn(max = 640.dp))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        topBar()
        if (shortWide) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Box(
                    modifier = Modifier.weight(0.8f).fillMaxHeight().padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) { panelContent(PlayerPanel.NONE) }
                Column(modifier = Modifier.weight(1.2f).fillMaxHeight()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        if (panel == PlayerPanel.NONE) {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { controls() }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                                    .frostedGlass(RoundedCornerShape(24.dp), strength = 0.9f)
                            ) { panelContent(panel) }
                        }
                    }
                    tabs()
                }
            }
        } else if (!twoPane) {
        // Main area: art / video, or the Up next / Lyrics panel
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            // Art <-> Up next / Lyrics / Related: the panel rises on frosted glass, the art settles back.
            androidx.compose.animation.AnimatedContent(
                targetState = panel,
                transitionSpec = {
                    (androidx.compose.animation.fadeIn(tween(220)) +
                        androidx.compose.animation.slideInVertically(spring(dampingRatio = 0.86f, stiffness = 380f)) { it / 6 }) togetherWith
                        androidx.compose.animation.fadeOut(tween(160))
                },
                label = "PlayerPanel"
            ) { shownPanel ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (shownPanel != PlayerPanel.NONE) Modifier
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .frostedGlass(RoundedCornerShape(24.dp), strength = 0.9f)
                        else Modifier
                    )
            ) {
                panelContent(shownPanel)
            }
            }
        }

            controls()
            tabs()
        } else {
            // Tablet in landscape: art and controls on the left, Up next / Lyrics / Related on the right.
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight().padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                        panelContent(PlayerPanel.NONE)
                    }
                    controls()
                }
                Column(modifier = Modifier.weight(1f).fillMaxHeight().padding(end = 12.dp, bottom = 12.dp)) {
                    tabs()
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .frostedGlass(RoundedCornerShape(24.dp), strength = 0.9f)
                            .clip(RoundedCornerShape(24.dp))
                    ) {
                        androidx.compose.animation.AnimatedContent(
                            targetState = activeTab,
                            transitionSpec = { androidx.compose.animation.fadeIn(tween(200)) togetherWith androidx.compose.animation.fadeOut(tween(150)) },
                            label = "TabletPlayerPanel"
                        ) { shown -> Box(Modifier.fillMaxSize()) { panelContent(shown) } }
                    }
                }
            }
        }
    }

    }
    if (showMenu) {
        SongMenuSheet(item = item, onDismiss = { showMenu = false }, onQuality = { showOptions = true })
    }
    if (showOptions) {
        PlayerOptionsSheet(
            item = item,
            state = state,
            service = playbackService,
            showVideoQuality = state.playbackMode == PlaybackMode.VIDEO,
            onDismiss = { showOptions = false },
            showDownload = false
        )
    }
}

@Composable
private fun SongVideoToggle(isVideo: Boolean, onSelect: (isVideo: Boolean) -> Unit) {
    // Grows with the font size so "Song" / "Video" stay inside their halves at large font sizes.
    val grow = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 2f)
    BoxWithConstraints(
        modifier = Modifier
            .width(160.dp * grow)
            .height(34.dp * grow)
            .frostedGlass(CircleShape)
            .padding(3.dp)
    ) {
        val half = maxWidth / 2
        val knobX by animateDpAsState(
            targetValue = if (isVideo) half else 0.dp,
            animationSpec = GlassMotion.bouncy(),
            label = "SongVideoKnob"
        )
        Box(
            modifier = Modifier
                .width(half)
                .fillMaxHeight()
                .offset(x = knobX)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.9f))
        )
        Row(modifier = Modifier.fillMaxSize()) {
            listOf("Song" to false, "Video" to true).forEach { (label, video) ->
                val selected = isVideo == video
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .selectable(
                            selected = selected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = androidx.compose.ui.semantics.Role.Tab
                        ) { onSelect(video) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        color = if (selected) Color.Black else Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    bufferedMs: Long = 0L
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val smooth = rememberSmoothPosition(positionMs, isPlaying, stepMs = 0L)
    var scrub by remember { mutableStateOf<Float?>(null) }
    val shownMs = scrub?.let { (it * safeDuration).toLong() } ?: positionMs

    Column(modifier = modifier) {
        LiquidSeekBar(
            position = { smooth.value.toFloat() / safeDuration },
            buffered = { bufferedMs.toFloat() / safeDuration },
            isPlaying = isPlaying,
            onSeek = { onSeek((it * safeDuration).toLong()) },
            onScrub = { scrub = it },
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(formatTime(shownMs), fontSize = 12.sp, color = if (scrub != null) Color.White else DarkPalette.textSecondary)
            Text(formatTime(durationMs), fontSize = 12.sp, color = DarkPalette.textSecondary)
        }
    }
}

@Composable
private fun PanelTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = androidx.compose.ui.semantics.Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Large system fonts grow the tabs up to 1.5x; past that "RELATED" broke over two lines.
        val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        Text(
            text = label,
            fontSize = (13f * minOf(fontScale, 1.5f) / fontScale).sp,
            maxLines = 1,
            softWrap = false,
            fontWeight = FontWeight.Medium,
            color = if (selected) Color.White else DarkPalette.textSecondary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(2.dp)
                .background(if (selected) Color.White else Color.Transparent)
        )
    }
}

/**
 * The seek bar with the live position. Its own composable, so the position ticks recompose just
 * the bar and its time labels, not the whole now-playing screen.
 */
@Composable
private fun LiveSeekBar(playbackService: MediaPlaybackService, state: PlaybackState, modifier: Modifier = Modifier) {
    val position by playbackService.position.collectAsState()
    SeekBar(
        positionMs = position.positionMs,
        durationMs = state.durationMs,
        onSeek = { playbackService.seekTo(it) },
        isPlaying = state.isPlaying && !state.isBuffering,
        bufferedMs = position.bufferedMs,
        modifier = modifier
    )
}

@Composable
private fun LyricsPanel(
    lyrics: LyricsRepository.Lyrics,
    message: String,
    position: kotlinx.coroutines.flow.StateFlow<com.nexusstream.app.media.PlaybackPosition>,
    onSeek: (Long) -> Unit,
    isPlaying: Boolean = false,
    /** Set when the lookup failed: offers to try again. */
    onRetry: (() -> Unit)? = null
) {
    val currentPositionMs = position.collectAsState().value.positionMs
    // Glides between the player's position updates so word-by-word lyrics fill smoothly.
    val smooth = rememberSmoothPosition(currentPositionMs, isPlaying, stepMs = 40L)
    when {
        lyrics.lines.isNotEmpty() -> LyricsView(
            lyrics = lyrics.lines,
            currentPositionMs = { smooth.value },
            onSeekToTimestamp = onSeek
        )
        lyrics.plain.isNotBlank() -> Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            // Unsynced lyrics, shown as YouTube Music shows them: plain text with the source below.
            Text(
                text = lyrics.plain,
                fontSize = 18.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White
            )
            if (lyrics.source.isNotBlank()) {
                Spacer(modifier = Modifier.height(20.dp))
                Text(lyrics.source, fontSize = 12.sp, color = DarkPalette.textSecondary)
            }
        }
        else -> Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = message,
                fontSize = 14.sp,
                color = DarkPalette.textSecondary,
                textAlign = TextAlign.Center
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry) { Text("Retry", color = Color.White, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

/** Rounds the top of the now-playing sheet while it is pulled down, like an iOS card. */
private fun cornerFor(dragging: Boolean, dragY: Float): androidx.compose.ui.unit.Dp =
    if (dragging && dragY > 0f) 28.dp else 0.dp

/**
 * The now-playing background: the artwork, heavily blurred and darkened so the controls read on
 * top (Android 12+), crossfading between songs. Older versions get a gradient from the artwork's
 * colour instead.
 */
@Composable
private fun NowPlayingBackdrop(item: MediaItemModel) {
    androidx.compose.animation.Crossfade(
        targetState = item,
        animationSpec = androidx.compose.animation.core.tween(700),
        label = "NowPlayingBackdrop"
    ) { shown ->
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(shown.dominantColor.copy(alpha = 0.55f), Color.Black, Color.Black)))
            )
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && shown.artworkUrl.isNotEmpty()) {
                AsyncImage(
                    model = shown.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { scaleX = 1.4f; scaleY = 1.4f; alpha = 0.8f }
                        .blur(80.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Rectangle)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.30f), Color.Black.copy(alpha = 0.45f), Color.Black.copy(alpha = 0.80f))
                            )
                        )
                )
            }
        }
    }
}

/** One segment of a frosted action pill: an icon, optionally with a label. */
@Composable
private fun GlassPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String?,
    onClick: () -> Unit,
    /** For an on / off button: what a screen reader says about it now. */
    state: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .then(if (state != null) Modifier.semantics { stateDescription = state } else Modifier)
            .bouncyClickable(pressedScale = 0.9f, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label ?: "Dislike", tint = Color.White, modifier = Modifier.size(18.dp))
        if (label != null) {
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White)
        }
    }
}
