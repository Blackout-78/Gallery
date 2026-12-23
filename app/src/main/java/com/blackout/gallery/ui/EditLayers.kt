package com.blackout.gallery.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect as ARect
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt

enum class LayerKind(val label: String) { Light("Light"), Color("Color"), Filter("Filter") }

/** One adjustment on top of the photo. [mask] is 255 where the adjustment applies and 0 where it is hidden. */
data class Layer(
    val id: Long,
    val kind: LayerKind,
    val bright: Float = 0f,
    val contrast: Float = 1f,
    val sat: Float = 1f,
    val look: Look = Look.Warm,
    val opacity: Float = 1f,
    val visible: Boolean = true,
    val mask: Bitmap,
) {
    fun matrix(): FloatArray = when (kind) {
        LayerKind.Light -> colorMatrix(bright, contrast, 1f, Look.None)
        LayerKind.Color -> colorMatrix(0f, 1f, sat, Look.None)
        LayerKind.Filter -> colorMatrix(0f, 1f, 1f, look)
    }
}

/** A blank mask (everything applies), at most 512 pixels on the long side, same shape as the photo. */
fun newMask(w: Int, h: Int): Bitmap {
    val k = 512f / max(w, h)
    val m = Bitmap.createBitmap(max(1, (w * k).roundToInt()), max(1, (h * k).roundToInt()), Bitmap.Config.ALPHA_8)
    m.eraseColor(AColor.BLACK)
    return m
}

/** Same numbers for the preview and the saved picture. Layers go from the bottom up. [base] is not changed. */
fun applyLayers(base: Bitmap, layers: List<Layer>): Bitmap {
    var cur = base.copy(Bitmap.Config.ARGB_8888, true)
    for (l in layers) {
        if (!l.visible || l.opacity <= 0f) continue
        val adj = Bitmap.createBitmap(cur.width, cur.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(adj)
        c.drawBitmap(cur, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(android.graphics.ColorMatrix(l.matrix())) })
        c.drawBitmap(l.mask, null, ARect(0, 0, adj.width, adj.height), Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        Canvas(cur).drawBitmap(adj, 0f, 0f, Paint().apply { alpha = (l.opacity * 255).roundToInt().coerceIn(0, 255) })
        adj.recycle()
    }
    return cur
}

/** Paint a soft round stroke into the mask. Positions and [r] are shares of the photo width. */
fun paintMask(mask: Bitmap, x0: Float, y0: Float, x1: Float, y1: Float, r: Float, hide: Boolean) {
    val c = Canvas(mask)
    val rad = max(1f, r * mask.width)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        maskFilter = BlurMaskFilter(rad * 0.5f, BlurMaskFilter.Blur.NORMAL)
        if (hide) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) else color = AColor.BLACK
    }
    val dx = (x1 - x0) * mask.width; val dy = (y1 - y0) * mask.height
    val steps = max(1, (kotlin.math.hypot(dx, dy) / (rad * 0.4f)).toInt())
    for (i in 0..steps) {
        val t = i / steps.toFloat()
        c.drawCircle((x0 + (x1 - x0) * t) * mask.width, (y0 + (y1 - y0) * t) * mask.height, rad, p)
    }
}

fun invertMask(mask: Bitmap) {
    val buf = ByteBuffer.allocate(mask.byteCount)
    mask.copyPixelsToBuffer(buf)
    val a = buf.array()
    for (i in a.indices) a[i] = (255 - (a[i].toInt() and 255)).toByte()
    mask.copyPixelsFromBuffer(ByteBuffer.wrap(a))
}

/** A red tint where the adjustment is hidden. */
fun maskOverlay(mask: Bitmap): Bitmap {
    val o = Bitmap.createBitmap(mask.width, mask.height, Bitmap.Config.ARGB_8888)
    val c = Canvas(o)
    c.drawColor(AColor.RED)
    c.drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
    return o
}

/** Everything needed to open a saved copy again with its layers changeable. [original] is the photo the layers sit on. */
class EditProject(
    val original: String, val quarter: Int, val crop: List<Float>,
    val bright: Float, val contrast: Float, val sat: Float, val look: Look, val layers: List<Layer>,
)

/** Kept inside the app only (nothing goes to the photo folders). */
object LayerStore {
    private fun dir(context: Context) = File(context.filesDir, "layers").apply { mkdirs() }
    private fun safe(name: String) = name.replace(Regex("[^A-Za-z0-9._-]"), "_")

    fun save(context: Context, name: String, p: EditProject) {
        val d = dir(context); val key = safe(name)
        val arr = JSONArray()
        p.layers.forEachIndexed { i, l ->
            arr.put(JSONObject().put("kind", l.kind.name).put("bright", l.bright.toDouble()).put("contrast", l.contrast.toDouble())
                .put("sat", l.sat.toDouble()).put("look", l.look.name).put("opacity", l.opacity.toDouble()).put("visible", l.visible)
                .put("mw", l.mask.width).put("mh", l.mask.height))
            val buf = ByteBuffer.allocate(l.mask.byteCount); l.mask.copyPixelsToBuffer(buf)
            File(d, "${key}_$i.bin").writeBytes(buf.array())
        }
        val j = JSONObject().put("original", p.original).put("quarter", p.quarter).put("crop", JSONArray(p.crop.map { it.toDouble() }))
            .put("bright", p.bright.toDouble()).put("contrast", p.contrast.toDouble()).put("sat", p.sat.toDouble()).put("look", p.look.name).put("layers", arr)
        File(d, "$key.json").writeText(j.toString())
    }

