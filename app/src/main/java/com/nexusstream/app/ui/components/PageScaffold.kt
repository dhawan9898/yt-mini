package com.nexusstream.app.ui.components

import com.nexusstream.app.ui.theme.statusBarFade
import com.nexusstream.app.ui.theme.GlassIconButton as IconButton
import androidx.compose.foundation.background
import com.nexusstream.app.media.MediaPlaybackService
import com.nexusstream.app.media.PlaybackState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.theme.GlassMotion
import com.nexusstream.app.ui.theme.GlassWeight
import com.nexusstream.app.ui.theme.LocalChromePadding
import com.nexusstream.app.ui.theme.glassBackdrop
import com.nexusstream.app.ui.theme.liquidGlass
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import dev.chrisbanes.haze.HazeState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.nexusstream.app.ui.theme.edgeHairline
import com.nexusstream.app.ui.theme.rememberScrollEdge
import com.nexusstream.app.ui.theme.rememberScrollEdgeFrost

/** What a page needs to draw the docked mini-player. */
class MiniPlayerHooks(
    val item: MediaItemModel?,
    val isPlaying: Boolean,
    val onExpand: () -> Unit,
    val onTogglePlay: () -> Unit,
    val onClose: (() -> Unit)? = null,
    /** Set while a video plays: pages then show the floating picture-in-picture window, as the home screen does. */
    val floating: FloatingHooks? = null,
    /** A video minimised into the docked bar (floating window off): the bar shows its live picture. */
    val videoPlayer: androidx.media3.common.Player? = null,
    /** For the progress line on the bar. */
    val service: MediaPlaybackService? = null
)

/** The floating window reads the player state itself, so pages never recompose on position ticks. */
class FloatingHooks(val service: MediaPlaybackService)

/**
 * Full-screen page chrome: a glass top bar (back arrow + title) under the status bar, the content,
 * and the glass mini-player (when something is playing) above the navigation bar.
 *
 * With [scrollsUnderChrome] the content fills the whole page and the bars float over it, blurring
 * it as it scrolls underneath; the content must then add [LocalChromePadding] to its list padding.
 * Without it the content is laid out between the bars.
 */
@Composable
fun PageScaffold(
    title: String,
    onBack: () -> Unit,
    miniPlayer: MiniPlayerHooks,
    modifier: Modifier = Modifier,
    /** YT Music pages use the music background. */
    music: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    /** Replaces the title text (e.g. with a search field). */
    header: (@Composable RowScope.() -> Unit)? = null,
    scrollsUnderChrome: Boolean = false,
    /** On tablets the content is centred in a column this wide; pages with their own grid pass Dp.Unspecified. */
    maxContentWidth: androidx.compose.ui.unit.Dp = PAGE_MAX_WIDTH,
    content: @Composable () -> Unit
) {
    val floating = miniPlayer.floating?.takeIf { miniPlayer.item != null }
    // A playing video floats over the page; audio keeps the docked bar.
    val playing = miniPlayer.item.takeIf { floating == null }
    val floatingWindow = @Composable {
        val hooks = floating
        val item = miniPlayer.item
        if (hooks != null && item != null) {
            FloatingMiniPlayer(
                item = item,
                playbackService = hooks.service,
                onExpand = miniPlayer.onExpand,
                onClose = miniPlayer.onClose ?: {},
                modifier = Modifier.statusBarsPadding().padding(top = 56.dp, end = 12.dp, bottom = 12.dp).navigationBarsPadding()
            )
        }
    }
    // Keeps the last item on screen while the mini player slides away after closing.
    val shownItem = remember { mutableStateOf<MediaItemModel?>(null) }.apply { if (playing != null) value = playing }.value
    val background = if (music) OriginalColors.MusicBackground else OriginalColors.YouTubeBackground

    // The bar is clear glass while the page is at its top and frosts over (with a hairline) as
    // the content scrolls underneath it, like iOS.
    val scrollEdge = rememberScrollEdge()
    val frost = rememberScrollEdgeFrost(scrollEdge)
    val topBar = @Composable { backdrop: HazeState?, barModifier: Modifier ->
        Row(
            modifier = barModifier
                .fillMaxWidth()
                // A floating glass capsule, clear of the screen edges (iOS 26 style), over a fade
                // that veils what scrolls under the status bar.
                .statusBarFade(frost)
                .statusBarsPadding()
                .padding(horizontal = FLOATING_INSET, vertical = 6.dp)
                .liquidGlass(FloatingBarShape, backdrop, GlassWeight.Bar, clarity = 1f - frost)
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = OriginalColors.TextPrimary)
            }
            if (header != null) {
                header()
            } else {
                PageTitle(title, Modifier.weight(1f))
            }
            actions()
        }
    }
    val bottomBar = @Composable { backdrop: HazeState?, barModifier: Modifier ->
        Box(modifier = barModifier.fillMaxWidth().navigationBarsPadding()) {
            AnimatedVisibility(
                visible = playing != null,
                modifier = Modifier.align(Alignment.Center),
                enter = slideInVertically(GlassMotion.smooth()) { it } + fadeIn(),
                exit = slideOutVertically(GlassMotion.smooth()) { it } + fadeOut()
            ) {
                val item = shownItem
                if (item != null) {
                    Box(
                        Modifier.widthIn(max = 560.dp)
                            .padding(start = DOCK_INSET, end = DOCK_INSET, top = 8.dp, bottom = DOCK_INSET)
                    ) {
                        OriginalMiniPlayer(
                            item = item,
                            isPlaying = miniPlayer.isPlaying,
                            onExpand = miniPlayer.onExpand,
                            onTogglePlay = miniPlayer.onTogglePlay,
                            onClose = miniPlayer.onClose,
                            backdrop = backdrop,
                            videoPlayer = miniPlayer.videoPlayer
                        )
                        PlaybackLine(miniPlayer.service, Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp))
                    }
                }
            }
        }
    }

    if (!scrollsUnderChrome) {
        Box(modifier = modifier.fillMaxSize().background(background)) {
            Column(modifier = Modifier.fillMaxSize()) {
                topBar(null, Modifier)
                Box(modifier = Modifier.weight(1f).nestedScroll(scrollEdge.connection)) {
                    CenteredColumn(Modifier.fillMaxSize(), maxContentWidth) { content() }
                }
                bottomBar(null, Modifier)
            }
            floatingWindow()
        }
        return
    }

    val backdrop = remember { HazeState() }
    val density = LocalDensity.current
    var topHeight by remember { mutableStateOf(0.dp) }
    var bottomHeight by remember { mutableStateOf(0.dp) }
    Box(modifier = modifier.fillMaxSize().background(background)) {
        Box(modifier = Modifier.fillMaxSize().glassBackdrop(backdrop).nestedScroll(scrollEdge.connection)) {
            CompositionLocalProvider(LocalChromePadding provides PaddingValues(top = topHeight, bottom = bottomHeight)) {
                CenteredColumn(Modifier.fillMaxSize(), maxContentWidth) { content() }
            }
        }
        topBar(backdrop, Modifier.align(Alignment.TopCenter).onSizeChanged { topHeight = with(density) { it.height.toDp() } })
        bottomBar(backdrop, Modifier.align(Alignment.BottomCenter).onSizeChanged { bottomHeight = with(density) { it.height.toDp() } })
        floatingWindow()
    }
}

