package com.blackout.gallery.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blackout.gallery.data.MediaItem
import com.blackout.gallery.data.Privacy
import com.blackout.gallery.enhance.EnhanceJob
import com.blackout.gallery.enhance.EnhanceLimits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Makes a small or soft picture sharper and saves it as a new photo. The original is never changed. */
@Composable
fun EnhanceScreen(item: MediaItem, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember { mutableIntStateOf(2) }
    var art by remember { mutableStateOf(false) }
    var clean by remember { mutableIntStateOf(1) }
    var message by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var split by remember { mutableFloatStateOf(0.5f) }

    val before by produceState<Bitmap?>(null, item.id) {
        value = withContext(Dispatchers.IO) { runCatching { Privacy.decode(context, item.uri, 1600) }.getOrNull() }
    }
    val status = EnhanceJob.status.takeIf { s ->
        when (s) {
            is EnhanceJob.Status.Working -> s.itemId == item.id
            is EnhanceJob.Status.Done -> s.itemId == item.id
            is EnhanceJob.Status.Failed -> s.itemId == item.id
            else -> false
        }
    }
    val result = (status as? EnhanceJob.Status.Done)?.bitmap
    val after = remember(result) {
        result?.let { r ->
            val s = minOf(1f, 2048f / maxOf(r.width, r.height))
            if (s < 1f) Bitmap.createScaledBitmap(r, (r.width * s).roundToInt().coerceAtLeast(1), (r.height * s).roundToInt().coerceAtLeast(1), true) else r
        }
    }
    val working = status as? EnhanceJob.Status.Working

    DisposableEffect(item.id) {
        EnhanceJob.watching = true
        onDispose {
            EnhanceJob.watching = false
            // Leaving with a finished picture that wasn't saved frees it. A running job carries on and saves itself.
            if (EnhanceJob.status is EnhanceJob.Status.Done || EnhanceJob.status is EnhanceJob.Status.Failed) EnhanceJob.clear()
        }
    }
    LaunchedEffect(status) { if (status is EnhanceJob.Status.Failed) message = status.message }

    fun saveCopy() {
        val bitmap = result ?: run { message = "Tap Enhance first"; return }
        if (saving) return
        saving = true
        scope.launch {
            val ok = EnhanceJob.saveCopy(context, item, bitmap)
            saving = false
            Toast.makeText(context, if (ok) "Saved a sharper copy" else "Couldn't save the copy", Toast.LENGTH_SHORT).show()
            if (ok) { EnhanceJob.clear(); onClose() }
        }
    }

    fun enhance() {
        message = null
        val size = EnhanceJob.sizeOf(context, item)
        if (size == null) { message = "Couldn't read this picture"; return }
        val problem = EnhanceLimits.problem(size.first, size.second, scale)
        if (problem != null) { message = problem; return }
        EnhanceJob.clear()
        EnhanceJob.start(context, item, scale, art, clean)
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = C.Text) }
            Text("Enhance", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            Box(Modifier.clip(RoundedCornerShape(20.dp)).background(C.Accent).clickable { saveCopy() }.padding(horizontal = 16.dp, vertical = 9.dp)) {
                Text(if (saving) "Saving…" else "Save copy", color = C.OnAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            val b = before
            if (b == null) {
                Text("Loading…", color = C.Sub, fontSize = 14.sp)
            } else {
                BoxWithConstraints(Modifier.aspectRatio(b.width.toFloat() / b.height).clip(RoundedCornerShape(6.dp))) {
                    val widthPx = constraints.maxWidth.toFloat()
                    if (after != null) {
                        Image(after.asImageBitmap(), "After", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    }
                    Image(
                        b.asImageBitmap(), "Before",
                        Modifier.fillMaxSize().drawWithContent {
                            if (after == null) drawContent() else clipRect(right = size.width * split) { this@drawWithContent.drawContent() }
                        },
                        contentScale = ContentScale.FillBounds,
                    )
                    if (after != null) {
                        Box(
                            Modifier.fillMaxSize().pointerInput(after) {
                                detectDragGestures { change, drag ->
                                    change.consume()
                                    split = (split + drag.x / widthPx).coerceIn(0f, 1f)
                                }
                            },
                        ) {
                            Box(Modifier.offset { IntOffset((split * widthPx).roundToInt() - 1.dp.roundToPx(), 0) }.width(2.dp).fillMaxSize().background(Color.White))
                            Box(
                                Modifier.offset { IntOffset((split * widthPx).roundToInt() - 14.dp.roundToPx(), 0) }.align(Alignment.CenterStart)
                                    .size(28.dp).clip(CircleShape).background(Color.White),
                                contentAlignment = Alignment.Center,
                            ) { Text("↔", color = Color.Black, fontSize = 14.sp) }
                            Text("Before", color = Color.White, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
                            Text("After", color = Color.White, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp))
                        }
                    }
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)).background(C.Card).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Size", color = C.Sub, fontSize = 13.sp, modifier = Modifier.width(56.dp))
                Choice("2x", scale == 2, Modifier.weight(1f)) { scale = 2 }
                Spacer(Modifier.width(8.dp))
                Choice("4x", scale == 4, Modifier.weight(1f)) { scale = 4 }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Style", color = C.Sub, fontSize = 13.sp, modifier = Modifier.width(56.dp))
                Choice("Photo", !art, Modifier.weight(1f)) { art = false }
                Spacer(Modifier.width(8.dp))
                Choice("Art", art, Modifier.weight(1f)) { art = true }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Clean", color = C.Sub, fontSize = 13.sp, modifier = Modifier.width(56.dp))
                Choice("Off", clean == 0, Modifier.weight(1f)) { clean = 0 }
                Spacer(Modifier.width(8.dp))
                Choice("Light", clean == 1, Modifier.weight(1f)) { clean = 1 }
                Spacer(Modifier.width(8.dp))
                Choice("Strong", clean == 2, Modifier.weight(1f)) { clean = 2 }
            }
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (working != null) C.Line else C.Accent)
                    .clickable { if (working != null) EnhanceJob.stop() else enhance() }.padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (working != null) "Stop" else "Enhance photo", color = if (working != null) C.Text else C.OnAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            LinearProgressIndicator(
                progress = { if (working != null) working.progress else if (result != null) 1f else 0f },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = C.Accent, trackColor = C.Line,
            )
            Text(
                message ?: when {
                    working != null -> "Working ${(working.progress * 100).roundToInt()}%"
                    result != null -> "Done. Drag the line to compare."
                    else -> "Original is kept"
                },
                color = if (message != null) C.Warn else C.Sub, fontSize = 13.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Choice(label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(if (on) C.Accent else C.Line).clickable(onClick = onClick).padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (on) C.OnAccent else C.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
}
