package com.blackout.gallery.data

/**
 * Which photos the viewer swipes through when another app (like Camera) opens one.
 * Never waits for the full photo list: if it isn't loaded yet, the photo shows on its own at once,
 * and its album fills in when the list is ready.
 */
object OpenOrder {
    data class Entry(val id: Long, val albumId: Long, val taken: Long)

    fun ids(requested: Entry, library: List<Entry>): List<Long> {
        val album = library.filter { it.albumId == requested.albumId }
        if (album.none { it.id == requested.id }) return listOf(requested.id)
        return album.sortedByDescending { it.taken }.map { it.id }
    }
}
