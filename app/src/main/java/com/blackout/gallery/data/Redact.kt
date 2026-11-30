package com.blackout.gallery.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import java.io.ByteArrayOutputStream

/** Black bars burned into a photo. The saved file replaces the original. */
object Redact {
    /**
     * Paints solid black over the bars. [bars] are shares of the whole photo ([fullW] by [fullH]);
     * [out] is a crop of it starting at ([offX], [offY]). Run this last, after any color change, so the bars stay pure black.
     */
    fun burn(out: Bitmap, bars: List<Bar>, fullW: Int, fullH: Int, offX: Int, offY: Int) {
        val canvas = Canvas(out)
        val paint = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL; isAntiAlias = false }
        RedactMath.toPixels(bars, fullW, fullH).forEach {
            canvas.drawRect((it.l - offX).toFloat(), (it.t - offY).toFloat(), (it.r - offX).toFloat(), (it.b - offY).toFloat(), paint)
        }
    }

    /** Writes the picture over the original file as a clean JPEG. Returns anything the check afterwards still finds in it. */
    fun replace(context: Context, uri: Uri, bitmap: Bitmap): List<String> {
        val out = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)) { "Couldn't make the picture" }
        val raw = out.toByteArray()
        val bytes = Deep.strip(raw) ?: raw
        val resolver = context.contentResolver
        val before = resolver.openInputStream(uri)!!.use { it.readBytes() }
        try {
            resolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) }
        } catch (e: Exception) {
            // Put the original back if the write broke halfway.
            runCatching { resolver.openOutputStream(uri, "wt")!!.use { it.write(before) } }
            throw e
        }
        val saved = resolver.openInputStream(uri)!!.use { it.readBytes() }
        val found = mutableListOf<String>()
        if (!saved.contentEquals(bytes)) found += "saved file differs"
        Deep.scan(saved, "image/jpeg").forEach { found += it.title }
        return found
    }
}
