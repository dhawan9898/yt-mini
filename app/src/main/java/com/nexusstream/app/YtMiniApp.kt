package com.nexusstream.app

import android.app.Application
import com.nexusstream.app.data.CrashReporter

/**
 * The process entry point. The crash reporter is installed here rather than in the activity, so
 * crashes in background playback, workers and widgets (with no screen open) are recorded too, and
 * a crash loop is noticed before anything else starts.
 */
class YtMiniApp : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { CrashReporter.install(this) }
    }
}
