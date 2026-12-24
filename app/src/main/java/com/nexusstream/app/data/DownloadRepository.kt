package com.nexusstream.app.data

import android.content.Context
import android.net.Uri
import com.nexusstream.app.model.MediaItemModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf

/** Status of an offline download. */
sealed class DownloadState {
    object NotDownloaded : DownloadState()
    /** [waitingFor] says what it is waiting for ("Wi-Fi", "a connection") when it can't run yet. */
    data class Downloading(val progress: Float, val waitingFor: String? = null) : DownloadState()
    /** Stopped by the user or by an app restart; resumes from the partial file. */
    data class Paused(val progress: Float) : DownloadState()
    data class Downloaded(val localPath: String) : DownloadState()
    data class Error(val message: String) : DownloadState()
}

/** A download that has not finished: running, paused, or failed (all resumable). */
data class PendingDownload(
    val item: MediaItemModel,
    /** Quality label such as "720p video"; used to find the same file again when resuming. */
    val label: String,
    val extension: String,
    val isVideo: Boolean,
    /** Video-only + audio-only streams downloaded separately and merged at the end. */
    val merged: Boolean = false,
    val bytesDone: Long = 0L,
    val totalBytes: Long = 0L,
    /** Never over mobile data, whatever the Wi-Fi setting says (smart downloads). */
    val unmeteredOnly: Boolean = false,
    /** The user pressed Pause: it stays stopped until they continue it. */
    val userPaused: Boolean = false
)

/** How a "Download all" went: songs asked for, downloads started, songs that could not be started. */
data class BulkResult(val requested: Int, val started: Int, val failed: Int)

/**
 * Downloads streams into app-private storage and registers them in [LibraryRepository].
 *
 * Unfinished downloads keep a ".part" file and are remembered across app restarts; they can be
 * paused, resumed (HTTP range request with a freshly resolved link) or cancelled. Finished items
 * are stored with a file:// URL so they play offline through the normal player path.
 * The transfer itself runs in a WorkManager worker ([DownloadWorker]) with a foreground progress
 * notification, so downloads continue when the app is closed.
 */
object DownloadRepository {
    private var downloadsDir: File? = null
    private var appContext: Context? = null
    private var initialized = false

    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    private val _pending = MutableStateFlow<List<PendingDownload>>(emptyList())
    val pending: StateFlow<List<PendingDownload>> = _pending.asStateFlow()

    /** One transfer at a time per download: a paused one may still be writing its last bytes. */
    private val transferLocks = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()

    /** Loads unfinished downloads (shown as paused). Call once after [LibraryRepository.init]. */
    @Synchronized
    fun init(context: Context) {
        appContext = context.applicationContext
        if (initialized) return
        initialized = true
        val dir = dir(context)
        val items = LibraryRepository.decodeItems(LibraryRepository.loadBlob("pending_items")).associateBy { it.id }
        val loaded = runCatching {
            val arr = JSONArray(LibraryRepository.loadBlob("pending_meta") ?: "[]")
            (0 until arr.length()).map { arr.getJSONObject(it) }.mapNotNull { o ->
                val item = items[o.getString("id")] ?: return@mapNotNull null
                val pending = PendingDownload(
                    item = item,
                    label = o.optString("label"),
                    extension = o.optString("ext", "mp4"),
                    isVideo = o.optBoolean("video"),
                    merged = o.optBoolean("merged"),
                    totalBytes = o.optLong("total"),
                    unmeteredOnly = o.optBoolean("unmetered"),
                    // Saved by an older version: treat as paused, so a settings change never starts it.
                    userPaused = o.optBoolean("paused", true)
                )
                pending.copy(bytesDone = bytesOnDisk(dir, pending))
            }
        }.getOrDefault(emptyList())
        _pending.value = loaded
        _states.update { states -> states + loaded.associate { it.item.id to DownloadState.Paused(progressOf(it)) } }
    }

