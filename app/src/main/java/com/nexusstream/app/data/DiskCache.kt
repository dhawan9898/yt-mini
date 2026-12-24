package com.nexusstream.app.data

import android.content.Context
import java.io.File

/**
 * Small text snapshots in the app's cache folder (Home's first page, the subscriptions feed,
 * channel pictures), so a cold start shows the last content at once while the fresh copy loads,
 * and needs no requests for what is already known. Android may clear the folder at any time,
 * which is fine: every reader treats a missing snapshot as "load from the network".
 * Never throws; writes are atomic (temp file, then rename) so a crash never leaves half a file.
 */
object DiskCache {
    @Volatile private var dir: File? = null

    fun init(context: Context) {
        if (dir != null) return
        dir = runCatching { File(context.applicationContext.cacheDir, "snapshots").apply { mkdirs() } }.getOrNull()
    }

    /** For tests: a folder of their own. */
    internal fun initForTest(folder: File) {
        dir = folder.apply { mkdirs() }
    }

    private fun file(key: String): File? = dir?.let { File(it, key.replace(Regex("[^A-Za-z0-9_.-]"), "_") + ".json") }

    @Synchronized // two writers of one key shared the temp file, and half of each could be renamed in
    fun write(key: String, text: String) {
        val target = file(key) ?: return
        runCatching {
            val tmp = File(target.parentFile, target.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(target)) {
                target.delete()
                tmp.renameTo(target)
            }
        }
    }

    /** The snapshot for [key] if it is younger than [maxAgeMs]; null otherwise. */
    fun read(key: String, maxAgeMs: Long, now: Long = System.currentTimeMillis()): String? {
        val f = file(key) ?: return null
        return runCatching {
            if (!f.exists() || now - f.lastModified() > maxAgeMs) null else f.readText()
        }.getOrNull()
    }

    /** Removes every snapshot whose key starts with [prefix] (e.g. after signing out). */
    fun clear(prefix: String = "") {
        val folder = dir ?: return
        val safe = prefix.replace(Regex("[^A-Za-z0-9_.-]"), "_")
        runCatching { folder.listFiles()?.filter { it.name.startsWith(safe) }?.forEach { it.delete() } }
    }
}
