package com.nexusstream.app

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.nexusstream.app.data.AppSettings
import com.nexusstream.app.data.CrashReporter
import com.nexusstream.app.notifications.NotificationHelper
import com.nexusstream.app.ui.NexusApp
import com.nexusstream.app.ui.theme.ThemeState
import com.nexusstream.app.ui.theme.paletteFor

class MainActivity : FragmentActivity() {
    companion object {
        private var imageLoaderInstalled = false
        private var safeModeNoticeShown = false
        /** App shortcuts and widgets: open a page ("search", "subscriptions", "shorts", "music"). */
        const val ACTION_SHORTCUT = "com.nexusstream.app.SHORTCUT"
        const val EXTRA_DESTINATION = "destination"
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Permission result handled silently
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (BuildConfig.DEBUG) enableStrictModeLogging()
        super.onCreate(savedInstanceState)
        
        checkAndRequestPermissions()

        // Liquid glass edge-to-edge transparent system bars
        enableEdgeToEdge()
        // Compose's scrolling-screenshot support ("Capture more") can crash when the list
        // changes mid-capture (LayoutNode detached); keep the system from searching our views.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            window.decorView.scrollCaptureHint = android.view.View.SCROLL_CAPTURE_HINT_EXCLUDE_DESCENDANTS
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // Settings and the theme must be ready before the first frame (no dark flash in light mode).
        AppSettings.init(this)
        CrashReporter.install(this)
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        ThemeState.palette = paletteFor(AppSettings.themeMode.value, systemDark)
        ThemeState.clearGlass = AppSettings.clearGlass.value

        installImageLoader()
        // Before the first frame: Home reads its saved snapshot while composing.
        com.nexusstream.app.data.DiskCache.init(this)
        com.nexusstream.app.data.ChannelAvatars.restore()

        PipController.enter = { enterPictureInPictureIfSupported() }
        // Android 12+: the system itself moves the playing video into PiP on the home gesture,
        // which is more reliable (and smoother) than reacting to onUserLeaveHint.
        PipController.onEligibilityChanged = { eligible -> runOnUiThread { updatePipParams(eligible) } }
        // Only a fresh launch: a recreated activity, or one reopened from recents, must not replay an old link.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            handleLaunchIntent(intent)
        }

        setContent {
            // Links in descriptions and comments open through this. Compose's own handler throws when
            // no app can open a link (a malformed URL, no browser installed), which crashed the app
            // on a single tap; this one shows a message instead.
            val activity = this
            val safeUriHandler = androidx.compose.runtime.remember {
                object : androidx.compose.ui.platform.UriHandler {
                    override fun openUri(uri: String) {
                        val link = android.net.Uri.parse(uri.trim())
                        // Descriptions and comments are written by strangers: web links and mail only.
                        val allowed = link.scheme?.lowercase() in setOf("http", "https", "mailto")
                        val opened = allowed && runCatching { startActivity(Intent(Intent.ACTION_VIEW, link)) }.isSuccess
                        if (!opened) android.widget.Toast.makeText(activity, "No app can open this link", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalUriHandler provides safeUriHandler) {
                NexusApp()
                // After a crash loop: say what happened and offer the newest release.
                var showSafeMode by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(CrashReporter.safeMode && !safeModeNoticeShown) }
                if (showSafeMode) {
                    com.nexusstream.app.ui.components.SafeModeDialog(onDismiss = {
                        safeModeNoticeShown = true
                        showSafeMode = false
                    })
                }
            }
        }
        com.nexusstream.app.ui.theme.Haptics.attach(window.decorView)
    }

    /**
     * Thumbnails and artwork: a larger memory cache so scrolling back never reloads, a 512 MB disk
     * cache that is used even when YouTube's image servers send short cache headers, and a quick
     * crossfade so pictures arrive softly instead of popping in.
     */
    private fun installImageLoader() {
        if (imageLoaderInstalled) return
        imageLoaderInstalled = true
        val app = applicationContext
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(app)
                .memoryCache { coil.memory.MemoryCache.Builder(app).maxSizePercent(0.20).build() }
                .diskCache {
                    coil.disk.DiskCache.Builder()
                        .directory(app.cacheDir.resolve("image_cache"))
                        .maxSizeBytes(512L * 1024 * 1024)
                        .build()
                }
                .respectCacheHeaders(false)
                .crossfade(180)
                .build()
        )
    }

