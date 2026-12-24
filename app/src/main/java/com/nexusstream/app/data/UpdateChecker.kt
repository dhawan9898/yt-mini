package com.nexusstream.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A published release of the app. */
data class ReleaseInfo(
    val tag: String,
    /** The last number of the version ("v2.1.15" -> 15). */
    val version: Int,
    val downloadUrl: String,
    val pageUrl: String,
    /** Size of the APK in bytes, when GitHub says; 0 otherwise. */
    val sizeBytes: Long = 0L,
    val notes: String = "",
    /** SHA-256 of the APK (hex) as GitHub lists it for the asset; empty when not given. */
    val sha256: String = ""
)

/** Where the download of an update stands. */
sealed interface UpdateDownload {
    data object Idle : UpdateDownload
    data class Running(val tag: String, val progress: Float) : UpdateDownload
    /** The checked APK is on the device; the installer can be opened (again). */
    data class Ready(val tag: String) : UpdateDownload
    data class Failed(val tag: String, val message: String) : UpdateDownload
}

/**
 * Looks for a newer APK on the project's GitHub releases, downloads it inside the app and hands it
 * to Android's installer. Releases are signed with one fixed key, so each installs over the last.
 */
object UpdateChecker {
    private const val LATEST_RELEASE = "https://api.github.com/repos/dhawan9898/yt-mini/releases/latest"
    private const val APK_FILE = "yt-mini-update.apk"
    /** Matches res/xml/update_paths.xml. */
    private const val APK_FOLDER = "updates"
    /** Names of side builds that must never be installed as an update. */
    private val TEST_BUILD_MARKERS = listOf("test", "minified", "smaller", "debug")

    /** The trailing number of a version name or tag: "v1.0.37" -> 37. */
    fun versionNumber(version: String): Int? =
        Regex("(\\d+)\\D*$").find(version.trim())?.groupValues?.get(1)?.toIntOrNull()

    private fun parts(version: String): List<Int> =
        Regex("\\d+").findAll(version.trim().removePrefix("v")).map { it.value.toIntOrNull() ?: 0 }.toList()

