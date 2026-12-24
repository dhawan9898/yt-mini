package com.nexusstream.app.ui.youtube

import com.nexusstream.app.ui.components.LoadMoreFeedback
import com.nexusstream.app.ui.theme.statusBarFade
import com.nexusstream.app.ui.components.FLOATING_INSET
import com.nexusstream.app.ui.components.FloatingBarShape
import com.nexusstream.app.ui.theme.glassTile
import com.nexusstream.app.ui.theme.edgeHairline
import com.nexusstream.app.ui.theme.rememberScrollEdge
import com.nexusstream.app.ui.theme.rememberScrollEdgeFrost
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.nexusstream.app.ui.theme.GlassIconButton as IconButton
import com.nexusstream.app.ui.theme.GlassMotion
import com.nexusstream.app.ui.theme.GlassWeight
import com.nexusstream.app.ui.theme.LocalChromePadding
import com.nexusstream.app.ui.theme.glassBackdrop
import com.nexusstream.app.ui.theme.liquidGlass
import com.nexusstream.app.ui.theme.plus
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import dev.chrisbanes.haze.HazeState
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.nexusstream.app.media.MediaPlaybackService
import com.nexusstream.app.data.GoogleAccount
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.outlined.Settings
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.nexusstream.app.data.TakeoutParsing
import com.nexusstream.app.data.DownloadRepository
import coil.compose.AsyncImage
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.VideoCall
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.clickable
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import com.nexusstream.app.ui.components.Notices
import android.net.Uri
import android.content.Context
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.data.Paged
import com.nexusstream.app.data.YouTubeRepository
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.Route
import com.nexusstream.app.ui.YouTubeNav
import com.nexusstream.app.ui.components.BottomNavEntry
import com.nexusstream.app.ui.components.FeedState
import com.nexusstream.app.ui.components.OnReachEnd
import com.nexusstream.app.ui.components.AppDock
import com.nexusstream.app.ui.components.DOCK_PLAYER_HEIGHT
import com.nexusstream.app.ui.components.DOCK_SPACE
import com.nexusstream.app.ui.components.DockPlayer
import com.nexusstream.app.ui.components.foldingRow
import com.nexusstream.app.ui.theme.auraBackground
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.statusBars
import com.nexusstream.app.ui.components.FloatingMiniPlayer
import com.nexusstream.app.model.PlaybackMode
import androidx.compose.ui.zIndex
import com.nexusstream.app.ui.components.OriginalColors
import com.nexusstream.app.ui.components.OriginalEmptyState
import com.nexusstream.app.ui.components.OriginalError
import com.nexusstream.app.ui.components.OriginalFilterChips
import com.nexusstream.app.ui.components.OriginalLoading
import com.nexusstream.app.ui.components.OriginalMiniPlayer
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * YouTube home: Home feed (infinite scroll, pull-to-refresh, personalised with your
 * subscriptions and watch history), Shorts, Subscriptions and You tabs, and a bottom nav.
 * Games are intentionally not shown.
 */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouTubeHomeScreen(
    currentPlayingItem: MediaItemModel?,
    isPlaying: Boolean,
    onSelectVideo: (MediaItemModel, List<MediaItemModel>) -> Unit,
    onExpandPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClosePlayer: () -> Unit,
    nav: YouTubeNav,
    playbackService: MediaPlaybackService?,
    modifier: Modifier = Modifier,
    /** The Premium logo at the top switches to YT Music, as in the YouTube app. */
    onSwitchApp: () -> Unit = {},
    /** The player sheet covers this screen: no mini player of its own until it is minimised. */
    playerOpen: Boolean = false,
    /** Pages (search, channel...) cover this screen; Back belongs to them then. */
    pagesOpen: Boolean = false
) {
    // Saveable, so switching to YT Music and back returns to the same tab and topic.
    var selectedCategory by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("All") }
    // An app shortcut may ask for a tab before Home exists: start on it, with no flash of the feed.
    var selectedTab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(com.nexusstream.app.LaunchRequests.homeTab.value ?: 0) }
    val requestedTab by com.nexusstream.app.LaunchRequests.homeTab.collectAsState()
    LaunchedEffect(requestedTab) {
        requestedTab?.let { selectedTab = it; com.nexusstream.app.LaunchRequests.homeTab.value = null }
    }
    var reloadKey by remember { mutableStateOf(0) }
    var forceRefresh by remember { mutableStateOf(false) }
    /** A refresh the app started itself: the current list stays up until the new one arrives. */
    var quietRefresh by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var cursor by remember { mutableStateOf(YouTubeRepository.cachedVideoFeed(selectedCategory)) }
    // Cold start: the feed saved on disk last time shows at once while the fresh one loads.
    var showingSnapshot by remember { mutableStateOf(false) }
    var feed by remember {
        mutableStateOf<FeedState<List<MediaItemModel>>>(
            cursor?.let { FeedState.Data(it.items) }
                ?: YouTubeRepository.homeSnapshot(selectedCategory)?.let { showingSnapshot = true; FeedState.Data(it) }
                ?: FeedState.Loading
        )
    }
    val hidden by LibraryRepository.hidden.collectAsState()
    // "Hide watched videos" in Settings leaves out videos watched to the end.
    val hideWatched by com.nexusstream.app.data.AppSettings.hideWatched.collectAsState()
    LaunchedEffect(Unit) { com.nexusstream.app.data.WatchedVideos.ensureLoaded() }
    val watchedIds by com.nexusstream.app.data.WatchedVideos.ids.collectAsState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyGridState()
    ScrollToTopOnChange(selectedCategory) { listState.scrollToItem(0) }

    // Loads page one. Cached feeds (kept until the app process ends) show instantly;
    // Retry and pull-to-refresh set forceRefresh to bypass the cache.
    val signedIn by GoogleAccount.signedIn.collectAsState()
    val homeContext = LocalContext.current
    LaunchedEffect(selectedCategory, reloadKey, signedIn) {
        val force = forceRefresh
        forceRefresh = false
        val cached = if (force) null else YouTubeRepository.cachedVideoFeed(selectedCategory)
        if (cached != null) {
            cursor = cached
            feed = FeedState.Data(cached.items)
            // A pull still spinning from the topic left behind ends here: its load was cancelled.
            refreshing = false
            return@LaunchedEffect
        }
        // A snapshot on screen stays up until the fresh feed arrives (it is replaced, not blanked).
        val quiet = quietRefresh || (showingSnapshot && !force)
        quietRefresh = false
        if (!refreshing && !quiet) feed = FeedState.Loading
        YouTubeRepository.videoFeedPaged(selectedCategory, personalChannels(), refresh = force)
            .onSuccess {
                cursor = it
                feed = FeedState.Data(it.items)
                // Swapping a snapshot for the live feed keeps the reading position if the user
                // already scrolled; a quiet refresh of a stale feed starts from the top.
                if (quiet && !showingSnapshot) runCatching { listState.scrollToItem(0) }
                showingSnapshot = false
            }
            .onFailure {
                // Keep showing the old list if a pull-to-refresh fails, but say why it didn't change.
                if (feed !is FeedState.Data) feed = FeedState.Error(com.nexusstream.app.ui.components.FriendlyError.message(it))
                else if (force && !quiet) Notices.show(homeContext, com.nexusstream.app.ui.components.FriendlyError.message(it))
            }
        refreshing = false
    }

    // Back in the app after a while: fresh recommendations, as the YouTube app does. Only when the
    // feed is near the top, so it never replaces a list someone is in the middle of reading.
    val homeLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(homeLifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START &&
                selectedTab == 0 && feed is FeedState.Data && listState.firstVisibleItemIndex < 4 &&
                YouTubeRepository.isVideoFeedStale(selectedCategory)
            ) {
                quietRefresh = true
                forceRefresh = true
                reloadKey++
            }
        }
        homeLifecycle.lifecycle.addObserver(observer)
        onDispose { homeLifecycle.lifecycle.removeObserver(observer) }
    }

    val loadMoreContext = androidx.compose.ui.platform.LocalContext.current
    fun loadMore() {
        val current = cursor ?: return
        if (!current.hasMore || loadingMore) return
        loadingMore = true
        scope.launch {
            try {
                current.next().onSuccess { next ->
                    // A topic chip tapped (or a refresh) while this page loaded: it belongs to the old list.
                    if (cursor !== current) return@onSuccess
                    val existing = (feed as? FeedState.Data)?.value.orEmpty()
                    feed = FeedState.Data((existing + next.items).distinctBy { it.id })
                    cursor = next
                }.onFailure { LoadMoreFeedback.failed(loadMoreContext, it) }
            } finally {
                // Also when the screen is left mid-load, so the list never stays stuck "loading".
                loadingMore = false
            }
        }
    }

    // Signed in: the account's own Home topic chips; otherwise general topics.
    val accountChips by YouTubeRepository.homeChips.collectAsState()
    val categories = remember(accountChips, selectedCategory) {
        val base = accountChips.map { it.first }.ifEmpty { listOf("All", "Music", "Gaming", "News", "Sports", "Live", "Learning", "Podcasts") }
        if (selectedCategory in base) base else base + selectedCategory
    }
    var showExplore by remember { mutableStateOf(false) }
    val navEntries = remember {
        listOf(
            BottomNavEntry("Home", Icons.Outlined.Home, Icons.Filled.Home),
            BottomNavEntry("Shorts", Icons.Outlined.Bolt, Icons.Filled.Bolt),
            BottomNavEntry("Subscriptions", Icons.Outlined.Subscriptions, Icons.Filled.Subscriptions),
            BottomNavEntry("You", Icons.Outlined.AccountCircle, Icons.Filled.AccountCircle)
        )
    }

    // Only the playback mode matters here. Reading the whole state recomposed all of Home (feed,
    // header, bars) on every position tick, several times a second, while anything played.
    val homeStateHolder = playbackService?.playbackState?.collectAsState()
    val homeVideoMode by remember(homeStateHolder) {
        androidx.compose.runtime.derivedStateOf { homeStateHolder?.value?.playbackMode == PlaybackMode.VIDEO }
    }
    // Settings: a minimised video floats as a window, or uses the bar above the tabs like audio.
    val floatingPref by com.nexusstream.app.data.AppSettings.floatingMiniPlayer.collectAsState()
    val floatsVideo = homeVideoMode && floatingPref
    val floatingVideo = currentPlayingItem != null && playbackService != null &&
        floatsVideo && selectedTab != 1 && !playerOpen && !pagesOpen
    // The bottom bar stays put while scrolling, like YouTube's: it used to slide away on every
    // scroll down, so switching tab first meant scrolling back up to find it.
    val navVisible = true
    // Like YouTube: Back on another tab returns to Home before it leaves the app, and tapping
    // Home again while on it scrolls the feed back to the top.
    BackHandler(enabled = selectedTab != 0 && !playerOpen && !pagesOpen) { selectedTab = 0 }
    val fold = com.nexusstream.app.ui.components.rememberHeaderFold()
    LaunchedEffect(selectedTab, selectedCategory) { fold.open() }
    val selectTab: (Int) -> Unit = { index ->
        if (index == 0 && selectedTab == 0) scope.launch {
            launch { fold.open() }
            listState.animateScrollToItem(0)
        }
        selectedTab = index
    }
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Wide screens get a side rail instead of the floating bottom bar.
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= com.nexusstream.app.ui.components.RAIL_MIN_WIDTH_DP
    val navSpace = if (wide) navBarInset else DOCK_SPACE + navBarInset

    // Glass chrome: the header (with the topic chips) and the bottom bar float over the feed and
    // blur it as it scrolls underneath.
    val backdrop = remember { HazeState() }
    val density = LocalDensity.current
    // The open header, from its parts: it folds while scrolling, but lists always start below the
    // whole of it. The chips are only on Home.
    var titleRowHeight by remember { mutableStateOf(56.dp) }
    var chipsHeight by remember { mutableStateOf(52.dp) }
    val statusInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val plainHeader = statusInset + 12.dp + titleRowHeight
    val headerHeight = plainHeader + chipsHeight
    // Clear glass at the top of the feed, frosting over as it scrolls under the header (iOS).
    val scrollEdge = rememberScrollEdge()
    val frost = rememberScrollEdgeFrost(scrollEdge)
    LaunchedEffect(selectedCategory) { scrollEdge.reset() }
    // Scrolled back to the top by code (tapping Home, a quiet refresh): clear the glass again.
    val feedAtTop by remember { androidx.compose.runtime.derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 } }
    LaunchedEffect(feedAtTop, selectedTab) { if (feedAtTop && selectedTab == 0) scrollEdge.reset() }
    val pullState = rememberPullToRefreshState()

    // Muted inline playback: the first card that comes to rest fully in view plays silently in
    // place of its thumbnail, as in the YouTube app. Off while anything else plays or covers the
    // feed, in the background, and with Data saver.
    val dataSaver by com.nexusstream.app.data.AppSettings.dataSaver.collectAsState()
    // A moment after Home is up, the first Shorts are made ready, so opening the tab is instant.
    LaunchedEffect(dataSaver) {
        kotlinx.coroutines.delay(1_500)
        if (!dataSaver) runCatching {
            YouTubeRepository.warmUpShorts(
                LibraryRepository.subscriptions.value.map { it.channelUrl } +
                    LibraryRepository.watchHistory().map { it.channelUrl }.distinct().take(6)
            )
        }
    }
    val homeResumed by homeLifecycle.lifecycle.currentStateFlow.collectAsState()
    val previewAllowed = selectedTab == 0 && !playerOpen && !pagesOpen && !isPlaying && !dataSaver &&
        homeResumed.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    var previewId by remember { mutableStateOf<String?>(null) }
    val currentFeed by androidx.compose.runtime.rememberUpdatedState(feed)
    LaunchedEffect(previewAllowed) {
        if (!previewAllowed) {
            previewId = null
            InlinePreview.stop()
            return@LaunchedEffect
        }
        androidx.compose.runtime.snapshotFlow {
            if (listState.isScrollInProgress) return@snapshotFlow null
            val info = listState.layoutInfo
            val top = with(density) { headerHeight.toPx() } - 4f
            val bottom = info.viewportSize.height - with(density) { (DOCK_SPACE + 8.dp).toPx() }
            info.visibleItemsInfo.firstOrNull { cell ->
                val y = cell.offset.y - info.viewportStartOffset
                (cell.key as? String)?.startsWith("yt_") == true &&
                    y >= top && y + cell.size.width * 9f / 16f <= bottom
            }?.key as? String
        }.distinctUntilChanged().collectLatest { key ->
            if (key == null) {
                previewId = null
                InlinePreview.stop()
                return@collectLatest
            }
            val id = key.removePrefix("yt_")
            // A short pause, so a quick fling doesn't start videos it only flies past.
            kotlinx.coroutines.delay(700)
            val item = (currentFeed as? FeedState.Data)?.value?.firstOrNull { it.id == id } ?: return@collectLatest
            previewId = id
            runCatching { InlinePreview.play(homeContext, item) }
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { InlinePreview.stop() } }

    Row(modifier = modifier.fillMaxSize().background(OriginalColors.YouTubeBackground)) {
    if (wide) com.nexusstream.app.ui.components.SideNavRail(navEntries, selectedTab, onSelect = selectTab)
    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
        val inbox by LibraryRepository.inbox.collectAsState()
        val inboxSeenAt by LibraryRepository.inboxSeenAtMs.collectAsState()
        val floatingBottom by animateDpAsState(
            targetValue = if (navVisible) navSpace else navBarInset,
            animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
            label = "FloatingBottom"
        )
        // The audio mini player sits on top of the bar, so lists leave room for both.
        val bottomSpace = navSpace + if (currentPlayingItem != null && !floatsVideo) DOCK_PLAYER_HEIGHT + 2.dp else 0.dp
        val chrome = PaddingValues(top = if (selectedTab == 0) headerHeight else plainHeader, bottom = bottomSpace)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .glassBackdrop(backdrop)
                .auraBackground()
                .nestedScroll(scrollEdge.connection)
        ) {
            CompositionLocalProvider(
                LocalChromePadding provides chrome,
                com.nexusstream.app.ui.components.LocalOpenDownloads provides { nav.open(Route.Downloads) }
            ) {
            PopInFromCorner(visible = floatingVideo, modifier = Modifier.zIndex(2f)) {
            if (currentPlayingItem != null && playbackService != null) {
                FloatingMiniPlayer(
                    item = currentPlayingItem,
                    playbackService = playbackService,
                    onExpand = onExpandPlayer,
                    onClose = onClosePlayer,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(top = plainHeader, end = 12.dp, bottom = floatingBottom + 12.dp)
                )
            }
            }
            com.nexusstream.app.ui.components.TabSwitcher(selectedTab, Modifier.fillMaxSize()) { tab ->
            when (tab) {
                // Shorts fill the whole screen, under the status bar too (light status icons), as on YouTube.
                1 -> Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                    com.nexusstream.app.ui.theme.SystemBarIcons(lightIcons = true)
                    ShortsScreen(
                        playbackService = playbackService,
                        onOpenChannel = { nav.openChannelOf(it) },
                        bottomInset = navSpace,
                        covered = pagesOpen || playerOpen
                    )
                }
                2 -> Box(modifier = Modifier.fillMaxSize().padding(top = plainHeader)) {
                    SubscriptionsTab(nav = nav, onSelectVideo = onSelectVideo)
                }
                3 -> CompositionLocalProvider(LocalChromePadding provides PaddingValues(top = plainHeader, bottom = bottomSpace)) {
                    YouTab(nav = nav, onSelectVideo = onSelectVideo)
                }
                else -> PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = {
                        refreshing = true
                        forceRefresh = true
                        reloadKey++
                    },
                    state = pullState,
                    indicator = {
                        PullToRefreshDefaults.Indicator(
                            state = pullState,
                            isRefreshing = refreshing,
                            containerColor = OriginalColors.Chip,
                            color = OriginalColors.TextPrimary,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = headerHeight)
                        )
                    },
                    modifier = Modifier.fillMaxSize().nestedScroll(fold.connection)
                ) {
                    com.nexusstream.app.ui.components.FeedSwitcher(feed, Modifier.fillMaxSize()) { state -> when (state) {
                        is FeedState.Loading -> com.nexusstream.app.ui.components.VideoFeedSkeleton(contentPadding = chrome)
                        is FeedState.Error -> OriginalError(
                            message = state.message,
                            onRetry = {
                                forceRefresh = true
                                reloadKey++
                            },
                            modifier = Modifier.padding(chrome)
                        )
                        is FeedState.Data -> {
                            val visible = remember(state.value, hidden, hideWatched, watchedIds) {
                                state.value.filter { it.id !in hidden.videoIds && it.artistOrChannel !in hidden.channels }
                                    .let { list -> if (hideWatched) com.nexusstream.app.data.WatchedVideos.withoutWatched(list, { it.id }, watchedIds) else list }
                            }
                            if (visible.isEmpty()) {
                                ScrollableEmptyState("Nothing here", "No videos found. Pull down to refresh.", Modifier.padding(chrome))
                                // Everything on the loaded pages is hidden or watched: look a few pages further.
                                var emptyLoads by remember(selectedCategory) { mutableStateOf(0) }
                                LaunchedEffect(state.value.size) {
                                    if (state.value.isNotEmpty() && emptyLoads < 3) { emptyLoads++; loadMore() }
                                }
                            } else {
                                // One column on phones; on tablets as many 340 dp cards as fit beside the rail.
                                val feedColumns = com.nexusstream.app.ui.components.gridColumnsFor(
                                    com.nexusstream.app.ui.components.windowWidthDp() - (if (wide) 80 else 0),
                                    com.nexusstream.app.ui.components.VIDEO_CELL_MIN_DP
                                )
                                val unfinished by rememberUnfinishedVideos()
                                val gridInset = if (feedColumns > 1) 12.dp else 0.dp
                                LazyVerticalGrid(
                                    state = listState,
                                    columns = GridCells.Fixed(feedColumns),
                                    contentPadding = PaddingValues(start = gridInset, end = gridInset, top = headerHeight + 6.dp, bottom = bottomSpace + 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    val cells = visible.distinctBy { it.id }
                                    // YouTube's Home mixes shelves into the feed: Shorts, Live now and
                                    // Posts from your channels (on "All" only; topic feeds stay plain).
                                    val withShelves = selectedCategory == "All"
                                    fun videoCells(from: Int, until: Int) {
                                        val slice = cells.subList(from.coerceAtMost(cells.size), until.coerceAtMost(cells.size))
                                        items(slice, key = { "yt_${it.id}" }) { video ->
                                            YouTubeVideoCard(
                                                item = video,
                                                onClick = { onSelectVideo(video, visible) },
                                                onChannelClick = video.channelUrl.takeIf { it.isNotBlank() }
                                                    ?.let { { nav.openChannelOf(video) } },
                                                previewing = previewAllowed && video.id == previewId,
                                                modifier = Modifier.animateItem()
                                            )
                                        }
                                    }
                                    if (withShelves) {
                                        // Shelves start on a fresh line, so a row of cards is never left half empty.
                                        val shortsAt = com.nexusstream.app.ui.components.roundUpToRow(SHORTS_SHELF_AFTER, feedColumns)
                                        val liveAt = com.nexusstream.app.ui.components.roundUpToRow(LIVE_SHELF_AFTER, feedColumns)
                                        val postsAt = com.nexusstream.app.ui.components.roundUpToRow(POSTS_SHELF_AFTER, feedColumns)
                                        videoCells(0, feedColumns)
                                        // Left out, not empty: an empty cell would still get the space between cells.
                                        if (unfinished.isNotEmpty()) {
                                            item(key = "shelf_continue", span = { GridItemSpan(maxLineSpan) }) {
                                                ContinueWatchingShelf(unfinished, nav, onSelectVideo)
                                            }
                                        }
                                        videoCells(feedColumns, shortsAt)
                                        item(key = "shelf_shorts", span = { GridItemSpan(maxLineSpan) }) { HomeShortsShelf(onOpenShorts = { selectTab(1) }) }
                                        videoCells(shortsAt, liveAt)
                                        item(key = "shelf_live", span = { GridItemSpan(maxLineSpan) }) { HomeLiveShelf(nav, onSelectVideo) }
                                        videoCells(liveAt, postsAt)
                                        item(key = "shelf_posts", span = { GridItemSpan(maxLineSpan) }) { HomePostsShelf(nav, onSelectVideo) }
                                        videoCells(postsAt, cells.size)
                                    } else {
                                        videoCells(0, cells.size)
                                    }
                                    if (loadingMore) {
                                        item(key = "loading_more", span = { GridItemSpan(maxLineSpan) }) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(16.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                CircularProgressIndicator(
                                                    color = OriginalColors.TextPrimary,
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                OnReachEnd(listState) { loadMore() }
                            }
                        }
                    } }
                }
            }
            }
            }
        }

        // Shorts is full screen: no header or chips there.
        androidx.compose.animation.AnimatedVisibility(
            visible = selectedTab != 1,
            enter = fadeIn(GlassMotion.smooth()) + slideInVertically(GlassMotion.smooth()) { -it / 2 },
            exit = fadeOut(GlassMotion.snappy()) + slideOutVertically(GlassMotion.smooth()) { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // A floating glass capsule, clear of the screen edges, over a fade that veils
                    // what scrolls under the status bar.
                    .statusBarFade(frost)
                    .statusBarsPadding()
                    .padding(horizontal = FLOATING_INSET, vertical = 6.dp)
                    .liquidGlass(FloatingBarShape, backdrop, GlassWeight.Bar, clarity = 1f - frost)
            ) {
                Box(
                    Modifier.foldingRow(fold)
                        .onSizeChanged { titleRowHeight = with(density) { it.height.toDp() } }
                ) {
                YouTubeHeader(
                    unreadCount = inbox.count { it.publishedAtMs > inboxSeenAt },
                    onNotifications = { nav.open(Route.Notifications) },
                    // Create: uploading needs an account, so signed-out taps go to sign in first.
                    onCreate = { nav.open(if (com.nexusstream.app.data.GoogleAccount.isSignedIn()) Route.Upload else Route.SignIn) },
                    onSearch = nav.openSearch,
                    onLogo = onSwitchApp
                )
                }
                AnimatedVisibility(
                    visible = selectedTab == 0,
                    enter = expandVertically(GlassMotion.smooth()) + fadeIn(GlassMotion.smooth()),
                    exit = shrinkVertically(GlassMotion.smooth()) + fadeOut(GlassMotion.snappy())
                ) {
                    Box(Modifier.onSizeChanged { chipsHeight = with(density) { it.height.toDp() } }) {
                    OriginalFilterChips(
                        labels = categories,
                        selected = selectedCategory,
                        onSelect = { selectedCategory = it },
                        unselectedColor = OriginalColors.Chip,
                        leadingIcon = Icons.Outlined.Explore,
                        onLeadingClick = { showExplore = true }
                    )
                    // Explore: YouTube's destination pages (Trending, Music, Gaming, News...).
                    androidx.compose.material3.DropdownMenu(
                        expanded = showExplore,
                        onDismissRequest = { showExplore = false },
                        shape = RoundedCornerShape(16.dp),
                        // Solid: a popup menu gets no blur behind it, so the see-through sheet colour
                        // left its labels floating over the feed's thumbnails.
                        containerColor = com.nexusstream.app.ui.theme.ThemeState.palette.surface,
                        shadowElevation = 8.dp
                    ) {
                        com.nexusstream.app.data.YouTubeWeb.exploreDestinations.forEach { (label, _) ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(label, color = OriginalColors.TextPrimary) },
                                onClick = { showExplore = false; selectedCategory = label }
                            )
                        }
                    }
                    }
                }
            }
        }

        // The dock: now playing and the tabs, floating over the scrolling content.
        AppDock(
            entries = navEntries,
            selectedIndex = selectedTab,
            onSelect = selectTab,
            player = currentPlayingItem?.takeIf { selectedTab != 1 && !floatsVideo }?.let {
                DockPlayer(
                    item = it,
                    isPlaying = isPlaying,
                    onExpand = onExpandPlayer,
                    onTogglePlay = onTogglePlayPause,
                    onClose = onClosePlayer,
                    // A docked video shows its live picture (Settings: floating mini player off), but
                    // not under the open player: the picture can only be in one place.
                    videoPlayer = if (homeVideoMode && !playerOpen) playbackService?.getPlayer() else null
                )
            },
            playbackService = playbackService,
            backdrop = backdrop,
            showTabs = !wide,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
    }
}

