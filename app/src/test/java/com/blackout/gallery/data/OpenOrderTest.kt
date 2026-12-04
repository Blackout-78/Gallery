package com.blackout.gallery.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Bug: tapping the last-shot square in Camera opened Gallery slowly or not at all, because Gallery
 * waited for its whole photo list (and gave up if the new photo wasn't in it yet).
 */
class OpenOrderTest {
    private val shot = OpenOrder.Entry(id = 50, albumId = 1, taken = 5_000)

    @Test
    fun opensAtOnceBeforeThePhotoListHasLoaded() {
        assertEquals(listOf(50L), OpenOrder.ids(shot, emptyList()))
    }

    @Test
    fun opensAtOnceWhenTheListDoesNotHaveTheNewPhotoYet() {
        val old = listOf(OpenOrder.Entry(10, 1, 1_000), OpenOrder.Entry(11, 1, 2_000))
        assertEquals(listOf(50L), OpenOrder.ids(shot, old))
    }

    @Test
    fun swipesThroughItsAlbumNewestFirstOnceLoaded() {
        val library = listOf(
            OpenOrder.Entry(10, 1, 1_000), OpenOrder.Entry(50, 1, 5_000),
            OpenOrder.Entry(11, 1, 2_000), OpenOrder.Entry(99, 2, 9_000),
        )
        assertEquals(listOf(50L, 11L, 10L), OpenOrder.ids(shot, library))
    }
}
