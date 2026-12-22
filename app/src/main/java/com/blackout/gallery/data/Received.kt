package com.blackout.gallery.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns

/** A picture another app (like File Manager) shared or opened by a file address instead of a media address. */
object Received {
    /** A safe file name from what the sender called it: no folders, none of the characters Android rejects. */
    fun fileName(given: String?, mime: String?): String {
        val base = (given ?: "").substringAfterLast('/').substringAfterLast('\\').trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (base.isNotEmpty() && base != "." && base != "..") return base
        val ext = when (mime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            else -> "jpg"
        }
        return "Received.$ext"
    }

    /**
     * The media id to show for [uri]. A picture already in the phone's media list is used as it is;
     * any other is copied into Pictures/Received first so Gallery can list it. Null if it cannot be read.
     */
    fun idFor(context: Context, uri: Uri): Long? {
        if (uri.authority == "media") return runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it > 0 }
        val resolver = context.contentResolver
        val mime = resolver.getType(uri)?.takeIf { it.startsWith("image/") } ?: return null
        val given = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName(given, mime))
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Received/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val made = runCatching {
            resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
        }.getOrNull() ?: return null
        val copied = runCatching {
            resolver.openInputStream(uri)?.use { input -> resolver.openOutputStream(made)?.use { input.copyTo(it) } } != null
        }.getOrDefault(false)
        if (!copied) {
            runCatching { resolver.delete(made, null, null) }
            return null
        }
        runCatching { resolver.update(made, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) }
        return runCatching { ContentUris.parseId(made) }.getOrNull()
    }
}
