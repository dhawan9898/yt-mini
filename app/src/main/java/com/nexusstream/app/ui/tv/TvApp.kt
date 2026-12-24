package com.nexusstream.app.ui.tv

import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.data.SearchResult
import com.nexusstream.app.data.SearchType
import com.nexusstream.app.data.WatchPositions
import com.nexusstream.app.data.YouTubeRepository
import com.nexusstream.app.media.MediaPlaybackService
import com.nexusstream.app.model.MediaContentType
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.model.PlaybackMode
import com.nexusstream.app.ui.components.VideoSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** True on Android TV / Google TV (a leanback device or a TV UI mode). */
fun isTvDevice(context: Context): Boolean {
    val pm = context.packageManager
    if (pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)) return true
    val ui = context.getSystemService(Context.UI_MODE_SERVICE) as? android.app.UiModeManager
    return ui?.currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
}

/** The 10-foot palette: dark, high contrast, readable from the sofa. */
private object Tv {
    val Background = Color(0xFF0F0F0F)
    val Surface = Color(0xFF1F1F1F)
    val Text = Color(0xFFF1F1F1)
    val Secondary = Color(0xFFAAAAAA)
    val Focus = Color.White
    val Red = Color(0xFFFF0033)
}

private enum class TvSection(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Outlined.Home),
    SUBSCRIPTIONS("Subscriptions", Icons.Outlined.Subscriptions),
    SEARCH("Search", Icons.Outlined.Search),
    LIBRARY("Library", Icons.Outlined.VideoLibrary),
    MUSIC("Music", Icons.Outlined.LibraryMusic)
}

/** One row of cards on a TV page. */
private data class TvRow(val title: String, val items: List<MediaItemModel>)

/** How long a page's rows are shown again before they are fetched anew. */
private const val TV_PAGE_TTL_MS = 10 * 60_000L

/** What one side-menu page has loaded, kept while the remote moves around the menu. */
private class TvPage {
    var rows by mutableStateOf<List<TvRow>?>(null)
    /** Why the last load brought nothing; shown with a Try again button. */
    var error by mutableStateOf<String?>(null)
    /** Raised by Try again: the page's effect is keyed on it. */
    var reload by mutableIntStateOf(0)
    /** What [rows] were loaded for, or null while they need loading. */
    var loadedFor: Any? = null
    private var loadedAtMs = 0L

    fun isFresh(key: Any) = loadedFor == key && SystemClock.elapsedRealtime() - loadedAtMs < TV_PAGE_TTL_MS

    fun loaded(key: Any) {
        loadedFor = key
        loadedAtMs = SystemClock.elapsedRealtime()
    }

    /** Nothing arrived: keep what is already on screen, otherwise say so. */
    fun failed(message: String, partial: List<TvRow> = emptyList()) {
        if (rows.orEmpty().all { it.items.isEmpty() }) {
            rows = partial
            error = message
        }
    }

    fun retry() {
        rows = null
        error = null
        loadedFor = null
        reload++
    }
}

/** The search box, the last search and its results. */
private class TvSearchState {
    var text by mutableStateOf("")
    var query by mutableStateOf<String?>(null)
    val page = TvPage().apply { rows = emptyList() }
}

/** The card the remote was last on, so closing the player returns to it. */
private class TvFocusMemory {
    var card: FocusRequester? = null
}

private val LocalTvFocus = staticCompositionLocalOf { TvFocusMemory() }

/**
 * The TV interface: a side menu (Home, Subscriptions, Search, Library, Music) and rows of large
 * cards, all driven by the remote's D-pad. Cards grow and get a white outline when focused, and
 * playing anything opens the full-screen player. Uses the same data and player as the phone app.
 */
