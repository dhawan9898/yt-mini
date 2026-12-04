package com.nexusstream.app.media

import com.nexusstream.app.data.AudioTrack
import com.nexusstream.app.data.SubtitleOption
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.model.PlaybackMode
import com.nexusstream.app.model.StreamRepeatMode

/**
 * Where playback is, published on its own every 400 ms while playing. Kept out of [PlaybackState]
 * so that the many screens collecting the playback state recompose only when something they show
 * changes (item, play/pause, quality...), not 2.5 times a second. Only seek bars, time labels,
 * lyrics and the like read this.
 */
data class PlaybackPosition(val positionMs: Long = 0L, val bufferedMs: Long = 0L)

/**
 * State representing continuous playback, error conditions, and queue status for Jetpack Compose UI.
 */
data class PlaybackState(
    val currentItem: MediaItemModel? = null,
    /**
     * True while the player is playing or trying to play (buffering with play pressed), like the
     * play / pause button on YouTube. Use [isBuffering] to tell the two apart.
     */
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackMode: PlaybackMode = PlaybackMode.AUDIO_ONLY,
    val isBuffering: Boolean = false,
    /** True while fresh stream URLs are being fetched, before the player has a source. */
    val isResolving: Boolean = false,
    /** Video heights (e.g. 1080, 720) offered for the current live item, best first. */
    val availableVideoHeights: List<Int> = emptyList(),
    /** Audio bitrates in kbps offered for the current live item, best first. */
    val availableAudioKbps: List<Int> = emptyList(),
    val selectedVideoHeight: Int? = null,
    val selectedAudioKbps: Int? = null,
    /** Language / audio tracks offered for the current live item (original first). */
    val availableAudioTracks: List<AudioTrack> = emptyList(),
    val selectedAudioTrackId: String? = null,
    val availableSubtitles: List<SubtitleOption> = emptyList(),
    /** Language tag of the shown captions; null = captions off. */
    val selectedSubtitleTag: String? = null,
    /** Language the captions are auto-translated into (null = as published). */
    val subtitleTranslation: String? = null,
    val playbackSpeed: Float = 1f,
    /** Epoch millis when the sleep timer pauses playback; 0 = no timer. */
    val sleepTimerEndsAtMs: Long = 0L,
    /** Sleep timer set to "end of video / song": playback stops when the current one finishes. */
    val sleepAfterTrack: Boolean = false,
    /** Play a related video automatically when the current one ends. */
    val autoplayNext: Boolean = true,
    /** True when the user has not pinned a video / audio quality. */
    val videoQualityAuto: Boolean = true,
    val audioQualityAuto: Boolean = true,
    val queue: List<MediaItemModel> = emptyList(),
    val queueIndex: Int = 0,
    val shuffleEnabled: Boolean = false,
    val repeatMode: StreamRepeatMode = StreamRepeatMode.OFF,
    val hasError: Boolean = false,
    val errorMessage: String? = null
)
