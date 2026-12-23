package com.nexusstream.app

import android.app.Application
import com.nexusstream.app.data.CrashReporter
import com.nexusstream.app.data.LibraryRepository

/**
 * The process entry point. The crash reporter is installed here rather than in the activity, so
 * crashes in background playback, workers and widgets (with no screen open) are recorded too, and
 * a crash loop is noticed before anything else starts.
 */
class YtMiniApp : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { CrashReporter.install(this) }
        // Reading a large library takes a while: it starts here, beside the first screen, instead of
        // on the main thread once that is up. Whoever needs it sooner waits for the rest only.
        Thread({
            runCatching { LibraryRepository.init(this) }
                .onFailure { android.util.Log.w("YtMiniApp", "Library preload failed: ${it.message}") }
        }, "library-load").start()
    }
}