/** Subscriptions + the most-watched channels, used to mix personal uploads into the feed. */
private fun personalChannels(): List<String> {
    val subs = LibraryRepository.subscriptions.value.map { it.name }
    val watched = LibraryRepository.watchHistory()
        .groupingBy { it.artistOrChannel }.eachCount()
        .entries.sortedByDescending { it.value }.map { it.key }
    return (subs + watched).filter { it.isNotBlank() }.distinct().take(3)
}

@Composable
private fun YouTubeHeader(unreadCount: Int, onNotifications: () -> Unit, onCreate: () -> Unit, onSearch: () -> Unit, onLogo: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(start = 12.dp, end = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = "Switch to YouTube Music", onClick = onLogo)
                .padding(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(24.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(OriginalColors.Red),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = OriginalColors.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Premium",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = com.nexusstream.app.ui.theme.DisplayFamily,
                color = OriginalColors.TextPrimary,
                letterSpacing = (-0.6).sp
            )
        }

        Row {
            IconButton(onClick = onCreate) {
                Icon(Icons.Outlined.VideoCall, "Create", tint = OriginalColors.TextPrimary, modifier = Modifier.size(26.dp))
            }
            IconButton(onClick = onNotifications) {
                Box {
                    Icon(Icons.Outlined.Notifications, "Notifications", tint = OriginalColors.TextPrimary, modifier = Modifier.size(26.dp))
                    if (unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .clip(RoundedCornerShape(8.dp))
                                .background(OriginalColors.Red)
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = if (unreadCount > 9) "9+" else unreadCount.toString(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = OriginalColors.TextPrimary
                            )
                        }
                    }
                }
            }
            IconButton(onClick = onSearch) {
                Icon(Icons.Outlined.Search, "Search", tint = OriginalColors.TextPrimary, modifier = Modifier.size(26.dp))
            }
        }
    }
}

