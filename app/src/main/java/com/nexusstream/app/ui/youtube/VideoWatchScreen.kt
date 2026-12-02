package com.nexusstream.app.ui.youtube

import com.nexusstream.app.ui.components.FloatingSheetInsets
import com.nexusstream.app.ui.components.floatingSheet
import com.nexusstream.app.ui.components.FloatingSheetShape
import com.nexusstream.app.ui.theme.glassTile
import com.nexusstream.app.ui.theme.GlassIconButton as IconButton
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import com.nexusstream.app.data.WatchExtras
import com.nexusstream.app.data.SubtitleOption
import com.nexusstream.app.LaunchRequests
import com.nexusstream.app.VideoLaunch
import com.nexusstream.app.ui.components.FrameGrabber
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.draw.drawBehind
import com.nexusstream.app.ui.theme.ThemeState
import androidx.compose.foundation.lazy.itemsIndexed
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Comment
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.nexusstream.app.data.DislikeApi
import com.nexusstream.app.data.AppSettings
import com.nexusstream.app.cast.CastEffect
import com.nexusstream.app.cast.CastButton
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.filled.ThumbDown
import com.nexusstream.app.ui.components.OriginalFilterChips
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.lazy.LazyListScope
import android.content.res.Configuration
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableFloatStateOf
import android.view.WindowManager
import android.media.AudioManager
import kotlinx.coroutines.launch
import com.nexusstream.app.ui.components.OnReachEnd
import com.nexusstream.app.model.PlaybackMode
import com.nexusstream.app.data.Paged
import com.nexusstream.app.PipController
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.foundation.lazy.rememberLazyListState
import com.nexusstream.app.data.VideoDetails
import com.nexusstream.app.data.CommentsPage
import com.nexusstream.app.data.CommentsApi
import com.nexusstream.app.data.GoogleAccount
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.SolidColor
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.widget.Toast
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Bookmark
import kotlin.math.abs
import com.nexusstream.app.ui.components.PlayerOptionsSheet
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material.icons.rounded.Settings
import androidx.activity.compose.BackHandler
import android.view.MotionEvent
import android.view.GestureDetector
import android.content.pm.ActivityInfo
import android.content.ContextWrapper
import android.content.Context
import android.app.Activity
import com.nexusstream.app.ui.components.toFeedState
import com.nexusstream.app.ui.components.OriginalLoading
import com.nexusstream.app.ui.components.OriginalError
import com.nexusstream.app.ui.components.OriginalEmptyState
import com.nexusstream.app.ui.components.FeedState
import com.nexusstream.app.data.watchUrl
import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.data.DownloadState
import com.nexusstream.app.data.DownloadRepository
import com.nexusstream.app.data.CommentModel
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.rounded.Bookmark
import android.content.Intent
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.nexusstream.app.data.YouTubeRepository
import com.nexusstream.app.media.MediaPlaybackService
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.components.OriginalColors
import com.nexusstream.app.ui.theme.SystemBarIcons

