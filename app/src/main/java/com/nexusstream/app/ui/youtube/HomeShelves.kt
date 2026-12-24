package com.nexusstream.app.ui.youtube

import androidx.annotation.OptIn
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.data.YouTubeRepository
import com.nexusstream.app.data.YouTubeWeb
import com.nexusstream.app.data.watchUrl
import com.nexusstream.app.media.MediaPlaybackService
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.Route
import com.nexusstream.app.ui.YouTubeNav
import com.nexusstream.app.ui.components.MiniPlayerHooks
import com.nexusstream.app.ui.components.Notices
import com.nexusstream.app.data.WatchPositions
import androidx.compose.material.icons.rounded.MoreVert
import com.nexusstream.app.ui.components.OriginalColors
import com.nexusstream.app.ui.components.PageScaffold
import com.nexusstream.app.ui.components.VideoSurface

/** Where the Home feed shows its shelves, counted in videos above each (as YouTube spaces them). */
internal const val SHORTS_SHELF_AFTER = 2
internal const val LIVE_SHELF_AFTER = 6
internal const val POSTS_SHELF_AFTER = 10

/** The title row of a Home shelf. */
@Composable
private fun ShelfTitle(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, trailing: @Composable () -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 10.dp)
    ) {
        if (icon != null) {
            Icon(icon, null, tint = OriginalColors.Red, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = OriginalColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = com.nexusstream.app.ui.theme.DisplayFamily, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** "12 min left" on a half-watched video, or "" when its length is unknown. */
internal fun timeLeftText(durationMs: Long, fraction: Float): String {
    if (durationMs <= 0L) return ""
    val minutes = Math.round(durationMs * (1f - fraction.coerceIn(0f, 1f)) / 60_000f)
    return when {
        minutes < 1 -> "Less than a minute left"
        minutes < 60 -> "$minutes min left"
        minutes % 60 == 0 -> "${minutes / 60} hr left"
        else -> "${minutes / 60} hr ${minutes % 60} min left"
    }
}

/** The videos left part way, for [ContinueWatchingShelf]. */
@Composable
internal fun rememberUnfinishedVideos(): androidx.compose.runtime.State<List<MediaItemModel>> {
    val history = LibraryRepository.history.collectAsState()
    val revision = WatchPositions.revision.collectAsState()
    // Derived: a place saved while a video plays only matters here when it changes the list.
    return remember {
        androidx.compose.runtime.derivedStateOf {
            revision.value
            WatchPositions.unfinished(LibraryRepository.watchHistory(history.value))
        }
    }
}

/** Videos left part way, one tap from where they stopped. */
@Composable
internal fun ContinueWatchingShelf(videos: List<MediaItemModel>, nav: YouTubeNav, onSelectVideo: (MediaItemModel, List<MediaItemModel>) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ShelfTitle("Continue watching")
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(videos, key = { "hs_continue_${it.id}" }) { video ->
                ContinueWatchingCard(
                    video,
                    onClick = { onSelectVideo(video, listOf(video)) },
                    onOpenChannel = video.channelUrl.takeIf { it.isNotBlank() }?.let { { nav.openChannelOf(video) } },
                    modifier = Modifier.animateItem()
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(video: MediaItemModel, onClick: () -> Unit, onOpenChannel: (() -> Unit)?, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var showMenu by remember { mutableStateOf(false) }
    Column(modifier = modifier.width(232.dp).clickable(onClickLabel = "Continue ${video.title}", onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(16.dp))
                .background(OriginalColors.Chip)
        ) {
            AsyncImage(model = video.artworkUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            WatchedBar(video.id, Modifier.align(Alignment.BottomStart))
        }
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f).padding(top = 6.dp)) {
                Text(video.title, color = OriginalColors.TextPrimary, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val left = timeLeftText(video.durationMs, WatchPositions.fraction(video.id))
                Text(
                    left.ifEmpty { video.artistOrChannel },
                    color = OriginalColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            com.nexusstream.app.ui.theme.GlassIconButton(onClick = { showMenu = true }) {
                Icon(Icons.Rounded.MoreVert, "Options", tint = OriginalColors.TextPrimary, modifier = Modifier.size(20.dp))
            }
        }
    }
    if (showMenu) {
        VideoMenuSheet(
            item = video,
            onDismiss = { showMenu = false },
            onOpenChannel = onOpenChannel,
            onRemove = { Notices.undo(context, "Removed from Continue watching", WatchPositions.forget(video.id)) },
            removeLabel = "Remove from Continue watching"
        )
    }
}

/**
 * The Shorts shelf in the Home feed: upright cards from the Shorts feed (already warmed up in the
 * background). Tapping one opens the Shorts tab on that short.
 */
@Composable
internal fun HomeShortsShelf(onOpenShorts: () -> Unit) {
    var shorts by remember { mutableStateOf(YouTubeRepository.cachedShorts()?.items.orEmpty()) }
    LaunchedEffect(Unit) {
        if (shorts.isEmpty()) {
            YouTubeRepository.shortsFeed(LibraryRepository.subscriptions.value.map { it.channelUrl }).onSuccess { shorts = it.items }
        }
    }
    if (shorts.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth()) {
        ShelfTitle("Shorts", Icons.Rounded.Bolt)
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(shorts.distinctBy { it.id }.take(10), key = { _, s -> "hs_short_${s.id}" }) { index, short ->
                Box(
                    modifier = Modifier
                        .width(150.dp)
                        .aspectRatio(9f / 16f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(OriginalColors.Chip)
                        .clickable {
                            // The Shorts tab opens on this short, in the same feed.
                            ShortsSession.items = ShortsSession.items ?: shorts
                            val inFeed = ShortsSession.items.orEmpty().indexOfFirst { it.id == short.id }
                            ShortsSession.page = if (inFeed >= 0) inFeed else index
                            ShortsSession.videoId = short.id
                            ShortsSession.positionMs = 0L
                            onOpenShorts()
                        }
                ) {
                    AsyncImage(model = short.artworkUrl, contentDescription = short.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                            .padding(8.dp)
                    ) {
                        Text(short.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/**
 * "Live now" in the Home feed: streams that are live right now, with a Multiview button that
 * opens several of them at once.
 */
@Composable
internal fun HomeLiveShelf(nav: YouTubeNav, onSelectVideo: (MediaItemModel, List<MediaItemModel>) -> Unit) {
    var live by remember { mutableStateOf<List<MediaItemModel>>(emptyList()) }
    LaunchedEffect(Unit) { YouTubeRepository.liveNow().onSuccess { live = it } }
    if (live.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth()) {
        ShelfTitle("Live now") {
            if (live.size >= 2) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(OriginalColors.Chip)
                        .clickable { nav.open(Route.Multiview(live.take(MULTIVIEW_MAX))) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Outlined.GridView, null, tint = OriginalColors.TextPrimary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Multiview", color = OriginalColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(live.distinctBy { it.id }.take(12), key = { "hs_live_${it.id}" }) { stream ->
                Column(modifier = Modifier.width(260.dp).clickable { onSelectVideo(stream, listOf(stream)) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(OriginalColors.Chip)
                    ) {
                        AsyncImage(model = stream.artworkUrl, contentDescription = stream.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Text(
                            "LIVE",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .background(OriginalColors.Red, RoundedCornerShape(4.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(stream.title, color = OriginalColors.TextPrimary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(stream.artistOrChannel, color = OriginalColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Community posts from the channels you follow, in the Home feed. Hidden without subscriptions or posts. */
@Composable
internal fun HomePostsShelf(nav: YouTubeNav, onSelectVideo: (MediaItemModel, List<MediaItemModel>) -> Unit) {
    val subs by LibraryRepository.subscriptions.collectAsState()
    var posts by remember { mutableStateOf<List<YouTubeWeb.Post>>(emptyList()) }
    val channelUrls = remember(subs) { subs.sortedByDescending { it.lastSeenMs }.map { it.channelUrl }.filter { it.isNotBlank() } }
    LaunchedEffect(channelUrls) {
        if (channelUrls.isNotEmpty()) YouTubeRepository.subscriptionPosts(channelUrls).onSuccess { posts = it }
    }
    if (posts.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth()) {
        ShelfTitle("Posts")
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(posts.distinctBy { it.id }, key = { "hs_post_${it.id}" }) { post ->
                val channelUrl = subs.firstOrNull { it.name == post.author }?.channelUrl.orEmpty()
                Column(
                    modifier = Modifier
                        .width(300.dp)
                        .height(260.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, OriginalColors.Chip, RoundedCornerShape(14.dp))
                        .clickable {
                            val video = post.video
                            if (video != null) onSelectVideo(video, listOf(video))
                            else if (channelUrl.isNotBlank()) nav.openChannel(channelUrl, post.author, post.authorAvatar)
                        }
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = post.authorAvatar,
                            contentDescription = post.author,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(28.dp).clip(CircleShape).background(OriginalColors.Chip)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(post.author, color = OriginalColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(post.published, color = OriginalColors.TextSecondary, fontSize = 12.sp, maxLines = 1)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        post.text,
                        color = OriginalColors.TextPrimary,
                        fontSize = 14.sp,
                        maxLines = if (post.images.isNotEmpty() || post.video != null) 3 else 8,
                        overflow = TextOverflow.Ellipsis
                    )
                    val picture = post.images.firstOrNull() ?: post.video?.artworkUrl
                    if (picture != null) {
                        Spacer(Modifier.height(8.dp))
                        AsyncImage(
                            model = picture,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(10.dp)).background(OriginalColors.Chip)
                        )
                    } else if (post.pollChoices.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        post.pollChoices.take(3).forEach { choice ->
                            Text(
                                choice,
                                color = OriginalColors.TextPrimary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .border(1.dp, OriginalColors.Chip, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Most streams Multiview shows at once (YouTube's limit too). */
internal const val MULTIVIEW_MAX = 4

/**
 * Multiview: up to four live streams at once in a grid, each on its own small player. One is
 * audible at a time (tap a tile to hear it, as on YouTube); the expand button opens it on the
 * watch page. The main player is stopped while it is open, and everything pauses in the background.
 */
@OptIn(UnstableApi::class)
@Composable
fun MultiviewScreen(
    route: Route.Multiview,
    nav: YouTubeNav,
    service: MediaPlaybackService?,
    onOpen: (MediaItemModel) -> Unit,
    miniPlayer: MiniPlayerHooks,
    /** The player or another page lies over it: the streams wait, or both would be heard. */
    covered: Boolean = false
) {
    PageScaffold(title = "Multiview", onBack = nav.back, miniPlayer = miniPlayer, maxContentWidth = androidx.compose.ui.unit.Dp.Unspecified) {
        if (service == null) return@PageScaffold
        val streams = remember(route) { route.items.distinctBy { it.id }.take(MULTIVIEW_MAX) }
        val isCovered by androidx.compose.runtime.rememberUpdatedState(covered)
        LaunchedEffect(covered) { if (!covered) service.closePlayback() }
        // Guests of each other: no audio focus at the start, so starting one tile never pauses another.
        // Only the audible tile takes it (below), so calls and other apps are respected.
        val players = remember(streams) { streams.map { service.createShortsPlayer(handleAudioFocus = false) } }
        DisposableEffect(players) { onDispose { players.forEach { runCatching { it.release() } } } }
        var audible by remember { mutableIntStateOf(0) }
        val errors = remember { androidx.compose.runtime.mutableStateMapOf<Int, String>() }
        // Tapping a failed tile fetches its stream again.
        val attempts = remember { androidx.compose.runtime.mutableStateMapOf<Int, Int>() }
        DisposableEffect(players) {
            val listeners = players.mapIndexed { index, player ->
                object : androidx.media3.common.Player.Listener {
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        errors[index] = "This stream stopped"
                    }
                }.also { player.addListener(it) }
            }
            onDispose { players.forEachIndexed { i, p -> runCatching { p.removeListener(listeners[i]) } } }
        }
        streams.forEachIndexed { index, stream ->
            LaunchedEffect(stream.id, attempts[index]) {
                errors.remove(index)
                val resolved = YouTubeRepository.resolveStream(stream.sourceUrl.ifBlank { stream.watchUrl }).getOrElse {
                    errors[index] = com.nexusstream.app.ui.components.FriendlyError.message(it)
                    return@LaunchedEffect
                }
                val source = service.buildLiveSource(resolved, stream.id)
                if (source == null) {
                    errors[index] = "No playable stream"
                    return@LaunchedEffect
                }
                val player = players[index]
                player.repeatMode = androidx.media3.common.Player.REPEAT_MODE_OFF
                player.setMediaSource(source)
                player.prepare()
                player.playWhenReady = !isCovered
            }
        }
        LaunchedEffect(covered, players) { players.forEach { it.playWhenReady = !covered } }
        LaunchedEffect(audible, players) {
            // Let go of audio focus on the silent tiles before the audible one asks for it.
            players.forEachIndexed { i, p ->
                p.volume = if (i == audible) 1f else 0f
                if (i != audible) p.setAudioAttributes(p.audioAttributes, false)
            }
            players.getOrNull(audible)?.let { it.setAudioAttributes(it.audioAttributes, true) }
        }
        // The screen stays on while watching; leaving the app pauses every tile.
        val view = androidx.compose.ui.platform.LocalView.current
        DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
        val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, players) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_STOP -> players.forEach { it.playWhenReady = false }
                    androidx.lifecycle.Lifecycle.Event.ON_START -> players.forEach { it.playWhenReady = !isCovered }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        val rows = streams.indices.chunked(2)
        Column(modifier = Modifier.fillMaxSize().background(Color.Black).padding(2.dp)) {
            rows.forEach { row ->
                Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    row.forEach { index ->
                        val stream = streams[index]
                        val selected = index == audible
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(2.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(if (selected) 2.dp else 0.dp, if (selected) OriginalColors.Red else Color.Transparent, RoundedCornerShape(8.dp))
                                .clickable {
                                    audible = index
                                    if (errors[index] != null) attempts[index] = (attempts[index] ?: 0) + 1
                                    // A call or another app may have paused it.
                                    else players[index].playWhenReady = true
                                }
                                .semantics { contentDescription = "${stream.title}${if (selected) ", playing sound" else ", tap to hear"}" }
                        ) {
                            VideoSurface(player = players[index], fill = false, exclusive = false, modifier = Modifier.fillMaxSize())
                            errors[index]?.let { message ->
                                Text("$message\nTap to try again", color = Color.White, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(8.dp))
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .fillMaxWidth()
                                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                                    .padding(6.dp)
                            ) {
                                if (selected) {
                                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(stream.title, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Icon(
                                    Icons.Rounded.OpenInFull, "Open ${stream.title}", tint = Color.White,
                                    modifier = Modifier.size(28.dp).clip(CircleShape).clickable { onOpen(stream) }.padding(6.dp)
                                )
                            }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