    /**
     * Whether [latestTag] is newer than the installed [currentVersionName], comparing every number
     * ("v2.2.0" is newer than "2.1.15", which the last number alone would get wrong).
     */
    fun isNewer(currentVersionName: String, latestTag: String): Boolean {
        val current = parts(currentVersionName)
        val latest = parts(latestTag)
        if (latest.isEmpty()) return false
        for (i in 0 until maxOf(current.size, latest.size)) {
            val l = latest.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    /** Reads GitHub's "latest release" JSON; null if it is not in the expected shape. */
    fun parseLatest(json: String): ReleaseInfo? = runCatching {
        val release = JSONObject(json)
        val tag = release.optString("tag_name").takeIf { it.isNotBlank() } ?: return null
        val version = versionNumber(tag) ?: return null
        val assets = release.optJSONArray("assets")
        var apk = ""
        var size = 0L
        var sha = ""
        if (assets != null) {
            // The app itself, never a side build: GitHub lists assets alphabetically, so a
            // "yt-mini-vX-smaller-test.apk" came before "yt-mini-vX.apk" and the updater installed
            // the experimental minified build. Prefer the plain name, and skip test builds.
            val candidates = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
                .filter { it.optString("browser_download_url").endsWith(".apk") }
            val chosen = candidates.firstOrNull { it.optString("name") == "yt-mini-$tag.apk" }
                ?: candidates.firstOrNull { asset -> TEST_BUILD_MARKERS.none { it in asset.optString("name").lowercase() } }
            if (chosen != null) {
                apk = chosen.optString("browser_download_url")
                size = chosen.optLong("size", 0L)
                sha = sha256FromDigest(chosen.optString("digest"))
            }
        }
        ReleaseInfo(tag, version, apk, release.optString("html_url"), size, release.optString("body"), sha)
    }.getOrNull()

    /** GitHub's asset digest is "sha256:<hex>"; anything else gives "". */
    internal fun sha256FromDigest(digest: String?): String {
        val d = digest?.trim().orEmpty()
        if (!d.startsWith("sha256:", ignoreCase = true)) return ""
        val hex = d.substring(7).lowercase()
        return if (hex.length == 64 && hex.all { it in '0'..'9' || it in 'a'..'f' }) hex else ""
    }

    /**
     * Why a downloaded file must not go to the installer, or null when it may. Pure, for tests.
     * [expectedSize]/[expectedSha256] are 0/"" when unknown.
     */
    internal fun verifyDownload(actualSize: Long, actualSha256: String, expectedSize: Long, expectedSha256: String): String? = when {
        expectedSize > 0 && actualSize < expectedSize -> "The download stopped early. Try again."
        expectedSize > 0 && actualSize != expectedSize -> "The downloaded file has the wrong size. Try again."
        actualSize < 1_000_000L -> "The downloaded file is not the app. Try again."
        expectedSha256.isNotEmpty() && !expectedSha256.equals(actualSha256, ignoreCase = true) ->
            "The downloaded file is damaged (checksum mismatch). Try again."
        else -> null
    }

    suspend fun fetchLatest(): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val request = okhttp3.Request.Builder()
                .url(LATEST_RELEASE)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", NewPipeDownloader.USER_AGENT)
                .build()
            NewPipeDownloader.instance.client.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "GitHub answered HTTP ${response.code}" }
                parseLatest(response.body?.string().orEmpty()) ?: error("Unexpected release data")
            }
        }
    }

    /**
     * True when Android lets this app hand an APK to the installer. If not, opens the settings page
     * where the user allows it ("Install unknown apps") and returns false.
     */
    fun ensureInstallAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        if (context.packageManager.canRequestPackageInstalls()) return true
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        return false
    }

    /**
     * Downloads [release]'s APK into the app's cache ([onProgress] 0..1, on the main thread) and opens
     * Android's installer on it. Fails with a readable message; a cut-off download is never installed.
     */
    suspend fun downloadAndInstall(context: Context, release: ReleaseInfo, onProgress: (Float) -> Unit): Result<Unit> =
        downloadLock.withLock { fetchAndOpen(context, release, onProgress) }
            .onFailure { if (it is CancellationException) throw it }

    private val _download = MutableStateFlow<UpdateDownload>(UpdateDownload.Idle)
    /** The update being downloaded, or waiting to be installed; kept while screens come and go. */
    val download: StateFlow<UpdateDownload> = _download.asStateFlow()

    private val downloadLock = Mutex()
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main + SafeCoroutines.handler("UpdateChecker")) }

    /** [downloadAndInstall] in the app's own scope: leaving the screen does not cancel it. */
    fun startDownload(context: Context, release: ReleaseInfo) {
        if (_download.value is UpdateDownload.Running) return
        _download.value = UpdateDownload.Running(release.tag, 0f)
        val app = context.applicationContext
        scope.launch {
            _download.value = downloadAndInstall(app, release) { _download.value = UpdateDownload.Running(release.tag, it) }
                .fold(
                    // Android ignores the installer request while the app is in the background,
                    // so the finished file stays offered.
                    onSuccess = { UpdateDownload.Ready(release.tag) },
                    onFailure = {
                        UpdateDownload.Failed(release.tag, com.nexusstream.app.ui.components.FriendlyError.orFallback(it, "Couldn't download the update"))
                    }
                )
        }
    }

    /** Opens Android's installer on the downloaded update. False when the file is gone. */
    fun install(context: Context): Boolean {
        val apk = File(File(context.cacheDir, APK_FOLDER), APK_FILE)
        val opened = apk.exists() && runCatching { openInstaller(context, apk) }.isSuccess
        if (!opened) _download.value = UpdateDownload.Idle
        return opened
    }

    private fun openInstaller(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }

    private suspend fun fetchAndOpen(context: Context, release: ReleaseInfo, onProgress: (Float) -> Unit): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(release.downloadUrl.isNotBlank()) { "This release has no APK to install" }
                require(release.downloadUrl.startsWith("https://")) { "The update link isn't secure" }
                // A whole APK on a slow connection needs far longer than a page request.
                val client = NewPipeDownloader.instance.client.newBuilder()
                    .callTimeout(15, TimeUnit.MINUTES)
                    .readTimeout(60, TimeUnit.SECONDS)
                    .build()
                val request = okhttp3.Request.Builder()
                    .url(release.downloadUrl)
                    .header("User-Agent", NewPipeDownloader.USER_AGENT)
                    .build()
                // A folder of its own: it is the only one the FileProvider can hand to other apps.
                val folder = File(context.cacheDir, APK_FOLDER).apply { mkdirs() }
                val apk = File(folder, APK_FILE)
                val part = File(folder, "$APK_FILE.part")
                part.delete()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("The download failed (HTTP ${response.code})")
                    val body = response.body ?: throw IOException("The download was empty")
                    val total = body.contentLength().takeIf { it > 0 } ?: release.sizeBytes
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    body.byteStream().use { input ->
                        part.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var copied = 0L
                            var shown = -1
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                copied += read
                                if (total > 0) {
                                    val percent = (copied * 100 / total).toInt()
                                    if (percent != shown) {
                                        shown = percent
                                        withContext(Dispatchers.Main) { onProgress((copied.toFloat() / total).coerceIn(0f, 1f)) }
                                    }
                                }
                            }
                        }
                    }
                    val expected = if (release.sizeBytes > 0) release.sizeBytes else total
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    verifyDownload(part.length(), actualSha, expected, release.sha256)?.let { problem ->
                        part.delete()
                        throw IOException(problem)
                    }
                    // The file must be this app (a different package would install beside it).
                    val archive = runCatching { context.packageManager.getPackageArchiveInfo(part.path, 0) }.getOrNull()
                    if (archive != null && archive.packageName != context.packageName) {
                        part.delete()
                        throw IOException("The downloaded file is not yt-mini. Try again.")
                    }
                }
                apk.delete()
                if (!part.renameTo(apk)) throw IOException("Couldn't save the update")
                withContext(Dispatchers.Main) {
                    onProgress(1f)
                    openInstaller(context, apk)
                }
            }
        }
}
