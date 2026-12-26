package com.foldenglish.app

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One drawn line. Points are stored in dp, relative to the map content. */
data class InkStroke(val color: Color, val width: Float, val pts: List<Offset>)

data class Tool(val name: String, val short: String, val color: Color, val width: Float, val erase: Boolean = false)

val TOOLS = listOf(
    Tool("Červené pero", "Pero", Color(0xFFE03131), 3f),
    Tool("Modré pero", "Pero", Color(0xFF1C7ED6), 3f),
    Tool("Zelené pero", "Pero", Color(0xFF2F9E44), 3f),
    Tool("Čierne pero", "Pero", Color(0xFF1C2433), 3f),
    Tool("Žltý zvýrazňovač", "Zvýraz.", Color(0x66FFD43B), 20f),
    Tool("Ružový zvýrazňovač", "Zvýraz.", Color(0x55F783AC), 20f),
    Tool("Guma", "Guma", Color.Transparent, 0f, erase = true),
)

object InkStore {
    private fun dir(ctx: Context) = File(ctx.filesDir, "ink").apply { mkdirs() }
    private fun file(ctx: Context, key: String) = File(dir(ctx), "$key.json")

    fun hasInk(ctx: Context, id: String) =
        dir(ctx).listFiles()?.any { it.name.startsWith(id + "_") && it.length() > 4 } == true

    fun load(ctx: Context, key: String): List<InkStroke> = try {
        val a = JSONArray(file(ctx, key).readText())
        List(a.length()) {
            val o = a.getJSONObject(it)
            val p = o.getJSONArray("p")
            InkStroke(
                Color(o.getLong("c").toULong()), o.getDouble("w").toFloat(),
                List(p.length() / 2) { k -> Offset(p.getDouble(2 * k).toFloat(), p.getDouble(2 * k + 1).toFloat()) },
            )
        }
    } catch (e: Exception) { emptyList() }

    fun save(ctx: Context, key: String, list: List<InkStroke>) {
        val f = file(ctx, key)
        if (list.isEmpty()) { f.delete(); return }
        val a = JSONArray()
        list.forEach { s ->
            val p = JSONArray()
            s.pts.forEach { p.put(it.x.toDouble()); p.put(it.y.toDouble()) }
            a.put(JSONObject().put("c", s.color.value.toLong()).put("w", s.width.toDouble()).put("p", p))
        }
        f.writeText(a.toString())
    }
}

/**
 * Transparent layer above the map. When [enabled], finger or S Pen draws with [tool];
 * otherwise it lets touches pass through to the map (scrolling, pronunciation).
 */
@Composable
fun InkLayer(
    strokes: SnapshotStateList<InkStroke>,
    enabled: Boolean,
    tool: Tool,
    onBeforeChange: () -> Unit,
    onChange: () -> Unit,
    modifier: Modifier,
) {
    val density = LocalDensity.current.density
    val current = remember { mutableStateListOf<Offset>() }
    val input = if (!enabled) modifier else modifier.pointerInput(tool, density) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            var erased = false
            fun erase(pos: Offset) {
                val r = 14f * density
                var changed = false
                val out = ArrayList<InkStroke>(strokes.size)
                for (st in strokes) {
                    val rr = r + st.width * density / 2
                    if (st.pts.none { (it * density - pos).getDistance() < rr }) { out.add(st); continue }
                    changed = true
                    // Keep the parts of the line the eraser did not touch.
                    var part = ArrayList<Offset>()
                    for (pt in st.pts) {
                        if ((pt * density - pos).getDistance() < rr) {
                            if (part.size > 1) out.add(st.copy(pts = part))
                            part = ArrayList()
                        } else part.add(pt)
                    }
                    if (part.size > 1) out.add(st.copy(pts = part))
                }
                if (changed) {
                    if (!erased) { onBeforeChange(); erased = true }
                    strokes.clear(); strokes.addAll(out)
                }
            }
            // S Pen: holding the side button (or using an eraser tip) erases too.
            val eraseNow = tool.erase || down.type == PointerType.Eraser
            if (eraseNow) erase(down.position) else { current.clear(); current.add(down.position / density) }
            while (true) {
                val ev = awaitPointerEvent()
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                if (!ch.pressed) break
                if (eraseNow || ev.buttons.isSecondaryPressed) erase(ch.position) else current.add(ch.position / density)
                ch.consume()
            }
            if (eraseNow || erased) {
                if (erased) onChange()
                current.clear()
            } else if (current.isNotEmpty()) {
                onBeforeChange()
                strokes.add(InkStroke(tool.color, tool.width, current.toList()))
                current.clear()
                onChange()
            }
        }
    }
    Canvas(input) {
        strokes.forEach { drawInk(it, density) }
        if (current.isNotEmpty()) drawInk(InkStroke(tool.color, tool.width, current.toList()), density)
    }
}

private fun DrawScope.drawInk(s: InkStroke, d: Float) {
    if (s.pts.size == 1) {
        drawCircle(s.color, s.width * d / 2, s.pts[0] * d)
        return
    }
    val path = Path()
    path.moveTo(s.pts[0].x * d, s.pts[0].y * d)
    for (k in 1 until s.pts.size) {
        val a = s.pts[k - 1] * d
        val b = s.pts[k] * d
        path.quadraticTo(a.x, a.y, (a.x + b.x) / 2, (a.y + b.y) / 2)
    }
    val last = s.pts.last() * d
    path.lineTo(last.x, last.y)
    drawPath(path, s.color, style = Stroke(s.width * d, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
