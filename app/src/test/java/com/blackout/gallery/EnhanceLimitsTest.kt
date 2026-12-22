package com.blackout.gallery

import com.blackout.gallery.enhance.EnhanceLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Feature: Enhance only takes pictures a phone can finish in reasonable time. */
class EnhanceLimitsTest {
    @Test
    fun smallPictureFitsBothSizes() {
        assertTrue(EnhanceLimits.fits(256, 256, 4))
        assertNull(EnhanceLimits.problem(256, 256, 2))
    }

    @Test
    fun fourTimesNeedsASmallerPictureThanTwoTimes() {
        assertFalse(EnhanceLimits.fits(1400, 1000, 4))
        assertTrue(EnhanceLimits.fits(1400, 1000, 2))
        assertEquals("4x works up to 1 MP. This picture is 1.4 MP. Use 2x.", EnhanceLimits.problem(1400, 1000, 4))
    }

    @Test
    fun cameraPhotoIsTooBigAndToldToCrop() {
        assertFalse(EnhanceLimits.fits(4000, 3000, 2))
        assertEquals("Enhance works on pictures up to 1.5 MP. This one is 12.0 MP. Crop it first.", EnhanceLimits.problem(4000, 3000, 2))
    }

    @Test
    fun hugePixelCountDoesNotOverflow() {
        assertFalse(EnhanceLimits.fits(100000, 100000, 2))
    }
}
