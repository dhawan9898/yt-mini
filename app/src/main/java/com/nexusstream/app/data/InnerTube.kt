package com.nexusstream.app.data

import androidx.compose.ui.graphics.Color
import com.nexusstream.app.model.MediaContentType
import com.nexusstream.app.model.MediaItemModel
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Minimal client for YouTube's web API ("InnerTube"). With a signed-in [GoogleAccount] the requests
 * carry the account's cookies and a SAPISIDHASH header, so the feed is the account's own
 * personalised Home / subscriptions. Signed out it returns the generic feed.
 */
object InnerTube {
    private const val ENDPOINT = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false"
    private const val NEXT_ENDPOINT = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false"
    private const val ORIGIN = "https://www.youtube.com"
    private const val CLIENT_VERSION = "2.20260301.00.00"
    private const val FALLBACK_CLIENT_VERSION = "2.20250101.00.00"

    /**
     * The WEB client version sent with every request. Starts as [CLIENT_VERSION] (or the one saved
     * last time) and is refreshed at most once a day from the website's own config, so requests
     * keep looking like the current website as YouTube moves on. The fixed fallback still covers
     * a version YouTube rejects.
     */
    @Volatile private var webClientVersion: String = CLIENT_VERSION
    private const val VERSION_KEY = "innertube_web_version"
    private const val VERSION_MAX_AGE_MS = 24 * 60 * 60_000L
    private val WEB_VERSION = Regex(""""INNERTUBE_CLIENT_VERSION"\s*:\s*"(2\.\d{8}\.\d{2}\.\d{2})"""")

    /** The website's current WEB client version in its HTML (ytcfg), or null. Pure, for tests. */
    internal fun parseWebClientVersion(html: String): String? = WEB_VERSION.find(html)?.groupValues?.get(1)

    /** Only a version at least as new as the built-in one is used (never a downgrade). */
    internal fun newerVersion(found: String?, current: String): String =
        if (found != null && found.split('.').getOrNull(1).orEmpty() >= current.split('.').getOrNull(1).orEmpty()) found else current

    /**
     * Uses the saved version at once, and fetches the website's current one when the saved copy
     * is older than a day. Blocks; called from the repository's warm-up on an IO thread. Never throws.
     */
    fun refreshClientVersion() {
        DiskCache.read(VERSION_KEY, Long.MAX_VALUE)?.trim()?.let { webClientVersion = newerVersion(it, CLIENT_VERSION) }
        if (DiskCache.read(VERSION_KEY, VERSION_MAX_AGE_MS) != null) return
        runCatching {
            val request = Request.Builder().url("$ORIGIN/sw.js_data").header("User-Agent", NewPipeDownloader.USER_AGENT).get().build()
            val text = NewPipeDownloader.instance.client.newCall(request).execute().use { it.body?.string().orEmpty() }
            val found = parseWebClientVersion(text) ?: run {
                val home = Request.Builder().url(ORIGIN).header("User-Agent", NewPipeDownloader.USER_AGENT).get().build()
                NewPipeDownloader.instance.client.newCall(home).execute().use { parseWebClientVersion(it.body?.string().orEmpty()) }
            }
            if (found != null) {
                webClientVersion = newerVersion(found, CLIENT_VERSION)
                DiskCache.write(VERSION_KEY, webClientVersion)
            }
        }
    }
    private val JSON = "application/json".toMediaType()
    private val DURATION = Regex("""\d{1,2}(:\d{2}){1,2}""")

    /** Feed menu feedback tokens for a video, captured while parsing feeds. */
    class Feedback(val notInterested: String?, val dontRecommendChannel: String?)

    private val feedback = java.util.Collections.synchronizedMap(
        object : java.util.LinkedHashMap<String, Feedback>(128, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Feedback>?): Boolean = size > 250
        }
    )

    fun feedbackFor(videoId: String): Feedback? = feedback[videoId]