@Composable
fun TvApp(
    service: MediaPlaybackService?,
    /** Something was started from outside (a YouTube link, a voice request): show the player. */
    openPlayer: Boolean = false,
    onPlayerOpened: () -> Unit = {}
) {
    var section by remember { mutableStateOf(TvSection.HOME) }
    var playerOpen by remember { mutableStateOf(false) }
    LaunchedEffect(openPlayer) {
        if (openPlayer) {
            playerOpen = true
            onPlayerOpened()
        }
    }
    val menuFocus = remember { TvSection.entries.map { FocusRequester() } }
    var menuHasFocus by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { runCatching { menuFocus[0].requestFocus() } }
    // Held here, so moving along the side menu doesn't throw the pages away.
    val home = remember { TvPage() }
    val subscriptions = remember { TvPage() }
    val search = remember { TvSearchState() }
    val music = remember { TvPage() }
    val focusMemory = remember { TvFocusMemory() }
    var playerWasOpen by remember { mutableStateOf(false) }
    // The player took the focus with it: put it back on the card that was played.
    LaunchedEffect(playerOpen) {
        if (playerOpen) {
            playerWasOpen = true
        } else if (playerWasOpen) {
            playerWasOpen = false
            withFrameNanos { }
            val target = focusMemory.card ?: menuFocus[section.ordinal]
            runCatching { target.requestFocus() }
        }
    }
    // Try again removes its own button, so the focus goes to the menu entry of the page first.
    val retry: (TvPage) -> Unit = { page ->
        runCatching { menuFocus[section.ordinal].requestFocus() }
        page.retry()
    }
    // Back from the rows returns to the side menu (as on YouTube for TV); from the menu it leaves the app.
    BackHandler(enabled = !menuHasFocus && !playerOpen) {
        runCatching { menuFocus[section.ordinal].requestFocus() }
    }

    val play: (MediaItemModel, List<MediaItemModel>) -> Unit = { item, queue ->
        val list = queue.ifEmpty { listOf(item) }
        val index = list.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        val video = item.contentType != MediaContentType.MUSIC_TRACK
        service?.playQueue(list, index, startInVideoMode = video)
        playerOpen = true
    }

    CompositionLocalProvider(LocalTvFocus provides focusMemory) {
    Box(modifier = Modifier.fillMaxSize().background(Tv.Background)) {
        Row(modifier = Modifier.fillMaxSize()) {
            // Side menu
            Column(
                modifier = Modifier.width(220.dp).fillMaxHeight().background(Tv.Surface).padding(vertical = 32.dp, horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "yt-mini",
                    color = Tv.Text,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 12.dp, bottom = 24.dp)
                )
                TvSection.entries.forEachIndexed { index, entry ->
                    TvMenuItem(
                        entry = entry,
                        selected = section == entry,
                        modifier = Modifier.focusRequester(menuFocus[index]),
                        onSelect = { section = entry },
                        onFocus = { focused -> if (focused) menuHasFocus = true }
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onFocusChanged { if (it.hasFocus) menuHasFocus = false }
            ) {
                when (section) {
                    TvSection.HOME -> TvHome(home, play) { retry(home) }
                    TvSection.SUBSCRIPTIONS -> TvSubscriptions(subscriptions, play) { retry(subscriptions) }
                    TvSection.SEARCH -> TvSearch(search, play) { retry(search.page) }
                    TvSection.LIBRARY -> TvLibrary(play)
                    TvSection.MUSIC -> TvMusic(music, play) { retry(music) }
                }
            }
        }
        if (playerOpen && service != null) {
            TvPlayer(service, onClose = {
                service.closePlayback()
                playerOpen = false
            })
        }
    }
    }
}

@Composable
private fun TvMenuItem(entry: TvSection, selected: Boolean, modifier: Modifier, onSelect: () -> Unit, onFocus: (Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                when {
                    focused -> Tv.Focus
                    selected -> Color.White.copy(alpha = 0.12f)
                    else -> Color.Transparent
                }
            )
            .onFocusChanged {
                focused = it.isFocused
                onFocus(it.isFocused)
                // Moving onto a menu entry opens its page, as on YouTube for TV.
                if (it.isFocused) onSelect()
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        val tint = if (focused) Color.Black else Tv.Text
        Icon(entry.icon, null, tint = tint, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Text(entry.label, color = tint, fontSize = 18.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

/** A large focusable video / song card: grows and gets a white outline when focused. */
@Composable
private fun TvCard(item: MediaItemModel, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, label = "tvCardScale")
    val square = item.contentType == MediaContentType.MUSIC_TRACK || item.isCollection
    val focusMemory = LocalTvFocus.current
    val requester = remember { FocusRequester() }
    DisposableEffect(requester) {
        onDispose { if (focusMemory.card === requester) focusMemory.card = null }
    }
    Column(
        modifier = Modifier
            .width(if (square) 200.dp else 300.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .focusRequester(requester)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) focusMemory.card = requester
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (square) 1f else 16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(Tv.Surface)
                .border(if (focused) 3.dp else 0.dp, if (focused) Tv.Focus else Color.Transparent, RoundedCornerShape(12.dp))
        ) {
            AsyncImage(model = item.artworkUrl, contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (item.isLive) {
                Text(
                    "LIVE", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Tv.Red, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            // Where it was left off (also synced from the account).
            val watched = remember(item.id) { WatchPositions.fraction(item.id) }
            if (watched > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color.White.copy(alpha = 0.3f))
                        .drawBehind { drawRect(Tv.Red, size = Size(size.width * watched, size.height)) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(item.title, color = if (focused) Tv.Text else Tv.Text.copy(alpha = 0.85f), fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(item.artistOrChannel, color = Tv.Secondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A titled, horizontally scrolling row of cards (the D-pad moves along it; the list follows focus). */
@Composable
private fun TvRowView(row: TvRow, play: (MediaItemModel, List<MediaItemModel>) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
        Text(row.title, color = Tv.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 48.dp, bottom = 14.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            // Positions in the keys: titles repeat, and a playlist can hold a video twice.
            itemsIndexed(row.items, key = { index, it -> "${index}_${it.id}" }) { _, item -> TvCard(item) { play(item, row.items) } }
        }
    }
}

/** A page of rows, with a spinner while nothing has loaded and a message when nothing could be. */
@Composable
private fun TvRows(
    rows: List<TvRow>?,
    emptyMessage: String,
    play: (MediaItemModel, List<MediaItemModel>) -> Unit,
    error: String? = null,
    onRetry: () -> Unit = {},
    header: @Composable () -> Unit = {}
) {
    LazyColumn(contentPadding = PaddingValues(top = 36.dp, bottom = 48.dp), modifier = Modifier.fillMaxSize()) {
        item(key = "header") { header() }
        if (rows == null) {
            item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(64.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Tv.Text) }
            }
            return@LazyColumn
        }
        if (error != null) {
            item(key = "error") {
                Column(modifier = Modifier.padding(horizontal = 48.dp, vertical = 24.dp)) {
                    Text(error, color = Tv.Secondary, fontSize = 18.sp)
                    Spacer(Modifier.height(16.dp))
                    TvChip("Try again", onRetry)
                }
            }
        } else if (rows.all { it.items.isEmpty() }) {
            item(key = "empty") {
                Text(emptyMessage, color = Tv.Secondary, fontSize = 18.sp, modifier = Modifier.padding(48.dp))
            }
        }
        rows.filter { it.items.isNotEmpty() }.forEachIndexed { index, row ->
            item(key = "row_${index}_${row.title}") { TvRowView(row, play) }
        }
    }
}

@Composable
private fun TvHome(page: TvPage, play: (MediaItemModel, List<MediaItemModel>) -> Unit, onRetry: () -> Unit) {
    val history by LibraryRepository.history.collectAsState()
    val continueWatching = remember(history) {
        LibraryRepository.watchHistory(history).filter { WatchPositions.fraction(it.id).let { f -> f > 0f && f < 1f } }.take(20)
    }
    LaunchedEffect(page.reload) {
        if (page.isFresh(Unit)) return@LaunchedEffect
        page.error = null
        val names = (LibraryRepository.subscriptions.value.map { it.name } + LibraryRepository.watchHistory().map { it.artistOrChannel })
            .filter { it.isNotBlank() }.distinct().take(3)
        val feedResult = YouTubeRepository.videoFeedPaged("All", names)
        ensureActive()
        val hidden = LibraryRepository.hidden.value
        val recommended = feedResult.getOrNull()?.items.orEmpty()
            .filter { it.id !in hidden.videoIds && it.artistOrChannel !in hidden.channels }
        // The first time, the recommendations show while the live shelf is still on its way.
        if (page.rows == null && recommended.isNotEmpty()) page.rows = listOf(TvRow("Recommended", recommended.take(30)))
        val live = YouTubeRepository.liveNow().getOrNull().orEmpty()
        ensureActive()
        val loaded = listOf(
            TvRow("Recommended", recommended.take(30)),
            TvRow("Live now", live.take(20)),
            TvRow("More to watch", recommended.drop(30))
        )
        if (feedResult.isFailure) {
            page.failed("Couldn't load recommendations. Check your connection.", loaded)
        } else {
            page.rows = loaded
            if (recommended.isNotEmpty()) page.loaded(Unit)
        }
    }
    TvRows(
        page.rows?.let { listOf(TvRow("Continue watching", continueWatching)) + it },
        "Nothing to show right now.", play, page.error, onRetry
    )
}

@Composable
private fun TvSubscriptions(page: TvPage, play: (MediaItemModel, List<MediaItemModel>) -> Unit, onRetry: () -> Unit) {
    val subs by LibraryRepository.subscriptions.collectAsState()
    LaunchedEffect(subs, page.reload) {
        page.error = null
        if (subs.isEmpty()) {
            page.rows = emptyList()
            page.loadedFor = null
            return@LaunchedEffect
        }
        if (page.isFresh(subs)) return@LaunchedEffect
        if (page.rows?.isEmpty() == true) page.rows = null
        val result = YouTubeRepository.subscriptionFeed(subs)
        ensureActive()
        val feed = result.getOrNull()
        if (feed == null) {
            page.failed("Couldn't load your subscriptions. Check your connection.")
            return@LaunchedEffect
        }
        // Newest first, then a row per channel that posted recently.
        val byChannel = feed.groupBy { it.artistOrChannel }.entries.take(8).map { (channel, videos) -> TvRow(channel, videos) }
        page.rows = listOf(TvRow("Latest", feed.take(30))) + byChannel
        if (feed.isNotEmpty()) page.loaded(subs)
    }
    TvRows(
        page.rows,
        if (subs.isEmpty()) "Subscribe to channels on the phone app or sign in to see their videos here."
        else "Nothing new from your channels yet.",
        play, page.error, onRetry
    )
}

@Composable
private fun TvSearch(state: TvSearchState, play: (MediaItemModel, List<MediaItemModel>) -> Unit, onRetry: () -> Unit) {
    val page = state.page
    val query = state.query
    LaunchedEffect(query, page.reload) {
        val q = query ?: return@LaunchedEffect
        // Coming back to this page keeps the results.
        if (page.loadedFor == q) return@LaunchedEffect
        page.rows = null
        page.loadedFor = null
        page.error = null
        val result = YouTubeRepository.search(q, SearchType.VIDEOS)
        ensureActive()
        if (result.isFailure) {
            page.rows = emptyList()
            page.error = "Couldn't search. Check your connection."
            return@LaunchedEffect
        }
        val results = result.getOrNull()?.items.orEmpty().mapNotNull { (it as? SearchResult.Video)?.item }
        page.rows = listOf(TvRow("Results for \"$q\"", results.take(30)), TvRow("More results", results.drop(30)))
        page.loaded(q)
    }
    // Searching the same words again runs the search again if it failed.
    val submit: (String) -> Unit = { words ->
        state.query = words
        if (page.error != null) page.retry()
    }
    TvRows(
        page.rows,
        if (query == null) "Type what you want to watch, then press Search on the keyboard." else "No results.",
        play, page.error, onRetry,
        header = {
            OutlinedTextField(
                value = state.text,
                onValueChange = { state.text = it },
                singleLine = true,
                label = { Text("Search YouTube") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { state.text.trim().takeIf { it.isNotEmpty() }?.let { submit(it); LibraryRepository.addSearch(it) } }),
                textStyle = androidx.compose.ui.text.TextStyle(color = Tv.Text, fontSize = 20.sp),
                modifier = Modifier.padding(start = 48.dp, end = 48.dp, bottom = 28.dp).fillMaxWidth(0.7f)
            )
            val history by LibraryRepository.searchHistory.collectAsState()
            if (query == null && history.isNotEmpty()) {
                LazyRow(contentPadding = PaddingValues(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 28.dp)) {
                    items(history.take(12), key = { "sh_$it" }) { recent ->
                        TvChip(recent) { state.text = recent; submit(recent) }
                    }
                }
            }
        }
    )
}

@Composable
private fun TvChip(label: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Text(
        label,
        color = if (focused) Color.Black else Tv.Text,
        fontSize = 16.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (focused) Tv.Focus else Tv.Surface)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    )
}

@Composable
private fun TvLibrary(play: (MediaItemModel, List<MediaItemModel>) -> Unit) {
    val saved by LibraryRepository.saved.collectAsState()
    val liked by LibraryRepository.liked.collectAsState()
    val history by LibraryRepository.history.collectAsState()
    val playlists by LibraryRepository.playlists.collectAsState()
    val downloads by LibraryRepository.downloads.collectAsState()
    val rows = remember(saved, liked, history, playlists, downloads) {
        listOf(
            TvRow("Watch later", saved),
            TvRow("Liked videos", LibraryRepository.likedVideos(liked)),
            TvRow("History", LibraryRepository.watchHistory(history).take(40)),
            TvRow("Downloads", downloads)
        ) + playlists.map { TvRow(it.name, it.items) }
    }
    TvRows(rows, "Your saved, liked and watched videos will show here.", play)
}

@Composable
private fun TvMusic(page: TvPage, play: (MediaItemModel, List<MediaItemModel>) -> Unit, onRetry: () -> Unit) {
    val history by LibraryRepository.history.collectAsState()
    val listenAgain = remember(history) {
        history.filter { it.contentType == MediaContentType.MUSIC_TRACK }.distinctBy { it.id }.take(20)
    }
    LaunchedEffect(page.reload) {
        if (page.isFresh(Unit)) return@LaunchedEffect
        page.error = null
        val result = YouTubeRepository.musicShelves("")
        ensureActive()
        val shelves = result.getOrNull()
        if (shelves == null) {
            page.failed("Couldn't load music. Check your connection.")
            return@LaunchedEffect
        }
        page.rows = shelves.map { shelf -> TvRow(shelf.title, shelf.items.filter { !it.isCollection }) }
        if (shelves.isNotEmpty()) page.loaded(Unit)
    }
    TvRows(
        page.rows?.let { listOf(TvRow("Listen again", listenAgain)) + it },
        "No music to show right now.", play, page.error, onRetry
    )
}

/**
 * The full-screen TV player. Remote: OK / Enter plays or pauses, left / right seek 10 s (holding
 * keeps seeking), up / down show the controls, Back closes the player. Songs show their artwork.
 */
@OptIn(UnstableApi::class)
@Composable
private fun TvPlayer(service: MediaPlaybackService, onClose: () -> Unit) {
    val stateHolder = service.playbackState.collectAsState()
    val item by remember(stateHolder) { androidx.compose.runtime.derivedStateOf { stateHolder.value.currentItem } }
    val isPlaying by remember(stateHolder) { androidx.compose.runtime.derivedStateOf { stateHolder.value.isPlaying } }
    val video by remember(stateHolder) { androidx.compose.runtime.derivedStateOf { stateHolder.value.playbackMode == PlaybackMode.VIDEO } }
    val loading by remember(stateHolder) { androidx.compose.runtime.derivedStateOf { stateHolder.value.isResolving || stateHolder.value.isBuffering } }
    val error by remember(stateHolder) { androidx.compose.runtime.derivedStateOf { stateHolder.value.errorMessage.takeIf { stateHolder.value.hasError } } }
    var controlsShownAt by remember { mutableIntStateOf(0) }
    var controlsVisible by remember { mutableStateOf(true) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(controlsShownAt, isPlaying) {
        controlsVisible = true
        if (isPlaying) {
            delay(4_000)
            controlsVisible = false
        }
    }
    BackHandler(onBack = onClose)

    fun seekBy(deltaMs: Long) {
        val player = service.getPlayer()
        val duration = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        service.seekTo((player.currentPosition + deltaMs).coerceIn(0L, duration))
        controlsShownAt++
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                        if (error != null) service.retryPlayback() else service.togglePlayPause()
                        controlsShownAt++
                        true
                    }
                    Key.DirectionLeft -> { seekBy(-10_000L); true }
                    Key.DirectionRight -> { seekBy(10_000L); true }
                    Key.DirectionUp, Key.DirectionDown -> { controlsShownAt++; true }
                    Key.MediaFastForward -> { seekBy(30_000L); true }
                    Key.MediaRewind -> { seekBy(-30_000L); true }
                    else -> false
                }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { service.togglePlayPause(); controlsShownAt++ }
    ) {
        val current = item
        if (video) {
            VideoSurface(player = service.getPlayer(), fill = false, modifier = Modifier.fillMaxSize())
        } else if (current != null) {
            Row(modifier = Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = current.artworkUrl, contentDescription = current.title, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(320.dp).clip(RoundedCornerShape(16.dp)).background(Tv.Surface)
                )
                Spacer(Modifier.width(48.dp))
                Column(modifier = Modifier.width(520.dp)) {
                    Text(current.title, color = Tv.Text, fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                    Text(current.artistOrChannel, color = Tv.Secondary, fontSize = 22.sp, maxLines = 1)
                }
            }
        }
        if (loading) CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center).size(56.dp))
        error?.let { message ->
            Text(
                "$message\nPress OK to retry, Back to close.",
                color = Color.White, fontSize = 20.sp,
                modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(12.dp)).padding(24.dp)
            )
        }
        if (controlsVisible && current != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                    .padding(horizontal = 56.dp, vertical = 36.dp)
            ) {
                Text(current.title, color = Tv.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(current.artistOrChannel, color = Tv.Secondary, fontSize = 18.sp, maxLines = 1)
                Spacer(Modifier.height(18.dp))
                TvProgress(service)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (isPlaying) "Playing" else "Paused", tint = Color.White, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.width(16.dp))
                    Text("OK: play / pause   ◀ ▶: 10 s   Back: close", color = Tv.Secondary, fontSize = 15.sp)
                }
            }
        }
    }
}

/** Position, length and a red progress line; only this part follows the position ticks. */
@Composable
private fun TvProgress(service: MediaPlaybackService) {
    val state by service.playbackState.collectAsState()
    val position by service.position.collectAsState()
    val duration = state.durationMs
    val fraction = if (duration > 0) (position.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(com.nexusstream.app.ui.youtube.formatVideoDuration(position.positionMs), color = Tv.Text, fontSize = 16.sp)
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.3f))
                .drawBehind { drawRect(Tv.Red, size = Size(size.width * fraction, size.height)) }
        )
        Text(if (state.currentItem?.isLive == true) "LIVE" else com.nexusstream.app.ui.youtube.formatVideoDuration(duration), color = Tv.Text, fontSize = 16.sp)
    }
}
