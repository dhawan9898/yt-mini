package com.nexusstream.app.ui.youtube

import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.drawBehind
import com.nexusstream.app.ui.theme.GlassIconButton as IconButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nexusstream.app.data.WatchPositions
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.components.OriginalColors
import com.nexusstream.app.ui.theme.pressScale
import androidx.compose.foundation.interaction.MutableInteractionSource

/**
 * The channel picture for [item]: its own, or one already known for the channel, or (when neither)
 * looked up once in the background, after which every card of that channel shows it.
 */
@Composable
internal fun rememberChannelAvatar(item: MediaItemModel, fallback: String = ""): String {
    val own = item.channelAvatarUrl.ifEmpty { fallback }
    val known by com.nexusstream.app.data.ChannelAvatars.known.collectAsState()
    androidx.compose.runtime.LaunchedEffect(item.channelUrl, own) {
        if (own.isNotEmpty()) com.nexusstream.app.data.ChannelAvatars.record(item.channelUrl, own)
        else com.nexusstream.app.data.ChannelAvatars.request(item.channelUrl)
    }
    return own.ifEmpty { com.nexusstream.app.data.ChannelAvatars.key(item.channelUrl)?.let { known[it] }.orEmpty() }
}

/**
 * Large feed card: thumbnail, avatar, title, "channel ▷ views age", ⋮ menu.
 * [onChannelClick] (avatar / channel name / menu "Go to channel") is optional.
 */
@Composable
internal fun YouTubeVideoCard(
    item: MediaItemModel,
    onClick: () -> Unit,
    /** Inset thumbnail in a rounded box (the default); false runs it edge to edge. */
    inset: Boolean = true,
    onChannelClick: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    removeLabel: String = "Remove",
    /** This card plays its silent inline preview (Home feed). */
    previewing: Boolean = false,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }
    // The whole card is the tap target, but only the picture bounces; the text stays still.
    val press = remember { MutableInteractionSource() }
    // Where the picture is on screen (a plain holder, so scrolling doesn't recompose the card):
    // the player grows out of it when the card is tapped.
    val thumbBounds = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = press,
                indication = null,
                onClickLabel = "Play ${item.title}",
                onClick = {
                    InlinePreview.handOff(item)
                    com.nexusstream.app.ui.components.PlayerOrigin.set(thumbBounds[0])
                    onClick()
                }
            )
    ) {
        Box(Modifier.onGloballyPositioned { thumbBounds[0] = it.boundsInRoot() }) {
            Thumbnail(item, inset, press = press, previewing = previewing)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(item.dominantColor)
                    .then(if (onChannelClick != null) Modifier.clickable(onClick = onChannelClick) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                val avatar = rememberChannelAvatar(item)
                if (avatar.isNotEmpty()) {
                    AsyncImage(
                        model = avatar,
                        contentDescription = item.artistOrChannel,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = item.artistOrChannel.take(1),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = OriginalColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 21.sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                MetaLine(item)
            }

            IconButton(onClick = { showMenu = true }) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Options",
                    tint = OriginalColors.TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }

    if (showMenu) {
        VideoMenuSheet(
            item = item,
            onDismiss = { showMenu = false },
            onOpenChannel = onChannelClick,
            onRemove = onRemove,
            removeLabel = removeLabel
        )
    }
}

/** Small horizontal row used in playlists and other dense lists. */
@Composable
internal fun CompactVideoRow(
    item: MediaItemModel,
    onClick: () -> Unit,
    onChannelClick: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    removeLabel: String = "Remove"
) {
    var showMenu by remember { mutableStateOf(false) }
    val press = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(interactionSource = press, indication = null, onClickLabel = "Play ${item.title}", onClick = onClick)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(modifier = Modifier.width(160.dp)) {
            Thumbnail(item, inset = false, rounded = true, press = press)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = OriginalColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 19.sp
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = listOf(item.artistOrChannel, viewsText(item))
                    .filter { it.isNotBlank() }.joinToString(" • "),
                fontSize = 12.sp,
                color = OriginalColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = { showMenu = true }) {
            Icon(Icons.Rounded.MoreVert, "Options", tint = OriginalColors.TextPrimary, modifier = Modifier.size(20.dp))
        }
    }

    if (showMenu) {
        VideoMenuSheet(
            item = item,
            onDismiss = { showMenu = false },
            onOpenChannel = onChannelClick,
            onRemove = onRemove,
            removeLabel = removeLabel
        )
    }
}

@Composable
private fun Thumbnail(
    item: MediaItemModel,
    inset: Boolean,
    rounded: Boolean = false,
    press: MutableInteractionSource? = null,
    previewing: Boolean = false
) {
    val previewId by InlinePreview.playingId.collectAsState()
    val previewShown = previewing && previewId == item.id
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (inset) Modifier.padding(horizontal = 12.dp) else Modifier)
            .aspectRatio(16f / 9f)
            .then(if (press != null) Modifier.pressScale(press, 0.96f) else Modifier)
            .then(if (inset || rounded) Modifier.clip(RoundedCornerShape(if (rounded) 14.dp else 22.dp)) else Modifier)
            .background(OriginalColors.Chip)
    ) {
        // A soft shimmer sweeps the box until the picture arrives, so loading feels alive.
        var loaded by remember(item.artworkUrl) { mutableStateOf(false) }
        if (!loaded) LoadingShimmer()
        if (item.artworkUrl.isNotEmpty()) {
            AsyncImage(
                model = item.artworkUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                modifier = Modifier.fillMaxSize()
            )
        }
        if (previewing) InlinePreviewLayer(item)
        // Some sources (channel RSS) don't report a duration; hide the badge rather than show 0:00.
        if (previewShown) {
            // The preview draws its own time left and scrubber.
        } else if (item.isLive) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .background(OriginalColors.Red, RoundedCornerShape(9.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(text = "LIVE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        } else if (item.durationMs > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .background(Color.Black.copy(alpha = 0.66f), RoundedCornerShape(9.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = formatVideoDuration(item.durationMs),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White
                )
            }
        }
        if (!previewShown) WatchedBar(item.id, Modifier.align(Alignment.BottomStart))
    }
}