/**
 * YouTube Mode Video Watch Page:
 * - Widescreen 16:9 Media3 PlayerView container.
 * - Interactive action bar (Like, Share, Download offline, Save).
 * - Channel subscribe card.
 * - Comments section drawer.
 * - Recommended Up Next video feed.
 */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoWatchScreen(
    playbackService: MediaPlaybackService,
    onCollapse: () -> Unit,
    onSelectVideo: (MediaItemModel) -> Unit,
    onOpenChannel: (MediaItemModel) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playbackState by playbackService.playbackState.collectAsState()
    val mediaItem = playbackState.currentItem ?: return

    var details by remember(mediaItem.id) { mutableStateOf<VideoDetails?>(null) }
    var detailsDone by remember(mediaItem.id) { mutableStateOf(false) }
    LaunchedEffect(mediaItem.id) {
        details = YouTubeRepository.details(mediaItem.watchUrl).getOrNull()
        detailsDone = true
    }
    // YouTube's own "Up next" for this video (null while it loads, empty if it failed).
    var youtubeNext by remember(mediaItem.id) { mutableStateOf<List<MediaItemModel>?>(null) }
    LaunchedEffect(mediaItem.id) {
        youtubeNext = YouTubeRepository.watchNext(mediaItem.id).getOrDefault(emptyList())
    }
    // YouTube's list first, the extractor's extra matches after it. Nothing is shown until YouTube's
    // list answers, so the top of the list never jumps; the last home feed is only a last resort
    // when both sources failed.
    val realRelated = remember(mediaItem.id, details, youtubeNext, detailsDone) {
        val own = youtubeNext
        when {
            own == null && !detailsDone -> emptyList()
            own == null -> details?.related.orEmpty()
            else -> own + details?.related.orEmpty()
        }.distinctBy { it.id }.filter { it.id != mediaItem.id }
    }
    val relatedLoading = realRelated.isEmpty() && (youtubeNext == null || !detailsDone)
    val recommendedVideos = remember(realRelated, relatedLoading) {
        if (realRelated.isEmpty() && !relatedLoading) YouTubeRepository.lastVideoFeed.filter { it.id != mediaItem.id }
        else realRelated
    }
    // Related videos are what autoplay continues with when this video ends.
    LaunchedEffect(mediaItem.id, realRelated) {
        playbackService.setAutoplayQueue(realRelated)
    }

    val context = LocalContext.current
    val linkedTv by com.nexusstream.app.data.TvLink.linked.collectAsState()
    val tvScope = rememberCoroutineScope()
    val savedItems by LibraryRepository.saved.collectAsState()
    val offlineItems by LibraryRepository.downloads.collectAsState()
    val downloadStates by DownloadRepository.states.collectAsState()
    val isSaved = savedItems.any { it.id == mediaItem.id }
    val isDownloaded = offlineItems.any { it.id == mediaItem.id }
    val downloadState = downloadStates[mediaItem.id]

    var comments by remember(mediaItem.id) { mutableStateOf<FeedState<CommentsPage>>(FeedState.Loading) }
    var commentsReload by remember { mutableStateOf(0) }
    var commentSort by remember(mediaItem.id) { mutableStateOf(CommentsApi.Sort.TOP) }
    LaunchedEffect(mediaItem.id, commentsReload, commentSort) {
        comments = FeedState.Loading
        comments = YouTubeRepository.comments(mediaItem.watchUrl, commentSort).toFeedState()
    }
    var showComments by remember(mediaItem.id) { mutableStateOf(false) }

    val subscriptions by LibraryRepository.subscriptions.collectAsState()
    val isSubscribed = subscriptions.any { it.name == mediaItem.artistOrChannel }
    val dislikedIds by LibraryRepository.disliked.collectAsState()
    val isDisliked = mediaItem.id in dislikedIds
    val showDislikeCounts by AppSettings.showDislikeCounts.collectAsState()
    var dislikeCount by remember(mediaItem.id, showDislikeCounts) { mutableStateOf<Long?>(null) }
    LaunchedEffect(mediaItem.id, showDislikeCounts) {
        // Only asks the Return YouTube Dislike service when the setting is on.
        dislikeCount = if (showDislikeCounts) DislikeApi.fetch(mediaItem.id).getOrNull() else null
    }
    val likedItems by LibraryRepository.liked.collectAsState()
    val isLiked = likedItems.any { it.id == mediaItem.id }
    var showSaveSheet by remember { mutableStateOf(false) }
    var showClipMaker by remember { mutableStateOf(false) }
    // A new video (autoplay, Up next) starts with its description folded, like YouTube.
    var isDescriptionExpanded by remember(mediaItem.id) { mutableStateOf(false) }

    var isFullscreen by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    var showDownloadSheet by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    var showTranscript by remember { mutableStateOf(false) }
    var heatmap by remember(mediaItem.id) { mutableStateOf<List<WatchExtras.HeatPoint>>(emptyList()) }
    var chatStart by remember(mediaItem.id) { mutableStateOf<com.nexusstream.app.data.LiveChat.Start?>(null) }
    var showChat by remember { mutableStateOf(false) }
    LaunchedEffect(mediaItem.id) {
        val next = withContext(Dispatchers.IO) { WatchExtras.watchNext(mediaItem.id) }
        heatmap = next.heatmap
        chatStart = next.chat
    }
    val extrasPair by playbackService.watchExtras.collectAsState()
    val playerExtras = extrasPair?.takeIf { it.first == mediaItem.id }?.second
    fun openExtraTarget(videoId: String?, browseId: String?, url: String?, title: String) {
        when {
            videoId != null -> onSelectVideo(LaunchRequests.minimalItem(VideoLaunch(videoId, title)))
            browseId != null && browseId.startsWith("UC") -> onOpenChannel(
                mediaItem.copy(artistOrChannel = title, channelUrl = "https://www.youtube.com/channel/$browseId", channelAvatarUrl = "")
            )
            url != null -> runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
        }
    }
    val inPip by PipController.isInPip.collectAsState()

    // Whether leaving the app starts picture-in-picture is decided in NexusApp (it also covers the
    // minimised player).

    // Landscape phones go fullscreen automatically; tablets / wide windows get a two-pane layout.
    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Side-by-side page only on tablets / unfolded foldables. A phone turned sideways is wide too,
    // but there (as in the YouTube app) turning it means fullscreen.
    val wide = configuration.screenWidthDp >= 840 && configuration.smallestScreenWidthDp >= 600
    val showFullscreen = isFullscreen || (landscape && !wide)
    var relatedOnlyChannel by remember(mediaItem.id) { mutableStateOf(false) }

    FullscreenEffect(showFullscreen, lockLandscape = isFullscreen)
    // Cast: while a session is connected the video plays on the receiver.
    CastEffect(item = mediaItem, playbackService = playbackService, audioOnly = false)
    // The status bar sits over the black video area, whatever the theme is.
    SystemBarIcons(lightIcons = showFullscreen || ThemeState.palette.isDark, includeNavigationBar = false)
    BackHandler(enabled = isFullscreen) { isFullscreen = false }
    BackHandler(enabled = !isFullscreen, onBack = onCollapse)

    if (inPip) {
        Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
            WatchPlayerViewport(
                playbackService = playbackService,
                state = playbackState,
                item = mediaItem,
                fullscreen = false,
                controlsEnabled = false,
                onCollapse = {},
                onToggleFullscreen = {},
                onSwipeUp = {},
                onSwipeDown = {},
                onOpenSettings = {},
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    // Drag the video down and the page follows the finger, shrinking toward the mini player;
    // let go early and it springs back. Dragging up stretches a little before fullscreen.
    val dragScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val swipeThreshold = with(density) { 60.dp.toPx() }
    val pageDrag = remember { Animatable(0f) }
    val fullscreenDrag = remember { Animatable(0f) }
    LaunchedEffect(showFullscreen) { fullscreenDrag.snapTo(0f) }
    val followPage: (Float, Boolean) -> Unit = { total, released ->
        dragScope.launch {
            if (!released) pageDrag.snapTo(if (total >= 0f) total else total * 0.25f)
            else if (total < swipeThreshold) pageDrag.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 420f))
        }
    }
    val followFullscreen: (Float, Boolean) -> Unit = { total, released ->
        dragScope.launch {
            if (!released) fullscreenDrag.snapTo(total.coerceAtLeast(0f))
            else if (total < swipeThreshold) fullscreenDrag.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 420f))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val d = pageDrag.value
                val progress = (d / size.height).coerceIn(0f, 1f)
                translationY = d
                val scale = 1f - 0.12f * progress
                scaleX = scale
                scaleY = scale
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                if (d > 0f) {
                    shape = RoundedCornerShape((28 * progress.coerceAtMost(0.4f) / 0.4f).dp)
                    clip = true
                }
                alpha = 1f - 0.35f * progress
            }
    ) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(OriginalColors.YouTubeBackground)
            .navigationBarsPadding()
    ) {
    Column(modifier = Modifier.weight(if (wide) 1.7f else 1f)) {
        // Video viewport on a black status-bar-height backdrop. Swipe down to minimize,
        // swipe up (or the player's fullscreen button) for fullscreen.
        if (!showFullscreen) {
            // The video sits in a rounded box on the page, lit by its ambient glow.
            val playerAmbient by AppSettings.ambientMode.collectAsState()
            val playerGlow by FrameGrabber.ambient.collectAsState()
            val backdropColor by androidx.compose.animation.animateColorAsState(
                // No colour known yet: no tint at all (a neutral grey looked like grime on the light theme).
                targetValue = playerGlow?.takeIf { playerAmbient }?.let {
                    Color(it).copy(alpha = ambientStrength()).compositeOver(OriginalColors.YouTubeBackground)
                } ?: OriginalColors.YouTubeBackground,
                animationSpec = androidx.compose.animation.core.tween(900),
                label = "ambientBackdrop"
            )
            val haloColor by androidx.compose.animation.animateColorAsState(
                targetValue = playerGlow?.let { Color(it) } ?: Color.Transparent,
                animationSpec = androidx.compose.animation.core.tween(900),
                label = "ambientHalo"
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(backdropColor)
                    // YouTube's halo: the picture's colour bleeds out from behind the player box.
                    .then(
                        // Only with a real colour: "transparent" is black, and the halo sets its own opacity.
                        if (playerAmbient && playerGlow != null) Modifier.drawBehind {
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(haloColor.copy(alpha = 0.65f), haloColor.copy(alpha = 0.22f), Color.Transparent),
                                    center = center,
                                    radius = size.width * 0.75f
                                )
                            )
                        } else Modifier
                    )
                    .statusBarsPadding()
                    .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 4.dp)
            ) {
                WatchPlayerViewport(
                    playbackService = playbackService,
                    state = playbackState,
                    item = mediaItem,
                    fullscreen = false,
                    controlsEnabled = true,
                    onCollapse = onCollapse,
                    onToggleFullscreen = { isFullscreen = true },
                    onSwipeUp = { isFullscreen = true },
                    onSwipeDown = onCollapse,
                    onSwipeDrag = followPage,
                    onOpenSettings = { showOptions = true },
                    storyboard = details?.storyboard,
                    heatmap = heatmap,
                    chapters = details?.chapters.orEmpty(),
                    extras = playerExtras,
                    onOpenEndScreen = { e -> openExtraTarget(e.videoId, e.browseId, e.url, e.title) },
                    onOpenCard = { c -> openExtraTarget(c.videoId, null, c.url, c.title) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(16.dp)),
                    topActions = { CastButton() }
                )
            }
        }

        // Playback errors show over the video itself, with a Retry button (WatchPlayerViewport).

        val ambientMode by AppSettings.ambientMode.collectAsState()
        val sampledAmbient by FrameGrabber.ambient.collectAsState()
        val ambientGlowColor by androidx.compose.animation.animateColorAsState(
            targetValue = sampledAmbient?.let { Color(it) } ?: Color.Transparent,
            animationSpec = androidx.compose.animation.core.tween(900),
            label = "ambientGlowPage"
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(
                    // Only with a real colour: a gradient from "transparent" (transparent black) greys the page.
                    if (ambientMode && sampledAmbient != null) {
                        Modifier.background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    ambientGlowColor.copy(alpha = ambientStrength()),
                                    OriginalColors.YouTubeBackground
                                ),
                                // Fades out over the title and channel row, as YouTube's glow does.
                                endY = 900f
                            )
                        )
                    } else Modifier
                ),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Title + stats (tap to expand description)
            item {
                val tag = details?.tags?.firstOrNull()?.takeIf { it.isNotBlank() }
                val statsLine = buildAnnotatedString {
                    // "1.2M views  3 days ago  #tag ...more": the channel and the likes have their own
                    // places below the title, as on YouTube.
                    val parts = listOfNotNull(
                        details?.views?.takeIf { it >= 0 }?.let { "${YouTubeRepository.formatCount(it)} views" }
                            ?: viewsText(mediaItem).takeIf { it.isNotBlank() },
                        (details?.uploadedText?.takeIf { it.isNotBlank() } ?: mediaItem.publishDate.takeIf { it.isNotBlank() }),
                        tag?.let { "#${it.replace(" ", "")}" }
                    )
                    append(parts.joinToString("  "))
                    if (!isDescriptionExpanded) {
                        withStyle(SpanStyle(color = OriginalColors.TextPrimary, fontWeight = FontWeight.Medium)) { append("  more") }
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { isDescriptionExpanded = !isDescriptionExpanded }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = mediaItem.title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = OriginalColors.TextPrimary,
                        lineHeight = 22.sp,
                        maxLines = if (isDescriptionExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = statsLine,
                        fontSize = 12.sp,
                        color = OriginalColors.TextSecondary,
                        maxLines = if (isDescriptionExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val description = details?.description?.takeIf { it.isNotBlank() } ?: mediaItem.description
                    if (isDescriptionExpanded && description.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LinkifiedText(
                            text = description,
                            onSeek = { ms -> playbackService.seekTo(ms) }
                        )
                    }
                }
            }

            // Chapters: current chapter, tap for the full list
            details?.chapters?.takeIf { it.isNotEmpty() }?.let { chapters ->
                item(key = "chapters") {
                    val current = chapters.lastOrNull { it.startMs <= playbackState.currentPositionMs } ?: chapters.first()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .glassTile(RoundedCornerShape(14.dp))
                            .clickable { showChapters = true }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Chapters",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = OriginalColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = current.title,
                            fontSize = 14.sp,
                            color = OriginalColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Live chat, or chat replay of a finished stream
            chatStart?.let { start ->
                item(key = "live_chat") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .glassTile(RoundedCornerShape(14.dp))
                            .clickable { showChat = true }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (start.replay) "Live chat replay" else "Live chat", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = OriginalColors.TextPrimary)
                    }
                }
            }

            // Play on TV: hands this video (and the queue after it) to the linked YouTube TV app.
            if (linkedTv != null) {
                item(key = "play_on_tv") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .glassTile(RoundedCornerShape(14.dp))
                            .clickable {
                                val ids = listOf(mediaItem.id) + playbackState.queue.drop(playbackState.queueIndex + 1).map { it.id }.filter { it != mediaItem.id }
                                val at = playbackState.currentPositionMs / 1000
                                if (playbackState.isPlaying) playbackService.togglePlayPause()
                                tvScope.launch {
                                    val result = withContext(Dispatchers.IO) { runCatching { com.nexusstream.app.data.TvLink.play(ids, 0, at) } }
                                    Toast.makeText(context, result.fold({ "Playing on ${linkedTv?.name}" }, { com.nexusstream.app.ui.components.FriendlyError.orFallback(it, "Couldn't reach the TV") }), Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Play on ${linkedTv?.name ?: "TV"}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = OriginalColors.TextPrimary)
                    }
                }
            }

            // Transcript: the captions as text, tap a line to jump there. Like YouTube, it is part of the
            // opened description rather than a card of its own above the channel row.
            if (isDescriptionExpanded && playbackState.availableSubtitles.isNotEmpty()) {
                item(key = "transcript") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .glassTile(RoundedCornerShape(14.dp))
                            .clickable { showTranscript = true }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Show transcript", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = OriginalColors.TextPrimary)
                    }
                }
            }

            // Channel row: avatar, name with subscriber count, Subscribe
            item(key = "channel-row") {
                // The item's own picture, else the one the video's page gave, else looked up once.
                val channelAvatar = rememberChannelAvatar(mediaItem, fallback = details?.channelAvatarUrl.orEmpty())
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(mediaItem.dominantColor)
                            .clickable { onOpenChannel(mediaItem.copy(channelAvatarUrl = channelAvatar)) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (channelAvatar.isNotEmpty()) {
                            AsyncImage(
                                model = channelAvatar,
                                contentDescription = mediaItem.artistOrChannel,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = mediaItem.artistOrChannel.take(1),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpenChannel(mediaItem) }
                    ) {
                        Text(
                            text = mediaItem.artistOrChannel,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = OriginalColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        details?.subscribers?.takeIf { it >= 0 }?.let { subs ->
                            Text(
                                text = "${YouTubeRepository.formatCount(subs)} subscribers",
                                fontSize = 12.sp,
                                color = OriginalColors.TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .glassTile(RoundedCornerShape(18.dp), fill = if (isSubscribed) null else OriginalColors.TextPrimary)
                            .clickable {
                                LibraryRepository.toggleSubscribe(mediaItem.artistOrChannel, channelAvatar, mediaItem.channelUrl)
                            }
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = if (isSubscribed) "Subscribed" else "Subscribe",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isSubscribed) OriginalColors.TextPrimary else OriginalColors.OnInverse
                        )
                    }
                }
            }

            // Action chips (scroll sideways): Like | Dislike, Share, Download, Save, More
            item(key = "action-chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .glassTile(RoundedCornerShape(18.dp)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxHeight()
                                .clickable(onClickLabel = if (isLiked) "Remove like" else "Like") { LibraryRepository.toggleLike(mediaItem) }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isLiked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                                contentDescription = "Like",
                                tint = OriginalColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            details?.likes?.takeIf { it >= 0 }?.let { likes ->
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = YouTubeRepository.formatCount(likes),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = OriginalColors.TextPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(20.dp)
                                .background(OriginalColors.Divider)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxHeight()
                                .clickable(onClickLabel = if (isDisliked) "Remove dislike" else "Dislike") { LibraryRepository.toggleDislike(mediaItem) }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isDisliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                                contentDescription = "Dislike",
                                tint = OriginalColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            dislikeCount?.let { count ->
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = YouTubeRepository.formatCount(count),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = OriginalColors.TextPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    WatchActionChip(label = "Share", description = "Share", onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, mediaItem.watchUrl)
                        }
                        context.startActivity(Intent.createChooser(send, "Share"))
                    }) {
                        Icon(Icons.Outlined.Share, null, tint = OriginalColors.TextPrimary, modifier = Modifier.size(20.dp))
                    }
                    WatchActionChip(
                        label = if (isDownloaded) "Downloaded" else if (downloadState is DownloadState.Downloading) "Downloading" else "Download",
                        description = "Download",
                        onClick = { if (downloadState !is DownloadState.Downloading) showDownloadSheet = true }
                    ) {
                        when {
                            downloadState is DownloadState.Downloading -> CircularProgressIndicator(
                                progress = { downloadState.progress },
                                color = OriginalColors.TextPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            isDownloaded -> Icon(Icons.Outlined.DownloadDone, null, tint = OriginalColors.TextPrimary, modifier = Modifier.size(20.dp))
                            else -> Icon(Icons.Outlined.FileDownload, null, tint = OriginalColors.TextPrimary, modifier = Modifier.size(20.dp))
                        }
                    }
                    WatchActionChip(label = if (isSaved) "Saved" else "Save", description = if (isSaved) "Saved" else "Save", onClick = { showSaveSheet = true }) {
                        Icon(
                            imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = null,
                            tint = OriginalColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (!mediaItem.isLive) {
                        WatchActionChip(label = "Clip", description = "Clip", onClick = { showClipMaker = true }) {
                            Icon(Icons.Outlined.ContentCut, null, tint = OriginalColors.TextPrimary, modifier = Modifier.size(20.dp))
                        }
                    }
                    WatchActionChip(label = null, description = "More", onClick = { showOptions = true }) {
                        Icon(Icons.Rounded.MoreHoriz, null, tint = OriginalColors.TextPrimary, modifier = Modifier.size(20.dp))
                    }
                }
            }

            // Comments card with the top comment as a preview
            item {
                val page = (comments as? FeedState.Data)?.value
                val topComment = page?.items?.firstOrNull()
                val total = page?.totalCount?.takeIf { it >= 0 }
                    ?: page?.items?.size?.takeIf { it > 0 }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .glassTile(RoundedCornerShape(14.dp))
                        .clickable { showComments = true }
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Comments",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = OriginalColors.TextPrimary
                        )
                        total?.let {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = YouTubeRepository.formatCount(it.toLong()),
                                fontSize = 14.sp,
                                color = OriginalColors.TextSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    when {
                        topComment != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CommentAvatar(topComment, 28.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = topComment.text,
                                fontSize = 14.sp,
                                color = OriginalColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        comments is FeedState.Loading -> Text("Loading comments...", fontSize = 14.sp, color = OriginalColors.TextSecondary)
                        comments is FeedState.Error -> Text("Comments unavailable", fontSize = 14.sp, color = OriginalColors.TextSecondary)
                        else -> Text("No comments yet", fontSize = 14.sp, color = OriginalColors.TextSecondary)
                    }
                }
            }

            // Videos queued with "Play next" / "Add to queue"
            if (playbackState.queue.size > 1) {
                item(key = "queue") {
                    WatchQueueCard(
                        queue = playbackState.queue,
                        currentIndex = playbackState.queueIndex,
                        onSelect = { index -> playbackService.playQueue(playbackState.queue, index, startInVideoMode = true) },
                        onRemove = { index -> playbackService.removeQueueItem(index) }
                    )
                }
            }

            // Up next (on wide screens it lives in the side pane instead)
            if (!wide) {
                relatedSection(
                    channelName = mediaItem.artistOrChannel,
                    related = recommendedVideos,
                    loading = relatedLoading,
                    onlyChannel = relatedOnlyChannel,
                    onToggleChannel = { relatedOnlyChannel = it },
                    onSelectVideo = onSelectVideo,
                    onOpenChannel = onOpenChannel
                )
            }
        }
    }
    if (wide) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            relatedSection(
                channelName = mediaItem.artistOrChannel,
                related = recommendedVideos,
                loading = relatedLoading,
                onlyChannel = relatedOnlyChannel,
                onToggleChannel = { relatedOnlyChannel = it },
                onSelectVideo = onSelectVideo,
                onOpenChannel = onOpenChannel
            )
        }
    }
    }

    // Fullscreen grows out of the page with a spring, and shrinks back when dragged down.
    AnimatedVisibility(
        visible = showFullscreen,
        enter = fadeIn(tween(180)) + scaleIn(spring(dampingRatio = 0.78f, stiffness = 360f), initialScale = 0.86f),
        exit = fadeOut(tween(220)) + scaleOut(spring(dampingRatio = 1f, stiffness = 420f), targetScale = 0.86f)
    ) {
        FullscreenWatchLayout(
            modifier = Modifier.graphicsLayer {
                val d = fullscreenDrag.value
                val progress = (d / size.height).coerceIn(0f, 1f)
                translationY = d * 0.6f
                val scale = 1f - 0.18f * progress
                scaleX = scale
                scaleY = scale
                if (d > 0f) {
                    shape = RoundedCornerShape(24.dp)
                    clip = true
                }
            },
            onSwipeDrag = followFullscreen,
            playbackService = playbackService,
            state = playbackState,
            item = mediaItem,
            nextVideo = recommendedVideos.firstOrNull { it.id != mediaItem.id },
            onExit = { isFullscreen = false },
            onOpenSettings = { showOptions = true },
            onOpenComments = {
                isFullscreen = false
                showComments = true
            },
            onSave = { showSaveSheet = true },
            storyboard = details?.storyboard,
            heatmap = heatmap,
            chapters = details?.chapters.orEmpty(),
            extras = playerExtras,
            onOpenEndScreen = { e -> isFullscreen = false; openExtraTarget(e.videoId, e.browseId, e.url, e.title) },
            onOpenCard = { c -> isFullscreen = false; openExtraTarget(c.videoId, null, c.url, c.title) }
        )
    }
    }

    if (showClipMaker) {
        ClipMakerDialog(
            item = mediaItem,
            positionMs = playbackService.getPlayer().currentPosition,
            durationMs = playbackState.durationMs,
            onDismiss = { showClipMaker = false }
        )
    }
    if (showSaveSheet) {
        AddToPlaylistSheet(item = mediaItem, onDismiss = { showSaveSheet = false })
    }

    if (showOptions) {
        PlayerOptionsSheet(
            item = mediaItem,
            state = playbackState,
            service = playbackService,
            showVideoQuality = true,
            onDismiss = { showOptions = false },
            showAudioQuality = false,
            showDownload = false
        )
    }

    if (showDownloadSheet) {
        // The Download button opens only the download choices, not the player settings.
        PlayerOptionsSheet(
            item = mediaItem,
            state = playbackState,
            service = null,
            showVideoQuality = false,
            onDismiss = { showDownloadSheet = false }
        )
    }

    if (showChapters) {
        val chapters = details?.chapters.orEmpty()
        ModalBottomSheet(
            onDismissRequest = { showChapters = false },
            containerColor = OriginalColors.Sheet,
            modifier = Modifier.floatingSheet(),
            contentWindowInsets = { FloatingSheetInsets },
            shape = FloatingSheetShape,
            contentColor = OriginalColors.TextPrimary
        ) {
        com.nexusstream.app.ui.theme.GlassWindowBlur()
            LazyColumn(modifier = Modifier.fillMaxHeight(0.7f), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Text(
                        text = "Chapters",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = OriginalColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                items(chapters) { chapter ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                playbackService.seekTo(chapter.startMs)
                                showChapters = false
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = formatVideoDuration(chapter.startMs),
                            fontSize = 14.sp,
                            color = OriginalColors.Accent,
                            modifier = Modifier.width(64.dp)
                        )
                        Text(text = chapter.title, fontSize = 14.sp, color = OriginalColors.TextPrimary)
                    }
                }
            }
        }
    }

    if (showChat) {
        chatStart?.let { start ->
            LiveChatSheet(start, positionMs = { playbackService.getPlayer().currentPosition }, onDismiss = { showChat = false })
        }
    }

    // The next video (autoplay) starts with no captions loaded yet: the sheet closes rather than
    // reading an empty track list.
    LaunchedEffect(mediaItem.id) { showTranscript = false }
    if (showTranscript && playbackState.availableSubtitles.isNotEmpty()) {
        TranscriptSheet(
            tracks = playbackState.availableSubtitles,
            preferredTag = playbackState.selectedSubtitleTag,
            positionMs = playbackState.currentPositionMs,
            onSeek = { playbackService.seekTo(it) },
            onDismiss = { showTranscript = false }
        )
    }

    if (showComments) {
        ModalBottomSheet(
            onDismissRequest = { showComments = false },
            containerColor = OriginalColors.Sheet,
            modifier = Modifier.floatingSheet(),
            contentWindowInsets = { FloatingSheetInsets },
            shape = FloatingSheetShape,
            contentColor = OriginalColors.TextPrimary
        ) {
        com.nexusstream.app.ui.theme.GlassWindowBlur()
            Column(modifier = Modifier.fillMaxHeight(0.8f)) {
                Text(
                    text = "Comments",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = OriginalColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                when (val state = comments) {
                    is FeedState.Loading -> OriginalLoading()
                    is FeedState.Error -> OriginalError(
                        message = state.message,
                        onRetry = { commentsReload++ }
                    )
                    is FeedState.Data -> if (state.value.items.isEmpty() && state.value.createParams == null) {
                        OriginalEmptyState("No comments", "Comments may be turned off for this video.")
                    } else {
                        CommentsList(state.value, commentSort, onSort = { commentSort = it })
                    }
                }
            }
        }
    }
}

