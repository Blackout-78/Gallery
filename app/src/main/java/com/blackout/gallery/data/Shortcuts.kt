package com.blackout.gallery.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Size
import android.widget.Toast
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.blackout.gallery.MainActivity
import com.blackout.gallery.R

/** Home-screen shortcuts to one photo or one album. Android asks you to confirm before it adds one. */
object Shortcuts {
    const val ACTION_ALBUM = "com.blackout.gallery.OPEN_ALBUM"
    const val EXTRA_ALBUM = "album_id"

    /** A photo and an album can share a number, so each kind gets its own name. */
    fun photoName(id: Long) = "photo-$id"
    fun albumName(id: Long) = "album-$id"

    /** The album a tapped shortcut should open, or null when the intent is not an album shortcut. */
    fun albumToOpen(action: String?, id: Long, hasId: Boolean): Long? = if (action == ACTION_ALBUM && hasId) id else null

    fun pinPhoto(context: Context, item: MediaItem) {
        val open = Intent(Intent.ACTION_VIEW).setDataAndType(item.uri, item.mime).setClass(context, MainActivity::class.java)
        pin(context, photoName(item.id), item.name, open, item, Prefs.isBlurred(item.albumId))
    }

    fun pinAlbum(context: Context, album: Album) {
        val open = Intent(ACTION_ALBUM).setClass(context, MainActivity::class.java).putExtra(EXTRA_ALBUM, album.id)
        pin(context, albumName(album.id), album.name, open, album.cover, Prefs.isBlurred(album.id))
    }

    private fun pin(context: Context, name: String, label: String, open: Intent, preview: MediaItem, hidePreview: Boolean) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            Toast.makeText(context, "Your home screen can't add shortcuts", Toast.LENGTH_SHORT).show()
            return
        }
        // A blurred (private) album never puts its pictures on the home screen: it gets the Gallery icon.
        val thumb = if (hidePreview) null else squareThumb(context, preview)
        val icon = if (thumb != null) IconCompat.createWithBitmap(thumb) else IconCompat.createWithResource(context, R.mipmap.ic_launcher)
        val info = ShortcutInfoCompat.Builder(context, name)
            .setShortLabel(label.take(24).ifBlank { "Gallery" })
            .setIcon(icon)
            .setIntent(open)
            .build()
        if (!ShortcutManagerCompat.requestPinShortcut(context, info, null)) {
            Toast.makeText(context, "Couldn't add the shortcut", Toast.LENGTH_SHORT).show()
        }
    }

    private fun squareThumb(context: Context, item: MediaItem): Bitmap? = runCatching {
        val b = context.contentResolver.loadThumbnail(item.uri, Size(192, 192), null)
        val s = minOf(b.width, b.height)
        Bitmap.createBitmap(b, (b.width - s) / 2, (b.height - s) / 2, s, s)
    }.getOrNull()
}
