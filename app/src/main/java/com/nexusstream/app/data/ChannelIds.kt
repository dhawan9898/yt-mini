package com.nexusstream.app.data

import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * `@handle` (and other non-id) channel links resolved to their `UC…` channel id, remembered on
 * disk. A handle never changes owner in practice, so each one is asked of the website once; after
 * that, handle channels can use the free public feeds and the batched API calls that need an id.
 */
object ChannelIds {
    private val CHANNEL_ID = Regex("""/channel/(UC[\w-]{22})""")
    private const val DISK_KEY = "channel_ids"
    private const val MAX_ENTRIES = 1_000

    private val known = ConcurrentHashMap<String, String>()
    @Volatile private var loaded = false

    /** The id inside [channelUrl] when it has one, without any request. */
    fun idInUrl(channelUrl: String): String? = CHANNEL_ID.find(channelUrl)?.groupValues?.get(1)

    internal fun key(channelUrl: String): String =
        channelUrl.trim().substringAfter("youtube.com", channelUrl.trim()).trimEnd('/').lowercase()

    /** A remembered id for [channelUrl] (no request); null when it is not known yet. */
    fun cached(channelUrl: String): String? {
        idInUrl(channelUrl)?.let { return it }
        load()
        return known[key(channelUrl)]
    }

    /**
     * The `UC…` id of [channelUrl], asking [resolve] (the website's resolve_url) only the first
     * time for a handle. Blocks; call from an IO thread.
     */
    fun resolve(channelUrl: String, resolve: (String) -> String?): String? {
        if (channelUrl.isBlank()) return null
        cached(channelUrl)?.let { return it }
        val id = resolve(channelUrl)?.takeIf { it.startsWith("UC") } ?: return null
        remember(channelUrl, id)
        return id
    }

    internal fun remember(channelUrl: String, id: String) {
        load()
        if (known.size >= MAX_ENTRIES) known.clear()
        known[key(channelUrl)] = id
        save()
    }

    private fun load() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            DiskCache.read(DISK_KEY, Long.MAX_VALUE)?.let { text ->
                runCatching {
                    val o = JSONObject(text)
                    o.keys().forEach { k -> o.optString(k).takeIf { it.startsWith("UC") }?.let { known[k] = it } }
                }
            }
            loaded = true
        }
    }

    private fun save() {
        val snapshot = JSONObject(known.toMap() as Map<*, *>).toString()
        DiskCache.write(DISK_KEY, snapshot)
    }

    /** For tests. */
    internal fun resetForTest() {
        known.clear()
        loaded = false
    }
}
