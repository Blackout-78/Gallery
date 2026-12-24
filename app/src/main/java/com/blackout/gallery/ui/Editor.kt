package com.blackout.gallery.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.widget.Toast
import androidx.compose.foundation.Canvas as DrawCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Square
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blackout.gallery.data.Bar
import com.blackout.gallery.data.GalleryState
import com.blackout.gallery.data.MediaAccess
import com.blackout.gallery.data.MediaItem
import com.blackout.gallery.data.Prefs
import com.blackout.gallery.data.Privacy
import com.blackout.gallery.data.Redact
import kotlinx.coroutines.Dispatchers
import android.net.Uri
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class Tool(val label: String) { Crop("Crop"), Rotate("Rotate"), Light("Light"), Color("Color"), Filters("Filters"), Layers("Layers"), Redact("Redact") }
enum class Look(val label: String) { None("None"), Mono("Mono"), Warm("Warm"), Cool("Cool"), Fade("Fade") }

/** One 4×5 color matrix for brightness, contrast, saturation and the filter. Same numbers for preview and saving. */
fun colorMatrix(bright: Float, contrast: Float, saturation: Float, look: Look): FloatArray {
    var c = contrast; var b = bright
    var s = saturation
    var gain = floatArrayOf(1f, 1f, 1f)
    when (look) {
        Look.Mono -> s = 0f
        Look.Warm -> gain = floatArrayOf(1.08f, 1f, 0.88f)
        Look.Cool -> gain = floatArrayOf(0.9f, 1f, 1.1f)
        Look.Fade -> { c *= 0.85f; b += 0.06f }
        Look.None -> Unit
    }
    val lr = (1 - s) * 0.213f; val lg = (1 - s) * 0.715f; val lb = (1 - s) * 0.072f
    val sat = arrayOf(floatArrayOf(lr + s, lg, lb), floatArrayOf(lr, lg + s, lb), floatArrayOf(lr, lg, lb + s))
    val out = FloatArray(20)
    for (row in 0..2) {
        for (col in 0..2) out[row * 5 + col] = gain[row] * c * sat[row][col]
        out[row * 5 + 4] = gain[row] * ((1 - c) * 127.5f + b * 255f)
    }
    out[18] = 1f
    return out
}

private fun rotate(src: Bitmap, quarter: Int): Bitmap {
    if (quarter % 4 == 0) return src
    val m = Matrix().apply { postRotate(90f * quarter) }
    return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
}

