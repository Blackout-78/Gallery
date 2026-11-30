package com.blackout.gallery.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactMathTest {
    @Test fun roundsOutwardSoNothingPeeksOut() {
        val box = RedactMath.toPixels(listOf(Bar(0.25f, 0.5f, 0.75f, 0.625f)), 10, 10).single()
        assertEquals(PxBox(2, 5, 8, 7), box)
    }

    @Test fun stayInsidePhoto() {
        val box = RedactMath.toPixels(listOf(Bar.of(-0.5f, -0.5f, 1.5f, 1.5f)), 400, 300).single()
        assertEquals(PxBox(0, 0, 400, 300), box)
    }

    @Test fun anyCornerOrderWorks() {
        assertEquals(Bar.of(0.2f, 0.2f, 0.6f, 0.7f), Bar.of(0.6f, 0.7f, 0.2f, 0.2f))
    }

    @Test fun movingKeepsSizeAndStaysInside() {
        val m = Bar(0.5f, 0.5f, 0.7f, 0.6f).moved(0.9f, 0.9f)
        assertEquals(0.2f, m.r - m.l, 0.0001f)
        assertEquals(0.1f, m.b - m.t, 0.0001f)
        assertTrue(m.r <= 1f && m.b <= 1f)
    }

    @Test fun tapsAreTooSmallToKeep() {
        assertTrue(Bar(0.3f, 0.3f, 0.3f, 0.3f).isTiny())
    }
}
