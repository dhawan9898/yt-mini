package com.nexusstream.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nexusstream.app.ui.theme.GlassMotion

/*
 * How the app moves between places. Three ideas, used everywhere:
 *  - side by side (tabs): a short slide in the direction of the tab, with a cross-fade
 *  - deeper (pages): the new page slides over, the old one drifts back and dims
 *  - into something (the player): the thing you touched grows into the screen, and shrinks back
 */

/** Tabs next to each other. Each keeps its own state (scroll position, chosen chips) while away. */
@Composable
fun TabSwitcher(selected: Int, modifier: Modifier = Modifier, content: @Composable (Int) -> Unit) {
    val states = rememberSaveableStateHolder()
    AnimatedContent(
        targetState = selected,
        modifier = modifier,
        transitionSpec = {
            val side = if (targetState > initialState) 1 else -1
            (slideInHorizontally(GlassMotion.smooth()) { side * it / 9 } + fadeIn(tween(200, delayMillis = 40))) togetherWith
                (slideOutHorizontally(GlassMotion.smooth()) { -side * it / 9 } + fadeOut(tween(120)))
        },
        label = "Tabs"
    ) { tab -> states.SaveableStateProvider(tab) { content(tab) } }
}

/**
 * Loading, error and content of one list. They trade places with a fade, and content rises a touch
 * as it arrives; new content of the same kind (a longer list) updates in place.
 */
@Composable
fun <T> FeedSwitcher(state: FeedState<T>, modifier: Modifier = Modifier, content: @Composable (FeedState<T>) -> Unit) {
    AnimatedContent(
        targetState = state,
        modifier = modifier,
        contentKey = { it::class },
        transitionSpec = {
            val enter = fadeIn(tween(260)) +
                if (targetState is FeedState.Data) slideInVertically(GlassMotion.smooth()) { it / 28 } else fadeIn(tween(260))
            enter togetherWith fadeOut(tween(160))
        },
        label = "Feed"
    ) { content(it) }
}

/** A rounded window onto the top of a layer: [height] px of it, with [radius] px corners. */
private class WindowShape(private val height: Float, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(0f, 0f, size.width, height.coerceIn(0f, size.height), CornerRadius(radius)))
}

/** Where the full-screen player is, [t] of the way (0..1) from [from] to a screen of [screen] size. */
internal class ExpandFrame(from: Rect, screen: Size, t: Float) {
    private val p = t.coerceIn(0f, 1f)
    val scale: Float = lerp((from.width / screen.width).coerceIn(0.2f, 1f), 1f, p)
    val x: Float = lerp(from.left, 0f, p)
    val y: Float = lerp(from.top, 0f, p)
    /** Visible height, in the player's own unscaled pixels. */
    val height: Float = lerp(from.height, screen.height, p) / scale
    private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f
}

/**
 * The full-screen player, over everything. It grows out of what was touched (a thumbnail, or the
 * dock) and folds back to where the mini player rests. It can be turned around mid-way.
 */
@Composable
fun ExpandingPlayer(visible: Boolean, content: @Composable () -> Unit) {
    val open = remember { Animatable(0f) }
    var from by remember { mutableStateOf<Rect?>(null) }
    // Taken during composition, so the first frame already starts at the right place.
    var wasVisible by remember { mutableStateOf(false) }
    if (visible != wasVisible) {
        wasVisible = visible
        from = if (visible) PlayerOrigin.take() ?: PlayerOrigin.rest else PlayerOrigin.rest
    }
    LaunchedEffect(visible) {
        open.animateTo(
            if (visible) 1f else 0f,
            if (visible) spring(dampingRatio = 0.92f, stiffness = 300f, visibilityThreshold = 0.0005f)
            else spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = 0.002f)
        )
    }
    val present by remember { derivedStateOf { open.value > 0f } }
    if (!visible && !present) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            // Touches the player doesn't use stop here instead of reaching the page behind it.
            .pointerInput(Unit) {}
            .graphicsLayer {
                val t = open.value
                if (t >= 1f) return@graphicsLayer
                // Nothing known to grow from: rise from the bottom edge, where the dock is.
                val start = from ?: Rect(0f, size.height * 0.88f, size.width, size.height)
                val f = ExpandFrame(start, size, t)
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = f.scale
                scaleY = f.scale
                translationX = f.x
                translationY = f.y
                shape = WindowShape(f.height, 28.dp.toPx() * (1f - t.coerceIn(0f, 1f)) / f.scale)
                clip = true
                alpha = (t / 0.22f).coerceIn(0f, 1f)
            }
    ) { content() }
}

/** Reports where the mini player is, so the full player can grow from it and fold back into it. */
fun Modifier.playerRestsHere(): Modifier = onGloballyPositioned {
    val p = it.positionInRoot()
    if (it.size.width > 0) PlayerOrigin.rest = Rect(p.x, p.y, p.x + it.size.width, p.y + it.size.height)
}

/**
 * A page of the stack: slides in from the right edge over the previous one, slides back out when
 * [closing] (then calls [onClosed]), and follows a predictive back gesture ([dragProgress]) in
 * between. Its corners are round while it moves and square once it fills the screen.
 */
@Composable
fun PageTransition(
    index: Int,
    offsets: SnapshotStateMap<Int, Float>,
    closing: Boolean,
    dragProgress: Float,
    onClosed: () -> Unit,
    content: @Composable () -> Unit
) {
    val offset = remember { Animatable(1f) }
    val currentOnClosed by rememberUpdatedState(onClosed)
    LaunchedEffect(closing) {
        if (closing) {
            offset.animateTo(1f, spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = 0.002f))
            currentOnClosed()
        } else {
            offset.animateTo(0f, spring(dampingRatio = 1f, stiffness = 360f, visibilityThreshold = 0.0005f))
        }
    }
    LaunchedEffect(dragProgress) {
        if (closing) return@LaunchedEffect
        if (dragProgress > 0f) offset.snapTo(dragProgress * 0.9f)
        else if (offset.value > 0f) offset.animateTo(0f, spring(dampingRatio = 1f, stiffness = 380f, visibilityThreshold = 0.0005f))
    }
    LaunchedEffect(index) { snapshotFlow { offset.value }.collect { offsets[index] = it } }
    DisposableEffect(index) { onDispose { offsets.remove(index) } }
    Box(modifier = Modifier.fillMaxSize().underPage(offsets, index)) {
        // Shade over the page underneath, fading as this page slides away.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 1f - offset.value.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = 0.35f))
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val o = offset.value.coerceIn(0f, 1f)
                    translationX = o * size.width
                    if (o > 0f) {
                        shape = RoundedCornerShape(32.dp * (o * 6f).coerceAtMost(1f))
                        clip = true
                    }
                }
                // Touches the page doesn't use stop here instead of reaching what it covers.
                .pointerInput(Unit) {}
        ) { content() }
    }
}

/**
 * While the page above layer [index] covers it, this layer drifts a quarter of the way left, and
 * comes back as that page is swiped or animated away.
 */
fun Modifier.underPage(offsets: Map<Int, Float>, index: Int): Modifier = graphicsLayer {
    val above = offsets[index + 1]
    translationX = if (above == null) 0f else -(1f - above) * 0.25f * size.width
}
