package com.nexusstream.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusstream.app.media.MediaPlaybackService
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.theme.GlassMotion
import com.nexusstream.app.ui.theme.GlassWeight
import com.nexusstream.app.ui.theme.LiveTint
import com.nexusstream.app.ui.theme.ThemeState
import com.nexusstream.app.ui.theme.animatedTint
import com.nexusstream.app.ui.theme.liquidGlass
import com.nexusstream.app.ui.theme.selectionTick
import dev.chrisbanes.haze.HazeState
import kotlin.math.abs

/** Height of the row of tabs, and of the now-playing row that joins it while something plays. */
val DOCK_TABS_HEIGHT = 60.dp
val DOCK_PLAYER_HEIGHT = 62.dp

/** Gap between the dock and the screen's sides and bottom. */
val DOCK_INSET = 12.dp

/** Room lists keep free under them for the dock (without the system navigation bar). */
val DOCK_SPACE = DOCK_TABS_HEIGHT + DOCK_INSET + 8.dp

/** What the dock shows above the tabs while something plays. */
class DockPlayer(
    val item: MediaItemModel,
    val isPlaying: Boolean,
    val onExpand: () -> Unit,
    val onTogglePlay: () -> Unit,
    val onClose: () -> Unit,
    /** A docked video shows its live picture instead of the artwork. */
    val videoPlayer: androidx.media3.common.Player? = null
)

/**
 * The one bar at the bottom of the app. It holds the tabs, and when something plays it grows
 * upwards to hold that too, with a thin progress line in the colour of the artwork between them.
 * The player opens out of it and folds back into it.
 */
@Composable
fun AppDock(
    entries: List<BottomNavEntry>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    player: DockPlayer?,
    playbackService: MediaPlaybackService?,
    modifier: Modifier = Modifier,
    backdrop: HazeState? = null,
    /** False on wide screens, where the tabs are in the side rail and only the player docks. */
    showTabs: Boolean = true
) {
    // Keeps the last item on screen while the row folds away after closing.
    val shown = remember { mutableStateOf<DockPlayer?>(null) }.apply { if (player != null) value = player }.value
    if (!showTabs && shown == null) return
    AnimatedVisibility(
        visible = showTabs || player != null,
        enter = fadeIn(GlassMotion.smooth()) + expandVertically(GlassMotion.smooth(), expandFrom = Alignment.Top),
        exit = fadeOut(GlassMotion.smooth()) + shrinkVertically(GlassMotion.smooth(), shrinkTowards = Alignment.Top),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(start = DOCK_INSET, end = DOCK_INSET, bottom = DOCK_INSET)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .liquidGlass(RoundedCornerShape(28.dp), backdrop, GlassWeight.Bar, elevation = 14.dp)
        ) {
            AnimatedVisibility(
                visible = player != null,
                enter = expandVertically(GlassMotion.smooth(), expandFrom = Alignment.Top) + fadeIn(GlassMotion.smooth()),
                exit = shrinkVertically(GlassMotion.smooth(), shrinkTowards = Alignment.Top) + fadeOut(GlassMotion.snappy())
            ) {
                if (shown != null) Column {
                    OriginalMiniPlayer(
                        item = shown.item,
                        isPlaying = shown.isPlaying,
                        onExpand = shown.onExpand,
                        onTogglePlay = shown.onTogglePlay,
                        onClose = shown.onClose,
                        videoPlayer = shown.videoPlayer,
                        embedded = true
                    )
                    PlaybackLine(playbackService, Modifier.padding(horizontal = 20.dp))
                }
            }
            if (showTabs) DockTabs(entries, selectedIndex, onSelect)
        }
    }
}

/** How far the current item has played, as a hairline. Read while drawing: a tick only redraws the line. */
@Composable
fun PlaybackLine(service: MediaPlaybackService?, modifier: Modifier = Modifier) {
    val state = service?.playbackState?.collectAsState()
    val position = service?.position?.collectAsState()
    val tint = animatedTint()
    val track = ThemeState.palette.text.copy(alpha = 0.10f)
    Spacer(
        modifier
            .fillMaxWidth()
            .height(2.dp)
            .drawBehind {
                val radius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                drawRoundRect(track, cornerRadius = radius)
                val duration = state?.value?.durationMs ?: 0L
                if (duration > 0L) {
                    val f = ((position?.value?.positionMs ?: 0L).toFloat() / duration).coerceIn(0f, 1f)
                    drawRoundRect(tint.value, size = size.copy(width = size.width * f), cornerRadius = radius)
                }
            }
    )
}

