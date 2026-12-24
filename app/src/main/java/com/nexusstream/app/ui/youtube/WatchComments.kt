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
import kotlinx.coroutines.CoroutineScope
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


// The watch page's comments: the list with its sort chips, rows with likes and replies, and the composer.
// Split out of VideoWatchScreen.kt (same package), unchanged.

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

    val loadMoreContext = androidx.compose.ui.platform.LocalContext.current
    fun loadMore() {
        val current = cursor ?: return
        if (!current.hasMore || loadingMore) return
        loadingMore = true
        scope.launch {
            try {
                current.next().onSuccess { next ->
                    items = items + next.items
                    cursor = next
                }.onFailure { LoadMoreFeedback.failed(loadMoreContext, it) }
            } finally {
                // Also when the screen is left mid-load, so the list never stays stuck "loading".
                loadingMore = false
            }
        }
    }

    // YouTube's Top / Newest when the comments came from its API; otherwise the loaded
    // comments re-sorted by like count.
    var mostLiked by remember { mutableStateOf(false) }
    val shown = remember(items, mostLiked) { if (mostLiked) items.sortedByDescending { it.likes } else items }
    // What the reader did (likes, opened replies, half-typed text) is held here, not in the rows:
    // a row scrolled out of sight is thrown away, and its coroutines with it.
    val keys = remember(shown) { commentKeys(shown) }
    val rows = remember(page) { HashMap<String, CommentRowState>() }
    val composer = remember(page.createParams) { ComposerState() }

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
                CommentComposer(composer, avatarUrl = profile?.avatarUrl.orEmpty(), placeholder = "Add a comment...") { text, done ->
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { runCatching { CommentsApi.post(createParams, text) } }
                        done(result.isSuccess)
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
        itemsIndexed(shown, key = { index, _ -> keys[index] }) { index, comment ->
            CommentRow(comment, rows.getOrPut(keys[index]) { CommentRowState(comment) }, scope)
        }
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

/**
 * Avatar, a text field and a send button. [onSend] gets the trimmed text and reports back whether it
 * was sent: only then is the field emptied, so a comment that failed is still there to send again.
 */
@Composable
internal fun CommentComposer(state: ComposerState, avatarUrl: String, placeholder: String, onSend: (String, done: (Boolean) -> Unit) -> Unit) {
    var text by state::text
    var sending by state::sending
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
                val sent = text
                sending = true
                onSend(sent.trim()) { ok ->
                    sending = false
                    if (ok && text == sent) text = ""
                }
            }, enabled = !sending) {
                Icon(Icons.AutoMirrored.Rounded.Send, "Send", tint = if (sending) OriginalColors.TextSecondary else OriginalColors.Accent)
            }
        }
    }
}

/**
 * Description text with tappable web links, timestamps (they seek the video), #hashtags (they
 * search for the tag) and @mentions (they open the channel).
 */
@Composable
internal fun LinkifiedText(
    text: String,
    onSeek: (Long) -> Unit,
    onHashtag: (String) -> Unit = {},
    onMention: (String) -> Unit = {}
) {
    val currentSeek by rememberUpdatedState(onSeek)
    val currentHashtag by rememberUpdatedState(onHashtag)
    val currentMention by rememberUpdatedState(onMention)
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
                        withLink(LinkAnnotation.Clickable("timestamp") { link.value.toLongOrNull()?.let(currentSeek) }) {
                            withStyle(linkStyle) { append(shown) }
                        }
                    DescriptionLink.Kind.HASHTAG ->
                        withLink(LinkAnnotation.Clickable("hashtag") { currentHashtag(link.value) }) {
                            withStyle(linkStyle) { append(shown) }
                        }
                    DescriptionLink.Kind.MENTION ->
                        withLink(LinkAnnotation.Clickable("mention") { currentMention(link.value) }) {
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
internal fun CommentAvatar(comment: CommentModel, size: androidx.compose.ui.unit.Dp) {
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

/** Text typed into a comment box, and whether it is being sent. */
internal class ComposerState {
    var text by mutableStateOf("")
    var sending by mutableStateOf(false)
}

/** What the reader did with one comment. */
internal class CommentRowState(comment: CommentModel) {
    var liked by mutableStateOf(comment.isLiked)
    var replies by mutableStateOf<List<CommentModel>?>(null)
    var loadingReplies by mutableStateOf(false)
    var replying by mutableStateOf(false)
    val composer = ComposerState()
    val replyRows = HashMap<String, CommentRowState>()
}

/** A list key per comment that stays the same when comments are added above, and never repeats. */
internal fun commentKeys(comments: List<CommentModel>): List<String> {
    val seen = HashMap<String, Int>()
    return comments.map { c ->
        val base = c.id.ifEmpty { "${c.author}|${c.text}" }
        val before = seen.getOrDefault(base, 0)
        seen[base] = before + 1
        if (before == 0) "comment_$base" else "comment_${base}_$before"
    }
}

/** [scope] belongs to the list, so a like or a reply load finishes even if its row scrolls away. */
@Composable
internal fun CommentRow(comment: CommentModel, state: CommentRowState, scope: CoroutineScope, isReply: Boolean = false) {
    var replies by state::replies
    var loadingReplies by state::loadingReplies
    var liked by state::liked
    var replying by state::replying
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
                CommentComposer(state.composer, avatarUrl = profile?.avatarUrl.orEmpty(), placeholder = "Add a reply...") { text, done ->
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { CommentsApi.reply(replyParams, text) } }
                            .also { done(it.isSuccess) }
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
        replies?.let { list ->
            val replyKeys = commentKeys(list)
            list.forEachIndexed { index, reply ->
                androidx.compose.runtime.key(replyKeys[index]) {
                    CommentRow(reply, state.replyRows.getOrPut(replyKeys[index]) { CommentRowState(reply) }, scope, isReply = true)
                }
            }
        }
    }
}
