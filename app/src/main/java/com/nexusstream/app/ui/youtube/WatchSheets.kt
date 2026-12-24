package com.nexusstream.app.ui.youtube

import com.nexusstream.app.ui.components.LoadMoreFeedback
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
import androidx.compose.runtime.derivedStateOf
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


// The watch page's transcript and live chat sheets. Split out of VideoWatchScreen.kt (same package), unchanged.

/** The video's captions as a scrolling transcript; the current line is highlighted and tapping a line seeks. */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TranscriptSheet(
    tracks: List<SubtitleOption>,
    preferredTag: String?,
    position: kotlinx.coroutines.flow.StateFlow<com.nexusstream.app.media.PlaybackPosition>,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val positionState = position.collectAsState()
    val defaultTrack = remember(tracks, preferredTag) {
        tracks.firstOrNull { it.languageTag == preferredTag }
            ?: tracks.firstOrNull { !it.autoGenerated && it.languageTag.startsWith(java.util.Locale.getDefault().language) }
            ?: tracks.firstOrNull { !it.autoGenerated } ?: tracks.firstOrNull()
    } ?: return
    var track by remember { mutableStateOf(defaultTrack) }
    var lines by remember(track) { mutableStateOf<FeedState<List<WatchExtras.TranscriptLine>>>(FeedState.Loading) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(track, attempt) {
        lines = withContext(Dispatchers.IO) { runCatching { WatchExtras.transcript(track) } }.toFeedState()
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val data = (lines as? FeedState.Data)?.value.orEmpty()
    // The highlighted line changes every few seconds; the position every 400 ms.
    val current by remember(data) { derivedStateOf { data.indexOfLast { it.startMs <= positionState.value.positionMs } } }
    val followed = remember(data) { intArrayOf(-1) }
    LaunchedEffect(current) {
        val previous = followed[0]
        followed[0] = current
        val follow = followTranscript(previous, listState.layoutInfo.visibleItemsInfo.map { it.index })
        if (follow && current > 2 && !listState.isScrollInProgress) listState.animateScrollToItem(current - 2)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OriginalColors.Sheet, contentColor = OriginalColors.TextPrimary, modifier = Modifier.floatingSheet(), shape = FloatingSheetShape, contentWindowInsets = { FloatingSheetInsets }) {
        com.nexusstream.app.ui.theme.GlassWindowBlur()
        Column(modifier = Modifier.fillMaxHeight(0.75f)) {
            Text(
                text = "Transcript",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = com.nexusstream.app.ui.theme.DisplayFamily,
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
                is FeedState.Error -> OriginalError(message = state.message, onRetry = { lines = FeedState.Loading; attempt++ })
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
internal fun LiveChatSheet(
    start: com.nexusstream.app.data.LiveChat.Start,
    position: kotlinx.coroutines.flow.StateFlow<com.nexusstream.app.media.PlaybackPosition>,
    onDismiss: () -> Unit
) {
    val positionState = position.collectAsState()
    var messages by remember(start) { mutableStateOf<List<com.nexusstream.app.data.LiveChat.Message>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(start) {
        var token: String? = start.continuation
        var lastPosition = -1L
        while (true) {
            // Read here, on the main thread: the player must not be asked from the network thread.
            val at = position.value.positionMs
            if (start.replay) {
                if (chatReplaySeeked(lastPosition, at)) {
                    messages = emptyList()
                    token = start.continuation
                }
                lastPosition = at
                // The replay runs with the video: don't fetch far past what is being watched.
                if (token == null || chatReplayAhead(messages.lastOrNull()?.offsetMs, at)) {
                    kotlinx.coroutines.delay(1000)
                    continue
                }
            }
            val ask = token ?: break
            val result = withContext(Dispatchers.IO) { runCatching { com.nexusstream.app.data.LiveChat.poll(ask, start.replay, at) } }
            val page = result.getOrNull()
            if (page == null) {
                error = result.exceptionOrNull()?.let { com.nexusstream.app.ui.components.FriendlyError.orFallback(it, "Couldn't load the chat") } ?: "Couldn't load the chat"
                kotlinx.coroutines.delay(5000)
                continue
            }
            error = null
            if (page.messages.isNotEmpty()) {
                val all = (messages + page.messages).distinctBy { it.id.ifEmpty { it.author + it.text + it.offsetMs } }
                messages = if (start.replay) trimChatReplay(all, position.value.positionMs) { it.offsetMs } else all.takeLast(CHAT_KEPT)
            }
            token = page.continuation
            if (token == null && !start.replay) error = "The chat has ended"
            kotlinx.coroutines.delay(page.pollAfterMs)
        }
    }
    // Replays show only what has been said up to the current position.
    val shown by remember(start) {
        derivedStateOf { if (start.replay) messages.filter { it.offsetMs <= positionState.value.positionMs } else messages }
    }
    LaunchedEffect(shown.lastOrNull()?.id, shown.size) { if (shown.isNotEmpty()) listState.animateScrollToItem(shown.size - 1) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OriginalColors.Sheet, contentColor = OriginalColors.TextPrimary, modifier = Modifier.floatingSheet(), shape = FloatingSheetShape, contentWindowInsets = { FloatingSheetInsets }) {
        com.nexusstream.app.ui.theme.GlassWindowBlur()
        Column(modifier = Modifier.fillMaxHeight(0.75f)) {
            Text(
                text = if (start.replay) "Live chat replay" else "Live chat",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = com.nexusstream.app.ui.theme.DisplayFamily,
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

private const val CHAT_KEPT = 300
private const val CHAT_AHEAD_MS = 30_000L

/** Whether the video jumped since the last look, so a chat replay has to start again from there. */
internal fun chatReplaySeeked(lastMs: Long, nowMs: Long): Boolean =
    lastMs >= 0 && (nowMs < lastMs - 5_000 || nowMs > lastMs + CHAT_AHEAD_MS)

/** Whether enough of the replay is already loaded past the position. */
internal fun chatReplayAhead(newestOffsetMs: Long?, positionMs: Long): Boolean =
    newestOffsetMs != null && newestOffsetMs > positionMs + CHAT_AHEAD_MS

/** Drops old messages only: those still to be reached by the video are all kept. */
internal fun <T> trimChatReplay(messages: List<T>, positionMs: Long, offsetMs: (T) -> Long): List<T> {
    val (said, ahead) = messages.partition { offsetMs(it) <= positionMs }
    return said.takeLast(CHAT_KEPT) + ahead
}

/** The transcript follows the video until the reader scrolls the current line out of sight. */
internal fun followTranscript(previousLine: Int, visibleLines: List<Int>): Boolean =
    previousLine < 0 || previousLine in visibleLines
