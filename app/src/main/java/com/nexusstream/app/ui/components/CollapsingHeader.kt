package com.nexusstream.app.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Velocity
import com.nexusstream.app.ui.theme.GlassMotion

/**
 * Folds the top row of a header away while a list scrolls up and brings it back on the way down,
 * leaving what is under it (the topic chips) in reach. The list is not affected: it scrolls
 * under the header either way. Only layout and drawing read the state, so nothing recomposes.
 */
class HeaderFold {
    /** 0 = open, 1 = folded away. */
    var fraction by mutableFloatStateOf(0f)
        private set
    private var rowHeight = 0f

    val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (rowHeight > 0f) fraction = foldAfterScroll(fraction, consumed.y, available.y, rowHeight)
            return Offset.Zero
        }

        // Never left half folded once the list has come to rest.
        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            settle(if (fraction > 0.5f) 1f else 0f)
            return Velocity.Zero
        }
    }

    suspend fun open() = settle(0f)

    private suspend fun settle(target: Float) {
        if (fraction == target) return
        animate(fraction, target, animationSpec = GlassMotion.smooth()) { value, _ -> fraction = value.coerceIn(0f, 1f) }
    }

    /** The row that folds away. */
    internal fun Modifier.foldingRow(): Modifier = this
        .clipToBounds()
        .layout { measurable, constraints ->
            val row = measurable.measure(constraints)
            rowHeight = row.height.toFloat()
            val hidden = (row.height * fraction).toInt()
            layout(row.width, row.height - hidden) { row.place(0, -hidden) }
        }
        .graphicsLayer { alpha = 1f - fraction }
}

/** The fold after a list moved by [consumedY] px, with [leftoverY] px of a downward pull it had no room for. */
internal fun foldAfterScroll(fraction: Float, consumedY: Float, leftoverY: Float, rowHeight: Float): Float =
    // Pulled down at the very top of the list: fully open.
    if (leftoverY > 0f) 0f else (fraction - consumedY / rowHeight).coerceIn(0f, 1f)

@Composable
fun rememberHeaderFold(): HeaderFold = remember { HeaderFold() }

fun Modifier.foldingRow(fold: HeaderFold): Modifier = with(fold) { foldingRow() }
