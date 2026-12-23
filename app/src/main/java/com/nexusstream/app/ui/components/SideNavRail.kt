package com.nexusstream.app.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

/** Tablets and unfolded foldables: the same tabs as a side rail, like the official apps. */
@Composable
fun SideNavRail(
    entries: List<BottomNavEntry>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    NavigationRail(
        modifier = modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding(),
        containerColor = Color.Transparent
    ) {
        // The tabs sit in the middle of the left edge, within thumb reach on a tablet.
        Spacer(Modifier.weight(1f))
        entries.forEachIndexed { index, entry ->
            val selected = index == selectedIndex
            NavigationRailItem(
                selected = selected,
                onClick = { onSelect(index) },
                icon = { Icon(if (selected) entry.selectedIcon else entry.icon, contentDescription = entry.label) },
                label = { Text(entry.label, fontSize = 11.sp) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = OriginalColors.TextPrimary,
                    selectedTextColor = OriginalColors.TextPrimary,
                    unselectedIconColor = OriginalColors.TextSecondary,
                    unselectedTextColor = OriginalColors.TextSecondary,
                    indicatorColor = com.nexusstream.app.ui.theme.LiveTint.color.copy(alpha = 0.24f)
                )
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

/** Width at which the bottom bar becomes a side rail. */
const val RAIL_MIN_WIDTH_DP = 600
