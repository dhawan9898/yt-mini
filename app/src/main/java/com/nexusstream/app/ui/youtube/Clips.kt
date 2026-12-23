package com.nexusstream.app.ui.youtube

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.Route
import com.nexusstream.app.ui.YouTubeNav
import com.nexusstream.app.ui.components.MiniPlayerHooks
import com.nexusstream.app.ui.components.OriginalColors
import com.nexusstream.app.ui.components.PageScaffold
import com.nexusstream.app.ui.theme.GlassTextButton as TextButton

/** Shortest and longest clip, as on YouTube (5 to 60 seconds). */
internal const val CLIP_MIN_MS = 5_000L
internal const val CLIP_MAX_MS = 60_000L

/**
 * The range of a new clip starting at [positionMs] and lasting [lengthMs], kept inside a video of
 * [durationMs] (0 = unknown): a clip asked for near the end slides back so it still fits.
 */
internal fun clipRange(positionMs: Long, lengthMs: Long, durationMs: Long): LongRange {
    val length = lengthMs.coerceIn(CLIP_MIN_MS, CLIP_MAX_MS)
    var start = positionMs.coerceAtLeast(0L)
    if (durationMs > 0) {
        val fitted = length.coerceAtMost(durationMs)
        start = start.coerceAtMost(durationMs - fitted)
        return start..(start + fitted)
    }
    return start..(start + length)
}

/** A link that opens the video at the clip's start (YouTube's own clip links need its servers). */
internal fun clipShareUrl(videoId: String, startMs: Long): String = "https://youtu.be/$videoId?t=${startMs / 1000}"

/**
 * "Clip" on the watch page: pick how long the clip runs from the current moment (5-60 s) and give it
 * a title. Save keeps it in Your clips, where it plays on a loop; Share sends a link to its start.
 */
@Composable
fun ClipMakerDialog(item: MediaItemModel, positionMs: Long, durationMs: Long, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var lengthSec by remember { mutableFloatStateOf(15f) }
    var title by remember { mutableStateOf("") }
    val range = clipRange(positionMs, (lengthSec * 1000).toLong(), durationMs)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OriginalColors.Sheet,
        shape = RoundedCornerShape(28.dp),
        title = {
            com.nexusstream.app.ui.theme.GlassWindowBlur()
            Text("Create clip", color = OriginalColors.TextPrimary)
        },
        text = {
            Column {
                Text(
                    "${formatVideoDuration(range.first)} – ${formatVideoDuration(range.last)} (${(range.last - range.first) / 1000} s)",
                    color = OriginalColors.TextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Slider(
                    value = lengthSec,
                    onValueChange = { lengthSec = it },
                    valueRange = (CLIP_MIN_MS / 1000f)..(CLIP_MAX_MS / 1000f),
                    steps = 10
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(140) },
                    singleLine = true,
                    placeholder = { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    label = { Text("Title") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                LibraryRepository.addClip(item, range.first, range.last, title.trim())
                Toast.makeText(context, "Saved to Your clips", Toast.LENGTH_SHORT).show()
                onDismiss()
            }) { Text("Save", color = OriginalColors.Accent) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    shareText(context, clipShareUrl(item.id, range.first))
                    onDismiss()
                }) { Text("Share", color = OriginalColors.TextSecondary) }
                TextButton(onClick = onDismiss) { Text("Cancel", color = OriginalColors.TextSecondary) }
            }
        }
    )
}

private fun shareText(context: android.content.Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(send, "Share")) }
}

/** Your clips: the clips saved on this device (they play on a loop), and the account's own clips page. */
@Composable
fun ClipsScreen(
    nav: YouTubeNav,
    onPlayClip: (LibraryRepository.Clip) -> Unit,
    miniPlayer: MiniPlayerHooks
) {
    val context = LocalContext.current
    val clips by LibraryRepository.clips.collectAsState()
    val signedIn by com.nexusstream.app.data.GoogleAccount.signedIn.collectAsState()
    PageScaffold(title = "Your clips", onBack = nav.back, miniPlayer = miniPlayer) {
        LazyColumn(
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (signedIn) {
                item(key = "account") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                nav.open(Route.AccountFeed("FEclips", "Clips on YouTube", "Clips you make on YouTube show up here."))
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Icon(Icons.Outlined.AccountCircle, null, tint = OriginalColors.TextPrimary)
                        Spacer(Modifier.width(16.dp))
                        Text("Clips on your YouTube account", color = OriginalColors.TextPrimary, fontSize = 15.sp)
                    }
                }
            }
            if (clips.isEmpty()) {
                item(key = "empty") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth().padding(32.dp)
                    ) {
                        Icon(Icons.Outlined.ContentCut, null, tint = OriginalColors.TextSecondary, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("No clips yet", color = OriginalColors.TextPrimary, fontWeight = FontWeight.Bold)
                        Text(
                            "Tap Clip under a video to save a 5 to 60 second part of it.",
                            color = OriginalColors.TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                }
            }
            items(clips, key = { it.id }) { clip ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPlayClip(clip) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(150.dp)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(OriginalColors.Chip)
                    ) {
                        AsyncImage(
                            model = clip.item.artworkUrl,
                            contentDescription = clip.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Text(
                            text = "${(clip.endMs - clip.startMs) / 1000} s",
                            color = androidx.compose.ui.graphics.Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(clip.title, color = OriginalColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                        Text(
                            "${clip.item.artistOrChannel} · ${formatVideoDuration(clip.startMs)}",
                            color = OriginalColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        Icons.Outlined.Share, "Share clip", tint = OriginalColors.TextPrimary,
                        modifier = Modifier.clip(RoundedCornerShape(20.dp)).clickable { shareText(context, clipShareUrl(clip.item.id, clip.startMs)) }.padding(8.dp)
                    )
                    Icon(
                        Icons.Outlined.Delete, "Delete clip", tint = OriginalColors.TextPrimary,
                        modifier = Modifier.clip(RoundedCornerShape(20.dp)).clickable { com.nexusstream.app.ui.components.Notices.undo(context, "Clip deleted", LibraryRepository.removeClip(clip.id)) }.padding(8.dp)
                    )
                }
            }
        }
    }
}