/** Edit a copy of the photo. The original is never changed, except when Redact is used: then the redacted photo replaces it. */
@Composable
fun EditorScreen(item: MediaItem, onClose: () -> Unit, onEnhance: (MediaItem) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // A saved copy that has layers opens on its original photo, with the layers changeable.
    val project = remember(item.id) { LayerStore.load(context, item.name) }
    val srcUri = remember(project) { project?.original?.let { Uri.parse(it) } ?: item.uri }
    val layers = remember { mutableStateListOf<Layer>().apply { project?.let { addAll(it.layers) } } }
    var sel by remember { mutableIntStateOf(if (layers.isEmpty()) -1 else layers.lastIndex) }
    var tick by remember { mutableIntStateOf(0) }
    var hide by remember { mutableStateOf(true) }
    var brush by remember { mutableFloatStateOf(0.05f) }
    var brushPos by remember { mutableStateOf<Offset?>(null) }
    val source by produceState<Bitmap?>(null, item.id) {
        value = withContext(Dispatchers.IO) {
            runCatching { Privacy.decode(context, srcUri, 2048) }.getOrNull()
                ?: runCatching { Privacy.decode(context, item.uri, 2048) }.getOrNull().also { layers.clear(); sel = -1 }
        }
    }
    var tool by remember { mutableStateOf(Tool.Crop) }
    var quarter by remember { mutableIntStateOf(project?.quarter ?: 0) }
    var crop by remember { mutableStateOf(project?.crop?.let { Rect(it[0], it[1], it[2], it[3]) } ?: Rect(0f, 0f, 1f, 1f)) }
    var bright by remember { mutableFloatStateOf(project?.bright ?: 0f) }
    var contrast by remember { mutableFloatStateOf(project?.contrast ?: 1f) }
    var saturation by remember { mutableFloatStateOf(project?.sat ?: 1f) }
    var look by remember { mutableStateOf(project?.look ?: Look.None) }
    var saving by remember { mutableStateOf(false) }
    val bars = remember { mutableStateListOf<Bar>() }
    var confirm by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    val shown = remember(source, quarter) { source?.let { rotate(it, quarter) } }
    val matrix = colorMatrix(bright, contrast, saturation, look)

    fun freshMask(q: Int): Bitmap {
        val s = source!!
        return if (q % 2 == 1) newMask(s.height, s.width) else newMask(s.width, s.height)
    }
    fun setLayer(i: Int, l: Layer) { layers[i] = l; tick++ }
    // With layers, the preview is built the same way as the saved picture (at a smaller size so sliders stay quick).
    val preview by produceState<Bitmap?>(null, shown, tick, bright, contrast, saturation, look, layers.size) {
        val lay = layers.toList()
        val base = shown
        value = if (lay.isEmpty() || base == null) null else withContext(Dispatchers.Default) {
            val k = min(1f, 1280f / max(base.width, base.height))
            val small = if (k < 1f) Bitmap.createScaledBitmap(base, (base.width * k).roundToInt(), (base.height * k).roundToInt(), true) else base
            val g = Bitmap.createBitmap(small.width, small.height, Bitmap.Config.ARGB_8888)
            Canvas(g).drawBitmap(small, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(android.graphics.ColorMatrix(matrix)) })
            applyLayers(g, lay).also { g.recycle() }
        }
    }

    /** The edited picture: rotate, crop, color. With [withBars], black bars go on last so they stay pure black. */
    fun render(maxSide: Int, withBars: Boolean): Bitmap {
        val lay = layers.toList()
        val loaded = rotate(Privacy.decode(context, srcUri, if (lay.isEmpty()) maxSide else min(maxSide, 3072)), quarter)
        val full = if (lay.isEmpty()) loaded else {
            val g = Bitmap.createBitmap(loaded.width, loaded.height, Bitmap.Config.ARGB_8888)
            Canvas(g).drawBitmap(loaded, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(android.graphics.ColorMatrix(matrix)) })
            applyLayers(g, lay).also { g.recycle() }
        }
        val x = (crop.left * full.width).roundToInt().coerceIn(0, full.width - 1)
        val y = (crop.top * full.height).roundToInt().coerceIn(0, full.height - 1)
        val w = (crop.width * full.width).roundToInt().coerceIn(1, full.width - x)
        val h = (crop.height * full.height).roundToInt().coerceIn(1, full.height - y)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { if (lay.isEmpty()) colorFilter = ColorMatrixColorFilter(android.graphics.ColorMatrix(matrix)) }
        Canvas(out).drawBitmap(full, -x.toFloat(), -y.toFloat(), paint)
        if (withBars) Redact.burn(out, bars.toList(), full.width, full.height, x, y)
        full.recycle()
        return out
    }

    fun save() {
        if (saving) return
        saving = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val out = render(4096, false)
                    val name = item.name.substringBeforeLast('.') + "_edit_" + System.currentTimeMillis() / 1000 + ".jpg"
                    val uri = Privacy.saveJpeg(context, out, name, "Pictures/Gallery Edited/")
                    if (!Prefs.cleanOnEdit) Privacy.copyInfo(context, item.uri, uri)
                    if (layers.isNotEmpty()) {
                        LayerStore.save(context, name, EditProject(srcUri.toString(), quarter, listOf(crop.left, crop.top, crop.right, crop.bottom), bright, contrast, saturation, look, layers.toList()))
                    }
                    out.recycle()
                }.isSuccess
            }
            saving = false
            Toast.makeText(context, if (ok) "Saved a copy in Gallery Edited" else "Couldn't save the copy", Toast.LENGTH_SHORT).show()
            if (ok) { GalleryState.refresh(context); onClose() }
        }
    }

    /** Burns the bars in and replaces the original. No copy is kept. */
    fun replaceOriginal() {
        if (saving) return
        if (item.mime.lowercase() !in setOf("image/jpeg", "image/jpg")) {
            Toast.makeText(context, "Redact works on JPEG photos", Toast.LENGTH_SHORT).show()
            return
        }
        saving = true
        scope.launch {
            val ok = MediaAccess.allowWrite(context, listOf(item.uri)) && withContext(Dispatchers.IO) {
                runCatching {
                    val out = render(16384, true)
                    val left = Redact.replace(context, item.uri, out)
                    out.recycle()
                    check(left.isEmpty()) { left.joinToString() }
                }.isSuccess
            }
            saving = false
            Toast.makeText(context, if (ok) "Redacted. Original replaced." else "Couldn't redact. Your original wasn't changed.", Toast.LENGTH_LONG).show()
            if (ok) { GalleryState.refresh(context); onClose() }
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Cancel", color = C.Text, fontSize = 15.sp, modifier = Modifier.clickable { onClose() }.padding(10.dp))
            Text("Edit", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Box(
                Modifier.clip(RoundedCornerShape(20.dp)).background(C.Accent).clickable { if (bars.isNotEmpty()) confirm = true else save() }.padding(horizontal = 16.dp, vertical = 9.dp),
            ) { Text(if (saving) "Saving…" else if (bars.isNotEmpty()) "Replace original" else "Save copy", color = C.OnAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        }

        // The picture, with the crop frame on top.
        var box by remember { mutableStateOf(IntSize.Zero) }
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(20.dp).onSizeChanged { box = it }.pointerInput(tool) {
                // Two fingers zoom and pan. One finger pans only while zoomed and not drawing or cropping.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val two = event.changes.count { it.pressed } > 1
                        if (two || (zoom > 1f && tool != Tool.Crop && tool != Tool.Redact && tool != Tool.Layers)) {
                            val old = zoom
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, 6f)
                            val c = event.calculateCentroid(useCurrent = false)
                            val mid = Offset(size.width / 2f, size.height / 2f)
                            // Keep the spot between your fingers where it is, then clamp so the photo stays on screen.
                            val moved = if (c.isSpecified) (c - mid) - (c - mid - pan) * (zoom / old) else pan
                            val next = moved + event.calculatePan()
                            val mx = size.width * (zoom - 1f) / 2f
                            val my = size.height * (zoom - 1f) / 2f
                            pan = if (zoom > 1f) Offset(next.x.coerceIn(-mx, mx), next.y.coerceIn(-my, my)) else Offset.Zero
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            val bmp = shown
            if (bmp == null) {
                Text("Opening…", color = C.Sub)
            } else Box(Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y }) {
                val pv = preview
                Image(
                    (pv ?: bmp).asImageBitmap(), null, contentScale = ContentScale.Fit,
                    colorFilter = if (pv == null) ColorFilter.colorMatrix(ColorMatrix(matrix)) else null,
                    modifier = Modifier.fillMaxSize(),
                )
                val selMask = layers.getOrNull(sel)?.mask
                if (tool == Tool.Layers && selMask != null) {
                    val ov = remember(selMask, tick) { maskOverlay(selMask) }
                    Image(ov.asImageBitmap(), null, contentScale = ContentScale.Fit, alpha = 0.45f, modifier = Modifier.fillMaxSize())
                }
                val scale = min(box.width / bmp.width.toFloat(), box.height / bmp.height.toFloat())
                val img = Size(bmp.width * scale, bmp.height * scale)
                val origin = Offset((box.width - img.width) / 2, (box.height - img.height) / 2)
                val grab = with(LocalDensity.current) { 40.dp.toPx() }
                DrawCanvas(
                    Modifier.fillMaxSize().pointerInput(tool, img, origin) {
                        if (tool == Tool.Redact) { redactDrag(bars, img, origin) { zoom }; return@pointerInput }
                        if (tool == Tool.Layers) {
                            var last = Offset.Zero
                            fun stamp(a: Offset, b: Offset) {
                                val m = layers.getOrNull(sel)?.mask ?: return
                                fun nx(x: Float) = ((x - origin.x) / img.width).coerceIn(0f, 1f)
                                fun ny(y: Float) = ((y - origin.y) / img.height).coerceIn(0f, 1f)
                                paintMask(m, nx(a.x), ny(a.y), nx(b.x), ny(b.y), brush, hide)
                                brushPos = Offset(nx(b.x), ny(b.y)); tick++
                            }
                            detectDragGestures(
                                onDragStart = { p -> last = p; stamp(p, p) },
                                onDrag = { change, _ -> change.consume(); stamp(last, change.position); last = change.position },
                            )
                            return@pointerInput
                        }
                        if (tool != Tool.Crop) return@pointerInput
                        var handle = -1 // 0..3 corners, 4 = move the whole frame
                        detectDragGestures(
                            onDragStart = { p ->
                                val r = Rect(origin.x + crop.left * img.width, origin.y + crop.top * img.height, origin.x + crop.right * img.width, origin.y + crop.bottom * img.height)
                                val corners = listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight)
                                handle = corners.indexOfFirst { abs(it.x - p.x) < grab / zoom && abs(it.y - p.y) < grab / zoom }
                                if (handle < 0 && r.contains(p)) handle = 4
                            },
                            onDrag = { change, d ->
                                change.consume()
                                val dx = d.x / img.width; val dy = d.y / img.height
                                val minSide = 0.1f
                                var (l, t, r, b) = listOf(crop.left, crop.top, crop.right, crop.bottom)
                                when (handle) {
                                    0 -> { l = (l + dx).coerceIn(0f, r - minSide); t = (t + dy).coerceIn(0f, b - minSide) }
                                    1 -> { r = (r + dx).coerceIn(l + minSide, 1f); t = (t + dy).coerceIn(0f, b - minSide) }
                                    2 -> { l = (l + dx).coerceIn(0f, r - minSide); b = (b + dy).coerceIn(t + minSide, 1f) }
                                    3 -> { r = (r + dx).coerceIn(l + minSide, 1f); b = (b + dy).coerceIn(t + minSide, 1f) }
                                    4 -> {
                                        val mx = dx.coerceIn(-l, 1f - r); val my = dy.coerceIn(-t, 1f - b)
                                        l += mx; r += mx; t += my; b += my
                                    }
                                }
                                crop = Rect(l, t, r, b)
                            },
                        )
                    },
                ) {
                    val r = Rect(origin.x + crop.left * img.width, origin.y + crop.top * img.height, origin.x + crop.right * img.width, origin.y + crop.bottom * img.height)
                    val grip = 10.dp.toPx() / zoom
                    bars.forEach {
                        val tl = Offset(origin.x + it.l * img.width, origin.y + it.t * img.height)
                        val sz = Size((it.r - it.l) * img.width, (it.b - it.t) * img.height)
                        drawRect(Color.Black, tl, sz)
                        if (tool == Tool.Redact) {
                            drawRect(Color(0x99FFFFFF), tl, sz, style = Stroke(1.dp.toPx() / zoom))
                            drawRect(Color.White, Offset(tl.x + sz.width - grip / 2, tl.y + sz.height - grip / 2), Size(grip, grip))
                        }
                    }
                    if (tool == Tool.Layers) brushPos?.let {
                        drawCircle(Color.White, brush * img.width, Offset(origin.x + it.x * img.width, origin.y + it.y * img.height), style = Stroke(1.5.dp.toPx() / zoom))
                    }
                    val dim = Color.Black.copy(alpha = 0.55f)
                    drawRect(dim, Offset(origin.x, origin.y), Size(img.width, r.top - origin.y))
                    drawRect(dim, Offset(origin.x, r.bottom), Size(img.width, origin.y + img.height - r.bottom))
                    drawRect(dim, Offset(origin.x, r.top), Size(r.left - origin.x, r.height))
                    drawRect(dim, Offset(r.right, r.top), Size(origin.x + img.width - r.right, r.height))
                    drawRect(Color.White, r.topLeft, r.size, style = Stroke(2.dp.toPx() / zoom))
                    if (tool == Tool.Crop) {
                        val k = 18.dp.toPx() / zoom; val w = 4.dp.toPx() / zoom
                        listOf(r.topLeft to Offset(1f, 1f), r.topRight to Offset(-1f, 1f), r.bottomLeft to Offset(1f, -1f), r.bottomRight to Offset(-1f, -1f)).forEach { (p, dir) ->
                            drawLine(Color.White, p, Offset(p.x + k * dir.x, p.y), w)
                            drawLine(Color.White, p, Offset(p.x, p.y + k * dir.y), w)
                        }
                    }
                }
            }
        }

        // Settings for the tool that's open.
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (tool) {
                Tool.Crop -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Drag the corners to crop.", color = C.Sub, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(top = 8.dp))
                    SquareButton("Reset crop") { crop = Rect(0f, 0f, 1f, 1f) }
                }
                Tool.Rotate -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SquareButton("Rotate left") { quarter = (quarter + 3) % 4; crop = Rect(0f, 0f, 1f, 1f); bars.clear(); for (i in layers.indices) layers[i] = layers[i].copy(mask = freshMask(quarter)); tick++ }
                    SquareButton("Rotate right") { quarter = (quarter + 1) % 4; crop = Rect(0f, 0f, 1f, 1f); bars.clear(); for (i in layers.indices) layers[i] = layers[i].copy(mask = freshMask(quarter)); tick++ }
                }
                Tool.Light -> {
                    LabeledSlider("Brightness", bright, -0.5f..0.5f) { bright = it }
                    LabeledSlider("Contrast", contrast, 0.5f..1.5f) { contrast = it }
                }
                Tool.Color -> LabeledSlider("Saturation", saturation, 0f..2f) { saturation = it }
                Tool.Layers -> LayersPanel(
                    layers, sel, hide, brush,
                    onSelect = { sel = it }, onChange = { i, l -> setLayer(i, l) },
                    onAdd = { k -> if (source != null) { layers.add(Layer(System.nanoTime(), k, mask = freshMask(quarter))); sel = layers.lastIndex; tick++ } },
                    onDelete = { if (sel in layers.indices) { layers.removeAt(sel); sel = layers.lastIndex; tick++ } },
                    onHide = { hide = it }, onInvert = { layers.getOrNull(sel)?.let { invertMask(it.mask); tick++ } }, onBrush = { brush = it },
                )
                Tool.Redact -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Drag to draw a black bar. Drag a bar to move it, its corner to resize. Replace overwrites the original.",
                        color = C.Sub, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(top = 2.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SquareButton("Undo bar") { bars.removeLastOrNull() }
                        SquareButton("Clear all bars") { bars.clear() }
                    }
                }
                Tool.Filters -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Look.entries.forEach { l ->
                        Box(
                            Modifier.clip(RoundedCornerShape(16.dp)).background(if (look == l) C.Accent else C.Card).clickable { look = l }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) { Text(l.label, color = if (look == l) C.OnAccent else C.Text, fontSize = 13.sp) }
                    }
                }
            }
        }

        Row(
            Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Card)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.VerifiedUser, null, tint = C.AccentInk, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("Remove hidden info on save", color = C.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("Location, device, owner and notes", color = C.Sub, fontSize = 12.sp)
            }
            Switch(
                checked = Prefs.cleanOnEdit, onCheckedChange = { Prefs.cleanOnEdit = it },
                colors = SwitchDefaults.colors(checkedTrackColor = C.Accent, checkedThumbColor = C.OnAccent),
            )
        }

        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 10.dp, bottom = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tool.entries.forEach { t ->
                val on = t == tool
                Column(
                    Modifier.widthIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable { tool = t }.padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        when (t) {
                            Tool.Crop -> Icons.Outlined.Crop; Tool.Rotate -> Icons.Outlined.Refresh; Tool.Light -> Icons.Outlined.LightMode
                            Tool.Color -> Icons.Outlined.Palette; Tool.Filters -> Icons.Outlined.AutoAwesome; Tool.Layers -> Icons.Outlined.Layers; Tool.Redact -> Icons.Outlined.Square
                        },
                        null, tint = if (on) C.Accent else C.Text,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(t.label, color = if (on) C.Accent else C.Text, fontSize = 12.sp)
                }
            }
            Column(
                Modifier.widthIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable { onEnhance(item) }.padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Outlined.HighQuality, null, tint = C.Text)
                Spacer(Modifier.height(4.dp))
                Text("Enhance", color = C.Text, fontSize = 12.sp)
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Replace the original?") },
            text = { Text("This replaces the original. It can't be undone.") },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel", color = C.Sub) } },
            confirmButton = { TextButton(onClick = { confirm = false; replaceOriginal() }) { Text("Replace original", color = Color(0xFFFF5A5F)) } },
        )
    }
}

