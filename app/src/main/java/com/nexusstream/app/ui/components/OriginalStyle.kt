package com.nexusstream.app.ui.components

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.foundation.layout.navigationBarsPadding
import com.nexusstream.app.ui.theme.glassTile
import com.nexusstream.app.ui.theme.GlassIconButton as IconButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import kotlin.math.abs
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.player.PlayPauseMorphButton
import com.nexusstream.app.ui.theme.ThemeState
import com.nexusstream.app.ui.theme.GlassMotion
import com.nexusstream.app.ui.theme.GlassWeight
import com.nexusstream.app.ui.theme.bouncyClickable
import com.nexusstream.app.ui.theme.liquidGlass
import com.nexusstream.app.ui.theme.selectionTick
import com.nexusstream.app.ui.theme.pressScale
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.graphicsLayer
import dev.chrisbanes.haze.HazeState

/**
 * Flat, near-black palette matching the official YouTube / YouTube Music apps.
 */
object OriginalColors {
    // Backed by the current theme palette (compose state), so these can be read anywhere.
    val YouTubeBackground: Color get() = ThemeState.palette.background
    val MusicBackground: Color get() = ThemeState.palette.musicBackground
    val Chip: Color get() = ThemeState.palette.chip
    val MusicChip: Color get() = ThemeState.palette.musicChip
    val MiniPlayer: Color get() = ThemeState.palette.surface
    /** Sheets and dialogs: frosted glass where the window behind can be blurred, solid otherwise. */
    val Sheet: Color get() = ThemeState.palette.let {
        when {
            // Clear glass: sheets and dialogs are see-through. Where Android blurs the app behind
            // them (Android 12+, cross-window blur on) they can be very clear; without that blur a
            // little more body keeps their text readable over the page.
            ThemeState.clearGlass && ThemeState.windowBlur -> it.surface.copy(alpha = if (it.isDark) 0.30f else 0.38f)
            ThemeState.clearGlass -> it.surface.copy(alpha = if (it.isDark) 0.62f else 0.68f)
            ThemeState.windowBlur -> it.surface.copy(alpha = if (it.isDark) 0.90f else 0.92f)
            else -> it.surface
        }
    }
    val Divider: Color get() = ThemeState.palette.divider
    val TextPrimary: Color get() = ThemeState.palette.text
    val TextSecondary: Color get() = ThemeState.palette.textSecondary
    /** Text colour for use on a TextPrimary-coloured filled button. */
    val OnInverse: Color get() = ThemeState.palette.onInverse
    /** The one accent colour: links, "new" dots, dialog actions. */
    val Accent: Color get() = ThemeState.palette.accent
    /** Errors. */
    val Danger: Color get() = ThemeState.palette.danger
    /** Brand red: logos, progress, live badges. */
    val Red = Color(0xFFFF0033)
}

/**
 * Horizontally scrolling filter chips: unselected = dark grey, selected = solid white with black text.
 */
@Composable
fun OriginalFilterChips(
    labels: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    unselectedColor: Color,
    modifier: Modifier = Modifier,
    /** Optional square icon chip shown before the labels (e.g. the Explore compass). */
    leadingIcon: ImageVector? = null,
    onLeadingClick: () -> Unit = {}
) {
    val view = androidx.compose.ui.platform.LocalView.current
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (leadingIcon != null) {
            item {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .glassTile(RoundedCornerShape(10.dp))
                        .clickable(onClick = onLeadingClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(leadingIcon, contentDescription = "Explore", tint = OriginalColors.TextPrimary, modifier = Modifier.size(20.dp))
                }
            }
        }
        items(labels) { label ->
            val isSelected = label == selected
            // Clear glass, filling with tinted glass when selected.
            val selectedness by animateFloatAsState(
                targetValue = if (isSelected) 1f else 0f,
                animationSpec = GlassMotion.snappy(),
                label = "ChipFill"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) OriginalColors.OnInverse else OriginalColors.TextPrimary,
                animationSpec = GlassMotion.snappy(),
                label = "ChipText"
            )
            Box(
                modifier = Modifier
                    .heightIn(min = 32.dp)
                    .bouncyClickable(pressedScale = 0.94f) {
                        if (!isSelected) view.selectionTick()
                        onSelect(label)
                    }
                    .glassTile(
                        RoundedCornerShape(10.dp),
                        fill = if (selectedness > 0.02f) OriginalColors.TextPrimary.copy(alpha = selectedness) else null
                    )
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = textColor
                )
            }
        }
    }
}

/**
 * Docked mini player as a floating glass capsule. With a [backdrop] it blurs the content scrolling
 * underneath. Swipe up to expand, swipe sideways (or tap ✕) to close it and stop playback; let go
 * early and it springs back.
 */
