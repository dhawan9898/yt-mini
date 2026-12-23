package com.nexusstream.app.ui.components

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.theme.Haptics

/**
 * A list row that is swiped left to remove it. Only what the row has uncovered turns red, so the row
 * itself can stay see-through. [label] is what screen readers call the action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeToRemove(
    label: String,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Swiping right removes too (where no page behind wants that gesture). */
    bothWays: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val currentOnRemove by rememberUpdatedState(onRemove)
    val density = LocalDensity.current
    // Not saveable on purpose: after "Undo" the same row comes back and must not return swiped away.
    val state = remember {
        SwipeToDismissBoxState(
            initialValue = SwipeToDismissBoxValue.Settled,
            density = density,
            confirmValueChange = { true },
            positionalThreshold = { it * 0.4f }
        )
    }
    LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow { state.currentValue }.collect {
            if (it != SwipeToDismissBoxValue.Settled) {
                Haptics.confirm()
                currentOnRemove()
            }
        }
    }
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = enabled && bothWays,
        enableDismissFromEndToStart = enabled,
        backgroundContent = {
            Box(
                contentAlignment = if (state.dismissDirection == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val offset = runCatching { state.requireOffset() }.getOrDefault(0f)
                        if (offset != 0f) {
                            val left = if (offset < 0f) size.width + offset else 0f
                            val right = if (offset < 0f) size.width else offset
                            clipRect(left = left, right = right) {
                                drawRect(RemoveRed)
                                this@drawWithContent.drawContent()
                            }
                        }
                    }
                    .padding(horizontal = 24.dp)
            ) { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = Color.White) }
        },
        modifier = modifier.semantics {
            if (enabled) customActions = listOf(CustomAccessibilityAction(label) { currentOnRemove(); true })
        },
        content = content
    )
}

private val RemoveRed = Color(0xFFB3261E)

/** A row with a key that stays with its item while rows move (a list may hold the same item twice). */
class ReorderRow(val key: String, val item: MediaItemModel)

/** Rows for [items]. Those already in [previous] keep their key, so a row's state never passes to another copy. */
internal fun reorderRows(items: List<MediaItemModel>, previous: List<ReorderRow> = emptyList()): List<ReorderRow> {
    val known = previous.groupBy { it.item.id }.mapValues { (_, rows) -> rows.mapTo(ArrayDeque()) { it.key } }
    val used = previous.mapTo(HashSet()) { it.key }
    return items.map { item ->
        val key = known[item.id]?.removeFirstOrNull()
            ?: generateSequence(1) { it + 1 }.map { "${item.id}#$it" }.first { it !in used }
        used += key
        ReorderRow(key, item)
    }
}

/**
 * Dragging rows of a list into another order. [rows] is a copy that follows the finger; the real
 * list hears about one move, when the finger lifts.
 */
