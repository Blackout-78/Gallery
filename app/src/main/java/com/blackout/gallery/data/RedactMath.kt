package com.blackout.gallery.data

import kotlin.math.ceil
import kotlin.math.floor

/** A black bar, stored as a share of the photo (0 to 1) so it doesn't depend on screen size. */
data class Bar(val l: Float, val t: Float, val r: Float, val b: Float) {
    fun moved(dx: Float, dy: Float): Bar {
        val w = r - l
        val h = b - t
        val nl = (l + dx).coerceIn(0f, 1f - w)
        val nt = (t + dy).coerceIn(0f, 1f - h)
        return Bar(nl, nt, nl + w, nt + h)
    }

    fun isTiny() = r - l < 0.01f || b - t < 0.01f

    companion object {
        /** A bar between any two corners, in any order, kept inside the photo. */
        fun of(x1: Float, y1: Float, x2: Float, y2: Float) = Bar(
            minOf(x1, x2).coerceIn(0f, 1f), minOf(y1, y2).coerceIn(0f, 1f),
            maxOf(x1, x2).coerceIn(0f, 1f), maxOf(y1, y2).coerceIn(0f, 1f),
        )
    }
}

/** A box in real pixels. Right and bottom are exclusive. */
data class PxBox(val l: Int, val t: Int, val r: Int, val b: Int)

object RedactMath {
    /** Turns bars into pixel boxes. Rounds outward, so a bar never covers less than you drew. */
    fun toPixels(bars: List<Bar>, width: Int, height: Int): List<PxBox> = bars.map {
        PxBox(
            floor(it.l * width).toInt().coerceIn(0, width), floor(it.t * height).toInt().coerceIn(0, height),
            ceil(it.r * width).toInt().coerceIn(0, width), ceil(it.b * height).toInt().coerceIn(0, height),
        )
    }
}
