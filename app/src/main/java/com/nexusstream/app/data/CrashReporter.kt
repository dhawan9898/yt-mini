package com.nexusstream.app.data

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.SystemClock
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves the stack trace of the last crash on the device so it can be shared from Settings
 * (there is no analytics or crash-reporting service in this app).
 *
 * It also:
 * - reads Android's record of how the app last ended (Android 11+), so freezes (ANRs), native
 *   crashes in the decoders and low-memory kills leave a report too, not only Kotlin exceptions;
 * - notices a crash loop (the app crashing soon after starting, twice in a row, as a broken update
 *   would) and then starts once in safe mode: caches cleared, nothing restored, and an offer to
 *   update.
 */
object CrashReporter {
    private const val FILE = "last_crash.txt"
    private const val EXIT_FILE = "last_exit.txt"
    private const val PREFS = "crash_reporter"
    private const val KEY_EARLY_CRASHES = "early_crashes"
    private const val KEY_LAST_EXIT_SEEN = "last_exit_seen"
    /** A crash this soon after the process started counts towards a crash loop. */
    internal const val EARLY_CRASH_WINDOW_MS = 30_000L
    /** Crash-on-start this many times in a row turns on safe mode for the next start. */
    internal const val CRASH_LOOP_THRESHOLD = 2

    @Volatile private var installed = false
    @Volatile private var processStartMs = SystemClock.elapsedRealtime()

    /** True for this run when the app started in safe mode after a crash loop. */
    @Volatile var safeMode: Boolean = false
        private set

    /**
     * Call first thing when the process starts (Application.onCreate). Installs the crash handler,
     * decides on safe mode, and starts the "survived the start" timer.
     */
    fun install(context: Context) {
        if (installed) return
        installed = true
        val app = context.applicationContext
        processStartMs = SystemClock.elapsedRealtime()
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        if (shouldEnterSafeMode(prefs.getInt(KEY_EARLY_CRASHES, 0))) {
            safeMode = true
            prefs.edit().putInt(KEY_EARLY_CRASHES, 0).commit()
            clearCaches(app)
        }

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val early = SystemClock.elapsedRealtime() - processStartMs < EARLY_CRASH_WINDOW_MS
                if (early) {
                    // commit(): the process is about to die, an async write would be lost.
                    prefs.edit().putInt(KEY_EARLY_CRASHES, prefs.getInt(KEY_EARLY_CRASHES, 0) + 1).commit()
                }
            }
            runCatching {
                val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "?"
                File(app.filesDir, FILE).writeText(
                    format(version, "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})", thread.name, error, System.currentTimeMillis())
                )
            }
            previous?.uncaughtException(thread, error)
        }

        // Survived the start: the crash-loop count starts over.
        runCatching {
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                runCatching { prefs.edit().putInt(KEY_EARLY_CRASHES, 0).apply() }
            }, EARLY_CRASH_WINDOW_MS)
        }

        // Reading the exit records touches the disk: off the main thread.
        Thread({ runCatching { recordLastExit(app, prefs) } }, "exit-info").apply { isDaemon = true }.start()
    }

    /** Pure, for tests. */
    internal fun shouldEnterSafeMode(earlyCrashes: Int): Boolean = earlyCrashes >= CRASH_LOOP_THRESHOLD

    /** Safe mode: drop everything cached (snapshots, API answers, pictures). Library and settings stay. */
    private fun clearCaches(context: Context) {
        // Runs before anything else on the main thread, and the image cache can be large: the files
        // are only moved aside here, and deleted in the background.
        runCatching {
            val trash = moveAside(context.cacheDir) ?: return
            Thread({ runCatching { trash.deleteRecursively() } }, "cache-trash").apply { isDaemon = true }.start()
        }
    }

    /** Moves everything in [dir] into a new folder inside it, or null when it is empty. For tests too. */
    internal fun moveAside(dir: File): File? {
        val children = dir.listFiles()?.toList().orEmpty()
        if (children.isEmpty()) return null
        val trash = File(dir, "trash-${System.nanoTime()}")
        if (!trash.mkdir()) return null
        children.forEach { child -> if (!child.renameTo(File(trash, child.name))) child.deleteRecursively() }
        return trash
    }

    fun lastReport(context: Context): String? =
        File(context.applicationContext.filesDir, FILE).takeIf { it.exists() }?.readText()

    /** The last freeze, native crash or low-memory kill Android recorded (Android 11+), if any. */
    fun lastExitReport(context: Context): String? =
        File(context.applicationContext.filesDir, EXIT_FILE).takeIf { it.exists() }?.readText()

    fun clear(context: Context) {
        File(context.applicationContext.filesDir, FILE).delete()
        File(context.applicationContext.filesDir, EXIT_FILE).delete()
    }

    private fun recordLastExit(context: Context, prefs: android.content.SharedPreferences) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val seen = prefs.getLong(KEY_LAST_EXIT_SEEN, 0L)
        val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 10)
            .filter { it.timestamp > seen }
        if (exits.isEmpty()) return
        prefs.edit().putLong(KEY_LAST_EXIT_SEEN, exits.maxOf { it.timestamp }).apply()
        val worth = exits.filter { isWorthReporting(it.reason, it.importance) }.maxByOrNull { it.timestamp } ?: return
        val trace = runCatching {
            worth.traceInputStream?.use { input ->
                val bytes = ByteArray(64 * 1024)
                val n = input.read(bytes)
                if (n > 0) String(bytes, 0, n) else null
            }
        }.getOrNull()
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
        File(context.filesDir, EXIT_FILE).writeText(
            formatExit(
                version = version,
                device = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})",
                reason = reasonName(worth.reason),
                description = worth.description,
                importance = worth.importance,
                pssKb = worth.pss,
                rssKb = worth.rss,
                timeMs = worth.timestamp,
                trace = trace
            )
        )
    }

    /** Freezes, native crashes and being killed for memory while in use. Pure, for tests. */
    internal fun isWorthReporting(reason: Int, importance: Int): Boolean = when (reason) {
        ApplicationExitInfo.REASON_ANR,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> true
        // A low-memory kill in the background is normal Android housekeeping; while playing or on
        // screen it is worth knowing about.
        ApplicationExitInfo.REASON_LOW_MEMORY ->
            importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE
        else -> false
    }

    internal fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_ANR -> "App not responding (froze)"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "Failed to start"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Killed for low memory"
        else -> "Exit reason $reason"
    }

    /** The text of a crash report. Pure, for tests. */
    internal fun format(version: String, device: String, thread: String, error: Throwable, timeMs: Long): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timeMs))
        return "yt-mini crash report\nTime: $time\nVersion: $version\nDevice: $device\nThread: $thread\n\n$trace"
    }

    /** The text of an exit report. Pure, for tests. */
    internal fun formatExit(
        version: String, device: String, reason: String, description: String?, importance: Int,
        pssKb: Long, rssKb: Long, timeMs: Long, trace: String?
    ): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timeMs))
        return buildString {
            append("yt-mini exit report\nTime: $time\nVersion: $version\nDevice: $device\n")
            append("Reason: $reason\n")
            if (!description.isNullOrBlank()) append("Details: $description\n")
            append("Importance: $importance\nMemory: PSS ${pssKb / 1024} MB, RSS ${rssKb / 1024} MB\n")
            if (!trace.isNullOrBlank()) append("\n").append(trace)
        }
    }
}
