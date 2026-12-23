package com.nexusstream.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Grey shapes in the layout of the video cards that are about to load, gently pulsing, instead of
 * a lone spinner in the middle. The content then fades in where the shapes were, so nothing jumps,
 * and the page reads as "loading videos" at a glance. Screen readers hear "Loading".
 */
@Composable
fun VideoFeedSkeleton(modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(0.dp), cards: Int = 4) {
    val alpha = skeletonAlpha()
    // Measured at full height and clipped: the last placeholder is cut at the edge, never squashed.
    Column(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .padding(contentPadding)
            .wrapContentHeight(Alignment.Top, unbounded = true)
            .semantics { contentDescription = "Loading" }
            .graphicsLayer { this.alpha = alpha() }
    ) {
        repeat(cards) {
            Box(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(OriginalColors.Chip)
            )
            Row(modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 20.dp)) {
                Bone(36.dp, 36.dp, CircleShape)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Bone(height = 14.dp, fraction = 0.9f)
                    Spacer(Modifier.height(8.dp))
                    Bone(height = 12.dp, fraction = 0.55f)
                }
            }
        }
    }
}

/** Rows of a list (comments, playlists, songs) while they load: a square or circle and two lines. */
@Composable
fun ListSkeleton(modifier: Modifier = Modifier, rows: Int = 6, round: Boolean = false, contentPadding: PaddingValues = PaddingValues(0.dp)) {
    val alpha = skeletonAlpha()
    // Measured at full height and clipped: the last placeholder is cut at the edge, never squashed.
    Column(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .padding(contentPadding)
            .wrapContentHeight(Alignment.Top, unbounded = true)
            .semantics { contentDescription = "Loading" }
            .graphicsLayer { this.alpha = alpha() }
    ) {
        repeat(rows) {
            Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Bone(48.dp, 48.dp, if (round) CircleShape else RoundedCornerShape(8.dp))
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Bone(height = 14.dp, fraction = 0.8f)
                    Spacer(Modifier.height(8.dp))
                    Bone(height = 12.dp, fraction = 0.45f)
                }
            }
        }
    }
}

/** One comment-sized line while it loads: a round picture and a bar of text. */
@Composable
fun LineSkeleton(modifier: Modifier = Modifier) {
    val alpha = skeletonAlpha()
    Row(
        modifier = modifier.semantics { contentDescription = "Loading" }.graphicsLayer { this.alpha = alpha() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Bone(28.dp, 28.dp, CircleShape)
        Spacer(Modifier.width(10.dp))
        Bone(height = 12.dp, fraction = 0.7f)
    }
}

@Composable
private fun Bone(width: Dp? = null, height: Dp, shape: Shape = RoundedCornerShape(6.dp), fraction: Float = 1f) {
    Box(
        modifier = (if (width != null) Modifier.size(width, height) else Modifier.fillMaxWidth(fraction).height(height))
            .clip(shape)
            .background(OriginalColors.TextPrimary.copy(alpha = 0.10f))
    )
}

/** The pulse, read in the draw phase (no recomposition per frame). */
@Composable
private fun skeletonAlpha(): () -> Float {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val pulse = transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Reverse),
        label = "skeletonPulse"
    )
    return { pulse.value }
}

/**
 * Pull down to refresh, styled like Home's. [indicatorTop] keeps the spinner below a header that
 * the content scrolls under.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshableBox(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorTop: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        state = state,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = refreshing,
                containerColor = OriginalColors.Chip,
                color = OriginalColors.TextPrimary,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = indicatorTop)
            )
        },
        modifier = modifier.fillMaxSize(),
        content = content
    )
}
