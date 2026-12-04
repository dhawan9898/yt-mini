package com.nexusstream.app.media

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.SingleSampleMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaLibraryService
import com.nexusstream.app.data.AppSettings
import com.nexusstream.app.data.AudioTrack
import com.nexusstream.app.data.InnerTube
import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.data.ResolvedStream
import com.nexusstream.app.data.SubtitleOption
import com.nexusstream.app.data.YouTubeRepository
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.model.PlaybackMode
import com.nexusstream.app.model.MediaContentType
import com.nexusstream.app.model.StreamRepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * State representing continuous playback, error conditions, and queue status for Jetpack Compose UI.
 */
/**
 * Where playback is, published on its own every 400 ms while playing. Kept out of [PlaybackState]
 * so that the many screens collecting the playback state recompose only when something they show
 * changes (item, play/pause, quality...), not 2.5 times a second. Only seek bars, time labels,
 * lyrics and the like read this.
 */
data class PlaybackPosition(val positionMs: Long = 0L, val bufferedMs: Long = 0L)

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

/**
 * AndroidX MediaSessionService enabling foreground audio streaming,
 * ad-blocked media pipelines, queue navigation, and error-recovering playback.
 */
@OptIn(UnstableApi::class)
class MediaPlaybackService : MediaLibraryService(), Player.Listener {

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob() + com.nexusstream.app.data.SafeCoroutines.handler("MediaPlaybackService"))
    private var loadJob: Job? = null
    private var currentResolved: ResolvedStream? = null
    private var preferredVideoHeight: Int? = null
    private var preferredAudioKbps: Int? = null
    private var preferredAudioTrackId: String? = null
    private var preferredSubtitleTag: String? = null
    /** Once the user picks a caption language (or Off) their choice wins over "captions by default". */
    private var subtitleChosenByUser = false
    private var preferredTranslation: String? = null
    /** True once playback switched to the single combined stream because the merged ones failed. */
    private var usingMuxedFallback = false
    /** The current item plays from a generated DASH manifest (quality adapts to the network). */
    private var dashActive = false
    /** DASH failed for the current item: play the separate streams merged instead. */
    private var dashDisabled = false
    private val precaching = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    @kotlin.OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val precacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2) + com.nexusstream.app.data.SafeCoroutines.handler("Precache"))
    /** The current video's loudness relative to YouTube's target (dB), for Stable volume. */
    private var currentLoudnessDb: Double? = null
    private var loudnessJob: Job? = null
    /** Watch-history pings for the current video (signed in), and its playback nonce. */
    private var currentExtras: InnerTube.PlayerExtras? = null
    /** End screen and info cards of the current video, for the watch page (item id to extras). */
    private val _watchExtras = MutableStateFlow<Pair<String, InnerTube.PlayerExtras>?>(null)
    val watchExtras: StateFlow<Pair<String, InnerTube.PlayerExtras>?> = _watchExtras.asStateFlow()
    private var currentCpn = ""
    private var sleepJob: Job? = null
    /** Related videos to continue with when the queue runs out (set by the watch page). */
    private var autoplayQueue: List<MediaItemModel> = emptyList()
    /** True while the queue was started from the music player (not the video watch page). */
    private var musicSession = false
    /** Whether the track being loaded starts playing (see [playQueue]); read once per load. */
    private var loadAutoPlay = true
    /** Token for the next page of the YT Music radio feeding the queue (null: start one from the last track). */
    private var radioContinuation: String? = null
    private var radioJob: Job? = null
    private var endOfQueueJob: Job? = null
    /** Ids of queue entries that came from radio / autoplay rather than from the user. */
    private val radioIds = HashSet<String>()
    private var sponsorSegments: List<com.nexusstream.app.data.SponsorSegment> = emptyList()
    private var sponsorJob: Job? = null
    private var lastSkippedSegmentUuid: String? = null

    private lateinit var exoPlayer: ExoPlayer
    private lateinit var mediaSession: MediaLibraryService.MediaLibrarySession
    private lateinit var autoLibrary: AutoLibrary
    private lateinit var adBlockPipeline: AdBlockMediaPipeline
    private var loudnessEnhancer: android.media.audiofx.LoudnessEnhancer? = null
    private var equalizer: android.media.audiofx.Equalizer? = null
    /** Player volume from Stable volume, and the extra factor of the fade between songs. */
    private var baseVolume = 1f
    private var fadeFactor = 1f

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _position = MutableStateFlow(PlaybackPosition())
    /** The live playback position (see [PlaybackPosition]). */
    val position: StateFlow<PlaybackPosition> = _position.asStateFlow()

    /** Event-driven position change (load, seek): both the state and the live position move. */
    private fun publishPosition(positionMs: Long, bufferedMs: Long) {
        _position.value = PlaybackPosition(positionMs, bufferedMs)
        _playbackState.value = _playbackState.value.copy(currentPositionMs = positionMs, bufferedPositionMs = bufferedMs)
    }

    private var currentMode: PlaybackMode = PlaybackMode.AUDIO_ONLY
    private var isReceiverRegistered = false
    private var retryCount = 0
    // Playback stopped because the device went offline: it resumes by itself when a network returns.
    private var waitingForNetwork = false
    // Fresh links fetched for an expired one on the current item (an expired link is not a real failure).
    private var linkRefreshes = 0
    private var networkCallback: android.net.ConnectivityManager.NetworkCallback? = null
    // Every stream source retries network hiccups patiently and expired links not at all.
    @OptIn(UnstableApi::class)
    private val loadPolicy = PatientLoadPolicy()
    /** When the last playback error happened; a long stretch without one starts the retries over. */
    private var lastErrorAtMs = 0L
    /** The pending automatic retry after a playback error; any new load cancels it. */
    private var retryJob: Job? = null
    /** Time-synced lyrics of the current song, for the lock screen / notification line. */
    private var lyricLines: List<com.nexusstream.app.model.LyricLine> = emptyList()
    private var lyricsJob: Job? = null
    /** The lyric line being sung now (null: none, or the setting is off). Read by the session's player wrapper. */
    @Volatile var lyricLine: String? = null
        private set
    /** Set by the session's player wrapper: tells media controllers the shown metadata changed. */
    var lyricsListener: (() -> Unit)? = null
    /** A saved clip playing on a loop: its video id and range. Any other video clears it. */
    private var clipLoop: Triple<String, Long, Long>? = null
    private val _clipRange = MutableStateFlow<LongRange?>(null)
    /** The range of the clip playing on a loop (null when a whole video plays), for the seek bar. */
    val clipRange: StateFlow<LongRange?> = _clipRange.asStateFlow()

    /** Plays a saved clip: the video from the clip's start, looping back at its end, like a YouTube clip. */
    fun playClip(item: MediaItemModel, startMs: Long, endMs: Long) {
        playQueue(listOf(item), 0, startInVideoMode = true, resumeAtMs = startMs.coerceAtLeast(1L))
        clipLoop = Triple(item.id, startMs, endMs)
        _clipRange.value = startMs..endMs
    }

    /** Leaves clip mode; the video keeps playing normally from where it is. */
    fun exitClip() {
        clipLoop = null
        _clipRange.value = null
    }
    /** The video whose captions broke playback; it plays on without captions. */
    private var captionsFailedFor: String? = null

    /** The order of the queue before shuffle was turned on, so turning it off restores it. */
    private var unshuffledQueue: List<MediaItemModel>? = null

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                if (::exoPlayer.isInitialized && exoPlayer.isPlaying) {
                    exoPlayer.pause()
                }
            }
        }
    }

    companion object {
        private const val TAG = "MediaPlaybackService"
        /** Fetch more radio once this few tracks are left in Up next. */
        private const val RADIO_LOW_WATER = 2
        /** About the first five seconds of a 720p short, and of its audio. */
        private const val PRECACHE_VIDEO_BYTES = 1_200_000L
        private const val PRECACHE_AUDIO_BYTES = 160_000L
        const val NOTIFICATION_CHANNEL_ID = "nexus_stream_playback_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_PLAY = "com.nexusstream.action.PLAY"
        const val ACTION_PAUSE = "com.nexusstream.action.PAUSE"
        const val ACTION_NEXT = "com.nexusstream.action.NEXT"
        const val ACTION_PREV = "com.nexusstream.action.PREV"
        const val ACTION_STOP = "com.nexusstream.action.STOP"
        private const val MAX_RETRY_ATTEMPTS = 3
    }

    inner class LocalBinder : Binder() {
        fun getService(): MediaPlaybackService = this@MediaPlaybackService
    }

    override fun onBind(intent: Intent?): IBinder? {
        // Media controllers (Android Auto, Wear, the system media controls, Assistant) bind with a
        // session action and need the session's own binder; only the app's UI gets the local one.
        // Returning the local binder to everyone made every external controller fail to connect.
        return super.onBind(intent) ?: binder
    }

    override fun onCreate() {
        super.onCreate()
        watchNetwork()
        AppSettings.init(this)
        com.nexusstream.app.data.LibraryRepository.init(this)
        // Settings -> defaults for playback (changes apply to the next video, not the current one).
        serviceScope.launch {
            AppSettings.autoplay.collect { enabled ->
                _playbackState.value = _playbackState.value.copy(autoplayNext = enabled)
            }
        }
        serviceScope.launch {
            // Equalizer: the chosen preset (or custom sliders) follow the settings at once.
            kotlinx.coroutines.flow.combine(AppSettings.eqPreset, AppSettings.eqCustom) { _, _ -> Unit }
                .collect { applyEqualizer() }
        }
        serviceScope.launch { runFadeBetweenSongs() }
        serviceScope.launch {
            AppSettings.skipSilence.collect { enabled ->
                if (::exoPlayer.isInitialized) exoPlayer.skipSilenceEnabled = enabled
            }
        }
        serviceScope.launch {
            AppSettings.stableVolume.collect { enabled ->
                updateStableVolume(enabled)
            }
        }
        createNotificationChannel()
        // Started with startForegroundService, so Android requires startForeground() now; but with
        // nothing playing yet there is nothing to show, so the placeholder is taken down at once
        // (it used to sit in the status bar from app launch). Playback puts the real one up.
        startForegroundWithInitialNotification()
        stopForeground(STOP_FOREGROUND_REMOVE)
        initAdBlockPipeline()
        initExoPlayer()
        initMediaSession()
        registerBecomingNoisyReceiver()
        startPositionTrackingLoop()
    }

    /**
     * Stable volume: brings the video to YouTube's playback level using its measured loudness.
     * Loud videos are turned down with the player volume; quiet ones are boosted (at most 6 dB)
     * with a LoudnessEnhancer. Unknown loudness leaves the level as it is.
     */
    private fun updateStableVolume(enabled: Boolean) {
        if (!::exoPlayer.isInitialized) return
        val gainDb = if (enabled) currentLoudnessDb?.let { (-it).coerceIn(-12.0, 6.0) } ?: 0.0 else 0.0
        baseVolume = if (gainDb < 0) Math.pow(10.0, gainDb / 20).toFloat() else 1f
        exoPlayer.volume = baseVolume * fadeFactor
        val sessionId = exoPlayer.audioSessionId
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
        try {
            if (loudnessEnhancer == null) {
                loudnessEnhancer = android.media.audiofx.LoudnessEnhancer(sessionId)
            }
            val boost = gainDb > 0.05
            loudnessEnhancer?.setTargetGain(if (boost) (gainDb * 100).toInt() else 0)
            loudnessEnhancer?.enabled = boost
        } catch (e: Exception) {
            Log.w(TAG, "LoudnessEnhancer could not be configured: ${e.message}")
        }
    }

    /**
     * A small extra player for [ShortsPlayers]: short buffers (little memory), loops by itself, and
     * takes audio focus only while it plays. Owned and released by whoever creates it.
     */
    fun createShortsPlayer(handleAudioFocus: Boolean = true): ExoPlayer {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(/* min */ 2_500, /* max */ 15_000, /* start */ 500, /* after stall */ 1_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        return ExoPlayer.Builder(this, DefaultRenderersFactory(this).setEnableDecoderFallback(true))
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).setUsage(C.USAGE_MEDIA).build(),
                // Multiview runs several at once: they must not take audio focus from each other.
                handleAudioFocus
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { it.repeatMode = Player.REPEAT_MODE_ONE }
    }

    /** A live stream's source for a Multiview tile: its HLS playlist from the live edge, else the separate streams. */
    fun buildLiveSource(resolved: ResolvedStream, id: String): MediaSource? {
        resolved.hlsUrl?.let { hls ->
            return HlsMediaSource.Factory(adBlockPipeline.createDataSourceFactory()).setLoadErrorHandlingPolicy(loadPolicy)
                .createMediaSource(MediaItem.Builder().setMediaId(id).setUri(hls).build())
        }
        return buildShortSource(resolved, id)
    }

    /** The video + audio source of a short, from the same data sources and link policy as normal playback. */
    fun buildShortSource(resolved: ResolvedStream, id: String): MediaSource? {
        val (heightCap, audioCap) = qualityCaps()
        val factory = ProgressiveMediaSource.Factory(adBlockPipeline.createStreamingDataSourceFactory())
            .setLoadErrorHandlingPolicy(loadPolicy)
        val audio = resolved.pickAudio(audioCap, null)
        if (audio == null) {
            val muxed = resolved.muxedUrl ?: return null
            return factory.createMediaSource(MediaItem.Builder().setMediaId(id).setUri(muxed).build())
        }
        val audioSource = factory.createMediaSource(MediaItem.Builder().setMediaId(id).setUri(audio.url).build())
        val video = resolved.pickVideo(heightCap)
        if (video == null || video.url == audio.url) return audioSource
        return MergingMediaSource(factory.createMediaSource(MediaItem.fromUri(video.url)), audioSource)
    }

    /** Puts the saved equalizer setting on the player's audio output. */
    private fun applyEqualizer() {
        if (!::exoPlayer.isInitialized) return
        val sessionId = exoPlayer.audioSessionId
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
        try {
            val preset = AppSettings.eqPreset.value
            if (preset == com.nexusstream.app.media.EqPresets.OFF) {
                equalizer?.enabled = false
                return
            }
            val eq = equalizer ?: android.media.audiofx.Equalizer(0, sessionId).also { equalizer = it }
            val range = eq.bandLevelRange
            val gains = com.nexusstream.app.media.EqPresets.gainsFor(preset, AppSettings.eqCustom.value)
            val levels = com.nexusstream.app.media.EqPresets.bandLevels(gains, eq.numberOfBands.toInt(), range[0].toInt(), range[1].toInt())
            levels.forEachIndexed { band, level -> eq.setBandLevel(band.toShort(), level.toShort()) }
            eq.enabled = true
        } catch (e: Exception) {
            Log.w(TAG, "Equalizer could not be configured: ${e.message}")
        }
    }

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        // The effects belong to one audio session: start over on the new one. The loudness
        // enhancer used to stay attached to the old session (no effect, and a leaked native effect).
        runCatching { equalizer?.release() }
        equalizer = null
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        applyEqualizer()
        updateStableVolume(AppSettings.stableVolume.value)
    }

    /** The song that is fading out while the next one already plays (crossfade), on its own player. */
    private var tailPlayer: ExoPlayer? = null
    private var tailStartedAtMs = 0L
    private var tailFadeMs = 1L
    private var prefetchedNextFor: String? = null

    private fun releaseTail() {
        tailPlayer?.let { runCatching { it.release() } }
        tailPlayer = null
    }

    /** Plays the rest of the current song ([audioUrl] from [positionMs]) on a second player, fading out over [fadeMs]. */
    private fun startTail(audioUrl: String, positionMs: Long, fadeMs: Long) {
        releaseTail()
        val player = ExoPlayer.Builder(this)
            // No audio focus of its own: it is a guest of the main player's playback.
            .setAudioAttributes(
                AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).setUsage(C.USAGE_MEDIA).build(),
                false
            )
            .build()
        val source = ProgressiveMediaSource.Factory(adBlockPipeline.createStreamingDataSourceFactory())
            .setLoadErrorHandlingPolicy(loadPolicy)
            .createMediaSource(MediaItem.fromUri(audioUrl))
        player.setMediaSource(source, positionMs)
        player.volume = baseVolume
        player.prepare()
        player.playWhenReady = true
        tailPlayer = player
        tailStartedAtMs = android.os.SystemClock.elapsedRealtime()
        tailFadeMs = fadeMs.coerceAtLeast(1L)
    }

    /**
     * Between songs of a music queue. With "Fade between songs" on, the last seconds of a song play
     * on a second player, fading out, while the next song starts on the main player and fades in:
     * a true overlapping crossfade. When that can't be done (video mode, a download, the end of the
     * queue) the song just fades out and the next fades in. Music only; videos and Shorts are never touched.
     */
    private suspend fun runFadeBetweenSongs() {
        while (true) {
            // 10 times a second only while a fade is on or running; otherwise it barely wakes.
            delay(if (AppSettings.fadeSeconds.value > 0 || tailPlayer != null) 100 else 1_000)
            try {
                if (!::exoPlayer.isInitialized) continue
                fadeStep()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // A glitch in the fade must never take playback (or the app) down with it.
                Log.w(TAG, "Fade step failed: ${e.message}")
                runCatching { releaseTail(); fadeFactor = 1f; exoPlayer.volume = baseVolume }
            }
        }
    }

    private fun fadeStep() {
        run {
            tailPlayer?.let { tail ->
                val level = (1f - (android.os.SystemClock.elapsedRealtime() - tailStartedAtMs).toFloat() / tailFadeMs).coerceIn(0f, 1f)
                if (level <= 0f || tail.playbackState == Player.STATE_ENDED) {
                    releaseTail()
                } else {
                    tail.volume = baseVolume * level
                    tail.playWhenReady = exoPlayer.playWhenReady
                }
            }
            val seconds = AppSettings.fadeSeconds.value
            val fadeMs = seconds * 1000L
            val active = seconds > 0 && musicSession && exoPlayer.playWhenReady
            var factor = 1f
            if (active) {
                val state = _playbackState.value
                val next = if (state.repeatMode == StreamRepeatMode.ONE) null
                else state.queue.getOrNull(state.queueIndex + 1)
                val hasNext = state.repeatMode != StreamRepeatMode.ONE &&
                    (state.queueIndex < state.queue.lastIndex || state.autoplayNext)
                val duration = exoPlayer.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
                val position = exoPlayer.currentPosition
                val remaining = duration - position
                val overlapPossible = exoPlayer.isPlaying && currentMode == PlaybackMode.AUDIO_ONLY && tailPlayer == null &&
                    state.repeatMode != StreamRepeatMode.ONE &&
                    next != null && duration > 3 * fadeMs
                if (overlapPossible && next != null) {
                    // Have the next song's link ready before it is needed.
                    if (remaining <= fadeMs + 10_000L && prefetchedNextFor != next.id && next.sourceUrl.isNotEmpty()) {
                        prefetchedNextFor = next.id
                        YouTubeRepository.prefetchStream(next.sourceUrl)
                    }
                    val audioUrl = currentResolved?.pickAudio(qualityCaps().second, preferredAudioTrackId)?.url
                    if (remaining in 1..fadeMs && audioUrl != null) {
                        startTail(audioUrl, position, remaining)
                        fadeFactor = 0f
                        exoPlayer.volume = 0f
                        skipToNext()
                        return
                    }
                }
                factor = com.nexusstream.app.media.EqPresets.fadeFactor(position, duration, fadeMs, hasNext)
            }
            if (kotlin.math.abs(factor - fadeFactor) > 0.01f || (factor == 1f && fadeFactor != 1f)) {
                fadeFactor = factor
                exoPlayer.volume = baseVolume * fadeFactor
            }
        }
    }

    // Downloads play from a file (no sourceUrl) but keep the video's id, so they resume too: a long
    // video watched offline on a commute continues where it stopped, online or not.
    private fun resumable(item: MediaItemModel): Boolean =
        item.id.length == 11 && !item.isShort && !item.isLive &&
            item.contentType == MediaContentType.YOUTUBE_VIDEO

    /** Remembers where the current video is, so opening it again resumes there. */
    private fun saveCurrentPosition() {
        if (!::exoPlayer.isInitialized) return
        val item = _playbackState.value.currentItem ?: return
        if (!resumable(item) || exoPlayer.currentMediaItem == null) return
        val duration = exoPlayer.duration.takeIf { it > 0 } ?: item.durationMs
        com.nexusstream.app.data.WatchPositions.save(item.id, exoPlayer.currentPosition, duration)
    }

    /** [saveCurrentPosition] plus the whole queue, so playback can be resumed after the process dies. */
    private fun savePlace() {
        saveCurrentPosition()
        rememberForResumption()
    }

    /** Queue and track last written by [rememberForResumption], to skip identical writes while playing. */
    private var lastResumeKey = 0

    /**
     * [onlyIfChanged]: the periodic save while playing writes only when the queue or track changed
     * (the library preferences file it lives in is rewritten on every save), plus once a minute.
     */
    private fun rememberForResumption(onlyIfChanged: Boolean = false) {
        if (!::exoPlayer.isInitialized) return
        val state = _playbackState.value
        val item = state.currentItem ?: return
        if (item.isShort || item.isLive || item.sourceUrl.isEmpty()) return
        val key = 31 * state.queue.map { it.id }.hashCode() + state.queueIndex
        if (onlyIfChanged && key == lastResumeKey) return
        lastResumeKey = key
        runCatching {
            com.nexusstream.app.data.ModeMemory.save(
                com.nexusstream.app.data.ModeMemory.RESUME, state.queue, state.queueIndex,
                exoPlayer.currentPosition.coerceAtLeast(0L), currentMode == PlaybackMode.VIDEO
            )
        }.onFailure { Log.w(TAG, "Couldn't keep the queue for resumption: ${it.message}") }
    }

    /** Sends how long the current video was watched, so the account's history shows progress. */
    private fun reportWatchtimeOfCurrent() {
        val extras = currentExtras ?: return
        if (!::exoPlayer.isInitialized) return
        val seconds = exoPlayer.currentPosition.coerceAtLeast(0L) / 1000.0
        val cpn = currentCpn
        currentExtras = null
        serviceScope.launch(Dispatchers.IO) { InnerTube.reportWatchtime(extras, cpn, seconds) }
    }

    /**
     * Lyrics on the lock screen, as in YT Music: fetches the song's time-synced lyrics (shared with
     * Now playing through the lyrics cache) so the line being sung replaces the artist line of the
     * media notification and lock screen controls. Songs only; videos keep their channel name.
     */
    private fun loadLockScreenLyrics(item: MediaItemModel) {
        lyricsJob?.cancel()
        lyricLines = emptyList()
        setLyricLine(null)
        val song = musicSession || item.contentType == MediaContentType.MUSIC_TRACK
        if (!song || item.isShort || !AppSettings.lockScreenLyrics.value) return
        lyricsJob = serviceScope.launch {
            // Let the stream start first; lyrics are not needed for the first seconds.
            delay(1_500L)
            val lyrics = com.nexusstream.app.data.LyricsRepository
                .fetch(item.title, item.artistOrChannel, item.durationMs, item.id).getOrNull()
            if (_playbackState.value.currentItem?.id == item.id) lyricLines = lyrics?.lines.orEmpty()
        }
    }

    private fun setLyricLine(line: String?) {
        if (line == lyricLine) return
        lyricLine = line
        runCatching { lyricsListener?.invoke() }
        if (_playbackState.value.currentItem != null) updateForegroundNotification()
    }

    /** The line at [positionMs] (a gap between lines shows nothing). */
    private fun updateLyricLine(positionMs: Long) {
        if (!AppSettings.lockScreenLyrics.value) { setLyricLine(null); return }
        val line = lyricLines.lastOrNull { it.startTimeMs <= positionMs }
            ?.takeIf { it.endTimeMs <= 0L || positionMs < it.endTimeMs }
            ?.text?.takeIf { it.isNotBlank() }
        setLyricLine(line)
    }

    /** Video quality cap when the user hasn't picked one: the Wi-Fi or mobile-data setting. */
    private fun networkDefaultHeight(): Int? {
        val metered = runCatching {
            (getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).isActiveNetworkMetered
        }.getOrDefault(false)
        val height = if (metered) AppSettings.mobileVideoHeight.value else AppSettings.defaultVideoHeight.value
        return height.takeIf { it > 0 }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> if (::exoPlayer.isInitialized && !exoPlayer.playWhenReady) exoPlayer.play()
            ACTION_PAUSE -> if (::exoPlayer.isInitialized && exoPlayer.playWhenReady) exoPlayer.pause()
            ACTION_NEXT -> skipToNext()
            ACTION_PREV -> skipToPrevious()
            ACTION_STOP -> {
                if (::exoPlayer.isInitialized) exoPlayer.pause()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun initAdBlockPipeline() {
        adBlockPipeline = AdBlockMediaPipeline(this)
    }

    private fun initExoPlayer() {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                // Keep more buffered ahead so short network dips don't stall the video, and after a
                // stall gather a few seconds before resuming instead of stopping again at once.
                /* minBufferMs = */ 30_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 1_000,
                /* bufferForPlaybackAfterRebufferMs = */ 5_000
            )
            // Long buffers of high-quality video are the biggest memory use of the app: cap them.
            .setTargetBufferBytes(64 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        val renderersFactory = CaptionsRenderersFactory(this)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            // If a hardware decoder fails to start, try another one instead of giving up.
            .setEnableDecoderFallback(true)

        exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(adBlockPipeline.createMediaSourceFactory().setLoadErrorHandlingPolicy(loadPolicy))
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exoPlayer.addListener(this)
        exoPlayer.skipSilenceEnabled = AppSettings.skipSilence.value
        applyEqualizer()
        applyPlaybackModeTracks(PlaybackMode.AUDIO_ONLY)
    }

    private fun initMediaSession() {
        // A library session, so Android Auto and other media browsers can browse and search.
        autoLibrary = AutoLibrary(this, serviceScope)
        mediaSession = MediaLibraryService.MediaLibrarySession.Builder(this, autoLibrary.wrap(exoPlayer), autoLibrary)
            .setId("NexusStreamMediaSession")
            // Tapping the media notification (or the lock-screen controls) opens the app.
            .setSessionActivity(openAppIntent())
            .build()
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, com.nexusstream.app.MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibraryService.MediaLibrarySession? {
        return if (::mediaSession.isInitialized) mediaSession else null
    }

    private fun registerBecomingNoisyReceiver() {
        if (!isReceiverRegistered) {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            registerReceiver(becomingNoisyReceiver, filter)
            isReceiverRegistered = true
        }
    }

    private fun unregisterBecomingNoisyReceiver() {
        if (isReceiverRegistered) {
            try {
                unregisterReceiver(becomingNoisyReceiver)
            } catch (e: Exception) {
                Log.w(TAG, "Receiver unregister failed: ${e.message}")
            }
            isReceiverRegistered = false
        }
    }

    /**
     * Seamless video-to-audio-only toggle preserving position.
     */
    fun togglePlaybackMode(targetMode: PlaybackMode) {
        if (currentMode == targetMode) return
        // A song whose picture lives on a separate music video: load that one (or go back to the
        // song) from the same position, as the Song | Video switch of YT Music does.
        val current = _playbackState.value.currentItem
        if (current != null && current.videoId.isNotBlank() && current.sourceUrl.isNotEmpty()) {
            loadTrack(
                current, startInVideoMode = targetMode == PlaybackMode.VIDEO,
                isRetry = true, requestedPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            )
            return
        }
        currentMode = targetMode

        applyPlaybackModeTracks(targetMode)
        _playbackState.value = _playbackState.value.copy(playbackMode = targetMode)
    }

    private fun applyPlaybackModeTracks(mode: PlaybackMode) {
        if (!::exoPlayer.isInitialized) return
        val currentParameters = exoPlayer.trackSelectionParameters
        val newParameters: TrackSelectionParameters = when (mode) {
            PlaybackMode.AUDIO_ONLY -> {
                currentParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                    .build()
            }
            PlaybackMode.VIDEO -> {
                currentParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                    .build()
            }
        }
        exoPlayer.trackSelectionParameters = newParameters
    }

    /**
     * Starts playing a queue of items starting from a specific index.
     */
    fun playQueue(
        items: List<MediaItemModel>,
        startIndex: Int = 0, forceRefresh: Boolean = false,
        startInVideoMode: Boolean = false,
        /** Where to start the track (0 = the beginning, or where a video was left off). */
        resumeAtMs: Long = 0L,
        /** False loads the track paused (a restored "last track" waits for the play button). */
        autoPlay: Boolean = true
    ) {
        if (items.isEmpty()) return
        val validIndex = startIndex.coerceIn(0, items.lastIndex); val isRetry = forceRefresh || (_playbackState.value.hasError && _playbackState.value.currentItem?.id == items[validIndex].id)
        // Related-video autoplay belongs to the video watch page, never to music playback.
        if (!startInVideoMode) autoplayQueue = emptyList()
        // The music player can show a song as video too, so music tracks count whatever the mode.
        musicSession = !startInVideoMode || items[validIndex].contentType == MediaContentType.MUSIC_TRACK
        radioContinuation = null
        radioJob?.cancel()
        radioIds.clear()
        // A new queue starts in its own order (shuffle applies when switched on again).
        unshuffledQueue = null

        _playbackState.value = _playbackState.value.copy(
            shuffleEnabled = false,
            queue = items,
            queueIndex = validIndex,
            hasError = false,
            errorMessage = null
        )

        loadAutoPlay = autoPlay
        loadTrack(items[validIndex], startInVideoMode, isRetry = isRetry, requestedPositionMs = resumeAtMs)
    }

    /**
     * Plays a single media item (replaces queue with this item).
     */
    fun playMediaItem(item: MediaItemModel, startInVideoMode: Boolean = false) {
        playQueue(listOf(item), 0, startInVideoMode = startInVideoMode)
    }

    /** True when the device has a network that can reach the internet. */
    private fun isOnline(): Boolean = runCatching {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
        caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)

    /** Resumes playback that stopped for lack of a network as soon as one is back. */
    private fun watchNetwork() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                serviceScope.launch {
                    // Give the new network a moment to come up fully before asking YouTube again.
                    delay(1_500L)
                    if (!waitingForNetwork || !isOnline()) return@launch
                    waitingForNetwork = false
                    Log.i(TAG, "Network is back: resuming playback.")
                    retryPlayback()
                }
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }.onSuccess { networkCallback = callback }
    }

    /** Stops trying while offline and says so; [watchNetwork] picks it up again. */
    private fun waitForNetwork() {
        waitingForNetwork = true
        _playbackState.value = _playbackState.value.copy(
            isResolving = false,
            hasError = true,
            errorMessage = "You're offline. Playback continues when you're back online."
        )
    }

    /**
     * The Retry button after a failure: fetches fresh stream links and continues where the video
     * stopped, with the automatic retries available again.
     */
    fun retryPlayback() {
        val state = _playbackState.value
        val current = state.currentItem ?: state.queue.getOrNull(state.queueIndex) ?: return
        retryCount = 0
        lastErrorAtMs = 0L
        waitingForNetwork = false
        val resumeAt = if (current.isLive) 0L else _position.value.positionMs.coerceAtLeast(0L)
        loadTrack(current, startInVideoMode = currentMode == PlaybackMode.VIDEO, isRetry = true, requestedPositionMs = resumeAt)
    }

    private fun loadTrack(
        item: MediaItemModel,
        startInVideoMode: Boolean = false,
        isRetry: Boolean = false,
        requestedPositionMs: Long = 0L
    ) {
        // Read first, so a load that returns early can't leave a "paused" request for the next one.
        val autoPlay = loadAutoPlay
        loadAutoPlay = true
        if (!::exoPlayer.isInitialized) return
        if (!isRetry) saveCurrentPosition()
        // A video left part way resumes there, like YouTube; music and Shorts start over.
        val startPositionMs = if (requestedPositionMs == 0L && !isRetry && !musicSession && resumable(item)) {
            com.nexusstream.app.data.WatchPositions.resumeAt(item.id, item.durationMs)
        } else requestedPositionMs

        loadJob?.cancel()
        retryJob?.cancel()
        currentResolved = null
        if (!isRetry) {
            retryCount = 0
            linkRefreshes = 0
            waitingForNetwork = false
            usingMuxedFallback = false
            // Shorts are short: progressive streams start sooner and match what was precached.
            dashDisabled = item.isShort
            reportWatchtimeOfCurrent()
            loadLockScreenLyrics(item)
            if (clipLoop?.first != item.id) exitClip()
            currentLoudnessDb = null
            currentExtras = null
            loudnessJob?.cancel()
            if (item.sourceUrl.isNotEmpty()) {
                // YT Music plays stay out of YouTube watch history, like the official apps.
                val recordHistory = !musicSession && item.contentType != MediaContentType.MUSIC_TRACK &&
                    !LibraryRepository.historyPaused.value
                loudnessJob = serviceScope.launch {
                    // Not needed to start a short, and it competes with its stream for the connection.
                    if (item.isShort) delay(3_000L)
                    val extras = kotlinx.coroutines.withContext(Dispatchers.IO) { InnerTube.playerExtras(item.id) }
                    if (_playbackState.value.currentItem?.id != item.id) return@launch
                    _watchExtras.value = extras?.let { item.id to it }
                    currentLoudnessDb = extras?.loudnessDb
                    updateStableVolume(AppSettings.stableVolume.value)
                    if (extras != null && recordHistory && com.nexusstream.app.data.GoogleAccount.isSignedIn()) {
                        currentExtras = extras
                        currentCpn = InnerTube.newCpn()
                        val cpn = currentCpn
                        kotlinx.coroutines.withContext(Dispatchers.IO) { InnerTube.reportPlayback(extras, cpn) }
                    }
                }
            } else {
                updateStableVolume(AppSettings.stableVolume.value)
            }
        }
        dashActive = false
        sponsorJob?.cancel()
        sponsorSegments = emptyList()
        lastSkippedSegmentUuid = null
        val currentVideoId = item.id
        if (currentVideoId.isNotEmpty() && !item.isShort && AppSettings.sponsorBlockEnabled.value) {
            // On songs, intro/outro/self-promo skips would cut real music: only skip the non-music parts.
            val song = musicSession || item.contentType == MediaContentType.MUSIC_TRACK
            sponsorJob = serviceScope.launch {
                sponsorSegments = if (song) {
                    com.nexusstream.app.data.SponsorBlockApi.fetch(currentVideoId, com.nexusstream.app.data.SponsorBlockApi.MUSIC_CATEGORIES)
                } else {
                    com.nexusstream.app.data.SponsorBlockApi.fetch(currentVideoId)
                }.getOrDefault(emptyList())
            }
        }
        currentMode = if (startInVideoMode) PlaybackMode.VIDEO else PlaybackMode.AUDIO_ONLY
        applyPlaybackModeTracks(currentMode)
        // Each video opens at the speed it was last watched at (normal speed if none was chosen).
        if (!isRetry && resumable(item) && !musicSession) {
            val remembered = com.nexusstream.app.data.PlaybackSpeeds.speedFor(item.id)
            exoPlayer.setPlaybackSpeed(remembered)
            _playbackState.value = _playbackState.value.copy(playbackSpeed = remembered)
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.artistOrChannel)
            .setDisplayTitle(item.title)
            .build()

        val validDuration = if (item.durationMs > 0) item.durationMs else 0L

        _position.value = PlaybackPosition(startPositionMs, 0L)
        _playbackState.value = _playbackState.value.copy(
            currentItem = item,
            playbackMode = currentMode,
            durationMs = validDuration,
            currentPositionMs = startPositionMs,
            bufferedPositionMs = 0L,
            hasError = false,
            errorMessage = null,
            availableVideoHeights = emptyList(),
            availableAudioKbps = emptyList(),
            availableAudioTracks = emptyList(),
            selectedAudioTrackId = null,
            availableSubtitles = emptyList(),
            selectedSubtitleTag = null,
            selectedVideoHeight = null,
            selectedAudioKbps = null
        )
        updateForegroundNotification()
        _playbackState.value = _playbackState.value.copy(isResolving = false)
        if (!isRetry) extendRadioIfNeeded()

        if (item.sourceUrl.isEmpty()) {
            // Item already carries direct URLs.
            val streamUrl = if (currentMode == PlaybackMode.VIDEO) item.videoUrl else item.audioUrl
            val mediaItem = MediaItem.Builder()
                .setMediaId(item.id)
                .setUri(streamUrl)
                .setMediaMetadata(metadata)
                .build()
            exoPlayer.setMediaItem(mediaItem, startPositionMs)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = autoPlay
            return
        }

        // Live YouTube item: resolve fresh stream URLs first (they expire), then play.
        // Drop the previous video now, so it neither keeps playing nor shows its last frame while
        // the new one resolves.
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _playbackState.value = _playbackState.value.copy(isResolving = true)
        // Video mode of a song plays its paired music video (the song itself may have no picture).
        val streamSourceUrl = if (startInVideoMode && item.videoId.isNotBlank()) {
            "https://www.youtube.com/watch?v=${item.videoId}"
        } else item.sourceUrl
        loadJob = serviceScope.launch {
            var attempt = YouTubeRepository.resolveStream(streamSourceUrl, forceRefresh = isRetry)
            // A lookup that failed while the device was online gets one more try with fresh data
            // (YouTube answers the odd request with an error); offline, it waits for the network.
            if (attempt.isFailure && isOnline() && attempt.exceptionOrNull() !is IllegalStateException) {
                delay(1_500L)
                attempt = YouTubeRepository.resolveStream(streamSourceUrl, forceRefresh = true)
            }
            val resolved = attempt.getOrElse { error ->
                Log.e(TAG, "Stream resolution failed for ${item.id}: ${error.message}", error)
                if (!isOnline()) {
                    waitForNetwork()
                    return@launch
                }
                _playbackState.value = _playbackState.value.copy(
                    isResolving = false,
                    hasError = true,
                    errorMessage = com.nexusstream.app.ui.components.FriendlyError.orFallback(error, "Couldn't load this video. Tap Retry to try again.")
                )
                PlaybackHealth.recordFailure(item.id)
                return@launch
            }

            currentResolved = resolved
            applyResolved(item, resolved, metadata, startPositionMs, playWhenReady = autoPlay)
            _playbackState.value = _playbackState.value.copy(isResolving = false)
        }
    }

    /** Video height and audio kbps caps. Data saver caps video at 480p and audio at 96 kbps unless the user pinned a lower quality. */
    private fun qualityCaps(): Pair<Int?, Int?> {
        val saver = AppSettings.dataSaver.value
        val wanted = preferredVideoHeight ?: networkDefaultHeight()
        val heightCap = if (saver) minOf(wanted ?: 480, 480) else wanted
        val audioCap = if (saver && preferredAudioKbps == null) 96 else preferredAudioKbps
        return heightCap to audioCap
    }

    /**
     * Downloads the first seconds of a short that is coming up into the playback cache, so it
     * starts the moment it is swiped to. Shorts play the progressive streams (not DASH), so the
     * cached bytes are exactly the ones the player asks for.
     */
    fun precacheShort(watchUrl: String) {
        if (!::exoPlayer.isInitialized || watchUrl.isBlank()) return
        if (!precaching.add(watchUrl)) return
        precacheScope.launch {
            try {
                val resolved = YouTubeRepository.prefetchedStream(watchUrl) ?: return@launch
                val (heightCap, audioCap) = qualityCaps()
                val videoTarget = resolved.pickVideo(heightCap)?.url; val audioTarget = resolved.pickAudio(audioCap, preferredAudioTrackId)?.url; val targets = if (videoTarget != null && videoTarget == audioTarget) listOf(videoTarget to PRECACHE_VIDEO_BYTES) else listOfNotNull(videoTarget?.let { it to PRECACHE_VIDEO_BYTES }, audioTarget?.let { it to PRECACHE_AUDIO_BYTES })
                for ((url, bytes) in targets) {
                    val source = adBlockPipeline.createStreamingDataSourceFactory().createDataSource()
                        as? androidx.media3.datasource.cache.CacheDataSource ?: return@launch
                    val spec = androidx.media3.datasource.DataSpec.Builder().setUri(Uri.parse(url)).setPosition(0).setLength(bytes).build()
                    runCatching { androidx.media3.datasource.cache.CacheWriter(source, spec, null, null).cache() }
                        .onFailure { Log.d(TAG, "Precache skipped: ${it.message}") }
                }
            } finally {
                if (precaching.size > 20) precaching.clear()
            }
        }
    }

    /** Builds and starts the merged video + audio source for the preferred qualities. */
    private fun applyResolved(
        item: MediaItemModel,
        resolved: ResolvedStream,
        metadata: MediaMetadata,
        positionMs: Long,
        playWhenReady: Boolean
    ) {
        // Live stream: one HLS playlist, played from the live edge (no quality / caption choices).
        if (resolved.hlsUrl != null && (item.isLive || (resolved.audioOptions.isEmpty() && resolved.muxedUrl == null))) resolved.hlsUrl.let { hlsUrl ->
            val hlsSource = HlsMediaSource.Factory(adBlockPipeline.createDataSourceFactory()).setLoadErrorHandlingPolicy(loadPolicy)
                .createMediaSource(
                    MediaItem.Builder().setMediaId(item.id).setUri(hlsUrl).setMediaMetadata(metadata).build()
                )
            exoPlayer.setMediaSource(hlsSource)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = playWhenReady
            return
        }

        val (heightCap, audioCap) = qualityCaps()
        val audio = resolved.pickAudio(audioCap, preferredAudioTrackId)
        if (audio == null) { val fallbackMuxed = resolved.muxedUrl; if (fallbackMuxed != null) { val source = ProgressiveMediaSource.Factory(adBlockPipeline.createStreamingDataSourceFactory()).setLoadErrorHandlingPolicy(loadPolicy).createMediaSource(MediaItem.Builder().setMediaId(item.id).setUri(fallbackMuxed).setMediaMetadata(metadata).build()); exoPlayer.setMediaSource(source, positionMs); exoPlayer.prepare(); exoPlayer.playWhenReady = playWhenReady; return }; if (resolved.hlsUrl != null) { val hlsSource = HlsMediaSource.Factory(adBlockPipeline.createDataSourceFactory()).setLoadErrorHandlingPolicy(loadPolicy).createMediaSource(MediaItem.Builder().setMediaId(item.id).setUri(resolved.hlsUrl).setMediaMetadata(metadata).build()); exoPlayer.setMediaSource(hlsSource, positionMs); exoPlayer.prepare(); exoPlayer.playWhenReady = playWhenReady; return }
            // Nothing playable came back: say so instead of leaving an endless spinner.
            _playbackState.value = _playbackState.value.copy(
                isResolving = false,
                hasError = true,
                errorMessage = "No playable stream was found for this video. Tap Retry to try again."
            )
            PlaybackHealth.recordFailure(item.id)
            return
        }
        val video = resolved.pickVideo(heightCap)

        // Captions that already broke playback of this video are left off (see onPlayerError).
        val subtitleTag = if (captionsFailedFor == item.id) null
            else if (subtitleChosenByUser) preferredSubtitleTag else defaultSubtitleTag(resolved)
        val subtitle = subtitleTag?.let { tag -> resolved.subtitles.firstOrNull { it.languageTag == tag } }
        val subtitleSource = subtitle?.let { sub ->
            val url = preferredTranslation?.let { com.nexusstream.app.data.WatchExtras.translatedUrl(sub.url, it) } ?: sub.url
            val config = MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
                .setMimeType(sub.mimeType)
                .setLanguage(sub.languageTag)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            SingleSampleMediaSource.Factory(adBlockPipeline.createDataSourceFactory())
                .createMediaSource(config, C.TIME_UNSET)
        }

        // Adaptive playback: every video quality in one DASH manifest, switched with the network.
        val dashAudio = resolved.dashAudio.filter { it.audioTrackId == audio.trackId }.ifEmpty { resolved.dashAudio }
        val dashSource = if (!dashDisabled && !usingMuxedFallback && dashAudio.isNotEmpty()) {
            runCatching {
                val xml = DashManifest.build(resolved.dashVideo, dashAudio, resolved.durationSec)
                val manifest = DashManifestParser().parse(Uri.parse(item.sourceUrl), xml.byteInputStream())
                DashMediaSource.Factory(adBlockPipeline.createStreamingDataSourceFactory()).setLoadErrorHandlingPolicy(loadPolicy)
                    .createMediaSource(manifest, MediaItem.Builder().setMediaId(item.id).setMediaMetadata(metadata).build())
            }.onFailure { Log.w(TAG, "DASH manifest failed: ${it.message}") }.getOrNull()
        }  else null
        if (dashSource != null) {
            dashActive = true
            applyDashConstraints(resolved, heightCap, audioCap)
            val source: MediaSource = if (subtitleSource != null) MergingMediaSource(dashSource, subtitleSource) else dashSource
            exoPlayer.setMediaSource(source, positionMs)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = playWhenReady
            val heights = resolved.dashVideo.map { it.qualityHeight }.distinct().sortedDescending()
            _playbackState.value = _playbackState.value.copy(
                availableVideoHeights = heights,
                availableAudioKbps = resolved.kbpsFor(audio.trackId),
                availableAudioTracks = resolved.audioTracks,
                selectedAudioTrackId = audio.trackId,
                availableSubtitles = resolved.subtitles,
                selectedSubtitleTag = subtitle?.languageTag,
                subtitleTranslation = preferredTranslation.takeIf { subtitle != null },
                selectedVideoHeight = preferredVideoHeight,
                selectedAudioKbps = preferredAudioKbps ?: audio.kbps,
                videoQualityAuto = preferredVideoHeight == null,
                audioQualityAuto = preferredAudioKbps == null
            )
            return
        }
        dashActive = false
        clearDashConstraints()

        val factory = ProgressiveMediaSource.Factory(adBlockPipeline.createStreamingDataSourceFactory()).setLoadErrorHandlingPolicy(loadPolicy)
        val audioSource = factory.createMediaSource(
            MediaItem.Builder()
                .setMediaId(item.id)
                .setUri(audio.url)
                .setMediaMetadata(metadata)
                .build()
        )
        // Always merge video when available; the video renderer stays disabled (and
        // downloads nothing) in audio-only mode, so toggling modes is instant.
        val sources = listOfNotNull(
            video?.let { factory.createMediaSource(MediaItem.fromUri(it.url)) },
            audioSource,
            subtitleSource
        )
        val source: MediaSource = if (video == null || video.url == audio.url) (if (subtitleSource != null) MergingMediaSource(audioSource, subtitleSource) else audioSource) else (if (sources.size == 1) sources.first() else MergingMediaSource(*sources.toTypedArray()))

        exoPlayer.setMediaSource(source, positionMs)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = playWhenReady

        _playbackState.value = _playbackState.value.copy(
            availableVideoHeights = resolved.videoOptions.map { it.height },
            availableAudioKbps = resolved.kbpsFor(audio.trackId),
            availableAudioTracks = resolved.audioTracks,
            selectedAudioTrackId = audio.trackId,
            availableSubtitles = resolved.subtitles,
            selectedSubtitleTag = subtitle?.languageTag,
            subtitleTranslation = preferredTranslation.takeIf { subtitle != null },
            selectedVideoHeight = video?.height,
            selectedAudioKbps = audio.kbps,
            videoQualityAuto = preferredVideoHeight == null,
            audioQualityAuto = preferredAudioKbps == null
        )
    }

    /** The caption track to show when "captions by default" is on: the device language, manual first. */
    private fun defaultSubtitleTag(resolved: ResolvedStream): String? {
        if (!AppSettings.captionsByDefault.value) return null
        val language = java.util.Locale.getDefault().language
        val matching = resolved.subtitles.filter { it.languageTag.startsWith(language) }
        return (matching.firstOrNull { !it.autoGenerated } ?: matching.firstOrNull())?.languageTag
    }

    /**
     * DASH quality limits as track-selection constraints, so a change applies without reloading:
     * a pinned height allows only that quality; Auto adapts up to [heightCap] (none = no cap).
     * Heights are the shorter side, so vertical videos are capped by their width.
     */
    private fun applyDashConstraints(resolved: ResolvedStream, heightCap: Int?, audioKbpsCap: Int?) {
        val portrait = resolved.dashVideo.any { it.width in 1 until it.height }
        val pinned = preferredVideoHeight
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
            .clearVideoSizeConstraints()
            .setMinVideoSize(0, 0)
        val cap = pinned ?: heightCap
        if (cap != null) {
            if (portrait) builder.setMaxVideoSize(cap, Int.MAX_VALUE) else builder.setMaxVideoSize(Int.MAX_VALUE, cap)
        }
        if (pinned != null) {
            if (portrait) builder.setMinVideoSize(pinned, 0) else builder.setMinVideoSize(0, pinned)
        }
        builder.setMaxAudioBitrate(audioKbpsCap?.let { it * 1000 + 999 } ?: Int.MAX_VALUE)
        exoPlayer.trackSelectionParameters = builder.build()
    }

    private fun clearDashConstraints() {
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .clearVideoSizeConstraints()
            .setMinVideoSize(0, 0)
            .setMaxAudioBitrate(Int.MAX_VALUE)
            .build()
    }

    /** Shows the quality DASH is actually playing while on Auto. */
    override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
        if (!dashActive) return
        val playing = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }?.let { group ->
            (0 until group.length).firstOrNull { group.isTrackSelected(it) }?.let { group.getTrackFormat(it) }
        }
        if (playing != null && preferredVideoHeight == null) {
            val h = if (playing.width > 0 && playing.height > 0) minOf(playing.width, playing.height) else playing.height
            _playbackState.value = _playbackState.value.copy(selectedVideoHeight = h)
        }
    }

    override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
        if (videoSize.width > 0 && videoSize.height > 0) {
            com.nexusstream.app.PipController.videoAspect =
                videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
        }
        if (!dashActive || preferredVideoHeight != null || videoSize.height <= 0) return
        val h = if (videoSize.width > 0) minOf(videoSize.width, videoSize.height) else videoSize.height
        _playbackState.value = _playbackState.value.copy(selectedVideoHeight = h)
    }

    /** Pins the video quality (null = Auto, which adapts to the network). Keeps position and play state. */
    fun setVideoQuality(height: Int?) {
        preferredVideoHeight = height
        val resolved = currentResolved
        if (dashActive && resolved != null) {
            val saver = AppSettings.dataSaver.value
            val wanted = height ?: networkDefaultHeight()
            applyDashConstraints(resolved, if (saver) minOf(wanted ?: 480, 480) else wanted, if (saver && preferredAudioKbps == null) 96 else preferredAudioKbps)
            _playbackState.value = _playbackState.value.copy(videoQualityAuto = height == null, selectedVideoHeight = height ?: _playbackState.value.selectedVideoHeight)
            return
        }
        reapplyQuality()
    }

    /** Pins the audio quality (null = best available). Keeps position and play state. */
    fun setAudioQuality(kbps: Int?) {
        preferredAudioKbps = kbps
        val resolved = currentResolved
        if (dashActive && resolved != null) {
            val saver = AppSettings.dataSaver.value
            val wanted = preferredVideoHeight ?: networkDefaultHeight()
            applyDashConstraints(resolved, if (saver) minOf(wanted ?: 480, 480) else wanted, if (saver && kbps == null) 96 else kbps)
            _playbackState.value = _playbackState.value.copy(
                audioQualityAuto = kbps == null,
                selectedAudioKbps = kbps ?: resolved.kbpsFor(_playbackState.value.selectedAudioTrackId).firstOrNull()
            )
            return
        }
        reapplyQuality()
    }

    /** Shows captions in the given language, or turns them off (null). */
    fun setSubtitle(languageTag: String?, translateTo: String? = null) {
        subtitleChosenByUser = true
        preferredSubtitleTag = languageTag
        preferredTranslation = translateTo.takeIf { languageTag != null }
        reapplyQuality()
    }

    fun setPlaybackSpeed(speed: Float) {
        if (!::exoPlayer.isInitialized) return
        exoPlayer.setPlaybackSpeed(speed)
        _playbackState.value = _playbackState.value.copy(playbackSpeed = speed)
        // Remembered for this video, so it opens at this speed next time.
        _playbackState.value.currentItem?.takeIf(::resumable)?.let { com.nexusstream.app.data.PlaybackSpeeds.save(it.id, speed) }
    }

    /** Pauses playback after [minutes]; 0 cancels the timer. */
    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            _playbackState.value = _playbackState.value.copy(sleepTimerEndsAtMs = 0L, sleepAfterTrack = false)
            return
        }
        val endsAt = System.currentTimeMillis() + minutes * 60_000L
        _playbackState.value = _playbackState.value.copy(sleepTimerEndsAtMs = endsAt, sleepAfterTrack = false)
        sleepJob = serviceScope.launch {
            delay(minutes * 60_000L)
            if (::exoPlayer.isInitialized) exoPlayer.pause()
            _playbackState.value = _playbackState.value.copy(sleepTimerEndsAtMs = 0L)
        }
    }

    /** Sleep timer "end of video / song": the current one plays out, then playback stops. */
    fun setSleepAtEndOfTrack() {
        sleepJob?.cancel()
        _playbackState.value = _playbackState.value.copy(sleepTimerEndsAtMs = 0L, sleepAfterTrack = true)
    }

    fun setAutoplayNext(enabled: Boolean) {
        _playbackState.value = _playbackState.value.copy(autoplayNext = enabled)
    }

    /** Loop the current video / track. */
    fun setLoopOne(enabled: Boolean) {
        _playbackState.value = _playbackState.value.copy(
            repeatMode = if (enabled) StreamRepeatMode.ONE else StreamRepeatMode.OFF
        )
    }

    /** Replaces everything after the current item in the queue (used by "Start radio"). */
    fun setUpNext(items: List<MediaItemModel>, continuation: String? = null) {
        val state = _playbackState.value
        val current = state.currentItem ?: return
        val head = state.queue.take(state.queueIndex + 1).ifEmpty { listOf(current) }
        radioJob?.cancel()
        radioContinuation = continuation
        radioIds.clear()
        radioIds.addAll(items.map { it.id })
        _playbackState.value = state.copy(
            queue = head + items.filter { it.id != current.id },
            queueIndex = head.lastIndex
        )
    }

    /**
     * "Play next": puts [items] right after the playing item. With nothing playing they start
     * playing instead (as video when [asVideo]).
     */
    fun playNext(items: List<MediaItemModel>, asVideo: Boolean = false) {
        val state = _playbackState.value
        val current = state.currentItem
        if (current == null || state.queue.isEmpty()) {
            playQueue(items, 0, startInVideoMode = asVideo)
            return
        }
        val fresh = items.filter { it.id != current.id }
        if (fresh.isEmpty()) return
        val ids = fresh.map { it.id }.toSet()
        val head = state.queue.take(state.queueIndex + 1)
        val tail = state.queue.drop(state.queueIndex + 1).filter { it.id !in ids }
        radioIds.removeAll(ids)
        _playbackState.value = state.copy(queue = head + fresh + tail, queueIndex = head.lastIndex)
    }

    /**
     * "Add to queue": puts [items] after everything the user queued, ahead of radio tracks that
     * autoplay added. With nothing playing they start playing instead.
     */
    fun addToQueue(items: List<MediaItemModel>, asVideo: Boolean = false) {
        val state = _playbackState.value
        val current = state.currentItem
        if (current == null || state.queue.isEmpty()) {
            playQueue(items, 0, startInVideoMode = asVideo)
            return
        }
        val fresh = items.filter { it.id != current.id }
        if (fresh.isEmpty()) return
        val ids = fresh.map { it.id }.toSet()
        val head = state.queue.take(state.queueIndex + 1)
        val tail = state.queue.drop(state.queueIndex + 1).filter { it.id !in ids }
        val firstRadio = tail.indexOfFirst { it.id in radioIds }.let { if (it < 0) tail.size else it }
        radioIds.removeAll(ids)
        _playbackState.value = state.copy(
            queue = head + tail.take(firstRadio) + fresh + tail.drop(firstRadio),
            queueIndex = head.lastIndex
        )
    }

    /** "Start radio": replaces Up next with the YT Music radio for the current track. */
    fun startRadio() {
        val current = _playbackState.value.currentItem ?: return
        radioJob?.cancel()
        radioJob = serviceScope.launch {
            YouTubeRepository.startRadio(current).onSuccess { radio ->
                if (_playbackState.value.currentItem?.id == current.id) setUpNext(radio.tracks, radio.continuation)
            }
        }
    }

    /** Moves a queue entry (Up next drag and drop), keeping the playing track playing. */
    fun moveQueueItem(from: Int, to: Int) {
        val state = _playbackState.value
        if (from !in state.queue.indices || to !in state.queue.indices || from == to) return
        val queue = state.queue.toMutableList()
        queue.add(to, queue.removeAt(from))
        val playing = state.queueIndex
        val newIndex = when {
            from == playing -> to
            from < playing && to >= playing -> playing - 1
            from > playing && to <= playing -> playing + 1
            else -> playing
        }
        _playbackState.value = state.copy(queue = queue, queueIndex = newIndex)
    }

    /** Removes a queue entry (Up next swipe). The playing track cannot be removed. */
    fun removeQueueItem(index: Int) {
        val state = _playbackState.value
        if (index !in state.queue.indices || index == state.queueIndex) return
        val queue = state.queue.toMutableList().apply { removeAt(index) }
        _playbackState.value = state.copy(
            queue = queue,
            queueIndex = if (index < state.queueIndex) state.queueIndex - 1 else state.queueIndex
        )
    }

    /**
     * Endless music radio: when autoplay is on and Up next is almost empty, appends the next page of
     * the YT Music radio (or a new radio seeded by the last track).
     */
    private fun extendRadioIfNeeded() {
        val state = _playbackState.value
        if (!musicSession || !state.autoplayNext || state.repeatMode != StreamRepeatMode.OFF) return
        if (state.queue.size - state.queueIndex - 1 > RADIO_LOW_WATER) return
        if (radioJob?.isActive == true) return
        launchRadioPage()
    }

    /** Appends the next page of the music radio (or a new radio seeded by the last track). */
    private fun launchRadioPage(): Job? {
        val seed = _playbackState.value.queue.lastOrNull() ?: return null
        val continuation = radioContinuation
        return serviceScope.launch {
            val radio = if (continuation != null) YouTubeRepository.moreRadio(continuation)
            else YouTubeRepository.startRadio(seed)
            radio.onSuccess { page ->
                val now = _playbackState.value
                if (!musicSession) return@onSuccess
                val fresh = page.tracks.filter { t -> now.queue.none { it.id == t.id } }
                radioContinuation = page.continuation
                radioIds.addAll(fresh.map { it.id })
                if (fresh.isNotEmpty()) _playbackState.value = now.copy(queue = now.queue + fresh)
            }
        }.also { radioJob = it }
    }

    /**
     * Next was pressed on the last song of a music queue: wait for (or fetch) the next radio page and
     * move on, or say plainly that the queue has ended instead of doing nothing.
     */
    private fun skipPastEndOfMusicQueue() {
        if (endOfQueueJob?.isActive == true) return
        val lastId = _playbackState.value.currentItem?.id
        endOfQueueJob = serviceScope.launch {
            val pending = radioJob?.takeIf { it.isActive } ?: launchRadioPage()
            pending?.join()
            val now = _playbackState.value
            if (now.currentItem?.id != lastId) return@launch
            val next = now.queueIndex + 1
            if (next in now.queue.indices) {
                _playbackState.value = now.copy(queueIndex = next)
                loadTrack(now.queue[next], currentMode == PlaybackMode.VIDEO)
            } else {
                runCatching {
                    android.widget.Toast.makeText(this@MediaPlaybackService, "End of queue", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** Related videos to play when the queue runs out (ignored when autoplay is off). */
    fun setAutoplayQueue(related: List<MediaItemModel>) {
        autoplayQueue = related
    }

    /** Stops playback, clears the queue and removes the notification (the "close video" action). */
    fun closePlayback() {
        saveCurrentPosition()
        // Closed on purpose: a headset button later must not bring it back.
        runCatching { com.nexusstream.app.data.ModeMemory.clear(com.nexusstream.app.data.ModeMemory.RESUME) }
        reportWatchtimeOfCurrent()
        loadJob?.cancel()
        retryJob?.cancel()
        sleepJob?.cancel()
        lyricsJob?.cancel()
        lyricLines = emptyList()
        setLyricLine(null)
        exitClip()
        currentResolved = null
        unshuffledQueue = null
        autoplayQueue = emptyList()
        radioJob?.cancel()
        musicSession = false
        radioContinuation = null
        radioIds.clear()
        releaseTail()
        if (::exoPlayer.isInitialized) {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            exoPlayer.setPlaybackSpeed(1f)
        }
        _playbackState.value = PlaybackState(autoplayNext = AppSettings.autoplay.value)
        _position.value = PlaybackPosition()
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    /** Switches the audio language track (null = original). Keeps position and play state. */
    fun setAudioTrack(trackId: String?) {
        preferredAudioTrackId = trackId
        // Bitrates differ per track, so drop a pinned bitrate that the new track may not offer.
        preferredAudioKbps = null
        reapplyQuality()
    }

    private fun reapplyQuality() {
        val item = _playbackState.value.currentItem ?: return
        val resolved = currentResolved ?: return
        if (!::exoPlayer.isInitialized) return
        val metadata = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.artistOrChannel)
            .setDisplayTitle(item.title)
            .build()
        applyResolved(item, resolved, metadata, exoPlayer.currentPosition, exoPlayer.playWhenReady)
    }

    fun skipToNext() {
        val currentState = _playbackState.value
        val queue = currentState.queue
        if (queue.isEmpty()) return

        val nextIndex = run {
            if (currentState.queueIndex + 1 < queue.size) {
                currentState.queueIndex + 1
            } else if (currentState.repeatMode == StreamRepeatMode.ALL) {
                0
            } else if (musicSession) {
                skipPastEndOfMusicQueue()
                return
            } else {
                // Queue exhausted: continue with a related video if autoplay is on.
                val upNext = autoplayQueue.firstOrNull { rel -> queue.none { it.id == rel.id } }
                if (currentState.autoplayNext && upNext != null) {
                    playQueue(listOf(upNext), 0, startInVideoMode = currentMode == PlaybackMode.VIDEO)
                }
                return
            }
        }

        _playbackState.value = currentState.copy(queueIndex = nextIndex)
        loadTrack(queue[nextIndex], currentMode == PlaybackMode.VIDEO)
    }

    fun skipToPrevious() {
        val currentState = _playbackState.value
        val queue = currentState.queue
        if (queue.isEmpty()) return

        if (::exoPlayer.isInitialized && exoPlayer.currentPosition > 3000) {
            seekTo(0)
            return
        }

        val prevIndex = if (currentState.queueIndex - 1 >= 0) {
            currentState.queueIndex - 1
        } else if (currentState.repeatMode == StreamRepeatMode.ALL) {
            queue.lastIndex
        } else {
            0
        }

        _playbackState.value = currentState.copy(queueIndex = prevIndex)
        loadTrack(queue[prevIndex], currentMode == PlaybackMode.VIDEO)
    }

    /**
     * Shuffle, as in YT Music: turning it on shuffles everything after the playing track once (so
     * no song repeats before the queue is through, and Up next shows the real order); turning it
     * off puts the original order back, still on the same track.
     */
    fun toggleShuffle() {
        val state = _playbackState.value
        val enable = !state.shuffleEnabled
        val current = state.queue.getOrNull(state.queueIndex)
        if (enable) {
            unshuffledQueue = state.queue
            val head = state.queue.take(state.queueIndex + 1)
            val tail = state.queue.drop(state.queueIndex + 1).shuffled()
            _playbackState.value = state.copy(shuffleEnabled = true, queue = head + tail)
        } else {
            val original = unshuffledQueue
            unshuffledQueue = null
            // Tracks added while shuffled (radio, Play next) stay, after the original ones.
            val restored = if (original != null) {
                val ids = state.queue.map { it.id }.toSet()
                val kept = original.filter { it.id in ids }
                kept + state.queue.filter { q -> kept.none { it.id == q.id } }
            } else state.queue
            val index = current?.let { c -> restored.indexOfFirst { it.id == c.id } }?.takeIf { it >= 0 } ?: state.queueIndex
            _playbackState.value = state.copy(shuffleEnabled = false, queue = restored, queueIndex = index)
        }
    }

    fun toggleRepeatMode() {
        val current = _playbackState.value.repeatMode
        val next = when (current) {
            StreamRepeatMode.OFF -> StreamRepeatMode.ALL
            StreamRepeatMode.ALL -> StreamRepeatMode.ONE
            StreamRepeatMode.ONE -> StreamRepeatMode.OFF
        }
        _playbackState.value = _playbackState.value.copy(repeatMode = next)
    }

    fun togglePlayPause() {
        if (!::exoPlayer.isInitialized) return
        // playWhenReady, not isPlaying: while buffering isPlaying is false but a tap must still pause.
        if (exoPlayer.playWhenReady && exoPlayer.playbackState != Player.STATE_ENDED) {
            exoPlayer.pause()
        } else {
            // At the end of a video, play starts it again (it used to do nothing).
            if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekTo(0)
            exoPlayer.play()
        }
    }

    fun seekTo(positionMs: Long) {
        if (!::exoPlayer.isInitialized) return
        exoPlayer.seekTo(positionMs)
        publishPosition(positionMs, _position.value.bufferedMs)
    }

    fun getPlayer(): ExoPlayer = exoPlayer

    override fun onEvents(player: Player, events: Player.Events) {
        com.nexusstream.app.data.WatchTime.playing(player.isPlaying)
        // Buffering while play is pressed counts as playing, so the UI shows a spinner and the
        // pause button instead of looking paused (ExoPlayer's own isPlaying is false then).
        val playing = player.playWhenReady &&
            player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
            (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING)
        if (playing != _playbackState.value.isPlaying) {
            if (!playing && player.playbackState != Player.STATE_ENDED) savePlace()
            _playbackState.value = _playbackState.value.copy(isPlaying = playing)
            updateForegroundNotification()
        }
    }

    /**
     * Any seek (double tap, chapters, the notification, headphones, Android Auto) moves the
     * position at once, also while paused, when the position loop does not run.
     */
    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int
    ) {
        if (!::exoPlayer.isInitialized) return
        publishPosition(exoPlayer.currentPosition.coerceAtLeast(0L), exoPlayer.bufferedPosition.coerceAtLeast(0L))
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (!::exoPlayer.isInitialized) return
        // Safety net: a video that should be showing must not stay audio-only because the video
        // track type was left disabled by an earlier item.
        if (currentMode == PlaybackMode.VIDEO && C.TRACK_TYPE_VIDEO in exoPlayer.trackSelectionParameters.disabledTrackTypes) {
            applyPlaybackModeTracks(PlaybackMode.VIDEO)
        }

        val isBuffering = playbackState == Player.STATE_BUFFERING
        val playerDuration = exoPlayer.duration
        val duration = if (playerDuration > 0 && playerDuration != C.TIME_UNSET) {
            playerDuration
        } else {
            (_playbackState.value.currentItem?.durationMs ?: 0L)
        }

        _playbackState.value = _playbackState.value.copy(
            isBuffering = isBuffering,
            durationMs = duration
        )

        if (playbackState == Player.STATE_READY) {
            updateStableVolume(AppSettings.stableVolume.value)
            PlaybackHealth.recordSuccess()
        }

        // Handle track completion
        if (playbackState == Player.STATE_ENDED && _playbackState.value.sleepAfterTrack) {
            _playbackState.value = _playbackState.value.copy(sleepAfterTrack = false)
            exoPlayer.pause()
            return
        }
        if (playbackState == Player.STATE_ENDED) {
            when (_playbackState.value.repeatMode) {
                StreamRepeatMode.ONE -> {
                    seekTo(0)
                    exoPlayer.play()
                }
                else -> skipToNext()
            }
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        Log.e(TAG, "ExoPlayer error occurred: ${error.message}", error)
        // Errors far apart (a link that expired during a long pause, a network drop an hour in)
        // each get the full set of retries, instead of sharing three for the whole video.
        val now = System.currentTimeMillis()
        if (now - lastErrorAtMs > 2 * 60_000L) retryCount = 0
        lastErrorAtMs = now
        
        val cause = error.cause
        val current0 = _playbackState.value.currentItem

        // Offline: retrying now only burns the retries and then skips through the queue. Wait for
        // the network instead (watchNetwork resumes from here).
        if (!isOnline() && cause !is AdBlockedException) {
            Log.i(TAG, "Playback error while offline (${error.errorCodeName}): waiting for the network.")
            waitForNetwork()
            return
        }

        // The stream link expired (403/410): fresh links fix it, it is not a failure of the stream.
        if (PatientLoadPolicy.isExpiredLink(error) && linkRefreshes < 2 && current0 != null && current0.sourceUrl.isNotEmpty() && ::exoPlayer.isInitialized) {
            linkRefreshes++
            Log.i(TAG, "Stream link expired: fetching fresh links ($linkRefreshes).")
            loadTrack(current0, startInVideoMode = currentMode == PlaybackMode.VIDEO, isRetry = true, requestedPositionMs = exoPlayer.currentPosition)
            return
        }

        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && ::exoPlayer.isInitialized) {
            // A live stream fell behind its window: jump back to the live edge.
            exoPlayer.seekToDefaultPosition()
            exoPlayer.prepare()
            return
        }

        if (cause is AdBlockedException) {
            Log.i(TAG, "Ad request intercepted cleanly. Resuming main playback stream.")
            // Resume or prepare next segment seamlessly
            if (::exoPlayer.isInitialized) {
                exoPlayer.prepare()
                exoPlayer.play()
            }
            return
        }

        // A runtime failure while captions are on: play on without them rather than failing the
        // whole video (captions are the one optional part every stream fallback carries along).
        val captionItem = _playbackState.value.currentItem
        val captionResolved = currentResolved
        if (error.errorCode == PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK && captionItem != null &&
            _playbackState.value.selectedSubtitleTag != null && captionsFailedFor != captionItem.id && captionResolved != null
        ) {
            Log.w(TAG, "Playback failed with captions on (${cause?.message}); continuing without captions.")
            captionsFailedFor = captionItem.id
            val metadata = MediaMetadata.Builder().setTitle(captionItem.title).setArtist(captionItem.artistOrChannel)
                .setDisplayTitle(captionItem.title).build()
            applyResolved(captionItem, captionResolved, metadata, exoPlayer.currentPosition, playWhenReady = true)
            return
        }

        // The DASH manifest will not play on this device / video: retry with the merged streams.
        if (dashActive && !dashDisabled) {
            Log.w(TAG, "DASH playback failed (${error.errorCodeName}); using the merged streams.")
            dashDisabled = true
            dashActive = false
            val current = _playbackState.value.currentItem
            val resolved = currentResolved
            if (current != null && resolved != null) {
                val metadata = MediaMetadata.Builder().setTitle(current.title).setArtist(current.artistOrChannel)
                    .setDisplayTitle(current.title).build()
                applyResolved(current, resolved, metadata, exoPlayer.currentPosition, playWhenReady = true)
                return
            }
        }

        // The merged video + audio streams will not play: fall back to one combined file (usually 360p).
        val item = _playbackState.value.currentItem
        val muxed = currentResolved?.muxedUrl
        if (retryCount >= 1 && muxed != null && item != null && !usingMuxedFallback && ::exoPlayer.isInitialized) {
            Log.w(TAG, "Merged streams failed; switching to the combined stream.")
            usingMuxedFallback = true
            val metadata = MediaMetadata.Builder()
                .setTitle(item.title)
                .setArtist(item.artistOrChannel)
                .setDisplayTitle(item.title)
                .build()
            exoPlayer.setMediaItem(
                MediaItem.Builder().setMediaId(item.id).setUri(muxed).setMediaMetadata(metadata).build(),
                exoPlayer.currentPosition
            )
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
            _playbackState.value = _playbackState.value.copy(
                availableVideoHeights = emptyList(),
                availableAudioKbps = emptyList(),
                availableAudioTracks = emptyList(),
                selectedVideoHeight = null,
                hasError = false,
                errorMessage = null
            )
            return
        }

        // Handle transient stream loading or network errors
        if (retryCount < MAX_RETRY_ATTEMPTS) {
            retryCount++
            Log.i(TAG, "Retrying playback attempt $retryCount of $MAX_RETRY_ATTEMPTS...")
            val current = _playbackState.value.currentItem
            retryJob?.cancel()
            retryJob = serviceScope.launch {
                delay(1000L * retryCount)
                if (!::exoPlayer.isInitialized) return@launch
                // The user moved on (or closed the player) while we waited: leave it alone.
                if (_playbackState.value.currentItem?.id != current?.id) return@launch
                if (current != null && current.sourceUrl.isNotEmpty()) {
                    // Stream URLs expire; fetch fresh ones and resume where we were.
                    loadTrack(
                        current,
                        startInVideoMode = currentMode == PlaybackMode.VIDEO,
                        isRetry = true,
                        requestedPositionMs = exoPlayer.currentPosition
                    )
                } else {
                    exoPlayer.prepare()
                    exoPlayer.play()
                }
            }
        } else {
            // Give up: say what went wrong, and only move on if there is a next item in the queue.
            val detail = listOfNotNull(error.errorCodeName, cause?.message?.take(120)).joinToString(": ")
            Log.w(TAG, "Max retry attempts reached: $detail")
            val state = _playbackState.value
            _playbackState.value = state.copy(
                hasError = true,
                errorMessage = com.nexusstream.app.ui.components.FriendlyError.playback(cause, error.errorCodeName)
            )
            if (isOnline()) state.currentItem?.id?.let { PlaybackHealth.recordFailure(it) }
            if (state.queueIndex + 1 < state.queue.size) skipToNext()
        }
    }

    private fun startPositionTrackingLoop() {
        serviceScope.launch {
            var ticks = 0
            while (true) {
                try {
                    if (::exoPlayer.isInitialized && exoPlayer.isPlaying) {
                        // Every 10 s, so the place is kept even if the app is killed mid-video.
                        if (++ticks % 25 == 0) {
                            saveCurrentPosition()
                            rememberForResumption(onlyIfChanged = ticks % 150 != 0)
                        }
                        val currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val bufferedPos = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                        if (AppSettings.sponsorBlockEnabled.value && sponsorSegments.isNotEmpty()) {
                            val seg = sponsorSegments.firstOrNull { currentPos >= it.startMs && currentPos < it.endMs - 350 }
                            if (seg != null && seg.uuid != lastSkippedSegmentUuid) {
                                lastSkippedSegmentUuid = seg.uuid
                                Log.i(TAG, "SponsorBlock auto-skipping ${seg.category} (${seg.startMs}ms -> ${seg.endMs}ms)")
                                exoPlayer.seekTo(seg.endMs)
                            }
                        }
                        if (lyricLines.isNotEmpty() || lyricLine != null) updateLyricLine(currentPos)
                        clipLoop?.let { (id, start, end) ->
                            if (_playbackState.value.currentItem?.id == id && (currentPos >= end || currentPos < start - 1_500L)) {
                                exoPlayer.seekTo(start)
                            }
                        }
                        val playerDur = exoPlayer.duration
                        val dur = if (playerDur > 0 && playerDur != C.TIME_UNSET) {
                            playerDur
                        } else {
                            (_playbackState.value.currentItem?.durationMs ?: 0L)
                        }

                        // The tick only moves the live position; the playback state changes (and
                        // its collectors recompose) only when the duration becomes known.
                        _position.value = PlaybackPosition(currentPos, bufferedPos)
                        if (dur != _playbackState.value.durationMs) {
                            _playbackState.value = _playbackState.value.copy(durationMs = dur)
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Position tracking loop error: ${e.message}")
                }
                // Seek bars and lyrics glide between these updates on their own, so a slower tick
                // only means the screens around them recompose less often.
                delay(400)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "yt-mini Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Continuous playback and media notification controls"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun startForegroundWithInitialNotification() {
        val initialNotification = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle("yt-mini")
            .setContentText("Unified Audio & Video Pipeline Active")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        safeStartForeground(initialNotification)
    }

    /**
     * startForeground(), which Android 12+ refuses when the service was started from the
     * background (the system's media-resume controls bind to it after a reboot, for instance).
     * Refused, it must not take the service down: the notification is posted as an ordinary one
     * and becomes the foreground one on the next play from the app.
     */
    private fun safeStartForeground(notification: android.app.Notification): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        true
    } catch (e: Exception) {
        Log.w(TAG, "Foreground start refused: ${e.message}")
        false
    }

    private fun updateForegroundNotification() {
        val item = _playbackState.value.currentItem ?: return
        if (!::exoPlayer.isInitialized || !::mediaSession.isInitialized) return

        val isPlaying = _playbackState.value.isPlaying

        val prevIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MediaPlaybackService::class.java).apply { action = ACTION_PREV },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val playPauseIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, MediaPlaybackService::class.java).apply {
                action = if (isPlaying) ACTION_PAUSE else ACTION_PLAY
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nextIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, MediaPlaybackService::class.java).apply { action = ACTION_NEXT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val playPauseIcon = if (isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }

        val notification = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle(item.title)
            .setContentText(lyricLine ?: item.artistOrChannel)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(isPlaying)
            .setContentIntent(openAppIntent())
            .addAction(android.R.drawable.ic_media_previous, "Previous", prevIntent)
            .addAction(playPauseIcon, if (isPlaying) "Pause" else "Play", playPauseIntent)
            .addAction(android.R.drawable.ic_media_next, "Next", nextIntent)
            .setStyle(
                androidx.media3.session.MediaStyleNotificationHelper.MediaStyle(mediaSession)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        updateWidget(item, isPlaying)

        if (!safeStartForeground(notification)) {
            runCatching { androidx.core.app.NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification) }
        }
    }

    private var widgetArtKey: String? = null
    private var widgetArt: android.graphics.Bitmap? = null

    /** Keeps the home-screen widget in step with the notification; loads a small artwork once per item. */
    private fun updateWidget(item: MediaItemModel, isPlaying: Boolean) {
        com.nexusstream.app.widget.NowPlayingWidget.update(this, item.title, item.artistOrChannel, isPlaying, widgetArt.takeIf { widgetArtKey == item.id })
        if (widgetArtKey == item.id || item.artworkUrl.isBlank()) return
        widgetArtKey = item.id
        widgetArt = null
        serviceScope.launch {
            val request = coil.request.ImageRequest.Builder(this@MediaPlaybackService)
                .data(item.artworkUrl).size(192).allowHardware(false).build()
            val bitmap = (coil.Coil.imageLoader(this@MediaPlaybackService).execute(request).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
            if (widgetArtKey != item.id || bitmap == null) return@launch
            widgetArt = bitmap
            com.nexusstream.app.widget.NowPlayingWidget.update(this@MediaPlaybackService, item.title, item.artistOrChannel, _playbackState.value.isPlaying, bitmap)
        }
    }

    /**
     * The app was swiped away from recents. Playing music / videos keep going in the background
     * (as with Premium); a paused or empty player has no reason to stay, so the service and its
     * notification go away instead of lingering until Android kills them.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val playing = ::exoPlayer.isInitialized && exoPlayer.playWhenReady && exoPlayer.mediaItemCount > 0
        if (!playing) {
            savePlace()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        runCatching { savePlace() }
        unregisterBecomingNoisyReceiver()
        networkCallback?.let { cb ->
            runCatching { (getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        serviceScope.cancel()
        precacheScope.cancel()
        releaseTail()
        runCatching { equalizer?.release() }
        equalizer = null
        try {
            loudnessEnhancer?.release()
            loudnessEnhancer = null
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing LoudnessEnhancer: ${e.message}")
        }
        try {
            if (::exoPlayer.isInitialized) {
                exoPlayer.removeListener(this)
                exoPlayer.release()
            }
            if (::mediaSession.isInitialized) {
                mediaSession.release()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error cleaning up playback service resources: ${e.message}")
        }
        super.onDestroy()
    }
}

/**
 * The renderers, with caption decoding switched on for side-loaded caption files.
 *
 * Captions are added as a separate source (a WebVTT / TTML file next to the streams). Since
 * Media3 1.4 the caption renderer refuses such raw caption samples unless "legacy decoding" is
 * enabled, and it refuses by throwing, which stopped the whole video with FAILED_RUNTIME_CHECK
 * whenever captions were on (only some videos: those that start with captions).
 */
@OptIn(UnstableApi::class)
internal class CaptionsRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildTextRenderers(
        context: Context,
        output: androidx.media3.exoplayer.text.TextOutput,
        outputLooper: android.os.Looper,
        extensionRendererMode: Int,
        out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
    ) {
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
        out.filterIsInstance<androidx.media3.exoplayer.text.TextRenderer>().forEach { it.experimentalSetLegacyDecodingEnabled(true) }
    }

    /** Only the caption renderers, for tests. */
    internal fun captionRenderers(context: Context, looper: android.os.Looper): List<androidx.media3.exoplayer.Renderer> =
        java.util.ArrayList<androidx.media3.exoplayer.Renderer>().also { buildTextRenderers(context, { _ -> }, looper, EXTENSION_RENDERER_MODE_OFF, it) }
}
