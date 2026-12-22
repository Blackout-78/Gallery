package com.blackout.gallery.enhance

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Makes a picture sharper with a small AI model (Real-ESRGAN) that runs on the phone. Nothing leaves the phone. */
object Upscaler {
    init { System.loadLibrary("enhance") }

    /** The native code calls this after every tile. Return false to stop. */
    fun interface Progress { fun step(done: Int, total: Int): Boolean }

    private external fun nativeRun(assets: AssetManager, model: String, src: Bitmap, dst: Bitmap, scale: Int, clean: Int, tryGpu: Boolean, progress: Progress): Int

    /** The sharper picture, or null if the work was stopped. [scale] is 2 or 4. [clean] is 0 off, 1 light, 2 strong. */
    suspend fun run(context: Context, source: Bitmap, scale: Int, art: Boolean, clean: Int, onProgress: (Float) -> Unit): Bitmap? =
        withContext(Dispatchers.Default) {
            val job = coroutineContext[Job]!!
            val src = source.copy(Bitmap.Config.ARGB_8888, false)
            val out = Bitmap.createBitmap(src.width * scale, src.height * scale, Bitmap.Config.ARGB_8888)
            val code = try {
                nativeRun(context.assets, if (art) "enhance/art" else "enhance/photo", src, out, scale, clean, true) { done, total ->
                    onProgress(if (total == 0) 0f else done.toFloat() / total)
                    job.isActive
                }
            } finally {
                src.recycle()
            }
            when {
                code == 1 -> { out.recycle(); null }
                code < 0 -> { out.recycle(); throw IllegalStateException("Enhance failed ($code)") }
                else -> { if (source.hasAlpha()) restoreAlpha(source, out); out }
            }
        }

    /** The model only sees color, so transparent parts (PNG cut-outs) get their see-through back. */
    private fun restoreAlpha(source: Bitmap, out: Bitmap) {
        val alpha = Bitmap.createScaledBitmap(source, out.width, out.height, true)
        Canvas(out).drawBitmap(alpha, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        alpha.recycle()
    }
}
