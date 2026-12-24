package com.nexusstream.app.ui

import com.nexusstream.app.ui.theme.GlassTextButton as TextButton
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.delay
import com.nexusstream.app.ui.youtube.NotificationsScreen
import com.nexusstream.app.ui.youtube.NotificationSettingsScreen
import com.nexusstream.app.notifications.NotificationHelper
import com.nexusstream.app.notifications.BackgroundJobs
import com.nexusstream.app.data.YouTubeRepository
import com.nexusstream.app.LaunchRequests
import kotlinx.coroutines.flow.filterNotNull
import androidx.compose.material3.AlertDialog
import com.nexusstream.app.ui.youtube.SearchScreen
import com.nexusstream.app.ui.youtube.UploadScreen
import com.nexusstream.app.ui.youtube.TimeWatchedScreen
import com.nexusstream.app.ui.youtube.AccountFeedScreen
import com.nexusstream.app.ui.youtube.PlaylistScreen
import com.nexusstream.app.ui.youtube.ChannelScreen
import com.nexusstream.app.ui.youtube.AllSubscriptionsScreen
import com.nexusstream.app.ui.youtube.DownloadsScreen
import com.nexusstream.app.ui.youtube.HistoryScreen
import com.nexusstream.app.ui.youtube.LikedVideosScreen
import com.nexusstream.app.ui.youtube.LocalPlaylistScreen
import com.nexusstream.app.ui.youtube.PlaylistsScreen
import com.nexusstream.app.ui.youtube.SettingsScreen
import com.nexusstream.app.ui.youtube.GoogleSignInScreen
import com.nexusstream.app.ui.youtube.WatchLaterScreen
import com.nexusstream.app.ui.ytmusic.MusicBrowseScreen
import com.nexusstream.app.ui.components.MiniPlayerHooks
import com.nexusstream.app.ui.components.NoticeHost
import com.nexusstream.app.ui.components.Notices
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.key
import androidx.activity.compose.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusstream.app.data.AppSettings
import com.nexusstream.app.data.DownloadRepository
import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.media.MediaPlaybackService
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.model.PlaybackMode
import com.nexusstream.app.ui.youtube.hostActivity
import com.nexusstream.app.ui.components.OriginalColors
import com.nexusstream.app.ui.player.MusicPlayerScreen
import com.nexusstream.app.ui.theme.NexusTheme
import com.nexusstream.app.ui.theme.GlassMotion
import com.nexusstream.app.ui.components.ExpandingPlayer
import com.nexusstream.app.ui.components.PageTransition
import com.nexusstream.app.ui.components.underPage
import com.nexusstream.app.ui.theme.GlassWindowBlur
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.graphics.graphicsLayer
import com.nexusstream.app.ui.youtube.YouTubeHomeScreen
import com.nexusstream.app.ui.youtube.VideoWatchScreen
import com.nexusstream.app.ui.ytmusic.YTMusicHomeScreen

enum class AppMode {
    YOUTUBE_VIDEO,
    YT_MUSIC
}

enum class AppScreen {
    HOME,
    WATCH,
    PLAYER
}

/**
 * Root NexusStream App Shell:
 * - Tap the YouTube Premium / Music logo at the top to switch between YouTube and YT Music.
 * - Games are left out of the feeds; Shorts have their own tab, as in the YouTube app.
 * - Premium-style playback: background play, picture-in-picture, no ads.
 */
