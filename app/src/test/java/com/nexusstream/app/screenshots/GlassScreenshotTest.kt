package com.nexusstream.app.screenshots

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Loop
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.components.BottomNavEntry
import com.nexusstream.app.ui.components.FLOATING_INSET
import com.nexusstream.app.ui.components.FloatingBarShape
import com.nexusstream.app.ui.components.FloatingSheetShape
import com.nexusstream.app.ui.components.floatingSheet
import com.nexusstream.app.ui.components.GlassNavBar
import com.nexusstream.app.ui.components.OriginalColors
import com.nexusstream.app.ui.components.OriginalMiniPlayer
import com.nexusstream.app.ui.theme.DarkPalette
import com.nexusstream.app.ui.theme.GlassWeight
import com.nexusstream.app.ui.theme.LightPalette
import com.nexusstream.app.ui.theme.ThemeState
import com.nexusstream.app.ui.theme.glassBackdrop
import com.nexusstream.app.ui.theme.glassTile
import com.nexusstream.app.ui.theme.liquidGlass
import com.nexusstream.app.ui.theme.statusBarFade
import dev.chrisbanes.haze.HazeState
import org.junit.Rule
import org.junit.Test

/**
 * Screenshots of the glass chrome (header, chips, mini player, bottom bar, sheet) over a bright
 * feed, rendered on the JVM with the app's own components: `./gradlew recordPaparazziDebug`.
 * Images land in app/src/test/snapshots/images.
 */
class GlassScreenshotTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6.copy(softButtons = false),
        theme = "android:Theme.Material.NoActionBar"
    )

    /** Renders [content] inside the app's own theme (colours, typography, touch feel), as on a device. */
    private fun snap(content: @androidx.compose.runtime.Composable () -> Unit) = paparazzi.snapshot {
        com.nexusstream.app.ui.theme.NexusTheme(
            dominantColor = androidx.compose.ui.graphics.Color(0xFF6C5CE7),
            secondaryColor = androidx.compose.ui.graphics.Color(0xFFFF7675),
            musicSide = false
        ) { content() }
    }

    @Test fun homeClearDark() = home(clear = true, dark = true)
    @Test fun homeFrostedDark() = home(clear = false, dark = true)
    @Test fun homeClearLight() = home(clear = true, dark = false)
    @Test fun sheetClearDark() = sheet(clear = true, dark = true)
    @Test fun sheetFrostedDark() = sheet(clear = false, dark = true)

    private fun setTheme(clear: Boolean, dark: Boolean) {
        paparazzi.unsafeUpdateConfig(
            DeviceConfig.PIXEL_6.copy(softButtons = false, nightMode = if (dark) com.android.resources.NightMode.NIGHT else com.android.resources.NightMode.NOTNIGHT)
        )
        ThemeState.palette = if (dark) DarkPalette else LightPalette
        ThemeState.clearGlass = clear
        // Sheets as on Android 12+ with cross-window blur.
        ThemeState.windowBlur = true
    }

    private fun home(clear: Boolean, dark: Boolean) {
        setTheme(clear, dark)
        snap { HomeScene() }
    }

    private fun sheet(clear: Boolean, dark: Boolean) {
        setTheme(clear, dark)
        snap { SheetScene() }
    }
}

private val navEntries = listOf(
    BottomNavEntry("Home", Icons.Outlined.Home, Icons.Filled.Home),
    BottomNavEntry("Shorts", Icons.Outlined.Bolt, Icons.Filled.Bolt),
    BottomNavEntry("Subscriptions", Icons.Outlined.Subscriptions, Icons.Filled.Subscriptions),
    BottomNavEntry("You", Icons.Outlined.AccountCircle, Icons.Filled.AccountCircle)
)

private val nowPlaying = MediaItemModel(
    id = "abcdefghijk", title = "Campfire Cooking in Another World - Episode 21",
    artistOrChannel = "Muse Asia", audioUrl = "", videoUrl = "", artworkUrl = "", durationMs = 1_288_000L,
    dominantColor = Color(0xFF3FA34D)
)