    /**
     * Finds the "Not interested" and "Don't recommend channel" tokens in a video's menu (old
     * menuServiceItemRenderer rows and the newer sheet of listItemViewModels).
     */
    internal fun captureFeedback(videoId: String, node: JSONObject) {
        var notInterested: String? = null
        var channel: String? = null
        fun label(o: JSONObject): String =
            text(o.optJSONObject("text")).ifEmpty { o.optJSONObject("title")?.optString("content").orEmpty() }
        fun token(o: Any?): String? {
            when (o) {
                is JSONObject -> {
                    o.optJSONObject("feedbackEndpoint")?.optString("feedbackToken")?.takeIf { it.isNotEmpty() }?.let { return it }
                    for (k in o.keys()) token(o.opt(k))?.let { return it }
                }
                is JSONArray -> for (i in 0 until o.length()) token(o.opt(i))?.let { return it }
            }
            return null
        }
        fun walk(o: Any?) {
            when (o) {
                is JSONObject -> {
                    val row = o.optJSONObject("menuServiceItemRenderer") ?: o.optJSONObject("listItemViewModel")
                    if (row != null) {
                        val l = label(row).lowercase()
                        val icon = row.optJSONObject("icon")?.optString("iconType").orEmpty()
                        val t = token(row)
                        if (t != null) when {
                            l.startsWith("not interested") || icon == "NOT_INTERESTED" -> notInterested = t
                            l.startsWith("don't recommend") || l.startsWith("don\u2019t recommend") || icon == "REMOVE" -> channel = t
                        }
                    } else o.keys().forEach { walk(o.opt(it)) }
                }
                is JSONArray -> for (i in 0 until o.length()) walk(o.opt(i))
            }
        }
        walk(node)
        if (notInterested != null || channel != null) feedback[videoId] = Feedback(notInterested, channel)
    }

    /** Page of videos plus the token for the next page (null at the end). */
    class Page(val items: List<MediaItemModel>, val continuation: String?)

    fun home(): Page = browse(JSONObject().put("browseId", "FEwhat_to_watch"))

    fun subscriptions(): Page = browse(JSONObject().put("browseId", "FEsubscriptions"))

