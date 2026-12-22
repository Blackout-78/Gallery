package com.blackout.gallery.data

import android.content.Context
import android.provider.MediaStore
import com.blackout.gallery.GalleryApp
import com.blackout.gallery.hasRead
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/**
 * Removes hidden info from photos that arrive after the switch is turned on. Standard cleaning, no box:
 * it only runs when "Allow changes without asking" is on, so Android never needs to ask in the background.
 * Photos already on the phone are never touched. Nothing is logged.
 */
object AutoClean {
    private val lock = Mutex()
    private var pending: Job? = null

    /** Ids newer than [after], oldest first. */
    fun newer(ids: List<Long>, after: Long): List<Long> = ids.filter { it > after }.sorted()

    /** The new mark once [seen] photos were tried: it never moves back. */
    fun mark(after: Long, seen: List<Long>): Long = maxOf(after, seen.maxOrNull() ?: after)

    /** Turns the switch on. Photos already here stay as they are; only later ones are cleaned. */
    fun turnOn(context: Context) {
        val app = context.applicationContext
        GalleryApp.appScope.launch {
            Prefs.autoCleanMark = withContext(Dispatchers.IO) { topPhotoId(app) }
            Prefs.autoClean = true
        }
    }

    /** Waits a few seconds so a burst of new photos is cleaned in one go (and the camera finishes saving). */
    fun runSoon(context: Context) {
        if (!Prefs.autoClean) return
        val app = context.applicationContext
        pending?.cancel()
        pending = GalleryApp.appScope.launch {
            delay(4000)
            runNow(app)
        }
    }

    private suspend fun runNow(context: Context) {
        if (!Prefs.autoClean || !MediaAccess.canSkipAsking(context) || !hasRead(context) || !lock.tryLock()) return
        try {
            GalleryState.reload(context)
            val photos = GalleryState.items.filter { !it.isVideo }
            val fresh = newer(photos.map { it.id }, Prefs.autoCleanMark)
            if (fresh.isEmpty()) return
            val todo = photos.filter { it.id in fresh }
            // Only photos that really carry hidden info are rewritten.
            val dirty = withContext(Dispatchers.IO) { todo.filter { runCatching { Privacy.read(context, it).isNotEmpty() }.getOrDefault(false) } }
            if (dirty.isNotEmpty()) Privacy.cleanPhotos(context, dirty, maximum = false, scrub = false) { _, _, _ -> }
            // Each new photo is tried once. A cleaned HEIC comes back as a new JPEG with nothing left to clean, so there is no loop.
            Prefs.autoCleanMark = mark(Prefs.autoCleanMark, fresh)
        } catch (_: Exception) {
        } finally {
            lock.unlock()
        }
    }

    private fun topPhotoId(context: Context): Long =
        context.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.MediaColumns._ID), null, null, "_id DESC")
            ?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L
}
