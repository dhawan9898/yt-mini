package com.nexusstream.app.ui.youtube

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.nexusstream.app.ui.components.OriginalEmptyState

/** An empty state that can still be pulled down: pull-to-refresh only hears a scrollable child. */
@Composable
internal fun ScrollableEmptyState(title: String, message: String, modifier: Modifier = Modifier) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item { OriginalEmptyState(title, message, Modifier.fillParentMaxSize().then(modifier)) }
    }
}

/**
 * Runs [scrollToTop] when [key] changes (another topic, filter or search), so the new list does not open
 * part way down. Not on the first composition or when the screen is returned to: its place is kept.
 */
@Composable
internal fun ScrollToTopOnChange(key: String, scrollToTop: suspend () -> Unit) {
    var scrolledFor by rememberSaveable { mutableStateOf(key) }
    LaunchedEffect(key) {
        if (scrolledFor != key) {
            scrolledFor = key
            scrollToTop()
        }
    }
}
