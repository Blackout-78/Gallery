package com.blackout.gallery

import com.blackout.gallery.data.Shortcuts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Feature: pin a photo or an album to the home screen.
 * A photo and an album can have the same number, so their shortcut names must never match,
 * and only a real album shortcut may open an album.
 */
class ShortcutsTest {
    @Test
    fun photoAndAlbumNamesNeverMatch() {
        assertNotEquals(Shortcuts.photoName(42), Shortcuts.albumName(42))
    }

    @Test
    fun sameItemKeepsTheSameName() {
        assertEquals(Shortcuts.albumName(-7), Shortcuts.albumName(-7))
        assertEquals(Shortcuts.photoName(9), Shortcuts.photoName(9))
    }

    @Test
    fun opensTheAlbumFromAnAlbumShortcut() {
        assertEquals(123L, Shortcuts.albumToOpen(Shortcuts.ACTION_ALBUM, 123L, true))
    }

    @Test
    fun albumIdsCanBeNegative() {
        // Android makes album numbers from the folder path, so they can be below zero.
        assertEquals(-55L, Shortcuts.albumToOpen(Shortcuts.ACTION_ALBUM, -55L, true))
    }

    @Test
    fun ignoresOtherActionsAndMissingNumbers() {
        assertNull(Shortcuts.albumToOpen("android.intent.action.VIEW", 123L, true))
        assertNull(Shortcuts.albumToOpen(null, 123L, true))
        assertNull(Shortcuts.albumToOpen(Shortcuts.ACTION_ALBUM, 0L, false))
    }
}