    fun load(context: Context, name: String): EditProject? = runCatching {
        val d = dir(context); val key = safe(name)
        val f = File(d, "$key.json"); if (!f.exists()) return null
        val j = JSONObject(f.readText())
        val arr = j.getJSONArray("layers")
        val layers = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val m = Bitmap.createBitmap(o.getInt("mw"), o.getInt("mh"), Bitmap.Config.ALPHA_8)
            m.copyPixelsFromBuffer(ByteBuffer.wrap(File(d, "${key}_$i.bin").readBytes()))
            Layer(
                System.nanoTime() + i, LayerKind.valueOf(o.getString("kind")), o.getDouble("bright").toFloat(), o.getDouble("contrast").toFloat(),
                o.getDouble("sat").toFloat(), Look.valueOf(o.getString("look")), o.getDouble("opacity").toFloat(), o.getBoolean("visible"), m,
            )
        }
        val c = j.getJSONArray("crop")
        EditProject(
            j.getString("original"), j.getInt("quarter"), (0..3).map { c.getDouble(it).toFloat() },
            j.getDouble("bright").toFloat(), j.getDouble("contrast").toFloat(), j.getDouble("sat").toFloat(), Look.valueOf(j.getString("look")), layers,
        )
    }.getOrNull()
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(14.dp)).background(if (on) C.Accent else C.Card).clickable { onClick() }.padding(horizontal = 11.dp, vertical = 6.dp),
    ) { Text(text, color = if (on) C.OnAccent else C.Text, fontSize = 12.sp) }
}

@Composable
private fun MiniSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = C.Text, fontSize = 12.sp, modifier = Modifier.width(78.dp))
        Slider(
            value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f).heightIn(max = 28.dp),
            colors = SliderDefaults.colors(thumbColor = C.Accent, activeTrackColor = C.Accent, inactiveTrackColor = C.Line),
        )
    }
}

/** Layer list, the selected layer's sliders, and the mask controls. */
@Composable
fun LayersPanel(
    layers: List<Layer>, sel: Int, hide: Boolean, brush: Float,
    onSelect: (Int) -> Unit, onChange: (Int, Layer) -> Unit, onAdd: (LayerKind) -> Unit, onDelete: () -> Unit,
    onHide: (Boolean) -> Unit, onInvert: () -> Unit, onBrush: (Float) -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.heightIn(max = 104.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in layers.indices.reversed()) {
                val l = layers[i]
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (i == sel) C.Accent else C.Card).clickable { onSelect(i) }.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(16.dp).clip(CircleShape).background(if (l.visible) (if (i == sel) C.OnAccent else C.Text) else C.Line).clickable { onChange(i, l.copy(visible = !l.visible)) },
                    )
                    Text(l.kind.label, color = if (i == sel) C.OnAccent else C.Text, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(start = 10.dp))
                    Text("${(l.opacity * 100).roundToInt()}%", color = if (i == sel) C.OnAccent else C.Sub, fontSize = 12.sp)
                }
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(C.Card).padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text("Photo (base)", color = C.Sub, fontSize = 13.sp)
            }
        }
        val l = layers.getOrNull(sel)
        if (l != null) {
            when (l.kind) {
                LayerKind.Light -> {
                    MiniSlider("Brightness", l.bright, -0.5f..0.5f) { onChange(sel, l.copy(bright = it)) }
                    MiniSlider("Contrast", l.contrast, 0.5f..1.5f) { onChange(sel, l.copy(contrast = it)) }
                }
                LayerKind.Color -> MiniSlider("Saturation", l.sat, 0f..2f) { onChange(sel, l.copy(sat = it)) }
                LayerKind.Filter -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Look.entries.filter { it != Look.None }.forEach { k -> Chip(k.label, l.look == k) { onChange(sel, l.copy(look = k)) } }
                }
            }
            MiniSlider("Opacity", l.opacity, 0f..1f) { onChange(sel, l.copy(opacity = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip("+ Add", adding) { adding = !adding }
            if (adding) LayerKind.entries.forEach { k -> Chip(k.label, false) { adding = false; onAdd(k) } }
            else if (l != null) Chip("Delete", false) { onDelete() }
        }
        if (l != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Mask", color = C.Sub, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Chip("Hide", hide) { onHide(true) }
                Chip("Show", !hide) { onHide(false) }
                Chip("Invert mask", false) { onInvert() }
            }
            MiniSlider("Brush", brush, 0.01f..0.15f) { onBrush(it) }
        }
    }
}
