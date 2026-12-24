package com.nexusstream.app.notifications

import com.nexusstream.app.data.LibraryRepository.ChannelSub
import com.nexusstream.app.data.NotifyLevel
import com.nexusstream.app.model.MediaItemModel
import org.json.JSONArray
import org.json.JSONObject

/** New uploads of one channel that should produce notifications. [seenIds] are all the new ones, shown or not. */
data class UploadPlan(
    val channel: ChannelSub,
    val videos: List<MediaItemModel>,
    val seenIds: List<String> = videos.map { it.id }
)

/**
 * What has been notified already. Publish times of the signed-in feed come from texts like
 * "2 hours ago" and move on every check, so videos are remembered by id.
 */
data class NotifiedUploads(
    val ids: List<String> = emptyList(),
    /** Channel name -> when it last produced a notification (the phone's clock). */
    val times: Map<String, Long> = emptyMap()
) {
    fun record(plans: List<UploadPlan>, nowMs: Long): NotifiedUploads = NotifiedUploads(
        ids = (ids + plans.flatMap { it.seenIds }).distinct().takeLast(MAX_IDS),
        times = times + plans.associate { it.channel.name to nowMs }
    )

    fun toJson(): String = JSONObject()
        .put("ids", JSONArray(ids))
        .put("times", JSONObject().also { o -> times.forEach { (name, at) -> o.put(name, at) } })
        .toString()

    companion object {
        private const val MAX_IDS = 1000

        fun fromJson(text: String?): NotifiedUploads {
            if (text == null) return NotifiedUploads()
            return runCatching {
                val root = JSONObject(text)
                val ids = root.optJSONArray("ids") ?: JSONArray()
                val times = root.optJSONObject("times") ?: JSONObject()
                NotifiedUploads(
                    ids = (0 until ids.length()).map { ids.getString(it) },
                    times = times.keys().asSequence().associateWith { times.getLong(it) }
                )
            }.getOrDefault(NotifiedUploads())
        }
    }
}

/** Decides which new uploads to notify about. Pure logic, no Android. */
object UploadNotifications {
    /** Personalized channels notify at most once per this interval. */
    const val PERSONALIZED_MIN_GAP_MS = 12 * 60 * 60 * 1000L
    /** Never notify about more than this many videos of one channel in one check. */
    const val MAX_PER_CHANNEL = 3
    /** A channel that has never notified starts from recent uploads, not from everything since subscribing. */
    const val FIRST_NOTICE_MAX_AGE_MS = 48 * 60 * 60 * 1000L

    /**
     * For every subscription (except those set to None): the videos from [feed] published after
     * both the last time the channel was opened and the last notification.
     *  - ALL: up to [MAX_PER_CHANNEL] newest uploads.
     *  - PERSONALIZED: only the newest upload, and not more often than [PERSONALIZED_MIN_GAP_MS].
     * Videos are returned newest first. Channels without anything new are omitted.
     */
    fun select(
        subs: List<ChannelSub>,
        feed: List<MediaItemModel>,
        nowMs: Long,
        notified: NotifiedUploads = NotifiedUploads(),
        firstNoticeMaxAgeMs: Long = Long.MAX_VALUE
    ): List<UploadPlan> {
        val done = notified.ids.toHashSet()
        return subs.filter { it.notifyLevel != NotifyLevel.NONE }.mapNotNull { sub ->
            val oldest = if (sub.lastNotifiedMs == 0L && firstNoticeMaxAgeMs < nowMs) nowMs - firstNoticeMaxAgeMs else 0L
            val baseline = maxOf(sub.lastSeenMs, sub.lastNotifiedMs, oldest)
            val fresh = feed
                .filter { video -> video.id !in done && belongsTo(sub, video) && video.publishedAtMs > baseline }
                .sortedByDescending { it.publishedAtMs }
            if (fresh.isEmpty()) return@mapNotNull null

            when (sub.notifyLevel) {
                NotifyLevel.ALL -> UploadPlan(sub, fresh.take(MAX_PER_CHANNEL), fresh.map { it.id })
                NotifyLevel.PERSONALIZED -> {
                    // The gap counts from the last notification, not from that video's publish time.
                    val last = notified.times[sub.name] ?: sub.lastNotifiedMs
                    if (nowMs - last >= PERSONALIZED_MIN_GAP_MS) UploadPlan(sub, fresh.take(1), fresh.map { it.id }) else null
                }
                NotifyLevel.NONE -> null
            }
        }
    }

    private fun belongsTo(sub: ChannelSub, video: MediaItemModel): Boolean =
        (sub.channelUrl.isNotBlank() && video.channelUrl == sub.channelUrl) || video.artistOrChannel == sub.name
}