/** "Up next": optional "All / From this channel" chips, then the related videos. */
private fun LazyListScope.relatedSection(
    channelName: String,
    related: List<MediaItemModel>,
    loading: Boolean,
    onlyChannel: Boolean,
    onToggleChannel: (Boolean) -> Unit,
    onSelectVideo: (MediaItemModel) -> Unit,
    onOpenChannel: (MediaItemModel) -> Unit
) {
    if (loading && related.isEmpty()) {
        item(key = "related_loading") {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = OriginalColors.TextPrimary, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
            }
        }
        return
    }
    if (related.any { it.artistOrChannel == channelName }) {
        item(key = "related_chips") {
            val channelLabel = "From $channelName"
            OriginalFilterChips(
                labels = listOf("All", channelLabel),
                selected = if (onlyChannel) channelLabel else "All",
                onSelect = { onToggleChannel(it == channelLabel) },
                unselectedColor = OriginalColors.Chip
            )
        }
    }
    val shown = if (onlyChannel) related.filter { it.artistOrChannel == channelName } else related
    items(shown.distinctBy { it.id }, key = { "rec_${it.id}" }) { rec ->
        YouTubeVideoCard(
            item = rec,
            onClick = { onSelectVideo(rec) },
            onChannelClick = rec.channelUrl.takeIf { it.isNotBlank() }?.let { { onOpenChannel(rec) } }
        )
    }
}