    /** Fetches the list of channels the signed-in user subscribes to on YouTube. */
    fun channels(): List<LibraryRepository.ChannelSub> = runCatching {
        if (!GoogleAccount.isSignedIn()) return@runCatching emptyList()
        var raw = browseRaw(JSONObject().put("browseId", "FEchannels"))
        val list = ArrayList<LibraryRepository.ChannelSub>()
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val cr = node.optJSONObject("channelRenderer") ?: node.optJSONObject("gridChannelRenderer")
                    if (cr != null) {
                        val title = text(cr.optJSONObject("title"))
                        val avatar = lastThumbnail(cr.optJSONObject("thumbnail"))
                        val channelId = cr.optString("channelId")
                        val navUrl = cr.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("canonicalBaseUrl").orEmpty()
                        val url = if (navUrl.isNotEmpty()) {
                            if (navUrl.startsWith("/")) "https://www.youtube.com$navUrl" else navUrl
                        } else if (channelId.isNotEmpty()) {
                            "https://www.youtube.com/channel/$channelId"
                        } else ""
                        if (title.isNotEmpty()) {
                            list.add(LibraryRepository.ChannelSub(name = title, avatarUrl = avatar, channelUrl = url, lastSeenMs = 0L))
                        }
                    }
                    node.keys().forEach { walk(node.opt(it)) }
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }
        // The channel list comes in pages; read them all so long lists aren't cut short.
        var pages = 0
        while (true) {
            walk(raw)
            val token = continuationToken(raw) ?: break
            if (++pages >= 30) break
            raw = browseRaw(JSONObject().put("continuation", token))
        }
        list.distinctBy { it.name }
    }.getOrDefault(emptyList())

    /** The next-page token in a browse answer, if any. */
    internal fun continuationToken(node: Any?): String? {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("continuationItemRenderer")?.optJSONObject("continuationEndpoint")
                    ?.optJSONObject("continuationCommand")?.optString("token")?.takeIf { it.isNotEmpty() }?.let { return it }
                for (k in node.keys()) continuationToken(node.opt(k))?.let { return it }
            }
            is JSONArray -> for (i in 0 until node.length()) continuationToken(node.opt(i))?.let { return it }
        }
        return null
    }

    /** The account's YouTube watch history, newest first, up to [maxPages] pages. */
    fun fullHistory(maxPages: Int = 5): List<MediaItemModel> {
        val out = ArrayList<MediaItemModel>()
        var page = history()
        var pages = 1
        while (true) {
            out += page.items
            val next = page.continuation ?: break
            if (pages++ >= maxPages) break
            page = more(next)
        }
        return out.distinctBy { it.id }
    }

    fun history(): Page = browse(JSONObject().put("browseId", "FEhistory"))

    fun more(continuation: String): Page = browse(JSONObject().put("continuation", continuation))

    /** Fetches the official continuous YouTube / YT Music radio queue for a track seed. */
    fun radio(videoId: String): Page {
        val extra = JSONObject().put("videoId", videoId).put("playlistId", "RDAMVM$videoId")
        return parse(postEndpoint(NEXT_ENDPOINT, extra))
    }

    /**
     * YouTube's own suggestions under a video (the watch page's side column), personalised for the
     * signed-in account. Only the suggestion column is read, never the video's own info.
     */
    fun watchNext(videoId: String): Page = parseWatchNext(nextResponse(videoId), videoId)

    private const val NEXT_TTL_MS = 5 * 60_000L
    private class TimedJson(val at: Long, val json: JSONObject)
    private val nextCache = java.util.Collections.synchronizedMap(
        object : java.util.LinkedHashMap<String, TimedJson>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TimedJson>?): Boolean = size > 12
        }
    )
    private val nextInFlight = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.CompletableFuture<JSONObject>>()

    /**
     * The watch page's `next` answer for a video, shared by everything that reads it (Up next, the
     * Most replayed graph, live chat). The watch page used to make the same request twice per video;
     * now one request serves all of them for a few minutes, and a second caller waits for the first.
     * The key includes the account and region, so switching either never serves a stale answer.
     */
    internal fun nextResponse(videoId: String): JSONObject {
        val identity = GoogleAccount.identity.value
        val key = listOf(
            videoId, GoogleAccount.isSignedIn(), identity.authUser, identity.pageId,
            AppSettings.contentCountry.value, AppSettings.restrictedMode.value
        ).joinToString("|")
        nextCache[key]?.takeIf { System.currentTimeMillis() - it.at < NEXT_TTL_MS }?.let { return it.json }
        val mine = java.util.concurrent.CompletableFuture<JSONObject>()
        val running = nextInFlight.putIfAbsent(key, mine)
        if (running != null) {
            return try {
                running.get(60, java.util.concurrent.TimeUnit.SECONDS)
            } catch (e: java.util.concurrent.ExecutionException) {
                throw e.cause ?: e
            }
        }
        try {
            val json = postEndpoint(NEXT_ENDPOINT, JSONObject().put("videoId", videoId))
            nextCache[key] = TimedJson(System.currentTimeMillis(), json)
            mine.complete(json)
            return json
        } catch (e: Throwable) {
            mine.completeExceptionally(e)
            throw e
        } finally {
            nextInFlight.remove(key, mine)
        }
    }

    internal fun parseWatchNext(root: JSONObject, videoId: String): Page {
        val secondary = root.optJSONObject("contents")?.optJSONObject("twoColumnWatchNextResults")
            ?.optJSONObject("secondaryResults") ?: return Page(emptyList(), null)
        val page = parse(secondary)
        return Page(page.items.filter { it.id != videoId }, page.continuation)
    }

    /** Extras from the web player response: loudness (Stable volume) and the watch-history pings. */
    class PlayerExtras(
        val loudnessDb: Double?,
        val playbackUrl: String?,
        val watchtimeUrl: String?,
        val endScreen: List<WatchExtras.EndScreenElement> = emptyList(),
        val cards: List<WatchExtras.InfoCard> = emptyList()
    )

    fun playerExtras(videoId: String): PlayerExtras? = runCatching {
        val res = web("player", JSONObject().put("videoId", videoId))
        val audio = res.optJSONObject("playerConfig")?.optJSONObject("audioConfig")
        val loudness = when {
            audio == null -> null
            audio.has("loudnessDb") -> audio.optDouble("loudnessDb")
            audio.has("perceptualLoudnessDb") -> audio.optDouble("perceptualLoudnessDb") + 18.0
            else -> null
        }?.takeIf { !it.isNaN() }
        val tracking = res.optJSONObject("playbackTracking")
        PlayerExtras(
            loudnessDb = loudness,
            playbackUrl = tracking?.optJSONObject("videostatsPlaybackUrl")?.optString("baseUrl")?.takeIf { it.isNotEmpty() },
            watchtimeUrl = tracking?.optJSONObject("videostatsWatchtimeUrl")?.optString("baseUrl")?.takeIf { it.isNotEmpty() },
            endScreen = runCatching { WatchExtras.parseEndScreen(res) }.getOrDefault(emptyList()),
            cards = runCatching { WatchExtras.parseCards(res) }.getOrDefault(emptyList())
        )
    }.getOrNull()

    /**
     * Reports a play to the account's watch history (what the website does when a video starts),
     * then the watched time when it ends. [cpn] ties the two pings together.
     */
    fun reportPlayback(extras: PlayerExtras, cpn: String) {
        val url = extras.playbackUrl ?: return
        stats(url, mapOf("cpn" to cpn, "fmt" to "251", "rtn" to "0", "rt" to "0"))
    }

    fun reportWatchtime(extras: PlayerExtras, cpn: String, seconds: Double) {
        val url = extras.watchtimeUrl ?: return
        val t = "%.3f".format(java.util.Locale.US, seconds)
        stats(url, mapOf("cpn" to cpn, "st" to "0", "et" to t, "cmt" to t, "final" to "1"))
    }

    private fun stats(baseUrl: String, params: Map<String, String>) {
        if (!GoogleAccount.isSignedIn()) return
        val url = (baseUrl.replace("https://s.youtube.com", "https://www.youtube.com").toHttpUrlOrNull() ?: return).newBuilder()
            .setQueryParameter("ver", "2")
            .setQueryParameter("c", "web")
            .setQueryParameter("cbrver", webClientVersion)
            .setQueryParameter("cver", webClientVersion)
            .apply { params.forEach { (k, v) -> setQueryParameter(k, v) } }
            .build()
        val builder = Request.Builder().url(url).get().header("User-Agent", NewPipeDownloader.USER_AGENT)
        GoogleAccount.cookieHeaderFor(ORIGIN)?.let { builder.header("Cookie", it) }
        runCatching { NewPipeDownloader.instance.client.newCall(builder.build()).execute().close() }
    }

    /** A random client playback nonce, as the web player makes one per playback. */
    fun newCpn(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        return (1..16).map { chars[kotlin.random.Random.nextInt(chars.length)] }.joinToString("")
    }

    private fun browse(extra: JSONObject): Page = parse(browseRaw(extra))

    /** Names of the cookies we hold (never their values), for the self-test report. */
    fun cookieNames(): List<String> =
        GoogleAccount.cookieHeaderFor(ORIGIN)?.split(';')?.map { it.trim().substringBefore('=') }.orEmpty()

    /** What the Home request returned, summarised for the self-test report. */
    fun probeHome(): List<String> {
        val raw = runCatching { browseRaw(JSONObject().put("browseId", "FEwhat_to_watch")) }
            .getOrElse { return listOf("request failed: ${it.message}") }
        val page = parse(raw)
        val counts = sortedMapOf<String, Int>()
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> node.keys().forEach { key ->
                    if (key.endsWith("Renderer") || key.endsWith("ViewModel")) counts[key] = (counts[key] ?: 0) + 1
                    walk(node.opt(key))
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }
        walk(raw)
        return listOf(
            "videos parsed: ${page.items.size}, next page: ${page.continuation != null}",
            "logged in per response: ${raw.toString().contains("\"LOGGED_IN\"") || raw.toString().contains("\"loggedIn\":true")}",
            "top renderers: " + counts.entries.sortedByDescending { it.value }.take(14).joinToString { "${it.key}x${it.value}" }
        )
    }

    private fun browseRaw(extra: JSONObject): JSONObject = postEndpoint(ENDPOINT, extra)

    private fun postEndpoint(endpoint: String, extra: JSONObject): JSONObject =
        post(endpoint, extra, ORIGIN, "WEB", "1", webClientVersion)

    /** POSTs to `youtubei/v1/<path>` as the WEB client (account actions use this). */
    internal fun web(path: String, body: JSONObject): JSONObject =
        postEndpoint("https://www.youtube.com/youtubei/v1/$path?prettyPrint=false", body)

    /**
     * POSTs an InnerTube request as the given web client. Shared with [YTMusicApi], which talks to
     * music.youtube.com as the WEB_REMIX client.
     */
    internal fun post(
        endpoint: String,
        extra: JSONObject,
        origin: String,
        clientName: String,
        clientNameId: String,
        clientVersion: String
    ): JSONObject {
        val body = JSONObject().apply {
            val identity = GoogleAccount.identity.value
            put("context", JSONObject().put("client", JSONObject()
                .put("clientName", clientName)
                .put("clientVersion", clientVersion)
                .put("hl", "en")
                .put("gl", AppSettings.contentCountry.value.ifBlank { "US" }))
                .apply {
                    // A Brand account / other channel picked in the account switcher.
                    if (GoogleAccount.isSignedIn() && identity.pageId.isNotEmpty()) {
                        put("user", JSONObject().put("onBehalfOfUser", identity.pageId))
                    }
                    // Restricted mode.
                    if (AppSettings.restrictedMode.value) {
                        put("user", (optJSONObject("user") ?: JSONObject()).put("enableSafetyMode", true))
                    }
                })
            extra.keys().forEach { put(it, extra.get(it)) }
        }
        val builder = Request.Builder()
            .url(endpoint)
            .post(body.toString().toRequestBody(JSON))
            .header("User-Agent", NewPipeDownloader.USER_AGENT)
            .header("Origin", origin)
            .header("X-Origin", origin)
            .header("Content-Type", "application/json")
        builder.header("X-Youtube-Client-Name", clientNameId)
        builder.header("X-Youtube-Client-Version", clientVersion)
        GoogleAccount.cookieHeaderFor(origin)?.let { cookies ->
            builder.header("Cookie", cookies)
            sapisidHash(cookies, origin = origin)?.let { builder.header("Authorization", it) }
            builder.header("X-Goog-AuthUser", GoogleAccount.identity.value.authUser.toString())
            builder.header("X-Youtube-Bootstrap-Logged-In", "true")
        }
        NewPipeDownloader.instance.client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful && response.code == 400 && clientVersion != FALLBACK_CLIENT_VERSION) {
                // If the updated version is rejected, retry once with the fallback version
                return post(endpoint, extra, origin, clientName, clientNameId, FALLBACK_CLIENT_VERSION)
            }
            check(response.isSuccessful) { "YouTube returned HTTP ${response.code}" }
            return JSONObject(response.body?.string().orEmpty())
        }
    }

    /** `SAPISIDHASH <ts>_<sha1(ts + " " + SAPISID + " " + origin)>`, as the website sends it. */
    internal fun sapisidHash(
        cookieHeader: String,
        nowSeconds: Long = System.currentTimeMillis() / 1000,
        origin: String = ORIGIN
    ): String? {
        val sapisid = cookieHeader.split(';').map { it.trim() }
            .firstOrNull { it.startsWith("SAPISID=") || it.startsWith("__Secure-3PAPISID=") }
            ?.substringAfter('=') ?: return null
        val digest = MessageDigest.getInstance("SHA-1").digest("$nowSeconds $sapisid $origin".toByteArray())
        return "SAPISIDHASH ${nowSeconds}_" + digest.joinToString("") { "%02x".format(it) }
    }

    internal fun parse(root: JSONObject): Page {
        val items = ArrayList<MediaItemModel>()
        var continuation: String? = null
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("videoRenderer")?.let { v -> video(v)?.also { captureFeedback(it.id, v); syncProgress(it, v) }?.let(items::add) }
                    node.optJSONObject("gridVideoRenderer")?.let { g -> video(g)?.also { syncProgress(it, g) }?.let(items::add) }
                    node.optJSONObject("compactVideoRenderer")?.let { c -> video(c)?.also { syncProgress(it, c) }?.let(items::add) }
                    node.optJSONObject("lockupViewModel")?.let { l -> lockup(l)?.also { captureFeedback(it.id, l); syncProgress(it, l) }?.let(items::add) }
                    node.optJSONObject("playlistPanelVideoRenderer")?.let { playlistPanelVideo(it)?.let(items::add) }
                    node.optJSONObject("continuationItemRenderer")?.let {
                        continuation = it.optJSONObject("continuationEndpoint")
                            ?.optJSONObject("continuationCommand")?.optString("token")?.takeIf { t -> t.isNotEmpty() }
                    }
                    node.keys().forEach { key ->
                        if (key != "videoRenderer" && key != "gridVideoRenderer" && key != "compactVideoRenderer" &&
                            key != "lockupViewModel" && key != "playlistPanelVideoRenderer") walk(node.opt(key))
                    }
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }
        walk(root)
        return Page(items.distinctBy { it.id }, continuation)
    }

    /**
     * Resume sync: signed-in feeds and history mark each video with how much of it the account has
     * watched (the red bar under the thumbnail, from any device). That place is merged into this
     * device's resume points, so a video left on the TV or a computer continues here.
     */
    private fun syncProgress(item: MediaItemModel, node: JSONObject) {
        if (item.isLive || !GoogleAccount.isSignedIn()) return
        val percent = watchedPercent(node) ?: return
        WatchPositions.mergeRemote(item.id, percent, item.durationMs)
    }

    /**
     * The watched share (0..100) in a video's thumbnail overlays: `percentDurationWatched` of the
     * classic renderers, or `startPercent` of the newer lockup's progress bar. Null when there is none.
     */
    internal fun watchedPercent(node: Any?): Int? {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("thumbnailOverlayResumePlaybackRenderer")?.let { r ->
                    if (r.has("percentDurationWatched")) return r.optInt("percentDurationWatched")
                }
                node.optJSONObject("thumbnailOverlayProgressBarViewModel")?.let { p ->
                    if (p.has("startPercent")) return p.optInt("startPercent")
                }
                for (key in node.keys()) watchedPercent(node.opt(key))?.let { return it }
            }
            is JSONArray -> for (i in 0 until node.length()) watchedPercent(node.opt(i))?.let { return it }
        }
        return null
    }

    internal fun text(node: JSONObject?): String {
        node ?: return ""
        node.optString("simpleText").takeIf { it.isNotEmpty() }?.let { return it }
        val runs = node.optJSONArray("runs") ?: return ""
        return (0 until runs.length()).joinToString("") { runs.getJSONObject(it).optString("text") }
    }

    internal fun parseRelativeTime(text: String): Long {
        if (text.isBlank()) return 0L
        val now = System.currentTimeMillis()
        val clean = text.lowercase().trim()
        val num = Regex("""\d+""").find(clean)?.value?.toLongOrNull() ?: return now
        return when {
            clean.contains("second") -> now - num * 1000L
            clean.contains("minute") -> now - num * 60 * 1000L
            clean.contains("hour") -> now - num * 3600 * 1000L
            clean.contains("day") -> now - num * 86400 * 1000L
            clean.contains("week") -> now - num * 7 * 86400 * 1000L
            clean.contains("month") -> now - num * 30 * 86400 * 1000L
            clean.contains("year") -> now - num * 365 * 86400 * 1000L
            else -> now
        }
    }

    private fun video(v: JSONObject): MediaItemModel? {
        val id = v.optString("videoId").takeIf { it.length == 11 } ?: return null
        val durationText = text(v.optJSONObject("lengthText"))
        val seconds = parseDuration(durationText)
        val live = durationText.isEmpty()
        if (!live && seconds in 1..60) return null // Shorts belong to the Shorts tab
        val owner = v.optJSONObject("ownerText") ?: v.optJSONObject("longBylineText") ?: v.optJSONObject("shortBylineText")
        val runs = owner?.optJSONArray("runs")?.optJSONObject(0)?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
        val canonical = runs?.optString("canonicalBaseUrl").orEmpty()
        val browseId = runs?.optString("browseId").orEmpty()
        val channelUrl = when {
            canonical.startsWith("/") -> "https://www.youtube.com$canonical"
            canonical.isNotEmpty() -> canonical
            browseId.isNotEmpty() -> "https://www.youtube.com/channel/$browseId"
            else -> ""
        }
        val avatar = lastThumbnail(v.optJSONObject("channelThumbnailSupportedRenderers")
            ?.optJSONObject("channelThumbnailWithLinkRenderer")?.optJSONObject("thumbnail"))
            .ifEmpty { lastThumbnail(v.optJSONObject("channelThumbnail")) }
            .ifEmpty { lastThumbnail(v.optJSONObject("channelAvatar")) }
        val published = text(v.optJSONObject("publishedTimeText"))
        return build(
            id = id,
            title = text(v.optJSONObject("title")),
            channel = text(owner),
            thumbnail = lastThumbnail(v.optJSONObject("thumbnail")),
            avatar = avatar,
            seconds = seconds,
            views = text(v.optJSONObject("shortViewCountText") ?: v.optJSONObject("viewCountText")),
            published = published,
            channelUrl = channelUrl,
            live = live,
            publishedAtMs = parseRelativeTime(published)
        )
    }

    /** The newer "lockup" layout used by some home feeds. */
    private fun lockup(l: JSONObject): MediaItemModel? {
        if (l.optString("contentType") != "LOCKUP_CONTENT_TYPE_VIDEO") return null
        val id = l.optString("contentId").takeIf { it.length == 11 } ?: return null
        val meta = l.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
        val title = meta?.optJSONObject("title")?.optString("content").orEmpty()
        val rows = meta?.optJSONObject("metadata")?.optJSONObject("contentMetadataViewModel")?.optJSONArray("metadataRows")
        val lines = ArrayList<String>()
        if (rows != null) for (i in 0 until rows.length()) {
            val parts = rows.getJSONObject(i).optJSONArray("metadataParts") ?: continue
            for (j in 0 until parts.length()) {
                parts.getJSONObject(j).optJSONObject("text")?.optString("content")?.let(lines::add)
            }
        }
        val thumbView = l.optJSONObject("contentImage")?.optJSONObject("thumbnailViewModel")
        val thumbs = thumbView?.optJSONObject("image")?.optJSONArray("sources")
        val thumbnail = thumbs?.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
        // The duration (or "LIVE") is a badge on the thumbnail.
        val badges = ArrayList<String>()
        fun collectBadges(o: Any?) {
            when (o) {
                is JSONObject -> {
                    o.optJSONObject("thumbnailBadgeViewModel")?.optString("text")?.takeIf { it.isNotEmpty() }?.let(badges::add)
                    o.keys().forEach { collectBadges(o.opt(it)) }
                }
                is JSONArray -> for (i in 0 until o.length()) collectBadges(o.opt(i))
            }
        }
        collectBadges(thumbView?.optJSONArray("overlays"))
        val durationText = badges.firstOrNull { DURATION.matches(it.trim()) }.orEmpty()
        val live = durationText.isEmpty() && badges.any { it.equals("LIVE", ignoreCase = true) }
        val seconds = parseDuration(durationText)
        if (!live && seconds in 1..60) return null // Shorts belong to the Shorts tab
        // The channel picture and link sit on the avatar next to the title.
        val decorated = meta?.optJSONObject("image")?.optJSONObject("decoratedAvatarViewModel")
        val avatarSources = decorated?.optJSONObject("avatar")?.optJSONObject("avatarViewModel")
            ?.optJSONObject("image")?.optJSONArray("sources")
        val avatar = avatarSources?.optJSONObject(avatarSources.length() - 1)?.optString("url").orEmpty()
            .let { if (it.startsWith("//")) "https:$it" else it }
        val browse = decorated?.optJSONObject("rendererContext")?.optJSONObject("commandContext")
            ?.optJSONObject("onTap")?.optJSONObject("innertubeCommand")?.optJSONObject("browseEndpoint")
            ?: channelBrowseIn(rows)
        val canonical = browse?.optString("canonicalBaseUrl").orEmpty()
        val browseId = browse?.optString("browseId").orEmpty()
        val channelUrl = when {
            browseId.startsWith("UC") -> "https://www.youtube.com/channel/$browseId"
            canonical.startsWith("/") -> "https://www.youtube.com$canonical"
            else -> ""
        }
        val published = lines.getOrNull(2).orEmpty()
        // Related lists write the views as a bare "9.4M".
        val views = lines.getOrNull(1).orEmpty().let { v -> if (v.isNotEmpty() && v.last().isLetterOrDigit() && !v.contains(' ')) "$v views" else v }
        return build(
            id = id, title = title, channel = lines.firstOrNull().orEmpty(), thumbnail = thumbnail,
            avatar = avatar, seconds = seconds,
            views = views, published = published,
            channelUrl = channelUrl, live = live,
            publishedAtMs = parseRelativeTime(published)
        )
    }

    /** The channel link on the channel name in a lockup's metadata rows, when the avatar has none. */
    private fun channelBrowseIn(rows: JSONArray?): JSONObject? {
        fun find(o: Any?): JSONObject? {
            when (o) {
                is JSONObject -> {
                    o.optJSONObject("browseEndpoint")?.takeIf { it.optString("browseId").startsWith("UC") }?.let { return it }
                    for (k in o.keys()) find(o.opt(k))?.let { return it }
                }
                is JSONArray -> for (i in 0 until o.length()) find(o.opt(i))?.let { return it }
            }
            return null
        }
        return find(rows)
    }

    private fun playlistPanelVideo(p: JSONObject): MediaItemModel? {
        val id = p.optString("videoId").takeIf { it.length == 11 } ?: return null
        val durationText = text(p.optJSONObject("lengthText"))
        val owner = p.optJSONObject("shortBylineText") ?: p.optJSONObject("longBylineText")
        return build(
            id = id,
            title = text(p.optJSONObject("title")),
            channel = text(owner),
            thumbnail = lastThumbnail(p.optJSONObject("thumbnail")),
            avatar = "",
            seconds = parseDuration(durationText),
            views = "",
            published = "",
            channelUrl = "",
            live = durationText.isEmpty(),
            publishedAtMs = 0L
        ).copy(contentType = MediaContentType.MUSIC_TRACK)
    }

    internal fun build(
        id: String, title: String, channel: String, thumbnail: String, avatar: String,
        seconds: Long, views: String, published: String, channelUrl: String, live: Boolean,
        publishedAtMs: Long = 0L
    ) = MediaItemModel(
        id = id,
        title = title,
        artistOrChannel = channel,
        audioUrl = "",
        videoUrl = "",
        artworkUrl = thumbnail.ifEmpty { "https://i.ytimg.com/vi/$id/hqdefault.jpg" },
        durationMs = seconds * 1000L,
        dominantColor = Color(0xFF6C5CE7),
        secondaryColor = Color(0xFFFF7675),
        viewsOrPlays = views,
        contentType = MediaContentType.YOUTUBE_VIDEO,
        channelAvatarUrl = avatar,
        publishDate = published,
        sourceUrl = "https://www.youtube.com/watch?v=$id",
        channelUrl = channelUrl,
        publishedAtMs = publishedAtMs,
        isLive = live
    )

    internal fun lastThumbnail(node: JSONObject?): String {
        val list = node?.optJSONArray("thumbnails") ?: return ""
        return list.optJSONObject(list.length() - 1)?.optString("url").orEmpty()
            .let { if (it.startsWith("//")) "https:$it" else it }
    }

    internal fun parseDuration(text: String): Long {
        val clean = text.trim()
        if (clean.isEmpty()) return 0L
        val match = DURATION.find(clean)?.value ?: return 0L
        return runCatching {
            match.split(':').fold(0L) { acc, part -> acc * 60 + part.trim().toLong() }
        }.getOrDefault(0L)
    }
}