/**
 * You tab: recent history, then your library (history, playlists, downloads, Watch later, liked)
 * and an import from a Google Takeout export. Signed in, these mirror the YouTube account.
 */
@Composable
private fun YouTab(nav: YouTubeNav, onSelectVideo: (MediaItemModel, List<MediaItemModel>) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved by LibraryRepository.saved.collectAsState()
    val downloads by LibraryRepository.downloads.collectAsState()
    val allHistory by LibraryRepository.history.collectAsState()
    val history = remember(allHistory) { LibraryRepository.watchHistory(allHistory) }
    val liked by LibraryRepository.liked.collectAsState()
    val playlists by LibraryRepository.playlists.collectAsState()
    val pendingDownloads by DownloadRepository.pending.collectAsState()
    LaunchedEffect(Unit) { LibraryRepository.syncAccount() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                // A huge or malformed export must end in a message, never a crash.
                val message = withContext(Dispatchers.IO) {
                    runCatching { importTakeoutFile(context, uri) }.getOrElse { "Couldn't import that file." }
                }
                Notices.show(context, message)
            }
        }
    }

    val signedIn by GoogleAccount.signedIn.collectAsState()
    val userProfile by GoogleAccount.userProfile.collectAsState()

    LazyColumn(
        contentPadding = LocalChromePadding.current.plus(top = 8.dp, bottom = 8.dp),
        // A centred column on tablets, so the rows don't stretch across the screen.
        modifier = Modifier.fillMaxSize().wrapContentWidth().widthIn(max = com.nexusstream.app.ui.components.PAGE_MAX_WIDTH)
    ) {
        item(key = "user_account_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { nav.open(Route.SignIn) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(OriginalColors.Chip),
                    contentAlignment = Alignment.Center
                ) {
                    val avatar = userProfile?.avatarUrl.orEmpty()
                    if (avatar.isNotEmpty()) {
                        AsyncImage(
                            model = avatar,
                            contentDescription = userProfile?.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = OriginalColors.TextPrimary,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (signedIn) (userProfile?.displayName ?: "Google User") else "Sign in",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = com.nexusstream.app.ui.theme.DisplayFamily,
                        color = OriginalColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (signedIn) (userProfile?.email ?: "Connected") else "Sign in with Google",
                        fontSize = 13.sp,
                        color = OriginalColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .glassTile(RoundedCornerShape(16.dp), fill = if (signedIn) null else Color.White)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (signedIn) "Manage" else "Sign in",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (signedIn) OriginalColors.TextPrimary else Color.Black
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        if (history.isNotEmpty()) {
            item(key = "history_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "History",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = com.nexusstream.app.ui.theme.DisplayFamily,
                        color = OriginalColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "View all",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = OriginalColors.Accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { nav.open(Route.History) }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
            item(key = "history_strip") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(history.distinctBy { it.id }.take(10), key = { "hs_${it.id}" }) { video ->
                        Column(
                            modifier = Modifier
                                .width(176.dp)
                                .clickable { onSelectVideo(video, history) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(OriginalColors.Chip)
                            ) {
                                if (video.artworkUrl.isNotEmpty()) {
                                    AsyncImage(
                                        model = video.artworkUrl,
                                        contentDescription = video.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                WatchedBar(video.id, Modifier.align(Alignment.BottomStart))
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = video.title,
                                fontSize = 13.sp,
                                color = OriginalColors.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = video.artistOrChannel,
                                fontSize = 12.sp,
                                color = OriginalColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            item(key = "history_gap") { Spacer(modifier = Modifier.height(8.dp)) }
        }

        // The library as tiles, two (on tablets three) to a row: bigger targets, all in view at once.
        item(key = "library_tiles") {
            // Clips saved on this device work signed out too; the page links to the account's clips.
            val clips by LibraryRepository.clips.collectAsState()
            val tiles = listOf(
                LibraryTile(Icons.Outlined.History, "History", history.size, Route.History),
                LibraryTile(Icons.Outlined.WatchLater, "Watch later", saved.size, Route.WatchLater),
                LibraryTile(Icons.Outlined.PlaylistPlay, "Playlists", playlists.size, Route.Playlists),
                LibraryTile(Icons.Outlined.ThumbUp, "Liked videos", LibraryRepository.likedVideos(liked).size, Route.Liked),
                LibraryTile(Icons.Outlined.FileDownload, "Downloads", downloads.size + pendingDownloads.size, Route.Downloads),
                LibraryTile(Icons.Outlined.ContentCut, "Your clips", clips.size, Route.Clips)
            )
            val columns = if (com.nexusstream.app.ui.components.isWideWindow()) 3 else 2
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tiles.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                        row.forEach { tile -> LibraryTileCard(tile, Modifier.weight(1f).fillMaxHeight()) { nav.open(tile.route) } }
                    }
                }
            }
        }
        if (com.nexusstream.app.data.GoogleAccount.isSignedIn()) {
            item(key = "row_movies") {
                LibraryRow(Icons.Outlined.Movie, "Your movies", null) {
                    nav.open(Route.AccountFeed("FEstorefront", "Your movies", "Movies and shows you buy or rent on YouTube show up here."))
                }
            }
        }
        if (com.nexusstream.app.data.GoogleAccount.isSignedIn()) {
            // YouTube's Create button: the upload page existed but nothing opened it.
            item(key = "row_upload") { LibraryRow(Icons.Outlined.VideoCall, "Upload a video", null) { nav.open(Route.Upload) } }
        }
        item(key = "row_time") { LibraryRow(Icons.Outlined.Timer, "Time watched", null) { nav.open(Route.TimeWatched) } }
        item(key = "row_settings") { LibraryRow(Icons.Outlined.Settings, "Settings", null) { nav.open(Route.Settings) } }
        item(key = "row_import") {
            LibraryRow(Icons.Outlined.FileUpload, "Import from Google Takeout", null) { picker.launch("*/*") }
        }
    }
}

private class LibraryTile(val icon: ImageVector, val title: String, val count: Int, val route: Route)

@Composable
private fun LibraryTileCard(tile: LibraryTile, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .glassTile(shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Icon(tile.icon, contentDescription = null, tint = OriginalColors.Accent, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.height(18.dp))
        Column {
            Text(tile.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = OriginalColors.TextPrimary)
            Text(if (tile.count == 0) "Empty" else tile.count.toString(), fontSize = 13.sp, color = OriginalColors.TextSecondary)
        }
    }
}

@Composable
private fun LibraryRow(icon: ImageVector, title: String, count: Int?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = OriginalColors.TextPrimary, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(20.dp))
        Text(text = title, fontSize = 16.sp, color = OriginalColors.TextPrimary, modifier = Modifier.weight(1f))
        if (count != null) {
            Text(text = count.toString(), fontSize = 14.sp, color = OriginalColors.TextSecondary)
        }
    }
}

/**
 * Imports a file from a Google Takeout export: watch-history.json (a JSON list) or
 * subscriptions.csv. Runs off the main thread; returns a message to show the user.
 */
private fun importTakeoutFile(context: Context, uri: Uri): String =
    // A file that is broken or far too large ends in a message, not a crash.
    runCatching { readTakeout(context, uri) }.getOrDefault("Couldn't read that file.")

private fun readTakeout(context: Context, uri: Uri): String {
    val text = runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    }.getOrNull() ?: return "Couldn't read that file."
    val trimmed = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
    return if (trimmed.startsWith("[")) {
        val items = TakeoutParsing.parseWatchHistory(trimmed)
        if (items.isEmpty()) {
            "No watch history found in that file."
        } else {
            "Imported ${LibraryRepository.importHistory(items)} videos into watch history."
        }
    } else {
        val subs = TakeoutParsing.parseSubscriptionsCsv(trimmed)
        if (subs.isEmpty()) {
            "Choose subscriptions.csv or watch-history.json from your Google Takeout export."
        } else {
            "Imported ${LibraryRepository.importSubscriptions(subs)} new subscriptions."
        }
    }
}

/** Pops the floating video window in from (and back into) the bottom-end corner with a spring. */
@Composable
private fun PopInFromCorner(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(GlassMotion.smooth()) + androidx.compose.animation.scaleIn(spring(dampingRatio = 0.7f, stiffness = 380f), initialScale = 0.6f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f)),
        exit = fadeOut(GlassMotion.smooth()) + androidx.compose.animation.scaleOut(GlassMotion.smooth(), targetScale = 0.7f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f)),
        modifier = modifier
    ) { content() }
}
