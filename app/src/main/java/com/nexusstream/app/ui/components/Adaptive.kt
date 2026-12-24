package com.nexusstream.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Tablets, unfolded foldables and wide split-screen windows. Everything here is keyed on the
 * window's size, never on the device, so the same phone layout comes back in a narrow split
 * window and nothing below 600 dp wide changes (phones look exactly as before).
 *
 * The activity handles size and rotation changes itself (configChanges in the manifest), so a
 * rotation or a split-screen resize only recomposes: playback, the open page and scroll
 * positions carry on.
 */

/** Window width (dp) from which pages switch to their tablet layouts. */
const val TABLET_MIN_WIDTH_DP = 600

/** Window width (dp) from which two panes sit side by side (watch page, music player). */
const val TWO_PANE_MIN_WIDTH_DP = 840

/** How wide a column of text and list rows gets on a big screen before it is centred. */
val PAGE_MAX_WIDTH: Dp = 840.dp

/** Narrowest a video card gets in a grid, as in YouTube's tablet layout. */
const val VIDEO_CELL_MIN_DP = 340

/** Narrowest a song row gets when a music list is laid out in columns. */
const val SONG_CELL_MIN_DP = 360

/** Pure rule behind [gridColumns], so it can be unit tested. */
fun gridColumnsFor(widthDp: Int, minCellDp: Int, maxColumns: Int = 4): Int =
    if (widthDp < TABLET_MIN_WIDTH_DP) 1 else (widthDp / minCellDp).coerceIn(1, maxColumns)

/** [index] moved forward to the start of the next row of a [columns]-wide grid (unchanged with one column). */
fun roundUpToRow(index: Int, columns: Int): Int =
    if (columns <= 1) index else ((index + columns - 1) / columns) * columns

/**
 * True when a window of this size gets the side-by-side layouts: a tablet (or an unfolded
 * foldable) held sideways. Held upright it keeps one column, as YouTube's tablet app does, and a
 * phone turned sideways is wide but short, so it keeps its own landscape behaviour (fullscreen video).
 */
fun isTwoPane(widthDp: Int, heightDp: Int, smallestWidthDp: Int): Boolean =
    widthDp >= TWO_PANE_MIN_WIDTH_DP && widthDp > heightDp && smallestWidthDp >= TABLET_MIN_WIDTH_DP

/** Windows lower than this (dp) can't stack art, controls and tabs, as a phone held sideways can't. */
const val SHORT_HEIGHT_DP = 480

/** True for a low window that is wider than it is tall. */
fun isShortWide(widthDp: Int, heightDp: Int): Boolean = widthDp > heightDp && heightDp < SHORT_HEIGHT_DP

/** The current window's width in dp. */
@Composable
fun windowWidthDp(): Int = LocalConfiguration.current.screenWidthDp

/** True on a window at least [TABLET_MIN_WIDTH_DP] wide. */
@Composable
fun isWideWindow(): Boolean = windowWidthDp() >= TABLET_MIN_WIDTH_DP

/** True when this window gets the side-by-side layouts (see [isTwoPane]). */
@Composable
fun isTwoPaneWindow(): Boolean {
    val c = LocalConfiguration.current
    return isTwoPane(c.screenWidthDp, c.screenHeightDp, c.smallestScreenWidthDp)
}

/** Columns for a list of cells at least [minCellDp] wide in a window [availableWidthDp] wide. */
@Composable
fun gridColumns(minCellDp: Int = VIDEO_CELL_MIN_DP, availableWidthDp: Int = windowWidthDp()): Int =
    gridColumnsFor(availableWidthDp, minCellDp)

/**
 * Centres [content] in a column no wider than [maxWidth] (a no-op on phones, which are narrower).
 * Used by pages of rows and settings so they don't stretch across a tablet.
 */
@Composable
fun CenteredColumn(
    modifier: Modifier = Modifier,
    maxWidth: Dp = PAGE_MAX_WIDTH,
    content: @Composable BoxScope.() -> Unit
) {
    if (maxWidth == Dp.Unspecified || maxWidth == Dp.Infinity) {
        Box(modifier = modifier, content = content)
        return
    }
    Box(modifier = modifier, contentAlignment = Alignment.TopCenter) {
        Box(modifier = Modifier.widthIn(max = maxWidth).fillMaxSize(), content = content)
    }
}

/**
 * [items] laid out [columns] to a row: one per row (exactly the plain list) on phones, a grid of
 * equal cells on tablets. Lets a long LazyColumn with headers and tabs above its videos become a
 * grid without being rewritten as a LazyVerticalGrid.
 */
fun <T> LazyListScope.adaptiveItems(
    items: List<T>,
    columns: Int,
    key: (T) -> Any,
    spacing: Dp = 8.dp,
    rowModifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
    if (columns <= 1) {
        items(items, key = key) { content(it) }
        return
    }
    items(items.chunked(columns), key = { row -> "row_" + key(row.first()).toString() }) { row ->
        Row(
            modifier = rowModifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing)
        ) {
            row.forEach { item -> Box(Modifier.weight(1f)) { content(item) } }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
