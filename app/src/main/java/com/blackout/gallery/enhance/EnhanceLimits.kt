package com.blackout.gallery.enhance

import java.util.Locale

/** How big a picture Enhance takes. The work grows with the pixels, so a phone camera photo is too big. */
object EnhanceLimits {
    const val MAX_2X = 1_500_000L
    const val MAX_4X = 1_000_000L

    fun fits(width: Int, height: Int, scale: Int): Boolean =
        width.toLong() * height <= if (scale == 4) MAX_4X else MAX_2X

    /** What to tell the person when the picture is too big, or null when it fits. */
    fun problem(width: Int, height: Int, scale: Int): String? {
        val mp = String.format(Locale.US, "%.1f", width.toLong() * height / 1_000_000.0)
        return when {
            fits(width, height, scale) -> null
            scale == 4 && fits(width, height, 2) -> "4x works up to 1 MP. This picture is $mp MP. Use 2x."
            else -> "Enhance works on pictures up to 1.5 MP. This one is $mp MP. Crop it first."
        }
    }
}
