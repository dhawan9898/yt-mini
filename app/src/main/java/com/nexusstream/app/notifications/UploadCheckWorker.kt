package com.nexusstream.app.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.nexusstream.app.data.AppSettings
import com.nexusstream.app.data.GoogleAccount
import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.data.NotifyLevel
import com.nexusstream.app.data.YouTubeRepository

/**
 * Periodically checks subscribed channels' public RSS feeds and notifies about new uploads,
 * according to each channel's bell level. New videos also land in the in-app notification inbox.
 */
class UploadCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        LibraryRepository.init(context)
        AppSettings.init(context)
        if (!LibraryRepository.notificationsEnabled.value) return Result.success()
        // With no screen open nobody else loads the sign-in. Without it the check still works, signed out.
        runCatching { GoogleAccount.init(context) }

        val subs = LibraryRepository.subscriptions.value.filter { it.notifyLevel != NotifyLevel.NONE }
        if (subs.isEmpty()) return Result.success()

        val feed = YouTubeRepository.subscriptionFeed(subs, refresh = true).getOrNull()
            ?: return Result.retry()

        val now = System.currentTimeMillis()
        val notified = NotifiedUploads.fromJson(LibraryRepository.loadBlob(NOTIFIED_KEY))
        val plans = UploadNotifications.select(subs, feed, now, notified, UploadNotifications.FIRST_NOTICE_MAX_AGE_MS)
        if (plans.isNotEmpty()) LibraryRepository.saveBlob(NOTIFIED_KEY, notified.record(plans, now).toJson())
        for (plan in plans) {
            plan.videos.forEach { NotificationHelper.notifyUpload(context, plan.channel.name, it) }
            LibraryRepository.addToInbox(plan.videos)
            LibraryRepository.markNotified(plan.channel.name, plan.videos.maxOf { it.publishedAtMs })
        }
        return Result.success()
    }

    private companion object {
        const val NOTIFIED_KEY = "notified_uploads"
    }
}
