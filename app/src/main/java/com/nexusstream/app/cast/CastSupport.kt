package com.nexusstream.app.cast

import android.content.Context
import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.nexusstream.app.data.YouTubeRepository
import com.nexusstream.app.data.watchUrl
import com.nexusstream.app.media.MediaPlaybackService
import com.nexusstream.app.model.MediaItemModel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Cast needs Google Play services; on devices without it everything here quietly does nothing. */
object CastSupport {
    fun context(context: Context): CastContext? =
        runCatching { CastContext.getSharedInstance(context.applicationContext) }.getOrNull()
}

/** The Cast picker and controller dialogs, built in an AppCompat dialog theme. */
private object AppCompatCastDialogs : androidx.mediarouter.app.MediaRouteDialogFactory() {
    override fun onCreateChooserDialogFragment() = CastChooserFragment()
    override fun onCreateControllerDialogFragment() = CastControllerFragment()
}

private fun castDialogTheme(context: Context) = ContextThemeWrapper(context, androidx.appcompat.R.style.Theme_AppCompat_Dialog)

// Named public classes (not anonymous ones), so Android can recreate an open dialog after rotation.
class CastChooserFragment : androidx.mediarouter.app.MediaRouteChooserDialogFragment() {
    override fun onCreateChooserDialog(context: Context, savedInstanceState: android.os.Bundle?) =
        androidx.mediarouter.app.MediaRouteChooserDialog(castDialogTheme(context))
}

class CastControllerFragment : androidx.mediarouter.app.MediaRouteControllerDialogFragment() {
    override fun onCreateControllerDialog(context: Context, savedInstanceState: android.os.Bundle?) =
        androidx.mediarouter.app.MediaRouteControllerDialog(castDialogTheme(context))
}

/** The standard Cast button; hidden when Cast is not available on this device. */
@Composable
fun CastButton(modifier: Modifier = Modifier) {
    val appContext = LocalContext.current.applicationContext
    val available = remember { CastSupport.context(appContext) != null }
    if (!available) return
    AndroidView(
        factory = { ctx ->
            // MediaRouteButton insists on an AppCompat theme; the app itself does not use one.
            val themed = ContextThemeWrapper(ctx, androidx.appcompat.R.style.Theme_AppCompat)
            MediaRouteButton(themed).also { button ->
                runCatching { CastButtonFactory.setUpMediaRouteButton(ctx.applicationContext, button) }
                // Its dialogs take their colours from the activity's (non-AppCompat) theme, where
                // colorPrimary is unset and the picker crashed ("background can not be translucent").
                button.dialogFactory = AppCompatCastDialogs
            }
        },
        modifier = modifier.size(48.dp)
    )
}

/** Pauses the phone, also when the video is still being looked up: it would start by itself after that. */
private suspend fun pauseOnPhone(playbackService: MediaPlaybackService, videoId: String) {
    playbackService.getPlayer().pause()
    val state = playbackService.playbackState.first { it.currentItem?.id != videoId || !it.isResolving }
    if (state.currentItem?.id == videoId) playbackService.getPlayer().pause()
}

/** The session and video last sent to a receiver. */
private var sentToReceiver: String? = null

/**
 * While a Cast session is connected, sends [item] to the receiver (and again whenever the video
 * changes) and pauses local playback. Uses a single combined video + audio stream (up to 720p).
 * Ending the session leaves local playback paused where it was.
 */
@Composable
fun CastEffect(item: MediaItemModel, playbackService: MediaPlaybackService, audioOnly: Boolean) {
    val appContext = LocalContext.current.applicationContext
    var session by remember { mutableStateOf<CastSession?>(null) }

    DisposableEffect(Unit) {
        val castContext = CastSupport.context(appContext)
        if (castContext == null) {
            onDispose { }
        } else {
            val manager = castContext.sessionManager
            session = manager.currentCastSession?.takeIf { it.isConnected }
            val listener = object : SessionManagerListener<CastSession> {
                override fun onSessionStarted(s: CastSession, sessionId: String) { session = s }
                override fun onSessionResumed(s: CastSession, wasSuspended: Boolean) { session = s }
                override fun onSessionEnded(s: CastSession, error: Int) { session = null }
                override fun onSessionStarting(s: CastSession) {}
                override fun onSessionStartFailed(s: CastSession, error: Int) {}
                override fun onSessionEnding(s: CastSession) {}
                override fun onSessionResuming(s: CastSession, sessionId: String) {}
                override fun onSessionResumeFailed(s: CastSession, error: Int) {}
                override fun onSessionSuspended(s: CastSession, reason: Int) {}
            }
            manager.addSessionManagerListener(listener, CastSession::class.java)
            onDispose { manager.removeSessionManagerListener(listener, CastSession::class.java) }
        }
    }

    LaunchedEffect(session, item.id) {
        val active = session ?: return@LaunchedEffect
        val client = active.remoteMediaClient ?: return@LaunchedEffect
        // The player was closed and opened again: the TV is already playing this, further along.
        val key = "${active.sessionId}|$audioOnly|${item.id}"
        if (key == sentToReceiver && client.hasMediaSession()) {
            pauseOnPhone(playbackService, item.id)
            return@LaunchedEffect
        }
        val target = YouTubeRepository.castTarget(item.watchUrl, audioOnly).getOrNull()
        if (target == null) {
            ensureActive()
            showCastFailed(appContext)
            return@LaunchedEffect
        }
        // The service's position, not the player's: a video still loading already knows where it starts.
        val positionMs = playbackService.position.value.positionMs

        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, item.title)
            putString(MediaMetadata.KEY_SUBTITLE, item.artistOrChannel)
        }
        val info = MediaInfo.Builder(target.url)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(target.mimeType)
            .setMetadata(metadata)
            .build()
        val load = client.load(
            MediaLoadRequestData.Builder()
                .setMediaInfo(info)
                .setAutoplay(true)
                .setCurrentTime(positionMs)
                .build()
        )
        val accepted = suspendCancellableCoroutine<Boolean> { continuation ->
            load.setResultCallback { result ->
                if (continuation.isActive) continuation.resume(result.status.isSuccess)
            }
        }
        // The phone goes on playing when the TV refused.
        if (!accepted) {
            showCastFailed(appContext)
            return@LaunchedEffect
        }
        sentToReceiver = key
        pauseOnPhone(playbackService, item.id)
    }
}

private fun showCastFailed(context: Context) {
    android.widget.Toast.makeText(context, "Couldn't play this on the TV", android.widget.Toast.LENGTH_SHORT).show()
}
