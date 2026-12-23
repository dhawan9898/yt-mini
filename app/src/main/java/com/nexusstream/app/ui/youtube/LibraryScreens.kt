package com.nexusstream.app.ui.youtube

import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.FileDownload
import com.nexusstream.app.ui.theme.glassTile
import com.nexusstream.app.ui.theme.GlassTextButton as TextButton
import com.nexusstream.app.ui.theme.GlassIconButton as IconButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nexusstream.app.data.DownloadRepository
import com.nexusstream.app.data.DownloadState
import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.data.PendingDownload
import com.nexusstream.app.data.formatBytes
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.Route
import com.nexusstream.app.ui.YouTubeNav
import com.nexusstream.app.ui.components.MiniPlayerHooks
import com.nexusstream.app.ui.components.Notices
import com.nexusstream.app.ui.components.SwipeToRemove
import com.nexusstream.app.ui.components.rememberReorderState
import com.nexusstream.app.ui.components.reorderHandle
import com.nexusstream.app.ui.components.reorderRow
import com.nexusstream.app.ui.components.OriginalColors
import com.nexusstream.app.ui.components.OriginalEmptyState
import com.nexusstream.app.ui.components.PageScaffold

// ---------------------------------------------------------------------------------------------
// Watch later / Liked / History
// ---------------------------------------------------------------------------------------------

@Composable
fun WatchLaterScreen(
    nav: YouTubeNav,
    onSelectVideo: (MediaItemModel, List<MediaItemModel>) -> Unit,
    miniPlayer: MiniPlayerHooks
) {
    val saved by LibraryRepository.saved.collectAsState()
    LaunchedEffect(Unit) { LibraryRepository.syncAccount() }
    PageScaffold(title = "Watch later", onBack = nav.back, miniPlayer = miniPlayer) {
        VideoListBody(
            items = saved,
            nav = nav,
            onSelectVideo = onSelectVideo,
            emptyTitle = "Nothing saved",
            emptyIcon = Icons.Outlined.WatchLater,
            emptyMessage = "Videos you save for later will be listed here.",
            removeLabel = "Remove from Watch later",
            removedText = "Removed from Watch later",
            onRemove = { LibraryRepository.removeSaved(it) }
        )
    }
}

@Composable
fun LikedVideosScreen(
    nav: YouTubeNav,
    onSelectVideo: (MediaItemModel, List<MediaItemModel>) -> Unit,
    miniPlayer: MiniPlayerHooks
) {
    val allLiked by LibraryRepository.liked.collectAsState()
    val liked = remember(allLiked) { LibraryRepository.likedVideos(allLiked) }
    LaunchedEffect(Unit) { LibraryRepository.syncAccount() }
    PageScaffold(title = "Liked videos", onBack = nav.back, miniPlayer = miniPlayer) {
        VideoListBody(
            items = liked,
            nav = nav,
            onSelectVideo = onSelectVideo,
            emptyTitle = "No liked videos",
            emptyIcon = Icons.Outlined.ThumbUp,
            emptyMessage = "Videos you like will be listed here.",
            removeLabel = "Remove from liked videos",
            removedText = "Removed from liked videos",
            onRemove = { LibraryRepository.removeLike(it) }
        )
    }
}