/** How selected tab [index] is while the highlight is at [position] (1 = fully, 0 = not at all). */
internal fun tabNearness(position: Float, index: Int): Float = (1f - abs(position - index)).coerceIn(0f, 1f)

/** Extra width of the selected tab, in units of an unselected one. */
private const val SELECTED_EXTRA = 0.95f

/**
 * Icons in a row; the selected one opens into a pill with its name. The pill slides as one shape:
 * the tab it leaves closes exactly as much as the next one opens, so nothing ever jumps. All of it
 * is measured from a single animated number, without recomposing while it moves.
 */
@Composable
private fun DockTabs(entries: List<BottomNavEntry>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    val current by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val select: (Int) -> Unit = { index ->
        if (index != current) view.selectionTick()
        currentOnSelect(index)
    }
    val position = animateFloatAsState(selectedIndex.toFloat(), GlassMotion.bouncy(), label = "DockPill")
    val tint = animatedTint()
    val palette = ThemeState.palette

    Layout(
        content = {
            Spacer(
                Modifier.drawBehind {
                    drawRoundRect(
                        tint.value.copy(alpha = if (palette.isDark) 0.24f else 0.20f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                    )
                }
            )
            entries.forEachIndexed { index, entry ->
                DockTab(entry, index, selected = index == selectedIndex, position = position, onClick = { select(index) })
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(DOCK_TABS_HEIGHT)
            .padding(6.dp)
            .selectableGroup()
            .pointerInput(entries.size) {
                // Slide a finger along the bar to move through the tabs.
                var last = -1
                fun at(x: Float) = (x / size.width * entries.size).toInt().coerceIn(0, entries.lastIndex)
                detectHorizontalDragGestures(
                    onDragStart = { last = at(it.x); select(last) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val index = at(change.position.x)
                        if (index != last) { last = index; select(index) }
                    }
                )
            }
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        // Clamped: the spring's small overshoot must not push the pill out of the bar.
        val pos = position.value.coerceIn(0f, entries.lastIndex.toFloat())
        val unit = w / (entries.size + SELECTED_EXTRA)
        val pill = measurables[0].measure(Constraints.fixed((unit * (1f + SELECTED_EXTRA)).toInt(), h))
        val edges = FloatArray(entries.size + 1)
        for (i in entries.indices) edges[i + 1] = edges[i] + unit * (1f + SELECTED_EXTRA * tabNearness(pos, i))
        val tabs = entries.indices.map { i ->
            measurables[i + 1].measure(Constraints.fixed((edges[i + 1] - edges[i]).toInt(), h))
        }
        layout(w, h) {
            pill.place((unit * pos).toInt(), 0)
            tabs.forEachIndexed { i, tab -> tab.place(edges[i].toInt(), 0) }
        }
    }
}

@Composable
private fun DockTab(entry: BottomNavEntry, index: Int, selected: Boolean, position: State<Float>, onClick: () -> Unit) {
    val ink = OriginalColors.TextPrimary
    val quiet = OriginalColors.TextSecondary
    Layout(
        content = {
            Box {
                Icon(
                    if (selected) entry.selectedIcon else entry.icon,
                    contentDescription = entry.label,
                    tint = lerp(quiet, ink, if (selected) 1f else 0f),
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                entry.label,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = ink,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    // The icon already carries the name for screen readers.
                    .clearAndSetSemantics {}
                    .graphicsLayer { alpha = ((tabNearness(position.value, index) - 0.35f) / 0.65f).coerceIn(0f, 1f) }
            )
        },
        modifier = Modifier
            .clipToBounds()
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
    ) { measurables, constraints ->
        val gap = 8.dp.roundToPx()
        val side = 10.dp.roundToPx()
        val near = tabNearness(position.value, index)
        val icon = measurables[0].measure(Constraints())
        val room = (constraints.maxWidth - 2 * side - icon.width - gap).coerceAtLeast(0)
        val label = measurables[1].measure(Constraints(maxWidth = room))
        layout(constraints.maxWidth, constraints.maxHeight) {
            // Icon alone in the middle; as the pill opens, icon and name share the middle.
            val content = icon.width + near * (gap + label.width)
            val x = (constraints.maxWidth - content) / 2f
            icon.place(x.toInt(), (constraints.maxHeight - icon.height) / 2)
            if (near > 0.05f) label.place((x + icon.width + gap).toInt(), (constraints.maxHeight - label.height) / 2)
        }
    }
}