@Composable
fun OriginalMiniPlayer(
    item: MediaItemModel,
    isPlaying: Boolean,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    backdrop: HazeState? = null,
    /** A video playing minimised: its live picture replaces the artwork (16:9), as in YouTube's mini player. */
    videoPlayer: androidx.media3.common.Player? = null
) {
    val currentOnExpand by rememberUpdatedState(onExpand)
    val currentOnClose by rememberUpdatedState(onClose)
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val shownX by animateFloatAsState(if (dragging) dragX else 0f, if (dragging) snap<Float>() else GlassMotion.bouncy<Float>(), label = "MiniDragX")
    val shownY by animateFloatAsState(if (dragging) dragY else 0f, if (dragging) snap<Float>() else GlassMotion.bouncy<Float>(), label = "MiniDragY")
    val shape = RoundedCornerShape(18.dp)
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = shownX
                // Rubber band: an upward pull moves it a little, hinting that it expands.
                translationY = (shownY * 0.25f).coerceAtMost(0f)
                alpha = 1f - (abs(shownX) / (size.width.coerceAtLeast(1f))).coerceIn(0f, 0.6f)
            }
            .pressScale(interaction, 0.98f)
            .liquidGlass(shape, backdrop, GlassWeight.Regular, elevation = 10.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = {
                        val closeThreshold = size.width * 0.35f
                        val expandThreshold = 48.dp.toPx()
                        if (abs(dragX) > closeThreshold && currentOnClose != null) {
                            currentOnClose?.invoke()
                        } else if (dragY < -expandThreshold && abs(dragY) > abs(dragX)) {
                            currentOnExpand()
                        }
                        dragging = false
                        dragX = 0f
                        dragY = 0f
                    },
                    onDragCancel = {
                        dragging = false
                        dragX = 0f
                        dragY = 0f
                    }
                ) { change, amount ->
                    change.consume()
                    dragX += amount.x
                    dragY += amount.y
                }
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onExpand)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(start = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .then(if (videoPlayer != null) Modifier.size(width = 76.dp, height = 43.dp) else Modifier.size(42.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .background(item.dominantColor)
            ) {
                if (videoPlayer != null) {
                    VideoSurface(player = videoPlayer, fill = true, modifier = Modifier.fillMaxSize())
                } else if (item.artworkUrl.isNotEmpty()) {
                    AsyncImage(
                        model = item.artworkUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = OriginalColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.artistOrChannel,
                    fontSize = 12.sp,
                    color = OriginalColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            PlayPauseMorphButton(
                isPlaying = isPlaying,
                onClick = onTogglePlay,
                size = 40.dp,
                tint = OriginalColors.TextPrimary,
                glowColor = Color.Transparent,
                flatBackground = Color.Transparent
            )
            if (onClose != null) {
                IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close player",
                        tint = OriginalColors.TextPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

/** Space between floating glass (bars, sheets) and the screen edges. */
val FLOATING_INSET = 10.dp

/** Space between a floating sheet and the screen edges / the system navigation bar. */
val SHEET_INSET = 10.dp

/** Shape of the floating top bars. */
val FloatingBarShape = RoundedCornerShape(26.dp)

/** Floating sheets: rounded on all sides, so they hover above the bottom edge instead of resting on it. */
val FloatingSheetShape = RoundedCornerShape(30.dp)

/**
 * Lifts a bottom sheet off the screen edges like a floating window: it sits above the system
 * navigation bar with a gap on every side. Pass as the sheet's `modifier`, with
 * [FloatingSheetShape] and `contentWindowInsets = { FloatingSheetInsets }` (the lift already clears the bar).
 */
fun Modifier.floatingSheet(): Modifier = this
    .navigationBarsPadding()
    .padding(start = SHEET_INSET, end = SHEET_INSET, bottom = SHEET_INSET)

/** No extra inset inside a floating sheet: [floatingSheet] already keeps it above the navigation bar. */
val FloatingSheetInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)

data class BottomNavEntry(
    val label: String,
    val icon: ImageVector,
    /** Shown instead of [icon] when this tab is selected (outline -> filled). */
    val selectedIcon: ImageVector = icon
)

/**
 * Flat bottom navigation bar.
 */
@Composable
fun OriginalBottomNav(
    entries: List<BottomNavEntry>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    background: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(background)
            .height(56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        entries.forEachIndexed { index, entry ->
            val tint = if (index == selectedIndex) OriginalColors.TextPrimary else OriginalColors.TextSecondary
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab
                    ) { onSelect(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = if (index == selectedIndex) entry.selectedIcon else entry.icon,
                    contentDescription = entry.label,
                    tint = tint,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = entry.label,
                    fontSize = 10.sp,
                    color = tint,
                    fontWeight = if (index == selectedIndex) FontWeight.Medium else FontWeight.Normal
                )
            }
        }
    }
}

/**
 * Centered empty-state message for tabs with no content yet.
 */
@Composable
fun OriginalEmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.VideoLibrary
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 40.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        StateBadge(icon)
        Spacer(modifier = Modifier.height(16.dp))
        Text(text = title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = OriginalColors.TextPrimary, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = message, fontSize = 14.sp, lineHeight = 20.sp, color = OriginalColors.TextSecondary, textAlign = TextAlign.Center)
    }
}

/** The soft round symbol above an empty or error message, as iOS shows above "No Results". */
@Composable
private fun StateBadge(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .glassTile(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = OriginalColors.TextSecondary, modifier = Modifier.size(30.dp))
    }
}

/** Load state for a network-backed list. */
sealed interface FeedState<out T> {
    data object Loading : FeedState<Nothing>
    data class Error(val message: String) : FeedState<Nothing>
    data class Data<T>(val value: T) : FeedState<T>
}

/** Converts a [Result] into a [FeedState]. */
fun <T> Result<T>.toFeedState(): FeedState<T> = fold(
    onSuccess = { FeedState.Data(it) },
    onFailure = { FeedState.Error(FriendlyError.message(it)) }
)

@Composable
fun OriginalLoading(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = OriginalColors.TextPrimary, strokeWidth = 2.dp, modifier = Modifier.size(32.dp))
    }
}