/**
 * A page title that glides in from the right as the page is pushed, and cross-fades (with a small
 * slide) when it changes, like an iOS navigation bar title.
 */
@Composable
private fun PageTitle(title: String, modifier: Modifier = Modifier) {
    // Already partly there when the page slides in, so the title never lags behind the page.
    val arrival = remember { Animatable(0.45f) }
    LaunchedEffect(Unit) { arrival.animateTo(1f, spring(dampingRatio = 1f, stiffness = 260f)) }
    val density = LocalDensity.current
    AnimatedContent(
        targetState = title,
        transitionSpec = {
            (fadeIn(GlassMotion.snappy()) + slideInHorizontally(GlassMotion.smooth()) { it / 8 }) togetherWith
                (fadeOut(GlassMotion.snappy()) + slideOutHorizontally(GlassMotion.smooth()) { -it / 8 })
        },
        contentAlignment = Alignment.CenterStart,
        label = "PageTitle",
        modifier = modifier.graphicsLayer {
            alpha = arrival.value
            translationX = (1f - arrival.value) * with(density) { 28.dp.toPx() }
        }
    ) { text ->
        Text(
            text = text,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = com.nexusstream.app.ui.theme.DisplayFamily,
            color = OriginalColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Same as the list version, for a [LazyVerticalGrid]. */
@Composable
fun OnReachEnd(gridState: LazyGridState, buffer: Int = 4, onReachEnd: () -> Unit) {
    val callback by rememberUpdatedState(onReachEnd)
    LaunchedEffect(gridState) {
        snapshotFlow {
            val info = gridState.layoutInfo
            info.totalItemsCount to (info.visibleItemsInfo.lastOrNull()?.index ?: -1)
        }.collect { (total, last) ->
            if (total > 0 && last >= total - 1 - buffer) callback()
        }
    }
}

/**
 * Calls [onReachEnd] whenever the list is scrolled within [buffer] items of its end.
 * The callback must guard against repeated calls (e.g. with a "loading" flag).
 */
@Composable
fun OnReachEnd(listState: LazyListState, buffer: Int = 4, onReachEnd: () -> Unit) {
    val callback by rememberUpdatedState(onReachEnd)
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            info.totalItemsCount to (info.visibleItemsInfo.lastOrNull()?.index ?: -1)
        }.collect { (total, last) ->
            if (total > 0 && last >= total - 1 - buffer) callback()
        }
    }
}