    fun start(context: Context, item: MediaItemModel, option: DownloadOption, unmeteredOnly: Boolean = false) {
        appContext = context.applicationContext
        val dir = dir(context)
        val pending = PendingDownload(
            item, option.label, option.extension, option.isVideo,
            merged = option.audioUrl != null, unmeteredOnly = unmeteredOnly
        )
        partFiles(dir, pending).forEach { it.delete() } // a new download never continues an old partial file
        upsertPending(pending)
        setState(item.id, DownloadState.Downloading(0f, waitingFor(context, unmeteredOnly)))
        enqueue(context, item.id)
    }

    /**
     * Downloads every song of an album or playlist as audio (best bitrate), skipping songs that are
     * already downloaded or downloading. Returns how many downloads were started.
     */
    suspend fun startAudioAll(
        context: Context,
        items: List<MediaItemModel>,
        preferredKbps: Int = Int.MAX_VALUE,
        unmeteredOnly: Boolean = false
    ): Int = queueAudio(context, items, preferredKbps, unmeteredOnly).started

    private suspend fun queueAudio(
        context: Context,
        items: List<MediaItemModel>,
        preferredKbps: Int,
        unmeteredOnly: Boolean
    ): BulkResult {
        val have = LibraryRepository.downloads.value.map { it.id }.toSet() + _pending.value.map { it.item.id }
        val wanted = items.distinctBy { it.id }
        var started = 0
        var failed = 0
        for (item in wanted) {
            if (item.id in have) continue
            currentCoroutineContext().ensureActive()
            val audio = YouTubeRepository.downloadOptions(item.watchUrl).getOrNull()?.filter { !it.isVideo }
            val option = audio?.firstOrNull { (it.label.substringBefore(' ').toIntOrNull() ?: 0) <= preferredKbps }
                ?: audio?.lastOrNull()
            if (option == null) {
                failed++
                continue
            }
            start(context, item, option, unmeteredOnly)
            started++
        }
        return BulkResult(wanted.size, started, failed)
    }