/**
 * Comments with infinite scroll; each comment can expand its replies. Signed in (and when the
 * list came from YouTube's own API) there is a box to comment, and like / reply on each comment.
 */
@Composable
internal fun CommentsList(page: CommentsPage, sort: CommentsApi.Sort, onSort: (CommentsApi.Sort) -> Unit) {
    var items by remember(page) { mutableStateOf(page.items) }
    var cursor by remember(page) { mutableStateOf<Paged<CommentModel>?>(page.paged) }
    var loadingMore by remember(page) { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val profile by GoogleAccount.userProfile.collectAsState()

    fun loadMore() {
        val current = cursor ?: return
        if (!current.hasMore || loadingMore) return
        loadingMore = true
        scope.launch {
            current.next().onSuccess { next ->
                items = items + next.items
                cursor = next
            }
            loadingMore = false
        }
    }

    // YouTube's Top / Newest when the comments came from its API; otherwise the loaded
    // comments re-sorted by like count.
    var mostLiked by remember { mutableStateOf(false) }
    val shown = remember(items, mostLiked) { if (mostLiked) items.sortedByDescending { it.likes } else items }

    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "sort") {
            if (page.interactive) {
                OriginalFilterChips(
                    labels = listOf("Top", "Newest"),
                    selected = if (sort == CommentsApi.Sort.NEWEST) "Newest" else "Top",
                    onSelect = { onSort(if (it == "Newest") CommentsApi.Sort.NEWEST else CommentsApi.Sort.TOP) },
                    unselectedColor = OriginalColors.Chip
                )
            } else {
                OriginalFilterChips(
                    labels = listOf("Top", "Most liked"),
                    selected = if (mostLiked) "Most liked" else "Top",
                    onSelect = { mostLiked = it == "Most liked" },
                    unselectedColor = OriginalColors.Chip
                )
            }
        }
        val createParams = page.createParams
        if (createParams != null) {
            item(key = "compose") {
                CommentComposer(avatarUrl = profile?.avatarUrl.orEmpty(), placeholder = "Add a comment...") { text ->
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { runCatching { CommentsApi.post(createParams, text) } }
                        result.onSuccess {
                            items = listOf(
                                CommentModel(
                                    author = profile?.displayName.orEmpty().ifEmpty { "You" },
                                    avatarUrl = profile?.avatarUrl.orEmpty(),
                                    text = text, likes = 0, date = "Just now", pinned = false
                                )
                            ) + items
                        }.onFailure {
                            Toast.makeText(context, com.nexusstream.app.ui.components.FriendlyError.orFallback(it, "Couldn't post the comment"), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
        items(shown) { comment -> CommentRow(comment) }
        if (loadingMore) {
            item(key = "loading_more") {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = OriginalColors.TextPrimary, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
    OnReachEnd(listState) { loadMore() }
}

/** Avatar, a text field and a send button. [onSend] gets the trimmed text. */
@Composable
private fun CommentComposer(avatarUrl: String, placeholder: String, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(OriginalColors.Divider)) {
            if (avatarUrl.isNotEmpty()) AsyncImage(avatarUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(12.dp))
        Box(modifier = Modifier.weight(1f).padding(vertical = 6.dp)) {
            if (text.isEmpty()) Text(placeholder, fontSize = 14.sp, color = OriginalColors.TextSecondary)
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = TextStyle(color = OriginalColors.TextPrimary, fontSize = 14.sp),
                cursorBrush = SolidColor(OriginalColors.TextPrimary),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (text.isNotBlank()) {
            IconButton(onClick = {
                onSend(text.trim())
                text = ""
            }) {
                Icon(Icons.AutoMirrored.Rounded.Send, "Send", tint = OriginalColors.Accent)
            }
        }
    }
}

/** Description text with tappable web links and timestamps (timestamps seek the video). */
@Composable
private fun LinkifiedText(text: String, onSeek: (Long) -> Unit) {
    val currentSeek by rememberUpdatedState(onSeek)
    val annotated = remember(text) {
        buildAnnotatedString {
            var cursor = 0
            val linkStyle = SpanStyle(color = OriginalColors.Accent)
            DescriptionLinks.find(text).forEach { link ->
                if (link.start < cursor) return@forEach
                append(text.substring(cursor, link.start))
                val shown = text.substring(link.start, link.end)
                when (link.kind) {
                    DescriptionLink.Kind.URL ->
                        withLink(LinkAnnotation.Url(link.value)) { withStyle(linkStyle) { append(shown) } }
                    DescriptionLink.Kind.TIMESTAMP ->
                        withLink(LinkAnnotation.Clickable("timestamp") { currentSeek(link.value.toLong()) }) {
                            withStyle(linkStyle) { append(shown) }
                        }
                }
                cursor = link.end
            }
            append(text.substring(cursor))
        }
    }
    Text(text = annotated, fontSize = 14.sp, color = OriginalColors.TextPrimary, lineHeight = 20.sp)
}

@Composable
private fun CommentAvatar(comment: CommentModel, size: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(OriginalColors.Divider)
    ) {
        if (comment.avatarUrl.isNotEmpty()) {
            AsyncImage(
                model = comment.avatarUrl,
                contentDescription = comment.author,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun CommentRow(comment: CommentModel, isReply: Boolean = false) {
    var replies by remember(comment) { mutableStateOf<List<CommentModel>?>(null) }
    var loadingReplies by remember(comment) { mutableStateOf(false) }
    var liked by remember(comment) { mutableStateOf(comment.isLiked) }
    var replying by remember(comment) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val profile by GoogleAccount.userProfile.collectAsState()
    val likes = comment.likes + (if (liked && !comment.isLiked) 1 else 0) - (if (!liked && comment.isLiked) 1 else 0)

    Column(modifier = Modifier.padding(start = if (isReply) 48.dp else 0.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            CommentAvatar(comment, if (isReply) 28.dp else 36.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = listOfNotNull(
                        if (comment.pinned) "Pinned" else null,
                        comment.author.takeIf { it.isNotBlank() },
                        comment.date.takeIf { it.isNotBlank() }
                    ).joinToString(" • "),
                    fontSize = 12.sp,
                    color = if (comment.authorIsCreator) OriginalColors.TextPrimary else OriginalColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = comment.text, fontSize = 14.sp, color = OriginalColors.TextPrimary, lineHeight = 19.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val action = if (liked) comment.unlikeAction else comment.likeAction
                    Icon(
                        if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                        contentDescription = if (liked) "Unlike" else "Like",
                        tint = OriginalColors.TextSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(enabled = action != null) {
                                val target = !liked
                                liked = target
                                scope.launch {
                                    withContext(Dispatchers.IO) { runCatching { CommentsApi.act(action ?: error("No action")) } }.onFailure {
                                        liked = !target
                                        Toast.makeText(context, com.nexusstream.app.ui.components.FriendlyError.orFallback(it, "Couldn't like the comment"), Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                    )
                    if (likes > 0) {
                        Spacer(Modifier.width(6.dp))
                        Text(YouTubeRepository.formatCount(likes.toLong()), fontSize = 12.sp, color = OriginalColors.TextSecondary)
                    }
                    if (comment.isHearted) {
                        Spacer(Modifier.width(12.dp))
                        Text("♥", fontSize = 13.sp, color = OriginalColors.Red)
                    }
                    if (comment.replyParams != null) {
                        Spacer(Modifier.width(16.dp))
                        Text(
                            "Reply", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = OriginalColors.TextSecondary,
                            modifier = Modifier.clickable { replying = !replying }
                        )
                    }
                }
                val loader = comment.loadReplies
                if (!isReply && loader != null && comment.replyCount > 0 && replies == null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (loadingReplies) "Loading replies..." else "${comment.replyCount} replies",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = OriginalColors.Accent,
                        modifier = Modifier.clickable(enabled = !loadingReplies) {
                            loadingReplies = true
                            scope.launch {
                                loader()
                                    .onSuccess { replies = it }
                                    .onFailure {
                                        // Keep the link so the replies can be tried again.
                                        Toast.makeText(context, "Couldn't load replies", Toast.LENGTH_SHORT).show()
                                    }
                                loadingReplies = false
                            }
                        }
                    )
                }
            }
        }
        val replyParams = comment.replyParams
        if (replying && replyParams != null) {
            Box(Modifier.padding(start = 32.dp)) {
                CommentComposer(avatarUrl = profile?.avatarUrl.orEmpty(), placeholder = "Add a reply...") { text ->
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { CommentsApi.reply(replyParams, text) } }
                            .onSuccess {
                                replying = false
                                replies = (replies.orEmpty()) + CommentModel(
                                    author = profile?.displayName.orEmpty().ifEmpty { "You" },
                                    avatarUrl = profile?.avatarUrl.orEmpty(),
                                    text = text, likes = 0, date = "Just now", pinned = false
                                )
                            }
                            .onFailure { Toast.makeText(context, com.nexusstream.app.ui.components.FriendlyError.orFallback(it, "Couldn't post the reply"), Toast.LENGTH_SHORT).show() }
                    }
                }
            }
        }
        replies?.forEach { reply -> CommentRow(reply, isReply = true) }
    }
}

/**
 * Hidden system bars while [isFullscreen]; with [lockLandscape] the screen is also forced to
 * landscape (not when fullscreen is only the result of the user rotating the phone).
 * Restored when it ends or the screen leaves.
 */
@Composable
private fun FullscreenEffect(isFullscreen: Boolean, lockLandscape: Boolean) {
    val view = LocalView.current
    DisposableEffect(isFullscreen, lockLandscape) {
        val activity = view.context.findActivity()
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        if (isFullscreen) {
            if (lockLandscape) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (isFullscreen) {
                if (lockLandscape) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                controller?.show(WindowInsetsCompat.Type.systemBars())
                // Give brightness back to the system setting.
                activity?.window?.let { window ->
                    window.attributes = window.attributes.apply {
                        screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** The video's captions as a scrolling transcript; the current line is highlighted and tapping a line seeks. */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TranscriptSheet(
    tracks: List<SubtitleOption>,
    preferredTag: String?,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val defaultTrack = remember(tracks, preferredTag) {
        tracks.firstOrNull { it.languageTag == preferredTag }
            ?: tracks.firstOrNull { !it.autoGenerated && it.languageTag.startsWith(java.util.Locale.getDefault().language) }
            ?: tracks.firstOrNull { !it.autoGenerated } ?: tracks.firstOrNull()
    } ?: return
    var track by remember { mutableStateOf(defaultTrack) }
    var lines by remember(track) { mutableStateOf<FeedState<List<WatchExtras.TranscriptLine>>>(FeedState.Loading) }
    LaunchedEffect(track) {
        lines = withContext(Dispatchers.IO) { runCatching { WatchExtras.transcript(track) } }.toFeedState()
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val data = (lines as? FeedState.Data)?.value.orEmpty()
    val current = data.indexOfLast { it.startMs <= positionMs }
    LaunchedEffect(current) {
        if (current > 2 && !listState.isScrollInProgress) listState.animateScrollToItem(current - 2)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OriginalColors.Sheet, contentColor = OriginalColors.TextPrimary, modifier = Modifier.floatingSheet(), shape = FloatingSheetShape, contentWindowInsets = { FloatingSheetInsets }) {
        com.nexusstream.app.ui.theme.GlassWindowBlur()
        Column(modifier = Modifier.fillMaxHeight(0.75f)) {
            Text(
                text = "Transcript",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = OriginalColors.TextPrimary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            if (tracks.size > 1) {
                OriginalFilterChips(
                    labels = tracks.map { it.label },
                    selected = track.label,
                    onSelect = { label -> tracks.firstOrNull { it.label == label }?.let { track = it } },
                    unselectedColor = OriginalColors.Chip
                )
            }
            when (val state = lines) {
                is FeedState.Loading -> OriginalLoading()
                is FeedState.Error -> OriginalError(message = state.message, onRetry = { lines = FeedState.Loading; track = track.copy() })
                is FeedState.Data -> LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
                    itemsIndexed(state.value) { index, line ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (index == current) OriginalColors.Chip else Color.Transparent)
                                .clickable { onSeek(line.startMs) }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = formatVideoDuration(line.startMs),
                                fontSize = 13.sp,
                                color = OriginalColors.Accent,
                                modifier = Modifier.width(56.dp)
                            )
                            Text(text = line.text, fontSize = 14.sp, color = OriginalColors.TextPrimary)
                        }
                    }
                }
            }
        }
    }
}

/** Live chat (or its replay, kept in step with the video), polled while the sheet is open. */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveChatSheet(start: com.nexusstream.app.data.LiveChat.Start, positionMs: () -> Long, onDismiss: () -> Unit) {
    var messages by remember(start) { mutableStateOf<List<com.nexusstream.app.data.LiveChat.Message>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(start) {
        var token: String? = start.continuation
        while (token != null) {
            val result = withContext(Dispatchers.IO) { runCatching { com.nexusstream.app.data.LiveChat.poll(token.orEmpty(), start.replay, positionMs()) } }
            val page = result.getOrNull()
            if (page == null) {
                error = result.exceptionOrNull()?.let { com.nexusstream.app.ui.components.FriendlyError.orFallback(it, "Couldn't load the chat") } ?: "Couldn't load the chat"
                kotlinx.coroutines.delay(5000)
                continue
            }
            error = null
            if (page.messages.isNotEmpty()) messages = (messages + page.messages).distinctBy { it.id.ifEmpty { it.author + it.text + it.offsetMs } }.takeLast(300)
            token = page.continuation
            kotlinx.coroutines.delay(page.pollAfterMs)
        }
    }
    // Replays show only what has been said up to the current position.
    val shown = if (start.replay) messages.filter { it.offsetMs <= positionMs() } else messages
    LaunchedEffect(shown.size) { if (shown.isNotEmpty()) listState.animateScrollToItem(shown.size - 1) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OriginalColors.Sheet, contentColor = OriginalColors.TextPrimary, modifier = Modifier.floatingSheet(), shape = FloatingSheetShape, contentWindowInsets = { FloatingSheetInsets }) {
        com.nexusstream.app.ui.theme.GlassWindowBlur()
        Column(modifier = Modifier.fillMaxHeight(0.75f)) {
            Text(
                text = if (start.replay) "Live chat replay" else "Live chat",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            error?.let { Text(it, fontSize = 12.sp, color = OriginalColors.TextSecondary, modifier = Modifier.padding(horizontal = 16.dp)) }
            if (shown.isEmpty()) {
                Text("Waiting for messages...", fontSize = 14.sp, color = OriginalColors.TextSecondary, modifier = Modifier.padding(16.dp))
            }
            LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
                items(shown) { m ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (m.amount.isNotEmpty()) Color(0x331E88E5) else Color.Transparent)
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        AsyncImage(
                            model = m.avatarUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(24.dp).clip(CircleShape)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = m.author + if (m.amount.isNotEmpty()) "  ${m.amount}" else "",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = when {
                                    m.isModerator -> Color(0xFF5E84F1)
                                    m.isMember -> Color(0xFF2BA640)
                                    else -> OriginalColors.TextSecondary
                                }
                            )
                            if (m.text.isNotEmpty()) Text(m.text, fontSize = 14.sp, color = OriginalColors.TextPrimary)
                        }
                    }
                }
            }
        }
    }
}

/**
 * How strongly ambient mode tints the page: clearly visible on the dark theme (YouTube shows it
 * there only), softer on the light one so text stays readable.
 */
private fun ambientStrength(): Float = if (com.nexusstream.app.ui.theme.ThemeState.palette.isDark) 0.45f else 0.22f

/** One of the grey pill buttons under the channel row ("Share", "Download", ...). [label] null makes it icon-only. */
@Composable
private fun WatchActionChip(
    label: String?,
    description: String,
    onClick: () -> Unit,
    leading: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .glassTile(RoundedCornerShape(18.dp))
            .clickable(onClickLabel = description, onClick = onClick)
            .padding(horizontal = if (label == null) 10.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        if (label != null) {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = OriginalColors.TextPrimary,
                maxLines = 1
            )
        }
    }
}
