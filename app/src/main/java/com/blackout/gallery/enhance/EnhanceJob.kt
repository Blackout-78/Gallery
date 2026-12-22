package com.blackout.gallery.enhance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.blackout.gallery.GalleryApp
import com.blackout.gallery.data.GalleryState
import com.blackout.gallery.data.MediaItem
import com.blackout.gallery.data.Privacy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One Enhance at a time. It runs on the app's own scope, so leaving the screen does not stop it:
 * if nobody is looking when it finishes, the copy is saved by itself.
 */
object EnhanceJob {
    sealed interface Status {
        data object Idle : Status
        data class Working(val itemId: Long, val progress: Float) : Status
        data class Done(val itemId: Long, val bitmap: Bitmap) : Status
        data class Failed(val itemId: Long, val message: String) : Status
    }

    var status: Status by mutableStateOf(Status.Idle)
        private set

    /** True while the Enhance screen is open. */
    var watching = false

    private var job: Job? = null

    /** The size of a picture in pixels without loading it, or null if it can't be read. */
    fun sizeOf(context: Context, item: MediaItem): Pair<Int, Int>? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(item.uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth > 0 && o.outHeight > 0) o.outWidth to o.outHeight else null
    }.getOrNull()

    fun start(context: Context, item: MediaItem, scale: Int, art: Boolean, clean: Int) {
        if (status is Status.Working) return
        val app = context.applicationContext
        status = Status.Working(item.id, 0f)
        job = GalleryApp.appScope.launch {
            val result = runCatching {
                val source = withContext(Dispatchers.IO) { Privacy.decode(app, item.uri, 8192) }
                try {
                    Upscaler.run(app, source, scale, art, clean) { p -> status = Status.Working(item.id, p) }
                } finally {
                    source.recycle()
                }
            }
            if (!isActive) { status = Status.Idle; return@launch }
            val bitmap = result.getOrNull()
            status = when {
                result.isFailure -> Status.Failed(item.id, "Couldn't enhance this picture")
                bitmap == null -> Status.Idle
                else -> Status.Done(item.id, bitmap)
            }
            if (bitmap != null && !watching) {
                val ok = saveCopy(app, item, bitmap)
                clear()
                Toast.makeText(app, if (ok) "Enhanced copy saved" else "Couldn't save the enhanced copy", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun stop() { job?.cancel() }

    /** Frees the result. */
    fun clear() {
        (status as? Status.Done)?.bitmap?.recycle()
        status = Status.Idle
    }

    /** Saves a new photo next to the original. The original is never touched. */
    suspend fun saveCopy(context: Context, item: MediaItem, bitmap: Bitmap): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val folder = item.relPath.ifBlank { "Pictures/Gallery Enhanced/" }.let { if (it.endsWith("/")) it else "$it/" }
            val name = item.name.substringBeforeLast('.') + "_enhanced_" + System.currentTimeMillis() / 1000 + ".jpg"
            Privacy.saveJpeg(context, bitmap, name, folder)
        }.isSuccess.also { if (it) GalleryState.refresh(context) }
    }
}
