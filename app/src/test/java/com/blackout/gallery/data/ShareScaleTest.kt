package com.blackout.gallery.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Bug: tapping a photo in Gallery's picker looked ignored, because a huge photo was rebuilt at up to 8192 px
 * with no sign of progress. The picker now asks for a smaller copy, so the size limit must really apply.
 */
class ShareScaleTest {
    @Test
    fun bigPhotoIsShrunkToTheLimit() = assertEquals(0.5f, Privacy.scaleFor(8000, 6000, 4000), 0.0001f)

    @Test
    fun smallPhotoIsLeftAlone() = assertEquals(1f, Privacy.scaleFor(3000, 2000, 4096), 0.0001f)

    @Test
    fun tallPhotoUsesItsLongSide() = assertEquals(0.5f, Privacy.scaleFor(3000, 8192, 4096), 0.0001f)
}
