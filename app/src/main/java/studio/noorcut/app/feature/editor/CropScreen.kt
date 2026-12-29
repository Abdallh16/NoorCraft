@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package studio.noorcut.app.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import studio.noorcut.app.core.model.Doc
import studio.noorcut.app.core.render.DocRenderer
import java.io.File
import kotlin.math.hypot
import kotlin.math.roundToInt

private val CropTeal = Color(0xFF0F766E)
private const val MIN_SIDE = 64f          // document units
private const val NUDGE_STEP = 8f         // document units per tap

/**
 * Crop as its own screen: the document on a plain background, the frame over it, and nothing
 * else in the tree that could want the same touches.
 *
 * One gesture detector owns the entire crop surface - the same shape as the canvas pan that
 * works in the editor. On touch-down it picks the edge or corner nearest the touch and moves
 * that until release. The handles are drawn, they own no input. Four nudge buttons in the bar
 * move an edge a fixed step with a long-press to repeat, so the feature is usable even if the
 * drag misbehaves on a device.
 */
@Composable
fun CropScreen(
  doc: Doc,
  assetsDir: File,
  onCancel: () -> Unit,
  onApply: (android.graphics.RectF) -> Unit
) {
  var rect by remember(doc.id) {
    mutableStateOf(android.graphics.RectF(0f, 0f, doc.width.toFloat(), doc.height.toFloat()))
  }
  val density = LocalDensity.current
  val preview by produceState<android.graphics.Bitmap?>(initialValue = null, doc.id) {
    value = withContext(kotlinx.coroutines.Dispatchers.Default) {
      try {
        DocRenderer.render(doc, 1080, assetsDir)
      } catch (t: Throwable) {
        android.util.Log.e("NCRAFT", "crop preview failed: ${t.javaClass.simpleName}: ${t.message}")
        null
      }
    }
  }

  /** Move one edge (or two, for a corner) by a delta in document units, clamped to the document. */
  fun shift(which: String, dX: Float, dY: Float) {
    val rr = android.graphics.RectF(rect)
    if (which.contains('l')) rr.left = (rr.left + dX).coerceIn(0f, rr.right - MIN_SIDE)
    if (which.contains('r')) rr.right = (rr.right + dX).coerceIn(rr.left + MIN_SIDE, doc.width.toFloat())
    if (which.contains('t')) rr.top = (rr.top + dY).coerceIn(0f, rr.bottom - MIN_SIDE)
    if (which.contains('b')) rr.bottom = (rr.bottom + dY).coerceIn(rr.top + MIN_SIDE, doc.height.toFloat())
    rect = rr
  }

  fun nudge(which: String) {
    val step = NUDGE_STEP
    when (which) {
      "l" -> shift("l", step, 0f)
      "r" -> shift("r", -step, 0f)
      "t" -> shift("t", 0f, step)
      "b" -> shift("b", 0f, -step)
    }
  }

  Column(Modifier.fillMaxSize().background(Color(0xFF141414))) {
    Row(
      Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      TextButton(onClick = onCancel) { Text("إلغاء", color = Color(0xFFE6E6E6)) }
      Text(
        "قص",
        modifier = Modifier.weight(1f),
        color = Color.White,
        fontWeight = FontWeight.SemiBold,
        style = MaterialTheme.typography.titleMedium
      )
      Button(onClick = { onApply(android.graphics.RectF(rect)) }, shape = RoundedCornerShape(50)) {
        Text("تطبيق القص")
      }
    }

    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp, vertical = 6.dp)) {
      val maxWdp = maxWidth.value
      val maxHdp = maxHeight.value
      val k = minOf(maxWdp / doc.width.toFloat(), maxHdp / doc.height.toFloat())
      val wDp = doc.width * k
      val hDp = doc.height * k
      // the document sits in the middle of the gesture surface
      val originX = ((maxWdp - wDp) / 2f) * density.density
      val originY = ((maxHdp - hDp) / 2f) * density.density
      val pxPerUnit = (wDp * density.density) / doc.width.toFloat()

      Box(
        Modifier
          .fillMaxSize()
          .pointerInput(doc.id, wDp, hDp, maxWdp, maxHdp) {
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false)
              // which edge or corner is the touch nearest to?
              val l = rect.left * pxPerUnit
              val t = rect.top * pxPerUnit
              val r = rect.right * pxPerUnit
              val b = rect.bottom * pxPerUnit
              val x = down.position.x - originX
              val y = down.position.y - originY
              fun seg(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
                val vx = bx - ax
                val vy = by - ay
                val len2 = vx * vx + vy * vy
                val tt = if (len2 <= 0f) 0f else (((px - ax) * vx + (py - ay) * vy) / len2).coerceIn(0f, 1f)
                return hypot(px - (ax + vx * tt), py - (ay + vy * tt))
              }
              val cands = listOf(
                Triple("tl", hypot(x - l, y - t), 0),
                Triple("tr", hypot(x - r, y - t), 1),
                Triple("bl", hypot(x - l, y - b), 2),
                Triple("br", hypot(x - r, y - b), 3),
                Triple("l", seg(x, y, l, t, l, b), 4),
                Triple("r", seg(x, y, r, t, r, b), 5),
                Triple("t", seg(x, y, l, t, r, t), 6),
                Triple("b", seg(x, y, l, b, r, b), 7)
              )
              val which = cands.minByOrNull { it.second }?.first ?: "l"
              var moved = false
              while (true) {
                val ev = awaitPointerEvent()
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                if (!ch.pressed) break
                val d = ch.positionChange()
                if (d != Offset.Zero) {
                  ch.consume()
                  moved = true
                  shift(which, d.x / pxPerUnit, d.y / pxPerUnit)
                }
              }
              if (moved) android.util.Log.d("NCRAFT", "crop drag moved edge $which")
            }
          }
      ) {
        Box(
          Modifier
            .size(wDp.dp, hDp.dp)
            .align(Alignment.Center)
        ) {
          preview?.let {
            Image(
              bitmap = it.asImageBitmap(),
              contentDescription = null,
              modifier = Modifier.fillMaxSize(),
              contentScale = ContentScale.FillBounds
            )
          }
        }
        Canvas(Modifier.matchParentSize()) {
          val l = originX + rect.left * pxPerUnit
          val t = originY + rect.top * pxPerUnit
          val r = originX + rect.right * pxPerUnit
          val b = originY + rect.bottom * pxPerUnit
          val dim = Color.Black.copy(alpha = 0.55f)
          drawRect(dim, topLeft = Offset(0f, 0f), size = Size(size.width, t))
          drawRect(dim, topLeft = Offset(0f, b), size = Size(size.width, size.height - b))
          drawRect(dim, topLeft = Offset(0f, t), size = Size(l, b - t))
          drawRect(dim, topLeft = Offset(r, t), size = Size(size.width - r, b - t))
          drawRect(Color.White, topLeft = Offset(l, t), size = Size(r - l, b - t), style = Stroke(width = 2.dp.toPx()))
          for (i in 1..2) {
            drawLine(
              Color.White.copy(alpha = 0.25f),
              Offset(l + (r - l) * i / 3f, t), Offset(l + (r - l) * i / 3f, b), strokeWidth = 1f
            )
            drawLine(
              Color.White.copy(alpha = 0.25f),
              Offset(l, t + (b - t) * i / 3f), Offset(r, t + (b - t) * i / 3f), strokeWidth = 1f
            )
          }
          // handles: drawing only, no hit area of their own
          val barLen = 26.dp.toPx()
          val barW = 6.dp.toPx()
          val cornerW = 16.dp.toPx()
          fun vBar(x: Float, cy: Float) {
            drawRect(CropTeal, topLeft = Offset(x - barW / 2, cy - barLen / 2), size = Size(barW, barLen))
          }
          fun hBar(cx: Float, y: Float) {
            drawRect(CropTeal, topLeft = Offset(cx - barLen / 2, y - barW / 2), size = Size(barLen, barW))
          }
          fun corner(cx: Float, cy: Float) {
            drawRect(CropTeal, topLeft = Offset(cx - cornerW / 2, cy - cornerW / 2), size = Size(cornerW, cornerW))
          }
          vBar(l, (t + b) / 2f); vBar(r, (t + b) / 2f)
          hBar((l + r) / 2f, t); hBar((l + r) / 2f, b)
          corner(l, t); corner(r, t); corner(l, b); corner(r, b)
        }
      }
    }

    Row(
      Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        "${rect.width().roundToInt()} × ${rect.height().roundToInt()}",
        color = Color.White,
        style = MaterialTheme.typography.titleSmall
      )
      Spacer(Modifier.width(6.dp))
      Text("بكسل", color = Color(0xFF9E9E9E), style = MaterialTheme.typography.labelSmall)
      Spacer(Modifier.weight(1f))
      NudgeButton("أعلى") { nudge("t") }
      Spacer(Modifier.width(4.dp))
      NudgeButton("أسفل") { nudge("b") }
      Spacer(Modifier.width(4.dp))
      NudgeButton("يمين") { nudge("r") }
      Spacer(Modifier.width(4.dp))
      NudgeButton("يسار") { nudge("l") }
    }
  }
}

/** A small pill that fires once on press and again every 90 ms while held. */
@Composable
private fun NudgeButton(label: String, onStep: () -> Unit) {
  Box(
    Modifier
      .height(34.dp)
      .background(Color(0xFF2A2A2A), RoundedCornerShape(50))
      .pointerInput(label) {
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = false)
          down.consume()
          onStep()
          val t0 = System.currentTimeMillis()
          while (true) {
            val wait = if (System.currentTimeMillis() - t0 > 400) 90L else 400L
            val ev = withTimeoutOrNull(wait) { awaitPointerEvent() }
            if (ev == null) {
              onStep()
            } else if (ev.changes.none { it.pressed }) {
              break
            }
          }
        }
      }
      .padding(horizontal = 10.dp),
    contentAlignment = Alignment.Center
  ) {
    Text(label, color = Color(0xFFE6E6E6), style = MaterialTheme.typography.labelMedium)
  }
}