    /** "Download all" outlives the page it was tapped on: queuing a long list takes a while. */
    private val bulkScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main + SafeCoroutines.handler("Downloads")) }
    private val bulkRunning = mutableSetOf<String>()

    /**
     * Looks the songs up with [tracks] and queues them, even if the screen is left meanwhile.
     * [onDone] gets the sentence to show. [key] names the list, so a second tap adds nothing.
     * Call from the main thread.
     */
    fun downloadAll(
        context: Context,
        key: String,
        tracks: suspend () -> Result<List<MediaItemModel>>,
        onDone: (String) -> Unit
    ) {
        val app = context.applicationContext
        if (!bulkRunning.add(key)) {
            onDone("Still adding these downloads")
            return
        }
        bulkScope.launch {
            try {
                val list = tracks()
                val message = list.fold(
                    onSuccess = { bulkMessage(queueAudio(app, it, Int.MAX_VALUE, unmeteredOnly = false)) },
                    onFailure = { com.nexusstream.app.ui.components.FriendlyError.orFallback(it, "Couldn't start the downloads") }
                )
                onDone(message)
            } finally {
                bulkRunning.remove(key)
            }
        }
    }

    /** Pure, for tests. */
    internal fun bulkMessage(result: BulkResult): String {
        fun songs(n: Int) = if (n == 1) "1 song" else "$n songs"
        return when {
            result.requested == 0 -> "Nothing to download"
            result.failed > 0 && result.started == 0 -> "Couldn't start the downloads. Check your connection and try again."
            result.failed > 0 -> "Downloading ${songs(result.started)}. ${songs(result.failed)} couldn't be started."
            result.started == 0 -> "Already downloaded"
            else -> "Downloading ${songs(result.started)}"
        }
    }

    /** Stops a running download but keeps what has been downloaded so far. */
    fun pause(id: String) {
        val pending = _pending.value.firstOrNull { it.item.id == id } ?: return
        appContext?.let { WorkManager.getInstance(it).cancelUniqueWork(workName(id)) }
        val dir = downloadsDir
        val done = dir?.let { bytesOnDisk(it, pending) } ?: pending.bytesDone
        upsertPending(pending.copy(bytesDone = done, userPaused = true))
        setState(id, DownloadState.Paused(progressOf(pending.copy(bytesDone = done))))
    }

    /** Continues a paused or failed download from the partial file. */
    fun resume(context: Context, id: String) {
        val pending = _pending.value.firstOrNull { it.item.id == id } ?: return
        appContext = context.applicationContext
        if (pending.userPaused) upsertPending(pending.copy(userPaused = false))
        setState(id, DownloadState.Downloading(progressOf(pending), waitingFor(context, pending.unmeteredOnly)))
        enqueue(context, id)
    }

    /** "Download over Wi-Fi only" was switched: downloads queued or running follow it from now on. */
    fun networkRuleChanged(context: Context) {
        // Also those shown as paused after a restart: Android may still hold them queued with the old rule.
        val states = _states.value
        _pending.value.filter { shouldRequeue(it, states[it.item.id]) }.forEach { resume(context, it.item.id) }
    }

    /** Pure, for tests. */
    internal fun shouldRequeue(pending: PendingDownload, state: DownloadState?): Boolean =
        !pending.userPaused && state !is DownloadState.Error

    /** What a download started now has to wait for, or null when it can run at once. */
    private fun waitingFor(context: Context, unmeteredOnly: Boolean): String? = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        waitingFor(
            online = caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            metered = cm.isActiveNetworkMetered, wifiOnly = unmeteredOnly || AppSettings.wifiOnlyDownloads.value
        )
    }.getOrNull()

    /** Pure, for tests. */
    internal fun waitingFor(online: Boolean, metered: Boolean, wifiOnly: Boolean): String? = when {
        wifiOnly && (!online || metered) -> "Wi-Fi"
        !online -> "a connection"
        else -> null
    }

    /** The background worker took the download up (also after the app was closed in between). */
    internal fun running(id: String) {
        val pending = pendingFor(id) ?: return
        setState(id, DownloadState.Downloading(progressOf(pending)))
    }

    /** Android stopped the worker (the network it needs is gone) and will start it again by itself. */
    internal fun interrupted(context: Context, id: String) {
        val waiting = waitingFor(context, pendingFor(id)?.unmeteredOnly == true) ?: "a connection"
        _states.update { states ->
            val now = states[id]
            if (now is DownloadState.Downloading) states + (id to now.copy(waitingFor = waiting)) else states
        }
    }

    /** Stops the download and deletes the partial file. */
    fun cancel(context: Context, id: String) {
        val pending = _pending.value.firstOrNull { it.item.id == id }
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(workName(id))
        if (pending != null) partFiles(dir(context), pending).forEach { it.delete() }
        removePending(id)
        _states.update { it - id }
    }

    /** Deletes a finished download (file and library entry). */
    fun remove(id: String) {
        LibraryRepository.removeDownload(id)
        _states.update { it - id }
    }

    /** Bytes used on disk by finished downloads and partial files. */
    fun totalBytesOnDisk(context: Context): Long =
        dir(context).listFiles()?.sumOf { it.length() } ?: 0L

    // ---- internals ----

    internal fun pendingFor(id: String): PendingDownload? = _pending.value.firstOrNull { it.item.id == id }

    internal fun downloadsDir(context: Context): File = dir(context)

    internal fun fail(id: String, message: String) = setState(id, DownloadState.Error(message))

    /** The worker will try again by itself: the download still counts as running. */
    internal fun retryLater(id: String) {
        val pending = pendingFor(id) ?: return
        setState(id, DownloadState.Downloading(progressOf(pending), waitingFor = "a retry"))
    }

    /** A dropped connection, an expired link or a busy server is worth another attempt. Pure, for tests. */
    internal fun shouldRetry(error: Throwable, attempt: Int): Boolean {
        if (attempt >= MAX_ATTEMPTS - 1) return false
        val message = error.message.orEmpty()
        return error is java.io.IOException || message == "HTTP 403" || message == "HTTP 429" || message.startsWith("HTTP 5")
    }

    private const val MAX_ATTEMPTS = 4

    /**
     * Stream links expire, so look the same file up again to get fresh links. When that quality is
     * gone, another one of the same container and kind (single file or merged) takes its place;
     * [matchTo] then starts it from the beginning.
     */
    internal suspend fun freshOption(pending: PendingDownload): DownloadOption? =
        YouTubeRepository.downloadOptions(pending.item.watchUrl).getOrNull()?.let { options ->
            options.firstOrNull { it.label == pending.label && it.extension == pending.extension }
                ?: options.firstOrNull {
                    it.isVideo == pending.isVideo && it.extension == pending.extension &&
                        (it.audioUrl != null) == pending.merged
                }
        }

    /**
     * The download to run for [option]. A different quality than the one started is a different
     * file, so its bytes must never be appended to what is on disk: the partial files go.
     */
    internal fun matchTo(dir: File, pending: PendingDownload, option: DownloadOption): PendingDownload {
        if (option.label == pending.label) return pending
        partFiles(dir, pending).forEach { it.delete() }
        return pending.copy(label = option.label, bytesDone = 0L, totalBytes = 0L).also(::updatePending)
    }

    private fun workName(id: String) = "download_$id"

    private fun enqueue(context: Context, id: String) {
        val unmetered = pendingFor(id)?.unmeteredOnly == true || AppSettings.wifiOnlyDownloads.value
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_ID to id))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (unmetered) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(workName(id), ExistingWorkPolicy.REPLACE, request)
    }

    /**
     * Transfers [option] into the partial file(s), continuing them if they exist, and finishes the
     * download. Merged options download the video and audio streams one after the other and then
     * mux them into one file. Returns true when the download completed. Cancellation
     * (pause / cancel) is rethrown; other failures keep the partial files and mark the download as
     * failed so it can be resumed.
     */
    internal suspend fun runDownload(
        dir: File,
        start: PendingDownload,
        option: DownloadOption,
        onProgress: suspend (Float) -> Unit = {},
        willRetry: (Exception) -> Boolean = { false }
    ): Boolean = transferLocks.getOrPut(start.item.id) { kotlinx.coroutines.sync.Mutex() }.withLock {
        transferAndFinish(dir, start, option, onProgress, willRetry)
    }

    private suspend fun transferAndFinish(
        dir: File,
        start: PendingDownload,
        option: DownloadOption,
        onProgress: suspend (Float) -> Unit,
        willRetry: (Exception) -> Boolean
    ): Boolean {
        val id = start.item.id
        var lastReport = 0L
        val report: suspend (Float) -> Unit = { progress ->
            if (currentCoroutineContext().isActive) {
                // Only while it still counts as running: a late update must not undo Pause or Cancel.
                _states.update { if (it[id] is DownloadState.Downloading) it + (id to DownloadState.Downloading(progress)) else it }
                val now = System.currentTimeMillis()
                if (now - lastReport > 1000) {
                    lastReport = now
                    onProgress(progress)
                }
            }
        }
        try {
            val audioUrl = option.audioUrl
            if (!start.merged || audioUrl == null) {
                val part = partFile(dir, start)
                val total = transfer(part, option.url) { done, size ->
                    if (size > 0) report(done.toFloat() / size)
                }
                updatePending(start.copy(bytesDone = part.length(), totalBytes = total))
                finish(dir, _pending.value.firstOrNull { it.item.id == id } ?: start, part)
                return true
            }

            val videoPart = videoPartFile(dir, start)
            val audioPart = audioPartFile(dir, start)
            // Progress covers both transfers; the clen URL parameter gives sizes up front.
            val videoHint = contentLengthHint(option.url)
            val audioHint = contentLengthHint(audioUrl)
            fun overall(videoDone: Long, videoTotal: Long, audioDone: Long, audioTotal: Long): Float {
                val fraction = if (videoTotal > 0 && audioTotal > 0) {
                    (videoDone + audioDone).toFloat() / (videoTotal + audioTotal)
                } else {
                    val v = if (videoTotal > 0) videoDone.toFloat() / videoTotal else 0f
                    val a = if (audioTotal > 0) audioDone.toFloat() / audioTotal else 0f
                    0.9f * v + 0.1f * a
                }
                return fraction.coerceIn(0f, 1f) * 0.99f // the last percent is the merge
            }

            val videoTotal = transfer(videoPart, option.url) { done, total ->
                report(overall(done, total, 0L, audioHint))
            }
            updatePending(start.copy(bytesDone = bytesOnDisk(dir, start), totalBytes = videoTotal + audioHint))
            val audioTotal = transfer(audioPart, audioUrl) { done, total ->
                report(overall(videoTotal, videoTotal, done, total))
            }
            updatePending(start.copy(bytesDone = bytesOnDisk(dir, start), totalBytes = videoTotal + audioTotal))
            report(0.99f)

            val muxed = File(dir, "${fileName(start)}.${start.extension}.mux")
            withContext(Dispatchers.IO) { StreamMuxer.merge(videoPart, audioPart, muxed, webm = start.extension == "webm") }
            finish(dir, _pending.value.firstOrNull { it.item.id == id } ?: start, muxed)
            videoPart.delete()
            audioPart.delete()
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Paused or cancelled just as the connection failed: a cancelled download must not come back.
            currentCoroutineContext().ensureActive()
            // Keep the partial files and pending entry so the user can resume.
            updatePending(start.copy(bytesDone = bytesOnDisk(dir, start)))
            if (willRetry(e)) {
                retryLater(id)
            } else {
                setState(id, DownloadState.Error(com.nexusstream.app.ui.components.FriendlyError.orFallback(e, "Download failed")))
            }
            return false
        }
    }

    /**
     * Appends [url] to [part] in [CHUNK_BYTES] range requests until the file is complete and
     * returns its total size (0 if the server never said). YouTube throttles long single
     * requests on its adaptive (video-only / audio-only) streams, so chunking keeps them fast.
     */
    internal suspend fun transfer(part: File, url: String, onBytes: suspend (done: Long, total: Long) -> Unit): Long =
        // The worker runs on the small computing pool: blocking it there would stall the rest of the app.
        withContext(Dispatchers.IO) {
            val running = java.util.concurrent.atomic.AtomicReference<okhttp3.Call?>(null)
            // Reading from the network blocks: pausing closes the connection, so it stops at once.
            val stopper = launch { try { awaitCancellation() } finally { running.get()?.cancel() } }
            try {
                transferParts(part, url, running, onBytes)
            } finally {
                stopper.cancel()
            }
        }

    private suspend fun transferParts(
        part: File,
        url: String,
        running: java.util.concurrent.atomic.AtomicReference<okhttp3.Call?>,
        onBytes: suspend (done: Long, total: Long) -> Unit
    ): Long {
        var total = contentLengthHint(url)
        val client = NewPipeDownloader.instance.transferClient()
        while (true) {
            currentCoroutineContext().ensureActive()
            val existing = if (part.exists()) part.length() else 0L
            if (total > 0 && existing > total) {
                // More bytes than the file has: this partial file belongs to something else.
                check(part.delete()) { "Couldn't restart the download" }
                continue
            }
            if (total > 0 && existing == total) return total
            val request = okhttp3.Request.Builder()
                .url(url)
                .header("User-Agent", NewPipeDownloader.USER_AGENT)
                .header("Range", "bytes=$existing-${existing + CHUNK_BYTES - 1}")
                .build()
            val call = client.newCall(request).also(running::set)
            try {
                call.execute().use { response ->
                    // 416: the partial file already is the whole file.
                    if (response.code == 416 && total <= 0) return existing
                    check(response.isSuccessful) { "HTTP ${response.code}" }
                    val resumed = response.code == 206
                    val body = response.body ?: error("Empty response")
                    if (resumed) {
                        response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()?.let { total = it }
                    } else {
                        // The server ignored the range and sent the whole file.
                        total = body.contentLength().coerceAtLeast(0L)
                    }
                    var written = if (resumed) existing else 0L
                    var chunkBytes = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(part, resumed).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                written += read
                                chunkBytes += read
                                onBytes(written, total)
                            }
                        }
                    }
                    if (!resumed) return written
                    // Unknown total: a short chunk means the end of the file.
                    if (total <= 0 && chunkBytes < CHUNK_BYTES) return written
                    if (chunkBytes == 0L) {
                        // Nothing more is coming: complete, or cut short (never saved as finished).
                        if (total > 0 && written < total) throw java.io.IOException("The download stopped early")
                        return written
                    }
                }
            } finally {
                call.cancel()
            }
        }
    }

    /** YouTube stream links carry the file size as the clen parameter. */
    private fun contentLengthHint(url: String): Long =
        Regex("[?&]clen=(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull() ?: 0L

    private const val CHUNK_BYTES = 10L * 1024 * 1024

    private fun finish(dir: File, pending: PendingDownload, completed: File) {
        if (pendingFor(pending.item.id) == null) {
            completed.delete()
            throw CancellationException("The download was cancelled")
        }
        val finalFile = File(dir, "${fileName(pending)}.${pending.extension}")
        finalFile.delete()
        check(completed.renameTo(finalFile)) { "Couldn't save the downloaded file" }
        val uri = Uri.fromFile(finalFile).toString()
        LibraryRepository.addDownload(pending.item.copy(audioUrl = uri, videoUrl = uri, sourceUrl = ""))
        removePending(pending.item.id)
        setState(pending.item.id, DownloadState.Downloaded(finalFile.absolutePath))
    }

    private fun dir(context: Context): File {
        downloadsDir?.let { return it }
        val base = context.applicationContext.getExternalFilesDir(null) ?: context.applicationContext.filesDir
        return File(base, "downloads").apply { mkdirs() }.also { downloadsDir = it }
    }

    /** The id as a file name. Restored backups can hold any text as an id, "../" included. */
    internal fun fileName(pending: PendingDownload): String = pending.item.id.replace(Regex("[^A-Za-z0-9_-]"), "_")

    private fun partFile(dir: File, pending: PendingDownload) =
        File(dir, "${fileName(pending)}.${pending.extension}.part")

    private fun videoPartFile(dir: File, pending: PendingDownload) =
        File(dir, "${fileName(pending)}.${pending.extension}.video.part")

    private fun audioPartFile(dir: File, pending: PendingDownload) =
        File(dir, "${fileName(pending)}.${pending.extension}.audio.part")

    private fun partFiles(dir: File, pending: PendingDownload) = listOf(
        partFile(dir, pending),
        videoPartFile(dir, pending),
        audioPartFile(dir, pending),
        File(dir, "${fileName(pending)}.${pending.extension}.mux")
    )

    private fun bytesOnDisk(dir: File, pending: PendingDownload): Long =
        partFiles(dir, pending).sumOf { if (it.exists()) it.length() else 0L }

    private fun progressOf(p: PendingDownload): Float =
        if (p.totalBytes > 0) (p.bytesDone.toFloat() / p.totalBytes).coerceIn(0f, 1f) else 0f

    private fun upsertPending(pending: PendingDownload) {
        _pending.update { list -> list.filter { it.item.id != pending.item.id } + pending }
        persistPending()
    }

    /** [upsertPending] for a running transfer: a download cancelled meanwhile stays cancelled, a pause stays. */
    private fun updatePending(pending: PendingDownload) {
        _pending.update { list -> list.map { if (it.item.id == pending.item.id) pending.copy(userPaused = it.userPaused) else it } }
        persistPending()
    }

    private fun removePending(id: String) {
        _pending.update { list -> list.filter { it.item.id != id } }
        persistPending()
    }

    @Synchronized // downloads run side by side: the last write must be the newest list
    private fun persistPending() {
        val list = _pending.value
        LibraryRepository.saveBlob("pending_items", LibraryRepository.encodeItems(list.map { it.item }))
        LibraryRepository.saveBlob(
            "pending_meta",
            JSONArray(list.map {
                JSONObject().put("id", it.item.id).put("label", it.label).put("ext", it.extension)
                    .put("video", it.isVideo).put("merged", it.merged).put("total", it.totalBytes)
                    .put("unmetered", it.unmeteredOnly).put("paused", it.userPaused)
            }).toString()
        )
    }

    private fun setState(id: String, state: DownloadState) {
        _states.update { it + (id to state) }
    }
}