@Composable
fun NexusApp() {
    val context = LocalContext.current
    var playbackService by remember { mutableStateOf<MediaPlaybackService?>(null) }
    
    // Opens in the app that was open last, like having two separate apps.
    // Which app, the player and the open pages are saved: a language change recreates the activity,
    // and Android may close the app in the background.
    var currentMode by rememberSaveable {
        mutableStateOf(if (AppSettings.lastApp.value == "music") AppMode.YT_MUSIC else AppMode.YOUTUBE_VIDEO)
    }
    var currentScreen by rememberSaveable { mutableStateOf(AppScreen.HOME) }

    // The page sliding away after Back (it leaves the stack once its exit animation ends), and how
    // far a predictive back gesture has pulled the top page (0..1).
    var closingIndex by remember { mutableStateOf(-1) }
    // Pages (search, channel, playlist...) stacked above the YouTube home screen.
    val backStack = rememberSaveable(
        saver = listSaver<SnapshotStateList<Route>, String>(
            save = { stack -> stack.filterIndexed { index, _ -> index != closingIndex }.map(::encodeRoute) },
            restore = { saved -> saved.mapNotNull(::decodeRoute).toMutableStateList() }
        )
    ) { mutableStateListOf<Route>() }
    var backProgress by remember { mutableStateOf(0f) }
    val nav = remember {
        fun push(route: Route) {
            // Leave the watch / player screen so the page is visible (playback continues).
            currentScreen = AppScreen.HOME
            if (backStack.lastOrNull() != route) backStack.add(route)
        }
        YouTubeNav(
            openSearch = { push(Route.Search()) },
            openChannel = { url, name, avatar -> push(Route.Channel(url, name, avatar)) },
            openPlaylist = { url, title -> push(Route.Playlist(url, title)) },
            openAllSubscriptions = { push(Route.AllSubscriptions) },
            openMusicChannel = { url, name, avatar ->
                val fallback = Route.Channel(url, name, avatar, music = true)
                push(musicRouteFor(url, name)?.copy(fallback = fallback) ?: fallback)
            },
            openMusicPlaylist = { url, title ->
                val fallback = playlistFallbackFor(url, title)
                push(musicRouteFor(url, title)?.copy(fallback = fallback) ?: fallback ?: Route.Playlist(url, title, music = true))
            },
            open = { route -> push(route) },
            back = back@{
                if (backStack.isEmpty()) return@back
                val top = backStack.lastIndex
                if (closingIndex == top || currentScreen != AppScreen.HOME) {
                    // Already sliding away (or not on screen): drop it right away.
                    backStack.removeAt(top)
                    closingIndex = -1
                } else {
                    if (closingIndex in 0 until top) backStack.removeAt(closingIndex)
                    closingIndex = backStack.lastIndex
                }
            }
        )
    }

    // Service binding
    DisposableEffect(Unit) {
        val serviceIntent = Intent(context, MediaPlaybackService::class.java)
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val binder = service as? MediaPlaybackService.LocalBinder
                playbackService = binder?.getService()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                playbackService = null
            }
        }

        // Started and bound separately: Android 12+ can refuse the foreground start (the activity
        // came back while the app was still counted as in the background), and that must not also
        // skip the binding, which would leave the whole app without a player.
        try {
            androidx.core.content.ContextCompat.startForegroundService(context, serviceIntent)
        } catch (e: Exception) {
            android.util.Log.w("NexusApp", "Foreground start of MediaPlaybackService refused: ${e.message}")
        }
        try {
            context.bindService(serviceIntent, connection, Context.BIND_AUTO_CREATE)
        } catch (e: Exception) {
            android.util.Log.e("NexusApp", "Failed to bind MediaPlaybackService: ${e.message}")
        }

        onDispose {
            try {
                context.unbindService(connection)
            } catch (e: Exception) {
                android.util.Log.w("NexusApp", "Unbind service failed: ${e.message}")
            }
        }
    }

    LaunchedEffect(Unit) {
        LibraryRepository.init(context)
        com.nexusstream.app.data.NetworkStatus.init(context)
        com.nexusstream.app.data.TvLink.restore()
        com.nexusstream.app.data.GoogleAccount.init(context)
        DownloadRepository.init(context)
        NotificationHelper.ensureChannels(context)
    }

    // The signed-in account's library (likes, Watch later, playlists, subscriptions) replaces the
    // on-device copy; changes YouTube refuses are rolled back and reported here.
    val signedIn by com.nexusstream.app.data.GoogleAccount.signedIn.collectAsState()
    LaunchedEffect(signedIn) {
        if (signedIn) LibraryRepository.syncAccount(force = true)
    }
    // Keep it current without anyone pressing refresh: again whenever the app comes back to the
    // front, and every 10 minutes while it is open (syncAccount skips runs closer than 5 min).
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) LibraryRepository.syncAccount()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(signedIn) {
        while (signedIn) {
            delay(10 * 60_000L)
            LibraryRepository.syncAccount()
        }
    }
    LaunchedEffect(Unit) {
        LibraryRepository.syncErrors.collect { message ->
            Notices.show(context, message)
        }
    }

    // Background work follows the notification settings.
    val notificationsEnabled by LibraryRepository.notificationsEnabled.collectAsState()
    val bedtimeMinute by LibraryRepository.bedtimeMinute.collectAsState()
    val breakMinutes by LibraryRepository.breakMinutes.collectAsState()
    val country by AppSettings.contentCountry.collectAsState()
    LaunchedEffect(country) {
        YouTubeRepository.warmUp()
        YouTubeRepository.applyRegion(country)
    }
    LaunchedEffect(notificationsEnabled) {
        if (notificationsEnabled) BackgroundJobs.scheduleUploadChecks(context) else BackgroundJobs.cancelUploadChecks(context)
    }
    val smartDownloads by AppSettings.smartDownloads.collectAsState()
    LaunchedEffect(smartDownloads) {
        if (smartDownloads > 0) BackgroundJobs.scheduleSmartDownloads(context) else BackgroundJobs.cancelSmartDownloads(context)
    }
    // Glass style follows the setting at once, everywhere.
    val clearGlass by AppSettings.clearGlass.collectAsState()
    LaunchedEffect(clearGlass) { com.nexusstream.app.ui.theme.ThemeState.clearGlass = clearGlass }
    val appLanguage by AppSettings.appLanguage.collectAsState()
    LaunchedEffect(appLanguage) {
        YouTubeRepository.applyRegion(AppSettings.contentCountry.value)
        // Android 13+: the per-app language in system settings follows this choice.
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            runCatching {
                context.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales =
                    if (appLanguage.isBlank()) android.os.LocaleList.getEmptyLocaleList() else android.os.LocaleList.forLanguageTags(appLanguage)
            }
        }
    }
    LaunchedEffect(bedtimeMinute) {
        if (bedtimeMinute >= 0) BackgroundJobs.scheduleBedtime(context, bedtimeMinute) else BackgroundJobs.cancelBedtime(context)
    }

    val activeService = playbackService
    // A restored player screen with nothing to play (the whole app had been closed) goes home.
    LaunchedEffect(activeService) {
        if (activeService != null && activeService.playbackState.value.currentItem == null) currentScreen = AppScreen.HOME
    }
    // The player state changes several times a second (position). The app shell only needs a few
    // of its fields, each derived on its own, so a position tick no longer recomposes the shell,
    // both home screens and every open page (it used to, about 2.5 times a second while playing).
    val stateHolder = activeService?.playbackState?.collectAsState()
    val currentItem by remember(stateHolder) { androidx.compose.runtime.derivedStateOf { stateHolder?.value?.currentItem } }
    val isPlayingState by remember(stateHolder) { androidx.compose.runtime.derivedStateOf { stateHolder?.value?.isPlaying == true } }
    val videoMode by remember(stateHolder) {
        androidx.compose.runtime.derivedStateOf { stateHolder?.value?.playbackMode == PlaybackMode.VIDEO }
    }

    // Picture-in-picture: leaving the app while a video plays (on the watch page or minimised,
    // also while it is still loading) moves it into a floating window, as YouTube does. Not for
    // Shorts or the music player.
    val pipEligible by remember(stateHolder) {
        androidx.compose.runtime.derivedStateOf {
            val s = stateHolder?.value
            s != null && s.playbackMode == PlaybackMode.VIDEO && !s.hasError &&
                s.currentItem?.isShort != true && currentScreen != AppScreen.PLAYER &&
                (s.isPlaying || s.isBuffering || s.isResolving)
        }
    }
    androidx.compose.runtime.DisposableEffect(pipEligible) {
        com.nexusstream.app.PipController.canAutoEnter = pipEligible
        onDispose { com.nexusstream.app.PipController.canAutoEnter = false }
    }
    // The PiP window's play / pause button follows the player.
    LaunchedEffect(isPlayingState) { com.nexusstream.app.PipController.playing = isPlayingState }
    val inPip by com.nexusstream.app.PipController.isInPip.collectAsState()
    // Entered PiP from the minimised player: coming back (expanding the window) opens the watch page.
    var pipFromMini by remember { mutableStateOf(false) }
    LaunchedEffect(inPip) {
        if (inPip) pipFromMini = currentScreen == AppScreen.HOME
        else if (pipFromMini) {
            pipFromMini = false
            if (activeService?.playbackState?.value?.currentItem != null) currentScreen = AppScreen.WATCH
        }
    }
    LaunchedEffect(activeService) {
        com.nexusstream.app.PipController.dismissed.collect {
            activeService?.let { if (it.playbackState.value.isPlaying) it.togglePlayPause() }
        }
    }

    // Keep the screen awake while a video plays (watch page, fullscreen, mini player, Shorts), like
    // YouTube. It is a window flag driven by the player's own state, so it does not depend on which
    // video surface currently shows the picture; pausing, audio-only music or closing the player
    // lets the screen time out normally again.
    val keepAwake = isPlayingState && videoMode
    val floatingMiniPlayerPref by AppSettings.floatingMiniPlayer.collectAsState()
    val hostWindow = remember(context) { context.hostActivity()?.window }
    DisposableEffect(keepAwake, hostWindow) {
        if (keepAwake) hostWindow?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            if (keepAwake) hostWindow?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Feeds "Listen again" and the You tab's history.
    LaunchedEffect(currentItem?.id) {
        currentItem?.takeIf { !it.isShort }?.let { LibraryRepository.recordPlayed(it) }
    }

    // Back slides the top page away; on Android 14+ it follows the back gesture, like iOS's edge swipe.
    PredictiveBackHandler(enabled = backStack.isNotEmpty() && currentScreen == AppScreen.HOME) { progress ->
        try {
            progress.collect { backProgress = it.progress }
            nav.back()
        } finally {
            backProgress = 0f
        }
    }

    val playInOrder: (MediaItemModel, List<MediaItemModel>) -> Unit = { item, queue ->
        val playQueue = queue.ifEmpty { listOf(item) }
        // The very entry that was tapped, if the list holds that video more than once.
        val idx = playQueue.indexOfFirst { it === item }.takeIf { it >= 0 }
            ?: playQueue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        // A video always belongs to the YouTube side, even when started from a shared page.
        currentMode = AppMode.YOUTUBE_VIDEO
        activeService?.playQueue(playQueue, idx, startInVideoMode = true)
        currentScreen = AppScreen.WATCH
    }
    val playVideo: (MediaItemModel, List<MediaItemModel>) -> Unit = { item, queue ->
        // Playlists (YouTube's, Watch later, Liked videos and your own) play in order from the
        // video tapped; everywhere else it plays alone and continues with related videos
        // (autoplay), like the original app.
        val inPlaylist = when (backStack.lastOrNull()) {
            is Route.Playlist, is Route.WatchLater, is Route.Liked, is Route.LocalPlaylist -> true
            else -> false
        }
        playInOrder(item, if (inPlaylist) queue else listOf(item))
    }
    val memoryKey: (AppMode) -> String = { mode ->
        if (mode == AppMode.YT_MUSIC) com.nexusstream.app.data.ModeMemory.MUSIC else com.nexusstream.app.data.ModeMemory.YOUTUBE
    }
    val closePlayer: () -> Unit = {
        activeService?.closePlayback()
        currentScreen = AppScreen.HOME
        // Closed on purpose: switching back later does not bring this track back.
        com.nexusstream.app.data.ModeMemory.clear(memoryKey(currentMode))
    }
    // Remembers what this app is playing (not Shorts or Samples), so coming back continues there.
    val rememberCurrent: () -> Unit = {
        val service = activeService
        val state = service?.playbackState?.value
        val item = state?.currentItem
        if (service != null && state != null && item != null && !item.isShort) {
            com.nexusstream.app.data.ModeMemory.save(
                memoryKey(currentMode), state.queue, state.queueIndex,
                service.getPlayer().currentPosition, state.playbackMode == PlaybackMode.VIDEO
            )
        }
    }
    val rememberCurrentNow by androidx.compose.runtime.rememberUpdatedState(rememberCurrent)
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) rememberCurrentNow()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // YouTube and YT Music behave like two separate apps: leaving one closes its player and its
    // open pages, so nothing from one side keeps playing or showing in the other.
    val switchMode: (AppMode) -> Unit = { target ->
        if (target != currentMode) {
            com.nexusstream.app.ui.theme.Haptics.confirm()
            rememberCurrent()
            activeService?.closePlayback()
            currentScreen = AppScreen.HOME
            backStack.clear()
            closingIndex = -1
            backProgress = 0f
            currentMode = target
            AppSettings.setLastApp(if (target == AppMode.YT_MUSIC) "music" else "youtube")
            // The app you come back to opens its last track again, paused where you left it. Not in
            // safe mode, after repeated crashes at start: the saved queue may be what caused them.
            val remembered = if (com.nexusstream.app.data.CrashReporter.safeMode) null
                else com.nexusstream.app.data.ModeMemory.load(memoryKey(target))
            remembered?.let { last ->
                activeService?.playQueue(
                    last.queue, last.index, startInVideoMode = last.video,
                    resumeAtMs = last.positionMs, autoPlay = false
                )
            }
        }
    }
    val expandPlayer: () -> Unit = {
        currentScreen = if (activeService?.playbackState?.value?.playbackMode == PlaybackMode.VIDEO) AppScreen.WATCH else AppScreen.PLAYER
    }

    val playerOpen = currentScreen != AppScreen.HOME
    val miniPlayer = MiniPlayerHooks(
        // The bar stays in place under the open player, so the player can fold back into it. A video's
        // floating window goes away instead: the picture can only be in one place.
        item = currentItem.takeIf { !playerOpen || !(videoMode && floatingMiniPlayerPref) },
        isPlaying = isPlayingState,
        onExpand = expandPlayer,
        onTogglePlay = { activeService?.togglePlayPause() },
        onClose = closePlayer,
        floating = if (activeService != null && videoMode && floatingMiniPlayerPref)
            com.nexusstream.app.ui.components.FloatingHooks(activeService) else null,
        videoPlayer = if (activeService != null && videoMode && !floatingMiniPlayerPref && !playerOpen) activeService.getPlayer() else null,
        service = activeService
    )
    // Music tracks (albums, artist pages) play as audio in the now-playing screen.
    val playTrack: (MediaItemModel, List<MediaItemModel>) -> Unit = { item, queue ->
        val idx = queue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        currentMode = AppMode.YT_MUSIC
        activeService?.playQueue(queue, idx, startInVideoMode = false)
        currentScreen = AppScreen.PLAYER
    }

    // A video opened from a notification, a YouTube link or shared text.
    // Collected rather than keyed on the request: consuming it changed the effect's key, which
    // cancelled the effect while it was still looking the link up, so YouTube links opened from
    // other apps (and "Hey Google, play ..." below) did nothing.
    val currentPlayVideo by rememberUpdatedState(playVideo)
    val currentPlayTrack by rememberUpdatedState(playTrack)
    val currentSwitchMode by rememberUpdatedState(switchMode)
    LaunchedEffect(activeService) {
        if (activeService == null) return@LaunchedEffect
        LaunchRequests.video.filterNotNull().collect { request ->
            LaunchRequests.consumeVideo()
            val basic = LaunchRequests.minimalItem(request)
            val item = if (request.title.isNotBlank()) {
                basic
            } else {
                YouTubeRepository.videoFromUrl(basic.sourceUrl).getOrNull() ?: basic
            }
            currentSwitchMode(AppMode.YOUTUBE_VIDEO)
            currentPlayVideo(item, listOf(item))
        }
    }

    // "Hey Google, play X on yt-mini": search YT Music and play the hits, like the car does.
    // A bare "play music" carries on with the last music queue, or the user's mix.
    LaunchedEffect(activeService) {
        val service = activeService ?: return@LaunchedEffect
        LaunchRequests.voicePlay.filterNotNull().collect { query ->
            LaunchRequests.consumeVoicePlay()
            currentSwitchMode(AppMode.YT_MUSIC)
            if (query.isEmpty()) {
                // switchMode has loaded the last music queue paused; just press play.
                val state = service.playbackState.value
                if (state.currentItem != null) {
                    if (!state.isPlaying) service.togglePlayPause()
                    currentScreen = AppScreen.PLAYER
                }
                return@collect
            }
            val hits = YouTubeRepository.searchSongs(query).getOrDefault(emptyList()).take(25)
            if (hits.isEmpty()) {
                Notices.show(context, "Couldn't find \"$query\"")
            } else {
                currentPlayTrack(hits.first(), hits)
            }
        }
    }

    // App shortcuts and widgets.
    val destination by LaunchRequests.destination.collectAsState()
    LaunchedEffect(destination) {
        val target = destination ?: return@LaunchedEffect
        LaunchRequests.consumeDestination()
        when (target) {
            "search" -> { switchMode(AppMode.YOUTUBE_VIDEO); nav.openSearch() }
            "shorts" -> { switchMode(AppMode.YOUTUBE_VIDEO); backStack.clear(); currentScreen = AppScreen.HOME; LaunchRequests.homeTab.value = 1 }
            "subscriptions" -> { switchMode(AppMode.YOUTUBE_VIDEO); backStack.clear(); currentScreen = AppScreen.HOME; LaunchRequests.homeTab.value = 2 }
            "music" -> { backStack.clear(); currentScreen = AppScreen.HOME; switchMode(AppMode.YT_MUSIC) }
        }
    }

    // "Remind me to take a break": after N minutes of watching. Like YouTube it counts time spent
    // playing, so pausing for a moment no longer starts the count over.
    var showBreakDialog by remember { mutableStateOf(false) }
    val isPlayingNow by androidx.compose.runtime.rememberUpdatedState(isPlayingState)
    LaunchedEffect(breakMinutes) {
        if (breakMinutes <= 0) return@LaunchedEffect
        var watchedMs = 0L
        while (true) {
            delay(1_000L)
            if (isPlayingNow && !showBreakDialog) watchedMs += 1_000L
            if (watchedMs >= breakMinutes * 60_000L) {
                watchedMs = 0L
                showBreakDialog = true
            }
        }
    }

    // Android TV / Google TV: the 10-foot interface (side menu, rows of cards, D-pad player). The
    // player service, account sync and background work above are shared with the phone layout.
    val tvLayout = remember(context) { com.nexusstream.app.ui.tv.isTvDevice(context) }
    if (tvLayout) {
        NexusTheme(
            dominantColor = currentItem?.dominantColor ?: Color(0xFF6C5CE7),
            secondaryColor = currentItem?.secondaryColor ?: Color(0xFFFF7675),
            musicSide = false
        ) {
            com.nexusstream.app.ui.tv.TvApp(
                activeService,
                openPlayer = currentScreen != AppScreen.HOME,
                onPlayerOpened = { currentScreen = AppScreen.HOME }
            )
            PlaybackBrokenDialog(onUpdate = null)
        }
        return
    }

    CompositionLocalProvider(LocalPlaybackService provides activeService, LocalNav provides nav, LocalPlayInOrder provides playInOrder) {
    NexusTheme(
        dominantColor = currentItem?.dominantColor ?: Color(0xFF6C5CE7),
        secondaryColor = currentItem?.secondaryColor ?: Color(0xFFFF7675),
        musicSide = currentMode == AppMode.YT_MUSIC
    ) {
        com.nexusstream.app.ui.theme.FollowArtworkTint(currentItem?.artworkUrl)
        val shellBackground by animateColorAsState(
            targetValue = if (currentMode == AppMode.YT_MUSIC) OriginalColors.MusicBackground else OriginalColors.YouTubeBackground,
            animationSpec = tween(300),
            label = "ShellBackground"
        )
        Box(modifier = Modifier.fillMaxSize().background(shellBackground)) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Screen Switcher
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val modeStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                    // How far each stacked page is from covering what is under it (0 = fully in,
                    // 1 = off screen), so the layer underneath can recede as a page slides over it.
                    val pageOffsets = remember { androidx.compose.runtime.mutableStateMapOf<Int, Float>() }
                    // Home stays composed under the pages and the player, so scroll positions,
                    // tabs and loaded feeds are still there when the player is minimised.
                    AnimatedContent(
                        modifier = Modifier.underPage(pageOffsets, -1),
                        targetState = currentMode,
                        transitionSpec = {
                            // YouTube <-> YT Music: the new app comes forward as the old one falls away.
                            (fadeIn(tween(280, delayMillis = 60)) + scaleIn(GlassMotion.smooth(), initialScale = 0.93f)) togetherWith
                                (fadeOut(tween(160)) + scaleOut(GlassMotion.smooth(), targetScale = 1.06f))
                        },
                        label = "AppModeMorph"
                    ) { mode ->
                        // Each app keeps its tab, topic and scroll position while the other is shown.
                        modeStates.SaveableStateProvider(mode.name) {
                        when (mode) {
                            AppMode.YOUTUBE_VIDEO -> {
                                YouTubeHomeScreen(
                                    currentPlayingItem = currentItem,
                                    isPlaying = isPlayingState,
                                    onSelectVideo = playVideo,
                                    onExpandPlayer = expandPlayer,
                                    onTogglePlayPause = { activeService?.togglePlayPause() },
                                    onClosePlayer = closePlayer,
                                    nav = nav,
                                    playbackService = activeService,
                                    onSwitchApp = { switchMode(AppMode.YT_MUSIC) },
                                    playerOpen = playerOpen,
                                    pagesOpen = backStack.isNotEmpty()
                                )
                            }
                            AppMode.YT_MUSIC -> {
                                YTMusicHomeScreen(
                                    currentPlayingItem = currentItem,
                                    isPlaying = isPlayingState,
                                    onSelectTrack = playTrack,
                                    onExpandPlayer = { currentScreen = AppScreen.PLAYER },
                                    onTogglePlayPause = { activeService?.togglePlayPause() },
                                    onClosePlayer = closePlayer,
                                    nav = nav,
                                    playbackService = activeService,
                                    onSwitchApp = { switchMode(AppMode.YOUTUBE_VIDEO) },
                                    playerOpen = playerOpen,
                                    pagesOpen = backStack.isNotEmpty()
                                )
                            }
                        }
                        }
                    }

                    // Pages (search, channel, album...) stack above either home screen.
                    run {
                        backStack.forEachIndexed { index, route ->
                            key(index, route) {
                                PageTransition(
                                    index = index,
                                    offsets = pageOffsets,
                                    closing = index == closingIndex,
                                    dragProgress = if (index == backStack.lastIndex) backProgress else 0f,
                                    onClosed = {
                                        if (closingIndex == index && index < backStack.size) {
                                            backStack.removeAt(index)
                                            closingIndex = -1
                                        }
                                    }
                                ) {
                                when (route) {
                                    is Route.Search -> SearchScreen(nav, playVideo, miniPlayer, initialQuery = route.query)
                                    is Route.Channel -> ChannelScreen(route, nav, if (route.music) playTrack else playVideo, miniPlayer)
                                    is Route.Playlist -> PlaylistScreen(route, nav, if (route.music) playTrack else playVideo, miniPlayer)
                                    is Route.AllSubscriptions -> AllSubscriptionsScreen(nav, miniPlayer)
                                    is Route.History -> HistoryScreen(nav, playVideo, miniPlayer)
                                    is Route.WatchLater -> WatchLaterScreen(nav, playVideo, miniPlayer)
                                    is Route.Liked -> LikedVideosScreen(nav, playVideo, miniPlayer)
                                    is Route.Downloads -> DownloadsScreen(nav, playVideo, miniPlayer)
                                    is Route.Playlists -> PlaylistsScreen(nav, miniPlayer)
                                    is Route.LocalPlaylist -> LocalPlaylistScreen(route, nav, playVideo, miniPlayer)
                                    is Route.Notifications -> NotificationsScreen(nav, playVideo, miniPlayer)
                                    is Route.NotificationSettings -> NotificationSettingsScreen(nav, miniPlayer)
                                    is Route.Settings -> SettingsScreen(nav, miniPlayer)
                                    is Route.SignIn -> GoogleSignInScreen(nav)
                                    is Route.Upload -> UploadScreen(nav, miniPlayer, covered = playerOpen || index < backStack.lastIndex)
                                    is Route.TimeWatched -> TimeWatchedScreen(nav, miniPlayer)
                                    is Route.Multiview -> com.nexusstream.app.ui.youtube.MultiviewScreen(
                                        route, nav, activeService,
                                        onOpen = { item -> nav.back(); playVideo(item, listOf(item)) },
                                        miniPlayer = miniPlayer,
                                        covered = playerOpen || index < backStack.lastIndex
                                    )
                                    is Route.Clips -> com.nexusstream.app.ui.youtube.ClipsScreen(nav, onPlayClip = { clip ->
                                        currentMode = AppMode.YOUTUBE_VIDEO
                                        activeService?.playClip(clip.item, clip.startMs, clip.endMs)
                                        currentScreen = AppScreen.WATCH
                                    }, miniPlayer = miniPlayer)
                                    is Route.AccountFeed -> AccountFeedScreen(route, nav, playVideo, miniPlayer)
                                    is Route.MusicBrowse -> MusicBrowseScreen(route, nav, playTrack, miniPlayer) { fallback ->
                                        when (fallback) {
                                            is Route.Channel -> ChannelScreen(fallback, nav, playTrack, miniPlayer)
                                            is Route.Playlist -> PlaylistScreen(fallback, nav, playTrack, miniPlayer)
                                            else -> Unit
                                        }
                                    }
                                }
                                }
                            }
                        }
                    }

                    // The player lies over everything: it grows out of the thumbnail or mini player
                    // that was tapped and folds back into the mini player, following the finger
                    // when dragged down.
                    var lastPlayerScreen by remember { mutableStateOf(AppScreen.WATCH) }
                    if (currentScreen != AppScreen.HOME) lastPlayerScreen = currentScreen
                    ExpandingPlayer(visible = currentScreen != AppScreen.HOME && activeService != null) {
                        if (activeService != null) {
                            when (lastPlayerScreen) {
                                AppScreen.PLAYER -> MusicPlayerScreen(
                                    playbackService = activeService,
                                    onCollapse = { currentScreen = AppScreen.HOME },
                                    onOpenPlaylist = nav.openMusicPlaylist,
                                    onOpenArtist = nav.openMusicChannel
                                )
                                else -> VideoWatchScreen(
                                    playbackService = activeService,
                                    onCollapse = { currentScreen = AppScreen.HOME },
                                    onSelectVideo = { item ->
                                        activeService.playMediaItem(item, startInVideoMode = true)
                                    },
                                    onOpenChannel = { item -> nav.openChannelOf(item) },
                                    onClose = closePlayer,
                                    onSearch = { tag -> nav.open(Route.Search(tag)) }
                                )
                            }
                        }
                    }
                }
            }
            // Connection state, as YouTube shows it: a quiet pill when the connection drops, and a
            // short "Back online" when it returns (error screens then load again by themselves).
            if (!inPip) com.nexusstream.app.ui.components.OfflineBanner(Modifier.align(Alignment.TopCenter))
            if (!inPip) {
                // Clear of whatever rests at the bottom: the tabs, the now-playing row, or neither.
                val railed = com.nexusstream.app.ui.components.windowWidthDp() >= com.nexusstream.app.ui.components.RAIL_MIN_WIDTH_DP
                val docked = currentItem != null && !(videoMode && floatingMiniPlayerPref)
                val clearance = com.nexusstream.app.ui.components.noticeClearance(
                    tabs = !playerOpen && backStack.isEmpty() && !railed,
                    nowPlaying = !playerOpen && docked
                )
                NoticeHost(
                    Modifier.align(Alignment.BottomCenter).imePadding().navigationBarsPadding().padding(bottom = clearance)
                )
            }
        }

        // In PiP with the player minimised, the little window shows only the video (the watch page
        // draws its own PiP view when it is open).
        if (inPip && currentScreen == AppScreen.HOME && activeService != null) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                com.nexusstream.app.ui.components.VideoSurface(
                    player = activeService.getPlayer(),
                    fill = false,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        PlaybackBrokenDialog(onUpdate = {
            closePlayer()
            nav.open(Route.Settings)
        })

        if (showBreakDialog) {
            AlertDialog(
                onDismissRequest = { showBreakDialog = false },
                containerColor = OriginalColors.Sheet,
                shape = RoundedCornerShape(28.dp),
                title = { GlassWindowBlur(); Text("Time for a break", color = OriginalColors.TextPrimary) },
                text = {
                    Text(
                        "You've been watching for $breakMinutes minutes.",
                        color = OriginalColors.TextSecondary
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (activeService?.playbackState?.value?.isPlaying == true) activeService.togglePlayPause()
                        showBreakDialog = false
                    }) { Text("Pause", color = OriginalColors.Accent) }
                },
                dismissButton = {
                    TextButton(onClick = { showBreakDialog = false }) {
                        Text("Keep watching", color = OriginalColors.TextSecondary)
                    }
                }
            )
        }
    }
    }
}

