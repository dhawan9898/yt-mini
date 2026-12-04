package com.nexusstream.app.ui.components

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** YouTube's "Stats for nerds": what the player is actually doing, refreshed twice a second. */
object StatsForNerds {
    /** Shown over the video until closed (toggled from Additional settings). */
    val visible = MutableStateFlow(false)

    /** The numbers behind one refresh; plain values so the text can be tested without a player. */
    data class Snapshot(
        val videoId: String,
        val width: Int,
        val height: Int,
        val frameRate: Float,
        val videoCodec: String?,
        val videoBitrate: Int,
        val audioCodec: String?,
        val audioSampleRate: Int,
        val audioBitrate: Int,
        val audioChannels: Int,
        val bufferMs: Long,
        val droppedFrames: Int,
        val renderedFrames: Int,
        val speed: Float,
        val volumePercent: Int
    )

    fun lines(s: Snapshot): List<Pair<String, String>> {
        val rate = if (s.frameRate > 0f) "@${"%.0f".format(s.frameRate)}" else ""
        return listOf(
            "Video ID" to s.videoId.ifBlank { "—" },
            "Current / Optimal Res" to if (s.width > 0) "${s.width}x${s.height}$rate" else "—",
            "Volume / Speed" to "${s.volumePercent}% / ${trim(s.speed)}x",
            "Codecs" to listOfNotNull(
                s.videoCodec?.let { "$it${kbps(s.videoBitrate)}" },
                s.audioCodec?.let { "$it${kbps(s.audioBitrate)}" }
            ).joinToString(" / ").ifEmpty { "—" },
            "Audio" to if (s.audioSampleRate > 0) "${s.audioSampleRate} Hz, ${channels(s.audioChannels)}" else "—",
            "Buffer Health" to "%.2f s".format(s.bufferMs / 1000.0),
            "Dropped Frames" to "${s.droppedFrames} dropped of ${s.renderedFrames + s.droppedFrames}"
        )
    }

    private fun kbps(bitrate: Int) = if (bitrate > 0 && bitrate != Format.NO_VALUE) " (${bitrate / 1000} kbps)" else ""
    private fun channels(n: Int) = when (n) { 1 -> "mono"; 2 -> "stereo"; in 3..Int.MAX_VALUE -> "$n ch"; else -> "—" }
    private fun trim(f: Float) = if (f == f.toInt().toFloat()) f.toInt().toString() else "%.2f".format(f).trimEnd('0')

    @OptIn(UnstableApi::class)
    fun snapshot(player: ExoPlayer): Snapshot {
        val video = player.videoFormat
        val audio = player.audioFormat
        val counters = player.videoDecoderCounters
        fun Int.known() = if (this == Format.NO_VALUE) 0 else this
        return Snapshot(
            videoId = player.currentMediaItem?.mediaId.orEmpty(),
            width = player.videoSize.width.takeIf { it > 0 } ?: video?.width?.known() ?: 0,
            height = player.videoSize.height.takeIf { it > 0 } ?: video?.height?.known() ?: 0,
            frameRate = video?.frameRate?.takeIf { it > 0f } ?: 0f,
            videoCodec = video?.codecs ?: video?.sampleMimeType,
            videoBitrate = video?.bitrate?.known() ?: 0,
            audioCodec = audio?.codecs ?: audio?.sampleMimeType,
            audioSampleRate = audio?.sampleRate?.known() ?: 0,
            audioBitrate = audio?.bitrate?.known() ?: 0,
            audioChannels = audio?.channelCount?.known() ?: 0,
            bufferMs = player.totalBufferedDuration,
            droppedFrames = counters?.droppedBufferCount ?: 0,
            renderedFrames = counters?.renderedOutputBufferCount ?: 0,
            speed = player.playbackParameters.speed,
            volumePercent = (player.volume * 100).toInt()
        )
    }
}

/** The overlay itself: a dark panel in the top-left corner of the video, like YouTube's. */
@Composable
fun StatsForNerdsOverlay(player: ExoPlayer, modifier: Modifier = Modifier) {
    var snapshot by remember { mutableStateOf<StatsForNerds.Snapshot?>(null) }
    LaunchedEffect(player) {
        while (true) {
            snapshot = runCatching { StatsForNerds.snapshot(player) }.getOrNull()
            delay(500L)
        }
    }
    val current = snapshot ?: return
    Box(
        modifier = modifier
            .padding(8.dp)
            .widthIn(max = 340.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.72f))
    ) {
        Column(Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 32.dp)) {
            StatsForNerds.lines(current).forEach { (label, value) ->
                Text(
                    "$label  $value",
                    color = Color.White,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        IconButton(
            onClick = { StatsForNerds.visible.value = false },
            modifier = Modifier.align(Alignment.TopEnd).size(32.dp)
        ) {
            Icon(Icons.Rounded.Close, "Close stats", tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}
