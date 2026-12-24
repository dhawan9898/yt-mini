package com.nexusstream.app.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import com.nexusstream.app.media.MediaPlaybackService.Companion.ACTION_NEXT
import com.nexusstream.app.media.MediaPlaybackService.Companion.ACTION_PAUSE
import com.nexusstream.app.media.MediaPlaybackService.Companion.ACTION_PLAY
import com.nexusstream.app.media.MediaPlaybackService.Companion.ACTION_PREV
import com.nexusstream.app.media.MediaPlaybackService.Companion.NOTIFICATION_CHANNEL_ID
import com.nexusstream.app.model.MediaItemModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The playback notification (channel, the first foreground notification, the media notification
 * with previous / play-pause / next) and the home-screen widget that follows it. Building only:
 * the service decides when to post and when to go foreground.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class PlaybackNotifications(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isPlayingNow: () -> Boolean
) {
    private var widgetArtKey: String? = null
    private var widgetArt: android.graphics.Bitmap? = null

    fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "yt-mini Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Continuous playback and media notification controls"
                setShowBadge(false)
            }
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    /** Shown while the service starts, before anything plays. */
    fun initial(): Notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
        .setContentTitle("yt-mini")
        .setContentText("Unified Audio & Video Pipeline Active")
        .setSmallIcon(android.R.drawable.ic_media_play)
        .setOngoing(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .build()

    private fun serviceAction(requestCode: Int, action: String): PendingIntent = PendingIntent.getService(
        context,
        requestCode,
        Intent(context, MediaPlaybackService::class.java).apply { this.action = action },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** The media notification for [item]; [lyricLine] replaces the artist line while a line is sung. */
    fun media(
        item: MediaItemModel,
        isPlaying: Boolean,
        lyricLine: String?,
        session: MediaSession,
        contentIntent: PendingIntent
    ): Notification {
        val prevIntent = serviceAction(1, ACTION_PREV)
        val playPauseIntent = serviceAction(2, if (isPlaying) ACTION_PAUSE else ACTION_PLAY)
        val nextIntent = serviceAction(3, ACTION_NEXT)
        val playPauseIcon = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        return NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
            .setContentTitle(item.title)
            .setContentText(lyricLine ?: item.artistOrChannel)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(isPlaying)
            .setContentIntent(contentIntent)
            .addAction(android.R.drawable.ic_media_previous, "Previous", prevIntent)
            .addAction(playPauseIcon, if (isPlaying) "Pause" else "Play", playPauseIntent)
            .addAction(android.R.drawable.ic_media_next, "Next", nextIntent)
            .setStyle(
                androidx.media3.session.MediaStyleNotificationHelper.MediaStyle(session)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    /** Nothing is loaded any more: the widget must not keep showing the last song. */
    fun clearWidget() {
        widgetArtKey = null
        widgetArt = null
        com.nexusstream.app.widget.NowPlayingWidget.update(context, null, "", false, null)
    }

    /** Keeps the home-screen widget in step with the notification; loads a small artwork once per item. */
    fun updateWidget(item: MediaItemModel, isPlaying: Boolean) {
        com.nexusstream.app.widget.NowPlayingWidget.update(context, item.title, item.artistOrChannel, isPlaying, widgetArt.takeIf { widgetArtKey == item.id })
        if (widgetArtKey == item.id || item.artworkUrl.isBlank()) return
        widgetArtKey = item.id
        widgetArt = null
        scope.launch {
            val request = coil.request.ImageRequest.Builder(context)
                .data(item.artworkUrl).size(192).allowHardware(false).build()
            val bitmap = (coil.Coil.imageLoader(context).execute(request).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
            if (widgetArtKey != item.id || bitmap == null) return@launch
            widgetArt = bitmap
            com.nexusstream.app.widget.NowPlayingWidget.update(context, item.title, item.artistOrChannel, isPlayingNow(), bitmap)
        }
    }
}