/** How much of a video was watched, as a red bar along the bottom of its picture, like YouTube's. */
@Composable
internal fun WatchedBar(videoId: String, modifier: Modifier = Modifier) {
    val revision = WatchPositions.revision.collectAsState()
    // Places are saved every few seconds while something plays; only the bar that changed is redrawn.
    val watched by remember(videoId) {
        androidx.compose.runtime.derivedStateOf { revision.value; WatchPositions.fraction(videoId) }
    }
    if (watched <= 0f) return
    Box(modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.4f))) {
        Box(Modifier.fillMaxWidth(watched).fillMaxHeight().background(OriginalColors.Red))
    }
}

/** "Channel · 1.2M views · 3 days ago", the one grey line YouTube shows under the title. */
@Composable
private fun MetaLine(item: MediaItemModel) {
    Text(
        text = videoMetaText(item),
        fontSize = 12.sp,
        color = OriginalColors.TextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/** A light band sweeping across a loading picture, as iOS placeholders do. */
@Composable
internal fun LoadingShimmer(modifier: Modifier = Modifier) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween<Float>(1400, easing = androidx.compose.animation.core.LinearEasing)
        ),
        label = "shimmerSweep"
    )
    val glow = OriginalColors.TextPrimary.copy(alpha = if (com.nexusstream.app.ui.theme.ThemeState.palette.isDark) 0.06f else 0.10f)
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val x = size.width * progress
                drawRect(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(androidx.compose.ui.graphics.Color.Transparent, glow, androidx.compose.ui.graphics.Color.Transparent),
                        start = androidx.compose.ui.geometry.Offset(x - size.width * 0.5f, 0f),
                        end = androidx.compose.ui.geometry.Offset(x + size.width * 0.5f, size.height)
                    )
                )
            }
    )
}

/**
 * "977K views" / "1.2K watching": the count with its word added only when it doesn't already have
 * one (sources give "977K" or "977K views"; lists showed "977K views views").
 */
internal fun viewsText(item: MediaItemModel): String = item.viewsOrPlays.trim().let { v ->
    when {
        v.isEmpty() -> ""
        v.contains("watching", ignoreCase = true) || v.contains("view", ignoreCase = true) || v.contains("play", ignoreCase = true) -> v
        item.isLive -> "$v watching"
        else -> "$v views"
    }
}

/** The channel, views and age joined with middle dots; anything unknown is left out. */
internal fun videoMetaText(item: MediaItemModel): String {
    return listOf(item.artistOrChannel.trim(), viewsText(item), item.publishDate.trim())
        .filter { it.isNotEmpty() }
        .joinToString(" \u00b7 ")
}

internal fun formatVideoDuration(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val seconds = totalSec % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
