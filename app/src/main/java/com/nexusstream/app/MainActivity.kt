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
import com.nexusstream.app.data.AppSettings
import com.nexusstream.app.data.CrashReporter
import com.nexusstream.app.notifications.NotificationHelper
import com.nexusstream.app.ui.NexusApp
import com.nexusstream.app.ui.theme.ThemeState
import com.nexusstream.app.ui.theme.paletteFor

class MainActivity : FragmentActivity() {
    companion object {
        private var imageLoaderInstalled = false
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

        PipController.enter = { enterPictureInPictureIfSupported() }
        // Android 12+: the system itself moves the playing video into PiP on the home gesture,
        // which is more reliable (and smoother) than reacting to onUserLeaveHint.
        PipController.onEligibilityChanged = { eligible -> runOnUiThread { updatePipParams(eligible) } }
        // Only the first launch: a recreated activity must not replay an old link.
        if (savedInstanceState == null) handleLaunchIntent(intent)

        setContent {
            NexusApp()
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    /** Opens a video from a notification tap, an opened YouTube link, or shared text. */
    private fun handleLaunchIntent(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_DESTINATION)?.let {
            LaunchRequests.requestDestination(it)
            return
        }
        val notifiedId = intent.getStringExtra(NotificationHelper.EXTRA_VIDEO_ID)
        if (notifiedId != null) {
            LaunchRequests.requestVideo(
                VideoLaunch(
                    videoId = notifiedId,
                    title = intent.getStringExtra(NotificationHelper.EXTRA_VIDEO_TITLE).orEmpty(),
                    channel = intent.getStringExtra(NotificationHelper.EXTRA_VIDEO_CHANNEL).orEmpty()
                )
            )
            return
        }
        val text = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        DeepLinks.videoIdFrom(text)?.let { LaunchRequests.requestVideo(VideoLaunch(videoId = it)) }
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

    private fun pipParams(autoEnter: Boolean): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        // The window takes the video's shape (Shorts and vertical videos stand upright), within
        // the limits Android allows for picture-in-picture.
        val aspect = PipController.videoAspect.takeIf { it.isFinite() && it > 0f } ?: (16f / 9f)
        val clamped = aspect.coerceIn(1f / 2.39f + 0.01f, 2.39f - 0.01f)
        val builder = PictureInPictureParams.Builder().setAspectRatio(Rational((clamped * 1000).toInt(), 1000))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter).setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun updatePipParams(autoEnter: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || isDestroyed) return
        pipParams(autoEnter)?.let { runCatching { setPictureInPictureParams(it) } }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PipController.setInPip(isInPictureInPictureMode)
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
