package com.nexusstream.app.media

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.nexusstream.app.data.YouTubeRepository
import com.nexusstream.app.data.watchUrl
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.components.FriendlyError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Two small players just for Shorts, used like a pair of decks: one shows the short on screen, the
 * other already has the next one prepared (its first picture is even drawn behind the screen). A
 * swipe then only switches which deck plays, so the next short appears at once instead of after
 * its own loading. They are separate from the app's main player, loop by themselves (gapless),
 * keep small buffers, and are released when the Shorts tab is left.
 */
@UnstableApi
class ShortsPlayers(private val service: MediaPlaybackService, private val scope: CoroutineScope) {

    /** One deck: a player, the short it holds, and what the screen needs to show about it. */
    class Slot(val player: ExoPlayer) {
        var videoId by mutableStateOf<String?>(null)
        /** The first picture has been drawn: the cover thumbnail can go. */
        var firstFrame by mutableStateOf(false)
        var playing by mutableStateOf(false)
        var buffering by mutableStateOf(false)
        var error by mutableStateOf<String?>(null)
        internal var job: Job? = null
        internal var startMs = 0L
    }

    val slots: List<Slot> = listOf(Slot(service.createShortsPlayer()), Slot(service.createShortsPlayer()))
    var activeSlot by mutableStateOf(slots[0])
        private set
    /** False while the app is in the background: nothing starts playing there. */
    private var wantPlay = true

    init {
        slots.forEach { slot ->
            slot.player.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() { slot.firstFrame = true }
                override fun onIsPlayingChanged(isPlaying: Boolean) { slot.playing = isPlaying }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    slot.buffering = playbackState == Player.STATE_BUFFERING
                }
                override fun onPlayerError(error: PlaybackException) {
                    slot.buffering = false
                    slot.error = FriendlyError.orFallback(error, "Couldn't play this short")
                }
            })
        }
    }

    fun slotFor(videoId: String): Slot? = slots.firstOrNull { it.videoId == videoId }

    /** Whether [videoId] is already prepared on a deck (so showing it needs no waiting). */
    fun isReady(videoId: String): Boolean = slotFor(videoId)?.let { it.error == null } == true

    /** Loads [item] into [slot] (nothing to do when it already holds it and is fine). */
    fun load(slot: Slot, item: MediaItemModel, force: Boolean = false) {
        if (!force && slot.videoId == item.id && slot.error == null) return
        slot.job?.cancel()
        slot.videoId = item.id
        slot.firstFrame = false
        slot.error = null
        slot.buffering = true
        slot.player.stop()
        slot.player.clearMediaItems()
        slot.job = scope.launch {
            val resolved = YouTubeRepository.resolveStream(item.sourceUrl.ifBlank { item.watchUrl }, forceRefresh = force)
                .getOrElse { e ->
                    slot.buffering = false
                    slot.error = FriendlyError.orFallback(e, "Couldn't load this short")
                    return@launch
                }
            val source = service.buildShortSource(resolved, item.id)
            if (source == null) {
                slot.buffering = false
                slot.error = "No playable stream was found for this short."
                return@launch
            }
            slot.player.setMediaSource(source, slot.startMs)
            slot.startMs = 0L
            slot.player.prepare()
            slot.player.playWhenReady = slot === activeSlot && wantPlay
        }
    }

    /**
     * Puts [item] on screen and [next] on the other deck. [resumeAtMs] continues a short left
     * part way. If [item] was already prepared as the "next" one, this is instant.
     */
    fun show(item: MediaItemModel, next: MediaItemModel?, resumeAtMs: Long = 0L) {
        val held = slotFor(item.id)
        val slot = held ?: slots.first { it !== activeSlot }
        if (held == null) {
            slot.startMs = resumeAtMs
            load(slot, item)
        } else if (held.error != null) {
            slot.startMs = resumeAtMs
            load(slot, item, force = true)
        } else if (resumeAtMs > 1_000L) {
            slot.player.seekTo(resumeAtMs)
        }
        activate(slot)
        val other = slots.first { it !== slot }
        if (next != null) {
            if (other.videoId != next.id) load(other, next)
        }
    }

    private fun activate(slot: Slot) {
        activeSlot = slot
        slots.filter { it !== slot }.forEach { it.player.playWhenReady = false }
        slot.player.playWhenReady = wantPlay
    }

    /** Reloads the short on screen with fresh links (after an error). */
    fun reload(item: MediaItemModel) {
        val slot = slotFor(item.id) ?: activeSlot
        load(slot, item, force = true)
        activate(slot)
    }

    fun toggle() {
        val player = activeSlot.player
        player.playWhenReady = !player.playWhenReady
    }

    /** The app went to the background: pause, and hold anything still loading. */
    fun pauseForBackground(): Boolean {
        // One still loading would have started by itself.
        val wasPlaying = activeSlot.player.playWhenReady || (wantPlay && activeSlot.job?.isActive == true)
        wantPlay = false
        slots.forEach { it.player.playWhenReady = false }
        return wasPlaying
    }

    fun resumeAfterBackground(resume: Boolean) {
        wantPlay = true
        if (resume) activeSlot.player.playWhenReady = true
    }

    fun positionMs(): Long = activeSlot.player.currentPosition

    fun release() {
        slots.forEach { slot ->
            slot.job?.cancel()
            runCatching { slot.player.release() }
        }
    }
}