/** Lets an error screen offer the user's downloads when the device is offline (set by the home screen). */
val LocalOpenDownloads = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
fun OriginalError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val openDownloads = LocalOpenDownloads.current
    val online by com.nexusstream.app.data.NetworkStatus.online.collectAsState()
    val connectionProblem = message == FriendlyError.OFFLINE || message == FriendlyError.SLOW
    // A load that failed for want of a connection loads again by itself once one is back (only on
    // the offline -> online change, never in a loop while the error stays on screen).
    val currentRetry by rememberUpdatedState(onRetry)
    var wasOffline by remember { mutableStateOf(!online) }
    LaunchedEffect(online) {
        if (!online) {
            wasOffline = true
        } else if (wasOffline && connectionProblem) {
            wasOffline = false
            kotlinx.coroutines.delay(600) // let the new network settle
            currentRetry()
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        StateBadge(if (message == FriendlyError.OFFLINE) Icons.Outlined.WifiOff else Icons.Outlined.ErrorOutline)
        Spacer(modifier = Modifier.height(16.dp))
        Text(text = if (message == FriendlyError.OFFLINE && !online) "You're offline" else "Couldn't load content", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = OriginalColors.TextPrimary, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = message, fontSize = 14.sp, lineHeight = 20.sp, color = OriginalColors.TextSecondary,
            maxLines = 4, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        Box(
            modifier = Modifier
                .bouncyClickable(onClick = onRetry)
                .clip(RoundedCornerShape(18.dp))
                .glassTile(RoundedCornerShape(18.dp), fill = OriginalColors.TextPrimary)
                .padding(horizontal = 28.dp, vertical = 10.dp)
        ) {
            Text(text = "Retry", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = OriginalColors.OnInverse)
        }
        if (message == FriendlyError.OFFLINE && openDownloads != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Watch your downloads",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = OriginalColors.TextPrimary,
                modifier = Modifier
                    .bouncyClickable(onClick = openDownloads)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}


/**
 * The connection pill at the top of the app: "No connection" while offline, then a short
 * "Back online" when the connection returns. Nothing at all while online.
 */
@Composable
fun OfflineBanner(modifier: Modifier = Modifier) {
    val online by com.nexusstream.app.data.NetworkStatus.online.collectAsState()
    var showBackOnline by remember { mutableStateOf(false) }
    var seenOffline by remember { mutableStateOf(false) }
    LaunchedEffect(online) {
        if (!online) {
            seenOffline = true
            showBackOnline = false
        } else if (seenOffline) {
            showBackOnline = true
            kotlinx.coroutines.delay(2_000)
            showBackOnline = false
        }
    }
    androidx.compose.animation.AnimatedVisibility(
        visible = !online || showBackOnline,
        modifier = modifier,
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { -it },
        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { -it }
    ) {
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .padding(top = 56.dp)
                .clip(RoundedCornerShape(50))
                .background(if (online) Color(0xFF2E7D32) else Color(0xE6202020))
                .padding(horizontal = 14.dp, vertical = 7.dp)
                .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!online) {
                Icon(Icons.Outlined.WifiOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = if (online) "Back online" else "No connection · downloads still play",
                color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium
            )
        }
    }
}
