package com.blackout.gallery

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.blackout.gallery.data.GalleryState
import com.blackout.gallery.data.MediaItem
import com.blackout.gallery.data.Prefs
import com.blackout.gallery.data.Privacy
import com.blackout.gallery.ui.C
import com.blackout.gallery.ui.EmptyNote
import com.blackout.gallery.ui.GalleryTheme
import com.blackout.gallery.ui.MediaGrid
import com.blackout.gallery.ui.Selection
import com.blackout.gallery.ui.TitleBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lets another app (like Communications) pick a photo from Gallery.
 * Tap a photo to send it back. Hold to pick several, then tap Done.
 * Like Share, only cleaned copies leave Gallery: no location or other hidden info.
 */
class PickActivity : ComponentActivity() {
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ScreenGuard.apply(this)
        val type = intent.type.orEmpty()
        val wantVideo = type.startsWith("video/") || type.endsWith("/video")
        val wantImage = type.startsWith("image/") || type.endsWith("/image")
        val multiple = intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
        if (hasRead(this)) GalleryState.refresh(this)
        setContent {
            GalleryTheme {
                val selection = remember { Selection() }
                Column(Modifier.fillMaxSize().background(C.Bg).statusBarsPadding()) {
                    TitleBar(if (multiple) "Pick photos" else "Pick a photo", "Sent without hidden info", onBack = { finish() }) {
                        if (multiple && selection.active) TextButton(onClick = {
                            deliver(GalleryState.items.filter { it.id in selection.ids })
                        }) { Text("Done (${selection.ids.size})", color = C.AccentInk, fontWeight = FontWeight.SemiBold) }
                    }
                    val list = GalleryState.items.filter { (!wantImage || !it.isVideo) && (!wantVideo || it.isVideo) }
                    when {
                        !hasRead(this@PickActivity) -> EmptyNote("Open Gallery once and allow access to photos")
                        !GalleryState.loaded -> EmptyNote("Loading…")
                        list.isEmpty() -> EmptyNote("No photos yet")
                        else -> MediaGrid(list, true, selection, { deliver(listOf(it)) }, androidx.compose.ui.unit.Dp(16f))
                    }
                }
            }
        }
    }

    private fun deliver(items: List<MediaItem>) {
        if (busy || items.isEmpty()) return
        busy = true
        lifecycleScope.launch {
            val files = withContext(Dispatchers.IO) { items.mapNotNull { Privacy.shareCopy(this@PickActivity, it, Prefs.shareMax, Prefs.shareScrub) } }
            if (files.isEmpty()) {
                Toast.makeText(this@PickActivity, "Couldn't make a clean copy", Toast.LENGTH_SHORT).show()
                busy = false
                return@launch
            }
            val uris: List<Uri> = files.map { FileProvider.getUriForFile(this@PickActivity, "$packageName.files", it) }
            val result = Intent().setData(uris[0]).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            result.clipData = ClipData.newUri(contentResolver, "Picked", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
            setResult(RESULT_OK, result)
            finish()
        }
    }
}