/** Draw, move (drag inside a bar) or resize (drag its corner) black bars. Positions are shares of the photo. */
private suspend fun PointerInputScope.redactDrag(bars: SnapshotStateList<Bar>, img: Size, origin: Offset, zoom: () -> Float) {
    val handleBase = 28.dp.toPx()
    var mode = 0 // 0 new bar, 1 move, 2 resize
    var idx = -1
    var sx = 0f
    var sy = 0f
    var orig = Bar(0f, 0f, 0f, 0f)
    fun nx(x: Float) = ((x - origin.x) / img.width).coerceIn(0f, 1f)
    fun ny(y: Float) = ((y - origin.y) / img.height).coerceIn(0f, 1f)
    fun end() {
        if (mode == 0 && idx in bars.indices && bars[idx].isTiny()) bars.removeAt(idx)
        idx = -1
    }
    detectDragGestures(
        onDragStart = { p ->
            sx = nx(p.x); sy = ny(p.y)
            val handle = handleBase / zoom()
            idx = bars.indexOfLast { hypot(origin.x + it.r * img.width - p.x, origin.y + it.b * img.height - p.y) < handle }
            if (idx >= 0) mode = 2 else {
                idx = bars.indexOfLast { sx in it.l..it.r && sy in it.t..it.b }
                if (idx >= 0) mode = 1 else { mode = 0; bars.add(Bar(sx, sy, sx, sy)); idx = bars.lastIndex }
            }
            orig = bars[idx]
        },
        onDrag = { change, _ ->
            change.consume()
            if (idx in bars.indices) {
                val x = nx(change.position.x)
                val y = ny(change.position.y)
                bars[idx] = when (mode) {
                    0 -> Bar.of(sx, sy, x, y)
                    1 -> orig.moved(x - sx, y - sy)
                    else -> Bar.of(orig.l, orig.t, x, y)
                }
            }
        },
        onDragEnd = { end() },
        onDragCancel = { end() },
    )
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = C.Text, fontSize = 13.sp, modifier = Modifier.width(84.dp))
        Slider(
            value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = C.Accent, activeTrackColor = C.Accent, inactiveTrackColor = C.Line),
        )
    }
}