class ReorderState internal constructor(
    val rows: SnapshotStateList<ReorderRow>,
    private val listState: LazyListState,
    private val onMove: (from: Int, to: Int) -> Unit
) {
    var draggingKey by mutableStateOf<String?>(null)
        private set
    private var startIndex = -1
    /** Which way the finger last went: 1 down, -1 up, 0 not moved yet. */
    private var direction = 0f
    internal var offset by mutableFloatStateOf(0f)
        private set

    fun indexOf(key: String): Int = rows.indexOfFirst { it.key == key }

    /** Takes the row out at once; [removal] gets which copy of its video it was (0 = the first). */
    fun <T> remove(key: String, removal: (copy: Int) -> T): T {
        val at = indexOf(key)
        val copy = if (at < 0) 0 else rows.take(at).count { it.item.id == rows[at].item.id }
        if (at >= 0) rows.removeAt(at)
        return removal(copy)
    }

    internal fun start(key: String) {
        Haptics.tick()
        draggingKey = key
        startIndex = indexOf(key)
        direction = 0f
        offset = 0f
    }

    internal fun drag(amount: Float) {
        offset += amount
        if (amount != 0f) direction = if (amount > 0f) 1f else -1f
        settle()
    }

    /** Swaps with the row the dragged one's middle has reached. */
    private fun settle() {
        val key = draggingKey ?: return
        val visible = listState.layoutInfo.visibleItemsInfo
        val self = visible.firstOrNull { it.key == key } ?: return
        val center = self.offset + offset + self.size / 2f
        val target = visible.firstOrNull {
            it.key != key && center > it.offset && center < it.offset + it.size && indexOf(it.key.toString()) >= 0
        } ?: return
        val from = indexOf(key)
        val to = indexOf(target.key.toString())
        if (from < 0 || to < 0) return
        // Not laid out again since the last swap: these places are old, and would swap it back.
        if (self.index - from != target.index - to) return
        move(from, to, self.index - from)
        offset += (self.offset - target.offset).toFloat()
        Haptics.tick()
    }

    /** Moves a row; [above] is how many items the list has before the first row. */
    private fun move(from: Int, to: Int, above: Int) {
        // The list stays with its first visible row when rows move. If that is one of these two, it
        // would jump along with it, so it is held where it is.
        val first = listState.firstVisibleItemIndex
        if (first == from + above || first == to + above) {
            listState.requestScrollToItem(first, listState.firstVisibleItemScrollOffset)
        }
        rows.add(to, rows.removeAt(from))
    }

    internal fun end() {
        val key = draggingKey ?: return
        val to = indexOf(key)
        val from = startIndex
        cancel()
        if (from >= 0 && to >= 0 && to != from) onMove(from, to)
    }

    internal fun cancel() {
        draggingKey = null
        startIndex = -1
        offset = 0f
    }

    /** One step up (-1) or down (+1), for screen readers. */
    internal fun step(key: String, by: Int): Boolean {
        val from = indexOf(key)
        val to = from + by
        if (from < 0 || to !in rows.indices) return false
        rows.add(to, rows.removeAt(from))
        onMove(from, to)
        return true
    }

    /** How far to scroll this frame: the dragged row is held against the top or bottom edge. */
    internal suspend fun scrollAtEdge(maxStep: Float) {
        val info = listState.layoutInfo
        val self = info.visibleItemsInfo.firstOrNull { it.key == draggingKey } ?: return
        // Starts a little before the edge: a finger can't go much past it.
        val margin = self.size * 0.35f
        val step = edgeScroll(
            top = self.offset + offset, bottom = self.offset + offset + self.size,
            start = info.viewportStartOffset + info.beforeContentPadding + margin,
            end = info.viewportEndOffset - info.afterContentPadding - margin, maxStep = maxStep
        )
        // Only the way the finger goes: picking up a row that is half hidden must not scroll.
        if (step == 0f || step * direction < 0f || direction == 0f) return
        // The list moves under the finger; the row stays with it.
        offset += listState.scrollBy(step)
        settle()
    }
}

/** Scroll step for a row from [top] to [bottom] that sticks out of the [start]..[end] window: faster further out. */
internal fun edgeScroll(top: Float, bottom: Float, start: Float, end: Float, maxStep: Float): Float {
    val height = (bottom - top).coerceAtLeast(1f)
    return when {
        top < start -> -maxStep * ((start - top) / height).coerceIn(0f, 1f)
        bottom > end -> maxStep * ((bottom - end) / height).coerceIn(0f, 1f)
        else -> 0f
    }
}

@Composable
fun rememberReorderState(items: List<MediaItemModel>, listState: LazyListState, onMove: (from: Int, to: Int) -> Unit): ReorderState {
    val currentOnMove by rememberUpdatedState(onMove)
    val previous = remember { arrayOfNulls<ReorderState>(1) }
    val state = remember(items) {
        ReorderState(reorderRows(items, previous[0]?.rows.orEmpty()).toMutableStateList(), listState) { from, to -> currentOnMove(from, to) }.also { previous[0] = it }
    }
    val maxStep = with(LocalDensity.current) { 14.dp.toPx() }
    LaunchedEffect(state, state.draggingKey) {
        while (state.draggingKey != null) {
            withFrameNanos { }
            state.scrollAtEdge(maxStep)
        }
    }
    return state
}

/** The handle a row is dragged by. Screen readers get "Move up" and "Move down" instead. */
fun Modifier.reorderHandle(state: ReorderState, key: String): Modifier = this
    .pointerInput(state, key) {
        detectVerticalDragGestures(
            onDragStart = { state.start(key) },
            onDragEnd = { state.end() },
            onDragCancel = { state.cancel() },
            onVerticalDrag = { change, amount ->
                change.consume()
                state.drag(amount)
            }
        )
    }
    .semantics {
        customActions = listOf(
            CustomAccessibilityAction("Move up") { state.step(key, -1) },
            CustomAccessibilityAction("Move down") { state.step(key, 1) }
        )
    }

/** Lifts the dragged row over the others and lets the others make room for it. */
fun Modifier.reorderRow(scope: LazyItemScope, state: ReorderState, key: String): Modifier {
    val dragging = state.draggingKey == key
    return this
        .then(if (dragging) Modifier else with(scope) { Modifier.animateItem() })
        .zIndex(if (dragging) 1f else 0f)
        .graphicsLayer {
            translationY = if (dragging) state.offset else 0f
            shadowElevation = if (dragging) 12f else 0f
        }
}