    /** The system is short of memory: give back the picture cache (pictures are reloaded from disk when needed). */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            runCatching { coil.Coil.imageLoader(this).memoryCache?.clear() }
        }
    }

    /**
     * Debug builds only: network or disk work on the main thread, and leaked closeables, are
     * written to logcat (tag StrictMode) so jank sources show up during development. Logs only,
     * never crashes; release builds are unaffected.
     */
    private fun enableStrictModeLogging() {
        android.os.StrictMode.setThreadPolicy(
            android.os.StrictMode.ThreadPolicy.Builder()
                .detectNetwork()
                .detectDiskReads()
                .detectDiskWrites()
                .detectCustomSlowCalls()
                .penaltyLog()
                .build()
        )
        android.os.StrictMode.setVmPolicy(
            android.os.StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build()
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    /** Opens a video from a notification tap, an opened YouTube link, or shared text. */
    private fun handleLaunchIntent(intent: Intent?) {
        intent ?: return
        // Intents come from other apps: a malformed extra (BadParcelableException) must not crash
        // the app on launch.
        runCatching { readLaunchIntent(intent) }
            .onFailure { android.util.Log.w("MainActivity", "Unreadable launch intent: ${it.message}") }
    }

    private fun readLaunchIntent(intent: Intent) {
        intent.getStringExtra(EXTRA_DESTINATION)?.let {
            LaunchRequests.requestDestination(it)
            return
        }
        val notifiedId = intent.getStringExtra(NotificationHelper.EXTRA_VIDEO_ID)
        if (notifiedId != null) {
            // Any app can send this intent, and the id ends up in requests and file names.
            if (!DeepLinks.isVideoId(notifiedId)) return
            LaunchRequests.requestVideo(
                VideoLaunch(
                    videoId = notifiedId,
                    title = intent.getStringExtra(NotificationHelper.EXTRA_VIDEO_TITLE).orEmpty(),
                    channel = intent.getStringExtra(NotificationHelper.EXTRA_VIDEO_CHANNEL).orEmpty()
                )
            )
            return
        }
        if (intent.action == android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            // "Hey Google, play X on yt-mini": the query is in SearchManager.QUERY (empty when the
            // user only said "play music on yt-mini").
            LaunchRequests.requestVoicePlay(VoiceSearch.queryFrom(intent.getStringExtra(android.app.SearchManager.QUERY), intent.extras?.let { b ->
                listOf(
                    android.provider.MediaStore.EXTRA_MEDIA_TITLE,
                    android.provider.MediaStore.EXTRA_MEDIA_ARTIST,
                    android.provider.MediaStore.EXTRA_MEDIA_ALBUM
                ).associateWith { b.getString(it) }
            }.orEmpty()))
            return
        }
        val text = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        val id = DeepLinks.videoIdFrom(text)
        if (id != null) {
            LaunchRequests.requestVideo(VideoLaunch(videoId = id))
        } else if (intent.action == Intent.ACTION_SEND) {
            // Shared text without a video in it used to do nothing at all.
            android.widget.Toast.makeText(this, "No YouTube video in what was shared", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        com.nexusstream.app.ui.theme.Haptics.detach(window.decorView)
        PipController.enter = null
        PipController.onEligibilityChanged = null
        PipController.canAutoEnter = false
        // Closing the app ends the Shorts session; a rotation or theme change keeps it.
        if (isFinishing) com.nexusstream.app.ui.youtube.ShortsSession.clear()
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Only a playing video on the watch page goes to PiP; music and browsing do not.
        // Android 12+ enters on its own (auto-enter); older versions are started here.
        if (PipController.canAutoEnter && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) enterPictureInPictureIfSupported()
    }

    /** The ratio the PiP window has now; while in PiP it only changes when the video turns. */
    private var pipRatioShown: Pair<Int, Int>? = null
    /** The last parameters handed to Android, so unchanged ones are never sent again. */
    private var lastPipKey: String? = null

    private fun pipParams(autoEnter: Boolean): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        // The window takes the video's shape (Shorts and vertical videos stand upright), snapped
        // to a standard ratio so quality switches don't reset a window the user has resized.
        var ratio = PipController.pipRatio(PipController.videoAspect)
        val shown = pipRatioShown
        if (PipController.isInPip.value && shown != null) {
            val wasLandscape = shown.first >= shown.second
            val isLandscape = ratio.first >= ratio.second
            if (wasLandscape == isLandscape) ratio = shown
        }
        pipRatioShown = ratio
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(ratio.first, ratio.second))
            .setActions(pipActions())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter).setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    /** YouTube's buttons inside the PiP window: previous, play / pause, next. */
    private fun pipActions(): List<android.app.RemoteAction> {
        fun action(id: Int, icon: Int, title: String, serviceAction: String) = android.app.RemoteAction(
            android.graphics.drawable.Icon.createWithResource(this, icon),
            title, title,
            android.app.PendingIntent.getService(
                this, 100 + id,
                Intent(this, com.nexusstream.app.media.MediaPlaybackService::class.java).setAction(serviceAction),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
        )
        val playing = PipController.playing
        return listOf(
            action(0, android.R.drawable.ic_media_previous, "Previous", com.nexusstream.app.media.MediaPlaybackService.ACTION_PREV),
            if (playing) action(1, android.R.drawable.ic_media_pause, "Pause", com.nexusstream.app.media.MediaPlaybackService.ACTION_PAUSE)
            else action(1, android.R.drawable.ic_media_play, "Play", com.nexusstream.app.media.MediaPlaybackService.ACTION_PLAY),
            action(2, android.R.drawable.ic_media_next, "Next", com.nexusstream.app.media.MediaPlaybackService.ACTION_NEXT)
        )
    }

    private fun updatePipParams(autoEnter: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || isDestroyed) return
        // Before Android 12 only the buttons matter outside PiP (there is no auto-enter flag).
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && !PipController.isInPip.value) return
        val key = "${PipController.pipRatio(PipController.videoAspect)}:$autoEnter:${PipController.playing}:${PipController.isInPip.value}"
        if (key == lastPipKey) return
        lastPipKey = key
        pipParams(autoEnter)?.let { runCatching { setPictureInPictureParams(it) } }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PipController.setInPip(isInPictureInPictureMode)
        if (!isInPictureInPictureMode) pipRatioShown = null
        // Leaving PiP while the activity is stopped means the window was closed, not expanded.
        if (!isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
            PipController.dismissed.tryEmit(Unit)
        }
    }

    private fun enterPictureInPictureIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = pipParams(PipController.canAutoEnter) ?: return
            try {
                enterPictureInPictureMode(params)
            } catch (e: Exception) {
                // PiP fallback
            }
        }
    }

    private fun checkAndRequestPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