/** Watch history: search, remove single entries, pause recording, clear everything. */
@Composable
fun HistoryScreen(
    nav: YouTubeNav,
    onSelectVideo: (MediaItemModel, List<MediaItemModel>) -> Unit,
    miniPlayer: MiniPlayerHooks
) {
    val allHistory by LibraryRepository.history.collectAsState()
    val history = remember(allHistory) { LibraryRepository.watchHistory(allHistory) }
    val paused by LibraryRepository.historyPaused.collectAsState()
    var query by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val shown = remember(history, query) {
        val q = query.trim()
        if (q.isEmpty()) history
        else history.filter { it.title.contains(q, ignoreCase = true) || it.artistOrChannel.contains(q, ignoreCase = true) }
    }

    PageScaffold(
        title = "Watch history",
        onBack = nav.back,
        miniPlayer = miniPlayer,
        actions = {
            IconButton(onClick = { LibraryRepository.setHistoryPaused(!paused) }) {
                Icon(
                    imageVector = if (paused) Icons.Outlined.PlayCircle else Icons.Outlined.PauseCircle,
                    contentDescription = if (paused) "Turn on watch history" else "Pause watch history",
                    tint = OriginalColors.TextPrimary
                )
            }
            IconButton(onClick = { confirmClear = true }, enabled = history.isNotEmpty()) {
                Icon(Icons.Outlined.DeleteSweep, "Clear watch history", tint = OriginalColors.TextPrimary)
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .glassTile(RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text("Search watch history", fontSize = 15.sp, color = OriginalColors.TextSecondary)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = OriginalColors.TextPrimary, fontSize = 15.sp),
                    cursorBrush = SolidColor(OriginalColors.TextPrimary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (paused) {
                Text(
                    text = "Watch history is paused. New videos won't be added.",
                    fontSize = 13.sp,
                    color = OriginalColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
            VideoListBody(
                items = shown,
                nav = nav,
                onSelectVideo = onSelectVideo,
                emptyTitle = if (query.isBlank()) "No watch history" else "No matches",
                emptyIcon = if (query.isBlank()) Icons.Outlined.History else Icons.Outlined.SearchOff,
                emptyMessage = if (query.isBlank()) "Videos you watch will show up here." else "Try a different search.",
                removeLabel = "Remove from watch history",
                removedText = "Removed from watch history",
                onRemove = { LibraryRepository.removeFromHistory(it.id) }
            )
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "Clear watch history?",
            message = "This removes all ${history.size} videos from your history on this device.",
            confirmLabel = "Clear",
            onConfirm = {
                LibraryRepository.clearWatchHistory()
                confirmClear = false
            },
            onDismiss = { confirmClear = false }
        )
    }
}

/** Header (Play all / Shuffle) plus a compact row per video; swiping a row left removes it. */
@Composable
private fun VideoListBody(
    items: List<MediaItemModel>,
    nav: YouTubeNav,
    onSelectVideo: (MediaItemModel, List<MediaItemModel>) -> Unit,
    emptyTitle: String,
    emptyMessage: String,
    removeLabel: String,
    /** Said once a video is gone, next to Undo. */
    removedText: String,
    /** Removes the video and returns what puts it back. */
    onRemove: (MediaItemModel) -> (() -> Unit),
    emptyIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Outlined.VideoLibrary
) {
    if (items.isEmpty()) {
        OriginalEmptyState(emptyTitle, emptyMessage, icon = emptyIcon)
        return
    }
    val context = LocalContext.current
    LazyColumn(
        contentPadding = PaddingValues(bottom = 12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "play_buttons") {
            val playInOrder = com.nexusstream.app.ui.LocalPlayInOrder.current ?: onSelectVideo
            PlayButtons(
                onPlayAll = { items.firstOrNull()?.let { playInOrder(it, items) } },
                onShuffle = {
                    val shuffled = items.shuffled()
                    shuffled.firstOrNull()?.let { playInOrder(it, shuffled) }
                }
            )
        }
        items(items.distinctBy { it.id }, key = { "vl_${it.id}" }) { video ->
            val remove = { Notices.undo(context, removedText, onRemove(video)) }
            SwipeToRemove(removeLabel, remove, Modifier.animateItem()) {
                CompactVideoRow(
                    item = video,
                    onClick = { onSelectVideo(video, items) },
                    onChannelClick = video.channelUrl.takeIf { it.isNotBlank() }?.let { { nav.openChannelOf(video) } },
                    onRemove = remove,
                    removeLabel = removeLabel
                )
            }
        }
    }
}

@Composable
private fun PlayButtons(onPlayAll: () -> Unit, onShuffle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PillButton("Play all", Icons.Rounded.PlayArrow, filled = true, onClick = onPlayAll, modifier = Modifier.weight(1f))
        PillButton("Shuffle", Icons.Rounded.Shuffle, filled = false, onClick = onShuffle, modifier = Modifier.weight(1f))
    }
}

// ---------------------------------------------------------------------------------------------
// Your playlists
// ---------------------------------------------------------------------------------------------

@Composable
fun PlaylistsScreen(nav: YouTubeNav, miniPlayer: MiniPlayerHooks) {
    val playlists by LibraryRepository.playlists.collectAsState()
    LaunchedEffect(Unit) { LibraryRepository.syncAccount() }
    var showNew by remember { mutableStateOf(false) }

    PageScaffold(
        title = "Playlists",
        onBack = nav.back,
        miniPlayer = miniPlayer,
        actions = {
            IconButton(onClick = { showNew = true }) {
                Icon(Icons.Outlined.Add, "New playlist", tint = OriginalColors.TextPrimary)
            }
        }
    ) {
        if (playlists.isEmpty()) {
            OriginalEmptyState("No playlists", "Tap + to create one, or use Save on any video.", icon = Icons.Outlined.PlaylistPlay)
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(playlists.distinctBy { it.id }, key = { it.id }) { playlist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { nav.open(Route.LocalPlaylist(playlist.id)) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(120.dp)
                                .height(68.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(OriginalColors.Chip),
                            contentAlignment = Alignment.Center
                        ) {
                            val cover = playlist.items.firstOrNull()?.artworkUrl.orEmpty()
                            if (cover.isNotEmpty()) {
                                AsyncImage(
                                    model = cover,
                                    contentDescription = playlist.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Outlined.PlaylistPlay, null, tint = OriginalColors.TextSecondary, modifier = Modifier.size(32.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(playlist.name, fontSize = 16.sp, color = OriginalColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${playlist.items.size} videos", fontSize = 13.sp, color = OriginalColors.TextSecondary)
                        }
                    }
                }
            }
        }
    }

    if (showNew) {
        TextInputDialog(
            title = "New playlist",
            initial = "",
            confirmLabel = "Create",
            onConfirm = {
                LibraryRepository.createPlaylist(it)
                showNew = false
            },
            onDismiss = { showNew = false }
        )
    }
}

/** One of your playlists: play, shuffle, drag into order, swipe to remove, rename, delete. */
@Composable
fun LocalPlaylistScreen(
    route: Route.LocalPlaylist,
    nav: YouTubeNav,
    onSelectVideo: (MediaItemModel, List<MediaItemModel>) -> Unit,
    miniPlayer: MiniPlayerHooks
) {
    val playlists by LibraryRepository.playlists.collectAsState()
    val playlist = playlists.firstOrNull { it.id == route.id }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }

    // The playlist was deleted: leave the page.
    LaunchedEffect(playlist == null) { if (playlist == null) nav.back() }
    if (playlist == null) return

    PageScaffold(
        title = playlist.name,
        onBack = nav.back,
        miniPlayer = miniPlayer,
        actions = {
            // Visibility of a playlist on the account (Public / Unlisted / Private), as on YouTube.
            if (playlist.remoteId.isNotEmpty()) {
                IconButton(onClick = { showPrivacy = true }) {
                    Icon(
                        when (playlist.privacy) {
                            "PUBLIC" -> Icons.Outlined.Public
                            "UNLISTED" -> Icons.Outlined.Link
                            else -> Icons.Outlined.Lock
                        },
                        "Visibility: ${privacyLabel(playlist.privacy)}",
                        tint = OriginalColors.TextPrimary
                    )
                }
            }
            IconButton(onClick = { showRename = true }) { Icon(Icons.Outlined.Edit, "Rename", tint = OriginalColors.TextPrimary) }
            IconButton(onClick = { showDelete = true }) { Icon(Icons.Outlined.Delete, "Delete playlist", tint = OriginalColors.TextPrimary) }
        }
    ) {
        if (playlist.items.isEmpty()) {
            OriginalEmptyState("Empty playlist", "Add videos with Save on any video's page or menu.")
        } else {
            val context = LocalContext.current
            val listState = rememberLazyListState()
            val order = rememberReorderState(playlist.items, listState) { from, to ->
                LibraryRepository.movePlaylistItem(playlist.id, from, to)
            }
            LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 12.dp), modifier = Modifier.fillMaxSize()) {
                item(key = "play_buttons") {
                    val playInOrder = com.nexusstream.app.ui.LocalPlayInOrder.current ?: onSelectVideo
                    PlayButtons(
                        onPlayAll = { playlist.items.firstOrNull()?.let { playInOrder(it, playlist.items) } },
                        onShuffle = {
                            val shuffled = playlist.items.shuffled()
                            shuffled.firstOrNull()?.let { playInOrder(it, shuffled) }
                        }
                    )
                }
                items(order.rows, key = { it.key }) { row ->
                    val video = row.item
                    val remove = {
                        Notices.undo(context, "Removed from \"${playlist.name}\"", order.remove(row.key) { copy ->
                            LibraryRepository.removeFromPlaylist(playlist.id, video.id, copy)
                        })
                    }
                    SwipeToRemove("Remove from playlist", remove, Modifier.reorderRow(this, order, row.key)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            // Solid while it is lifted over the other rows.
                            modifier = if (order.draggingKey == row.key) Modifier.background(OriginalColors.Chip) else Modifier
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.reorderHandle(order, row.key).width(40.dp).height(102.dp)
                            ) {
                                Icon(Icons.Rounded.DragHandle, "Drag to reorder", tint = OriginalColors.TextSecondary)
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                CompactVideoRow(
                                    item = video,
                                    onClick = {
                                        // Its own object, so that of two copies the tapped one plays.
                                        val tapped = video.copy()
                                        val at = order.indexOf(row.key)
                                        onSelectVideo(tapped, order.rows.mapIndexed { i, r -> if (i == at) tapped else r.item })
                                    },
                                    onChannelClick = video.channelUrl.takeIf { it.isNotBlank() }?.let { { nav.openChannelOf(video) } },
                                    onRemove = remove,
                                    removeLabel = "Remove from playlist"
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            containerColor = OriginalColors.Sheet,
            title = { Text("Visibility", color = OriginalColors.TextPrimary) },
            text = {
                Column {
                    LibraryRepository.PLAYLIST_PRIVACY.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    LibraryRepository.setPlaylistPrivacy(playlist.id, option)
                                    showPrivacy = false
                                }
                                .padding(vertical = 10.dp)
                        ) {
                            androidx.compose.material3.RadioButton(selected = playlist.privacy == option, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(privacyLabel(option), color = OriginalColors.TextPrimary)
                                Text(
                                    when (option) {
                                        "PUBLIC" -> "Anyone can search for and view"
                                        "UNLISTED" -> "Anyone with the link can view"
                                        else -> "Only you can view"
                                    },
                                    color = OriginalColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPrivacy = false }) { Text("Close", color = OriginalColors.Accent) } }
        )
    }
    if (showRename) {
        TextInputDialog(
            title = "Rename playlist",
            initial = playlist.name,
            confirmLabel = "Save",
            onConfirm = {
                LibraryRepository.renamePlaylist(playlist.id, it)
                showRename = false
            },
            onDismiss = { showRename = false }
        )
    }
    if (showDelete) {
        ConfirmDialog(
            title = "Delete playlist?",
            message = "\"${playlist.name}\" will be removed. The videos themselves are not deleted.",
            confirmLabel = "Delete",
            onConfirm = {
                showDelete = false
                LibraryRepository.deletePlaylist(playlist.id)
            },
            onDismiss = { showDelete = false }
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Downloads
// ---------------------------------------------------------------------------------------------

/** Downloads manager: progress with pause / resume / cancel, finished files, storage used. */
@Composable
fun DownloadsScreen(
    nav: YouTubeNav,
    onSelectVideo: (MediaItemModel, List<MediaItemModel>) -> Unit,
    miniPlayer: MiniPlayerHooks
) {
    val context = LocalContext.current
    val downloads by LibraryRepository.downloads.collectAsState()
    val pending by DownloadRepository.pending.collectAsState()
    val states by DownloadRepository.states.collectAsState()
    // Walking the download folder is disk work: do it off the main thread (it used to run during composition).
    val usedBytes by androidx.compose.runtime.produceState(0L, downloads, pending) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DownloadRepository.totalBytesOnDisk(context) }
    }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    PageScaffold(
        title = "Downloads",
        onBack = nav.back,
        miniPlayer = miniPlayer,
        actions = {
            IconButton(onClick = { confirmDeleteAll = true }, enabled = downloads.isNotEmpty() || pending.isNotEmpty()) {
                Icon(Icons.Outlined.DeleteSweep, "Delete all downloads", tint = OriginalColors.TextPrimary)
            }
        }
    ) {
        if (downloads.isEmpty() && pending.isEmpty()) {
            OriginalEmptyState("No downloads", "Download a video from its menu to watch it offline.", icon = Icons.Outlined.FileDownload)
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 12.dp), modifier = Modifier.fillMaxSize()) {
                item(key = "storage") {
                    Text(
                        text = "${formatBytes(usedBytes)} used on this device",
                        fontSize = 13.sp,
                        color = OriginalColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                if (pending.isNotEmpty()) {
                    item(key = "h_progress") { SectionHeader("In progress") }
                    items(pending.distinctBy { it.item.id }, key = { "pd_${it.item.id}" }) { download ->
                        PendingRow(download, states[download.item.id], context)
                    }
                }
                if (downloads.isNotEmpty()) {
                    item(key = "h_done") { SectionHeader("Downloaded") }
                    items(downloads.distinctBy { it.id }, key = { "dl_${it.id}" }) { video ->
                        CompactVideoRow(
                            item = video,
                            onClick = { onSelectVideo(video, downloads) },
                            onRemove = { DownloadRepository.remove(video.id) },
                            removeLabel = "Delete download"
                        )
                    }
                }
            }
        }
    }

    if (confirmDeleteAll) {
        ConfirmDialog(
            title = "Delete all downloads?",
            message = "Finished and unfinished downloads will be removed from this device.",
            confirmLabel = "Delete all",
            onConfirm = {
                pending.forEach { DownloadRepository.cancel(context, it.item.id) }
                downloads.forEach { DownloadRepository.remove(it.id) }
                confirmDeleteAll = false
            },
            onDismiss = { confirmDeleteAll = false }
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        color = OriginalColors.TextPrimary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun PendingRow(download: PendingDownload, state: DownloadState?, context: android.content.Context) {
    val running = state is DownloadState.Downloading
    val progress = when (state) {
        is DownloadState.Downloading -> state.progress
        is DownloadState.Paused -> state.progress
        else -> 0f
    }
    val status = when (state) {
        is DownloadState.Downloading -> state.waitingFor?.let { "Waiting for $it" } ?: "Downloading • ${(progress * 100).toInt()}%"
        is DownloadState.Paused -> "Paused • ${(progress * 100).toInt()}%"
        is DownloadState.Error -> "Failed: ${state.message}"
        else -> "Waiting"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(96.dp)
                .height(54.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(OriginalColors.Chip)
        ) {
            if (download.item.artworkUrl.isNotEmpty()) {
                AsyncImage(
                    model = download.item.artworkUrl,
                    contentDescription = download.item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(download.item.title, fontSize = 14.sp, color = OriginalColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { progress },
                color = OriginalColors.TextPrimary,
                trackColor = OriginalColors.Chip,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${download.label} • $status",
                fontSize = 12.sp,
                color = OriginalColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = {
            if (running) DownloadRepository.pause(download.item.id) else DownloadRepository.resume(context, download.item.id)
        }) {
            Icon(
                imageVector = if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (running) "Pause" else "Resume",
                tint = OriginalColors.TextPrimary
            )
        }
        IconButton(onClick = { DownloadRepository.cancel(context, download.item.id) }) {
            Icon(Icons.Rounded.Close, "Cancel download", tint = OriginalColors.TextPrimary)
        }
    }
}

// ---------------------------------------------------------------------------------------------

@Composable
internal fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OriginalColors.Sheet,
        title = { com.nexusstream.app.ui.theme.GlassWindowBlur(); Text(title, color = OriginalColors.TextPrimary) },
        text = { Text(message, color = OriginalColors.TextSecondary) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel, color = OriginalColors.Accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = OriginalColors.TextSecondary) } }
    )
}

private fun privacyLabel(privacy: String): String = when (privacy) {
    "PUBLIC" -> "Public"
    "UNLISTED" -> "Unlisted"
    else -> "Private"
}