/** A colourful stand-in for a video thumbnail (no network here), so the glass has something to show through. */
@Composable
private fun FakeThumbnail(colors: List<Color>, seed: Int) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(16.dp))
    ) {
        drawRect(Brush.linearGradient(colors, start = Offset.Zero, end = Offset(size.width, size.height)))
        for (i in 0 until 7) {
            val x = ((seed * 37 + i * 71) % 100) / 100f * size.width
            val y = ((seed * 53 + i * 29) % 100) / 100f * size.height
            drawCircle(Color.White.copy(alpha = 0.18f + (i % 3) * 0.08f), radius = size.minDimension * (0.08f + (i % 4) * 0.05f), center = Offset(x, y))
        }
        drawRect(Color.Black.copy(alpha = 0.15f), topLeft = Offset(0f, size.height * 0.78f))
    }
}

@Composable
private fun FakeFeed() {
    val p = ThemeState.palette
    // Scrolled a little: the first thumbnail runs up under the status bar and the header.
    Column(modifier = Modifier.fillMaxSize().background(p.background).padding(top = 8.dp)) {
        listOf(
            listOf(Color(0xFF2E7D32), Color(0xFFC0CA33), Color(0xFF80DEEA)) to "Campfire Cooking in Another World - Episode 21",
            listOf(Color(0xFF8E0000), Color(0xFFE53935), Color(0xFFFFCC80)) to "Emergency at Microsoft? How 1 Small Update Took Down a Giant",
            listOf(Color(0xFF1A237E), Color(0xFF8E24AA), Color(0xFFFFB74D)) to "Lo-fi beats to study and relax to"
        ).forEachIndexed { i, (colors, title) ->
            FakeThumbnail(colors, i + 1)
            Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(colors[1]))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2)
                    Text("Channel · 977K views · 11 months ago", color = p.textSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}

/** Home: header with chips, the feed under it, the mini player and the bottom bar floating over it. */
@Composable
private fun HomeScene() {
    val backdrop = remember { HazeState() }
    val p = ThemeState.palette
    Box(modifier = Modifier.fillMaxSize().background(p.background)) {
        // The feed scrolled a little, so content runs under the header too.
        Box(modifier = Modifier.fillMaxSize().glassBackdrop(backdrop).padding(top = 0.dp)) {
            Column(Modifier.fillMaxSize().padding(top = 0.dp)) { FakeFeed() }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // As in the app: the fade from the status bar down, then the floating capsule.
                .statusBarFade(1f)
                .padding(top = 28.dp)
                .padding(horizontal = FLOATING_INSET, vertical = 6.dp)
                .liquidGlass(FloatingBarShape, backdrop, GlassWeight.Bar)
                .padding(top = 10.dp, bottom = 8.dp)
        ) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = 30.dp, height = 21.dp).clip(RoundedCornerShape(6.dp)).background(OriginalColors.Red))
                Spacer(Modifier.width(6.dp))
                Text("Premium", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.padding(start = 12.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Samsung", "Microsoft", "Telugu cinema").forEachIndexed { i, label ->
                    Text(
                        label,
                        color = if (i == 0) p.background else p.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .glassTile(RoundedCornerShape(10.dp), fill = if (i == 0) p.text else null)
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }
        Column(modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)) {
            OriginalMiniPlayer(
                item = nowPlaying,
                isPlaying = true,
                onExpand = {},
                onTogglePlay = {},
                onClose = {},
                backdrop = backdrop,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
            GlassNavBar(
                entries = navEntries, selectedIndex = 0, onSelect = {}, backdrop = backdrop,
                // As in the app: inset from the sides and lifted off the bottom edge.
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 10.dp)
            )
        }
    }
}

/**
 * A player options sheet over the watch page. Android blurs the app behind sheets itself (window
 * blur); here that blur is applied to the scene behind, as the system would.
 */
@Composable
private fun SheetScene() {
    val p = ThemeState.palette
    Box(modifier = Modifier.fillMaxSize().background(p.background)) {
        // Android's window blur behind the sheet (lighter with clear glass).
        Box(Modifier.fillMaxSize().blur(if (ThemeState.clearGlass) 13.dp else 28.dp)) { FakeFeed() }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .floatingSheet()
                .clip(FloatingSheetShape)
                .background(OriginalColors.Sheet)
                .padding(bottom = 24.dp)
        ) {
            Box(
                Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp, bottom = 16.dp)
                    .size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(p.textSecondary)
            )
            Text("Additional settings", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            listOf(Triple(Icons.Outlined.Loop, "Loop video", false), Triple(Icons.Outlined.Tune, "Ambient mode", true), Triple(Icons.Outlined.Tune, "Stable volume", true)).forEach { (icon, label, on) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = p.text)
                    Spacer(Modifier.width(20.dp))
                    Text(label, color = p.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Switch(checked = on, onCheckedChange = {})
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
