package com.blackout.gallery

import com.blackout.gallery.data.AutoClean
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Feature: clean new photos automatically.
 * Only photos that arrive after the switch is turned on are touched, and each is tried once.
 */
class AutoCleanTest {
    @Test
    fun photosAlreadyOnThePhoneAreLeftAlone() {
        assertEquals(emptyList<Long>(), AutoClean.newer(listOf(3, 5, 9), after = 9))
    }

    @Test
    fun onlyNewerPhotosAreChosenOldestFirst() {
        assertEquals(listOf(10L, 12L), AutoClean.newer(listOf(12, 4, 10, 9), after = 9))
    }

    @Test
    fun markMovesPastEveryPhotoTried() {
        assertEquals(12L, AutoClean.mark(9, listOf(10, 12, 11)))
    }

    @Test
    fun markNeverMovesBack() {
        assertEquals(9L, AutoClean.mark(9, emptyList()))
        assertEquals(9L, AutoClean.mark(9, listOf(2, 3)))
    }
}