/**
 * Several videos in a row failed to start: says once that playback itself is broken (usually a
 * YouTube change), and points to an update if one is out. [onUpdate] opens the page that installs
 * it; null where there is no such page (TV).
 */
@Composable
private fun PlaybackBrokenDialog(onUpdate: (() -> Unit)?) {
    val context = LocalContext.current
    val playbackBroken by com.nexusstream.app.media.PlaybackHealth.broken.collectAsState()
    if (!playbackBroken) return
    var newerTag by remember { mutableStateOf<String?>(null) }
    var checked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val installed = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
        newerTag = com.nexusstream.app.data.UpdateChecker.fetchLatest().getOrNull()
            ?.takeIf { com.nexusstream.app.data.UpdateChecker.isNewer(installed, it.tag) }?.tag
        checked = true
    }
    val dismiss = { com.nexusstream.app.media.PlaybackHealth.dismiss() }
    val offerUpdate = newerTag != null && onUpdate != null
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = OriginalColors.Sheet,
        shape = RoundedCornerShape(28.dp),
        title = { GlassWindowBlur(); Text("Videos aren't playing right now", color = OriginalColors.TextPrimary) },
        text = {
            Text(
                when {
                    !checked -> "Several videos in a row couldn't start. YouTube has probably changed something. Checking for an update…"
                    newerTag != null -> "Several videos in a row couldn't start. YouTube has probably changed something, and version $newerTag is out. Updating usually fixes it."
                    else -> "Several videos in a row couldn't start. YouTube has probably changed something. There's no update with a fix yet; lists and your library still work."
                },
                color = OriginalColors.TextSecondary
            )
        },
        confirmButton = {
            if (offerUpdate) {
                TextButton(onClick = {
                    dismiss()
                    onUpdate?.invoke()
                }) { Text("Update", color = OriginalColors.Accent) }
            } else {
                TextButton(onClick = dismiss) { Text("OK", color = OriginalColors.Accent) }
            }
        },
        dismissButton = if (offerUpdate) {
            { TextButton(onClick = dismiss) { Text("Not now", color = OriginalColors.TextSecondary) } }
        } else null
    )
}
