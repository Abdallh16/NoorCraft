package studio.noorcut.app.core.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.LinearGradient
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.LruCache
import studio.noorcut.app.core.model.Doc
import studio.noorcut.app.core.model.EraseStroke
import studio.noorcut.app.core.model.ImageProps
import studio.noorcut.app.core.model.LayerKind
import studio.noorcut.app.core.model.LayerModel
import java.io.File

/** Single renderer used by both the on-screen preview and the exported file, so the
 *  export can never drift from what the user sees. */
object DocRenderer {

  // LruCache sizeOf returns KB; previous maxSize=8 meant 8 KB, evicting every single image!
  private val bitmapCacheSizeKb: Int = run {
    val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    (maxKb / 12).coerceIn(4 * 1024, 24 * 1024)
  }

  private val bitmapCache = object : LruCache<String, Bitmap>(bitmapCacheSizeKb) {
    override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
  }

  /** Adapts preview resolution to device heap so 2 GB ARMv7 phones stay fast and smooth. */
  fun recommendedPreviewWidth(): Int {
    val maxMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
    return when {
      maxMb <= 160 -> 480
      maxMb <= 256 -> 640
      else -> 800
    }
  }

  /** Caps exported bitmap dimensions so ARGB_8888 allocation cannot OOM low-RAM ARMv7 devices. */
  fun safeExportDims(reqW: Int, reqH: Int, quality: String = "balanced"): Pair<Int, Int> {
    val maxMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
    val maxEdge = when (quality) {
      "compat" -> 1600
      "high" -> if (maxMb >= 384) 4096 else 2560
      else -> if (maxMb <= 160) 1920 else 2560
    }
    var w = reqW.coerceIn(1, 8192)
    var h = reqH.coerceIn(1, 8192)
    val longest = maxOf(w, h)
    if (longest > maxEdge) {
      val s = maxEdge.toFloat() / longest.toFloat()
      w = (w * s).toInt().coerceAtLeast(1)
      h = (h * s).toInt().coerceAtLeast(1)
    }
    // Keep ARGB_8888 footprint <= ~28% of JVM max heap
    val maxPixels = ((Runtime.getRuntime().maxMemory() * 0.28) / 4.0).toLong().coerceAtLeast(1024L * 1024L)
    val pixels = w.toLong() * h.toLong()
    if (pixels > maxPixels) {
      val s = kotlin.math.sqrt(maxPixels.toDouble() / pixels.toDouble()).toFloat()
      w = (w * s).toInt().coerceAtLeast(1)
      h = (h * s).toInt().coerceAtLeast(1)
    }
    return w to h
  }

  private val fontMap = java.util.concurrent.ConcurrentHashMap<String, Typeface>()

  val fontFamilies = listOf("system", "tajawal", "amiri", "mono")

  /** Bumped when the font map finishes loading, so screens can redraw with the real faces. */
  private val fontsVersionState = androidx.compose.runtime.mutableIntStateOf(0)
  val fontsVersion: Int get() = fontsVersionState.intValue

  @Volatile private var fontsLoading = false

  /** Parsing ten typefaces on the main thread was part of the slow cold start; do it off-thread. */
  fun preloadFontsAsync(context: Context) {
    if (fontMap.isNotEmpty() || fontsLoading) return
    fontsLoading = true
    val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    Thread {
      try {
        initFonts(context.applicationContext)
      } catch (_: Throwable) {
      }
      fontsLoading = false
      mainHandler.post {
        fontsVersionState.intValue = fontsVersionState.intValue + 1
      }
    }.start()
  }

  /** Bundled Arabic families, loaded once at app start. */
  fun initFonts(context: Context) {
    if (fontMap.isNotEmpty()) return
    fontMap["system"] = Typeface.DEFAULT
    val specs = mapOf(
      "tajawal" to "fonts/Tajawal-Regular.ttf",
      "tajawal-bold" to "fonts/Tajawal-Bold.ttf",
      "amiri" to "fonts/Amiri-Regular.ttf",
      "amiri-bold" to "fonts/Amiri-Bold.ttf",
      "almarai" to "fonts/Almarai-Regular.ttf",
      "almarai-bold" to "fonts/Almarai-Bold.ttf",
      "cairo" to "fonts/Cairo-Regular.ttf",
      "cairo-bold" to "fonts/Cairo-Bold.ttf",
      "kufi" to "fonts/NotoKufi-Regular.ttf",
      "kufi-bold" to "fonts/NotoKufi-Bold.ttf"
    )
    for ((key, path) in specs) {
      try {
        fontMap[key] = Typeface.createFromAsset(context.assets, path)
      } catch (_: Throwable) {
      }
    }
    registerUserFonts(context)
    if (!fontMap.containsKey("tajawal")) fontMap["tajawal"] = Typeface.SANS_SERIF
    if (!fontMap.containsKey("amiri")) fontMap["amiri"] = Typeface.SERIF
    for (f in listOf("almarai", "cairo", "kufi")) if (!fontMap.containsKey(f)) fontMap[f] = Typeface.SANS_SERIF
    fontMap["mono"] = Typeface.MONOSPACE
  }

  /** Fonts the user imported from their device; they sit next to the bundled ones. */
  fun registerUserFonts(context: Context) {
    UserFonts.load(context)
    for (f in UserFonts.fonts) {
      try {
        fontMap[f.first] = Typeface.createFromFile(File(UserFonts.dir(context), f.third))
      } catch (_: Throwable) {
      }
    }
  }

  fun typeface(family: String, bold: Boolean): Typeface {
    if (family.startsWith("user:")) return fontMap[family] ?: Typeface.SANS_SERIF
    return when (family) {
      "tajawal" -> fontMap[if (bold) "tajawal-bold" else "tajawal"] ?: Typeface.SANS_SERIF
      "amiri" -> fontMap[if (bold) "amiri-bold" else "amiri"] ?: Typeface.SERIF
      "almarai" -> fontMap[if (bold) "almarai-bold" else "almarai"] ?: Typeface.SANS_SERIF
      "cairo" -> fontMap[if (bold) "cairo-bold" else "cairo"] ?: Typeface.SANS_SERIF
      "kufi" -> fontMap[if (bold) "kufi-bold" else "kufi"] ?: Typeface.SANS_SERIF
      "mono" -> Typeface.MONOSPACE
      else -> if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
  }

  private fun drawDocBackground(canvas: Canvas, doc: Doc, transparent: Boolean = false) {
    if (doc.background == 0 && doc.background2 == 0) {
      if (!transparent) drawCheckerboard(canvas, doc.width.toFloat(), doc.height.toFloat())
      return
    }
    if (doc.background2 != 0 && !transparent) {
      val rad = Math.toRadians(doc.backgroundAngle.toDouble())
      val w = doc.width.toFloat()
      val h = doc.height.toFloat()
      val cx = w / 2f
      val cy = h / 2f
      val len = kotlin.math.hypot(w.toDouble(), h.toDouble()).toFloat() / 2f
      val dx = kotlin.math.cos(rad).toFloat() * len
      val dy = kotlin.math.sin(rad).toFloat() * len
      val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, doc.background, doc.background2, Shader.TileMode.CLAMP)
      }
      canvas.drawRect(0f, 0f, w, h, p)
    } else if (!transparent) {
      canvas.drawColor(if (doc.background == 0) 0xFFFFFFFF.toInt() else doc.background)
    }
  }

  fun render(doc: Doc, targetWidth: Int, assetsDir: File): Bitmap {
    val w = targetWidth.coerceIn(1, 8192)
    val h = (w.toFloat() * doc.height.toFloat() / doc.width.toFloat()).toInt().coerceIn(1, 8192)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val scale = w.toFloat() / doc.width.toFloat()
    canvas.scale(scale, scale)
    drawDocBackground(canvas, doc, transparent = false)
    for (layer in doc.layers) {
      if (!layer.visible) continue
      drawLayer(canvas, doc, layer, assetsDir)
    }
    return bmp
  }

  /** Renders the design onto a canvas of any shape: fitted inside the target, centred, with the
   *  design's own background or nothing at all when a transparent export was asked for. */
  fun renderOn(doc: Doc, outW: Int, outH: Int, transparent: Boolean, assetsDir: File): Bitmap {
    val w = outW.coerceIn(1, 8192)
    val h = outH.coerceIn(1, 8192)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    if (!transparent) {
      if (doc.background2 != 0) {
        val rad = Math.toRadians(doc.backgroundAngle.toDouble())
        val cx = w / 2f
        val cy = h / 2f
        val len = kotlin.math.hypot(w.toDouble(), h.toDouble()).toFloat() / 2f
        val dx = kotlin.math.cos(rad).toFloat() * len
        val dy = kotlin.math.sin(rad).toFloat() * len
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
          shader = LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, doc.background, doc.background2, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
      } else {
        canvas.drawColor(if (doc.background == 0) 0xFFFFFFFF.toInt() else doc.background)
      }
    }
    val scale = minOf(w.toFloat() / doc.width, h.toFloat() / doc.height)
    val dx = (w - doc.width * scale) / 2f
    val dy = (h - doc.height * scale) / 2f
    canvas.save()
    canvas.translate(dx, dy)
    canvas.scale(scale, scale)
    for (layer in doc.layers) {
      if (!layer.visible) continue
      drawLayer(canvas, doc, layer, assetsDir)
    }
    canvas.restore()
    return bmp
  }

  /** Renders the background and all visible layers strictly below [targetLayerId]. */
  fun renderBelowLayer(doc: Doc, targetLayerId: String, targetWidth: Int, assetsDir: File): Bitmap {
    val w = targetWidth.coerceIn(1, 8192)
    val h = (w.toFloat() * doc.height.toFloat() / doc.width.toFloat()).toInt().coerceIn(1, 8192)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val scale = w.toFloat() / doc.width.toFloat()
    canvas.scale(scale, scale)
    drawDocBackground(canvas, doc, transparent = false)
    for (layer in doc.layers) {
      if (layer.id == targetLayerId) break
      if (!layer.visible) continue
      drawLayer(canvas, doc, layer, assetsDir)
    }
    return bmp
  }

  /** Renders all visible layers strictly above [targetLayerId] on a transparent canvas. */
  fun renderAboveLayer(doc: Doc, targetLayerId: String, targetWidth: Int, assetsDir: File): Bitmap {
    val w = targetWidth.coerceIn(1, 8192)
    val h = (w.toFloat() * doc.height.toFloat() / doc.width.toFloat()).toInt().coerceIn(1, 8192)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val scale = w.toFloat() / doc.width.toFloat()
    canvas.scale(scale, scale)
    var found = false
    for (layer in doc.layers) {
      if (layer.id == targetLayerId) {
        found = true
        continue
      }
      if (!found || !layer.visible) continue
      drawLayer(canvas, doc, layer, assetsDir)
    }
    return bmp
  }

  /** Composites cached below/above layers with [layer] and an optional in-progress erase stroke. */
  fun renderEraseComposite(
    doc: Doc,
    layer: LayerModel,
    extraStroke: EraseStroke?,
    below: Bitmap,
    above: Bitmap,
    assetsDir: File,
    recycleInto: Bitmap? = null
  ): Bitmap {
    val w = below.width
    val h = below.height
    val bmp = if (recycleInto != null && !recycleInto.isRecycled && recycleInto.width == w && recycleInto.height == h) {
      recycleInto
    } else {
      Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    }
    bmp.eraseColor(0)
    val canvas = Canvas(bmp)
    canvas.drawBitmap(below, 0f, 0f, null)
    if (layer.visible) {
      val scale = w.toFloat() / doc.width.toFloat()
      val saved = canvas.save()
      canvas.scale(scale, scale)
      val img = layer.image
      val effLayer = if (extraStroke != null && extraStroke.points.isNotEmpty() && img != null) {
        layer.copy(image = img.copy(eraseStrokes = img.eraseStrokes + extraStroke))
      } else layer
      drawLayer(canvas, doc, effLayer, assetsDir)
      canvas.restoreToCount(saved)
    }
    canvas.drawBitmap(above, 0f, 0f, null)
    return bmp
  }

  /** Renders a single layer on its own, used to drag it live without re-rendering the document. */
  /** A cropped layer preview plus the rect it was cropped to, in canvas units around the box centre. */
  data class LayerPreview(val bitmap: Bitmap, val ink: RectF)

  fun renderLayerOnly(doc: Doc, layer: LayerModel, targetWidth: Int, assetsDir: File): Bitmap? =
    renderLayerPreview(doc, layer, targetWidth, assetsDir)?.bitmap

  fun renderLayerPreview(doc: Doc, layer: LayerModel, targetWidth: Int, assetsDir: File): LayerPreview? {
    return try {
      if (layer.kind == LayerKind.BACKGROUND) return null
      val b = boundsOf(doc, layer)
      if (b.width() <= 1f || b.height() <= 1f) return null
      val scale = targetWidth / b.width()
      val w = (b.width() * scale).toInt().coerceIn(1, 2048)
      val h = (b.height() * scale).toInt().coerceIn(1, 2048)
      val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      val c = Canvas(bmp)
      c.scale(scale, scale)
      c.translate(b.width() / 2f, b.height() / 2f)
      when (layer.kind) {
        LayerKind.TEXT -> drawTextLayer(c, doc, layer, 255)
        LayerKind.SHAPE -> drawShapeLayer(c, layer, b.width(), b.height(), 255, assetsDir)
        LayerKind.IMAGE -> drawImageLayer(c, layer, b.width(), b.height(), assetsDir, 255)
        LayerKind.DRAWING -> drawDrawingLayer(c, doc, layer, 255)
        LayerKind.BACKGROUND -> Unit
      }
      // crop to the ink: a wide text box scaled down to a 34dp chip shows nothing,
      // so the preview follows the glyphs instead of the empty box around them
      val ink = inkRect(bmp)
      val cropped = if (ink == null) bmp else Bitmap.createBitmap(bmp, ink.left, ink.top, ink.width(), ink.height())
      if (cropped !== bmp) bmp.recycle()
      val rect = if (ink == null) {
        RectF(b.left, b.top, b.right, b.bottom)
      } else {
        RectF(
          b.left + ink.left / scale,
          b.top + ink.top / scale,
          b.left + ink.right / scale,
          b.top + ink.bottom / scale
        )
      }
      LayerPreview(cropped, rect)
    } catch (t: Throwable) {
      null
    }
  }

  /** The ink rectangle inside a layer bitmap, or null when the layer is empty or fills it. */
  private fun inkRect(src: Bitmap): android.graphics.Rect? {
    val w = src.width
    val h = src.height
    if (w < 3 || h < 3) return null
    val px = IntArray(w * h)
    src.getPixels(px, 0, w, 0, 0, w, h)
    var minX = w
    var minY = h
    var maxX = -1
    var maxY = -1
    var y = 0
    while (y < h) {
      val row = y * w
      var x = 0
      while (x < w) {
        if ((px[row + x] ushr 24) > 12) {
          if (x < minX) minX = x
          if (x > maxX) maxX = x
          if (y < minY) minY = y
          if (y > maxY) maxY = y
        }
        x++
      }
      y++
    }
    if (maxX < 0) return null
    val pad = 2
    val l = (minX - pad).coerceAtLeast(0)
    val t = (minY - pad).coerceAtLeast(0)
    val r = (maxX + pad + 1).coerceAtMost(w)
    val b = (maxY + pad + 1).coerceAtMost(h)
    if (l == 0 && t == 0 && r == w && b == h) return null
    return android.graphics.Rect(l, t, r, b)
  }

  private fun cropToInk(src: Bitmap): Bitmap {
    val w = src.width
    val h = src.height
    if (w < 3 || h < 3) return src
    val px = IntArray(w * h)
    src.getPixels(px, 0, w, 0, 0, w, h)
    var minX = w
    var minY = h
    var maxX = -1
    var maxY = -1
    var y = 0
    while (y < h) {
      var x = 0
      val row = y * w
      while (x < w) {
        if ((px[row + x] ushr 24) > 12) {
          if (x < minX) minX = x
          if (x > maxX) maxX = x
          if (y < minY) minY = y
          if (y > maxY) maxY = y
        }
        x++
      }
      y++
    }
    if (maxX < 0) return src
    val pad = 2
    val l = (minX - pad).coerceAtLeast(0)
    val t = (minY - pad).coerceAtLeast(0)
    val r = (maxX + pad + 1).coerceAtMost(w)
    val b = (maxY + pad + 1).coerceAtMost(h)
    if (l == 0 && t == 0 && r == w && b == h) return src
    val out = Bitmap.createBitmap(src, l, t, r - l, b - t)
    return if (out === src) src else out
  }

  private fun drawCheckerboard(canvas: Canvas, w: Float, h: Float) {
    val cell = (w / 24f).coerceAtLeast(8f)
    val light = Paint().apply { color = 0xFFF3F4F6.toInt() }
    val dark = Paint().apply { color = 0xFFE5E7EB.toInt() }
    canvas.drawRect(0f, 0f, w, h, light)
    var y = 0f
    var row = 0
    while (y < h) {
      var x = 0f
      var col = 0
      while (x < w) {
        if ((row + col) % 2 == 1) canvas.drawRect(x, y, x + cell, y + cell, dark)
        x += cell
        col++
      }
      y += cell
      row++
    }
  }

  private fun paintFor(doc: Doc, layer: LayerModel, alpha: Int): TextPaint {
    val p = layer.text ?: return TextPaint()
    return TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      textSize = p.fontSize
      color = p.color
      this.alpha = alpha
      typeface = typeface(p.fontFamily, p.bold)
      // Arabic joins break when glyphs are pulled together, so tracking is clamped to 0+ for it
      val ls = if (isArabic(p.text)) p.letterSpacing.coerceAtLeast(0f) else p.letterSpacing
      if (ls != 0f) letterSpacing = ls
      if (p.shadow > 0f) {
        val k = p.shadow.coerceIn(0f, 1f)
        setShadowLayer(
          (p.fontSize * (0.02f + 0.30f * p.shadowBlur.coerceIn(0f, 1f)) * k).coerceAtLeast(1f),
          0f,
          (p.fontSize * 0.14f * p.shadowDy.coerceIn(-1f, 1f) * k),
          withAlpha(p.shadowColor, (150 + 105 * k).toInt().coerceIn(0, 255))
        )
      }
    }
  }

  private fun withAlpha(color: Int, a: Int): Int =
    (color and 0x00FFFFFF) or ((a.coerceIn(0, 255)) shl 24)

  /** Text with any per-range styling applied. Falls back to the plain string when a layer
   *  has no spans, so nothing about shaping or direction changes for ordinary text. */
  fun styledText(p: studio.noorcut.app.core.model.TextProps, alpha: Int = 255): CharSequence {
    if (p.spans.isEmpty()) return p.text
    val sp = SpannableString(p.text)
    for (s in p.spans) {
      val a = s.start.coerceIn(0, p.text.length)
      val b = s.end.coerceIn(0, p.text.length)
      if (a >= b) continue
      if (s.color != 0) {
        val c = if (alpha >= 255) s.color else withAlpha(s.color, alpha)
        sp.setSpan(ForegroundColorSpan(c), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
      }
      if (s.weight == 1) sp.setSpan(StyleSpan(Typeface.BOLD), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
      if (s.weight == 2) sp.setSpan(StyleSpan(Typeface.NORMAL), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
      if (s.size > 0f) sp.setSpan(RelativeSizeSpan(s.size), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return sp
  }

  fun textLayout(doc: Doc, layer: LayerModel): StaticLayout? {
    val p = layer.text ?: return null
    val paint = paintFor(doc, layer, 255)
    val cs = styledText(p)
    val width = (doc.width * p.boxWidth).toInt().coerceAtLeast(1)
    val alignment = when (p.align) {
      0 -> Layout.Alignment.ALIGN_NORMAL
      2 -> Layout.Alignment.ALIGN_OPPOSITE
      else -> Layout.Alignment.ALIGN_CENTER
    }
    val direction = if (isArabic(p.text)) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR
    return StaticLayout.Builder.obtain(cs, 0, cs.length, paint, width)
      .setAlignment(alignment)
      .setLineSpacing(0f, p.lineSpacing)
      .setIncludePad(false)
      .setTextDirection(direction)
      .build()
  }

  private fun isArabic(text: String): Boolean = text.any { it.code in 0x0600..0x06FF || it.code in 0x0750..0x077F || it.code in 0xFB50..0xFDFF }

  // boundsOf used to rebuild a StaticLayout for every text layer on every touch, which is what
  // made selecting feel slow. Bounds are cached per layer instance: a changed layer is a new
  // instance, so a stale entry can never be served.
  private val boundsCache = java.util.IdentityHashMap<LayerModel, RectF>()
  private var boundsW = -1
  private var boundsH = -1
  private var boundsFontsVersion = -1

  fun boundsOf(doc: Doc, layer: LayerModel): RectF {
    val fv = fontsVersion
    if (doc.width != boundsW || doc.height != boundsH || fv != boundsFontsVersion) {
      boundsCache.clear()
      inkCache.clear()
      boundsW = doc.width
      boundsH = doc.height
      boundsFontsVersion = fv
    }
    boundsCache[layer]?.let { return RectF(it) }
    val r = computeBounds(doc, layer)
    if (boundsCache.size > 256) boundsCache.clear()
    boundsCache[layer] = RectF(r)
    return r
  }

  /**
   * The box the glyphs actually paint, in doc space. The selection frame used to be the layout
   * box, and Arabic marks (shadda, damma) sit above the line box, so the frame ended up beside
   * the word instead of around it. This measures the drawn lines and the font's real ascent and
   * descent, so the frame wraps the ink. Falls back to the layout box for everything but text.
   */
  fun paintedBoundsOf(doc: Doc, layer: LayerModel): RectF {
    val b = boundsOf(doc, layer)
    if (layer.kind != LayerKind.TEXT) return b
    val layout = textLayout(doc, layer) ?: return b
    if (layout.lineCount <= 0) return b
    val fm = layout.paint.fontMetrics
    val halfW = layout.width / 2f
    val halfH = layout.height / 2f
    var minL = Float.MAX_VALUE
    var maxR = -Float.MAX_VALUE
    var minTop = 0f
    var maxBottom = layout.height.toFloat()
    for (i in 0 until layout.lineCount) {
      val baseline = layout.getLineBaseline(i).toFloat()
      minL = minOf(minL, layout.getLineLeft(i))
      maxR = maxOf(maxR, layout.getLineRight(i))
      minTop = minOf(minTop, baseline + fm.top)
      maxBottom = maxOf(maxBottom, baseline + fm.bottom)
    }
    if (minL > maxR) return b
    val cx = b.centerX()
    val cy = b.centerY()
    return RectF(cx + minL - halfW, cy + minTop - halfH, cx + maxR - halfW, cy + maxBottom - halfH)
  }

  // The frame has to contain the ink, marks and all: a shadda at 94 with line height 1 rises
  // above anything fontMetrics or layout.height reports, so rasterise the laid-out text into a
  // generously padded bitmap and scan alpha pixels. Cached per layer instance and cleared when
  // canvas size or fonts change.
  private val inkCache = java.util.IdentityHashMap<LayerModel, RectF>()

  fun inkBoundsOf(doc: Doc, layer: LayerModel): RectF {
    if (layer.kind != LayerKind.TEXT) return boundsOf(doc, layer)
    val b = boundsOf(doc, layer)
    inkCache[layer]?.let { return RectF(it) }
    val p = layer.text ?: return b
    if (p.text.isEmpty()) return b

    val isManual = p.justify || p.sizeGradient != 0f || p.leadGradient != 0f || p.leader != 0
    val layout = if (isManual) null else textLayout(doc, layer)
    if (!isManual && (layout == null || layout.lineCount <= 0 || layout.width <= 0 || layout.height <= 0)) {
      return b
    }

    val maxSpanScale = p.spans.maxOfOrNull { it.size }?.takeIf { it > 1f } ?: 1f
    val gradFactor = if (isManual) 1f + kotlin.math.abs(p.sizeGradient).coerceIn(0f, 0.8f) else 1f
    val maxFontSize = (p.fontSize * maxSpanScale * gradFactor).coerceAtLeast(8f)
    val strokePad = p.stroke.coerceAtLeast(0f)

    val baseW = (layout?.width ?: (doc.width * p.boxWidth).toInt()).coerceAtLeast(1)
    val baseH = (layout?.height ?: maxOf(b.height(), maxFontSize * 2.5f).toInt()).coerceAtLeast(1)
    val padX = (maxFontSize * 0.8f + strokePad).toInt().coerceAtLeast(48)
    val padTop = (maxFontSize * 1.4f + strokePad + if (isManual) baseH * 0.35f else 0f).toInt().coerceAtLeast(48)
    val padBottom = (maxFontSize * 1.2f + strokePad + if (isManual) baseH * 0.35f else 0f).toInt().coerceAtLeast(48)

    val rawW = (baseW + padX * 2).coerceAtLeast(1)
    val rawH = (baseH + padTop + padBottom).coerceAtLeast(1)
    val maxPixels = 2_000_000.0
    val totalPixels = rawW.toDouble() * rawH.toDouble()
    val scale = if (totalPixels > maxPixels) {
      kotlin.math.sqrt(maxPixels / totalPixels).toFloat().coerceIn(0.1f, 1f)
    } else 1f
    val bmpW = (rawW * scale).toInt().coerceAtLeast(1)
    val bmpH = (rawH * scale).toInt().coerceAtLeast(1)
    val cxInBmp = rawW / 2f
    val cyInBmp = padTop + baseH / 2f

    // Measure actual glyph + diacritic + stroke ink (excluding scrim plates and shadow blur).
    val measureLayer = layer.copy(text = p.copy(scrim = 0f, shadow = 0f))
    val bmp = android.graphics.Bitmap.createBitmap(bmpW, bmpH, android.graphics.Bitmap.Config.ARGB_8888)
    try {
      val canvas = Canvas(bmp)
      canvas.scale(scale, scale)
      canvas.translate(cxInBmp, cyInBmp)
      drawTextLayer(canvas, doc, measureLayer, 255)

      val px = IntArray(bmpW * bmpH)
      bmp.getPixels(px, 0, bmpW, 0, 0, bmpW, bmpH)
      var l = Int.MAX_VALUE
      var t = Int.MAX_VALUE
      var r = -1
      var bo = -1
      for (y in 0 until bmpH) {
        val row = y * bmpW
        for (x in 0 until bmpW) {
          if ((px[row + x] ushr 24) != 0) {
            if (x < l) l = x
            if (x > r) r = x
            if (t == Int.MAX_VALUE) t = y
            bo = y
          }
        }
      }
      if (r < l || bo < t) {
        android.util.Log.i("NoorCraft", "ink ${layer.id} empty raster, falling back to layout box $b")
        return b
      }
      val rect = RectF(
        b.centerX() + (l / scale - cxInBmp),
        b.centerY() + (t / scale - cyInBmp),
        b.centerX() + ((r + 1) / scale - cxInBmp),
        b.centerY() + ((bo + 1) / scale - cyInBmp)
      )
      // a rect that is empty, non-finite or bigger than the page is a bug, not a frame: a bad
      // rect draws nothing and looks exactly like a dead tap, which is worse than a wrong frame
      val sane = rect.width() > 0f && rect.height() > 0f &&
        rect.left.isFinite() && rect.top.isFinite() && rect.right.isFinite() && rect.bottom.isFinite() &&
        rect.width() <= doc.width * 3f && rect.height() <= doc.height * 3f
      if (!sane) {
        android.util.Log.i("NoorCraft", "ink ${layer.id} rejected raster rect $rect, using layout box $b")
        return b
      }
      android.util.Log.i("NoorCraft", "ink ${layer.id} raster=$rect layout=$b scale=$scale")
      if (inkCache.size > 256) inkCache.clear()
      inkCache[layer] = RectF(rect)
      return rect
    } finally {
      bmp.recycle()
    }
  }

  private fun computeBounds(doc: Doc, layer: LayerModel): RectF {
    val cw = doc.width.toFloat()
    val ch = doc.height.toFloat()
    return when (layer.kind) {
      LayerKind.TEXT -> {
        // the frame hugs the words, not the text box: a 200px label inside a 900px box
        // must not get a selection frame the width of the canvas
        val layout = textLayout(doc, layer)
        var bw = (cw * 0.8f)
        var bh = (cw * 0.15f)
        if (layout != null) {
          var widest = 0f
          for (i in 0 until layout.lineCount) widest = widest.coerceAtLeast(layout.getLineWidth(i))
          if (widest > 0f) bw = widest
          bh = layout.height.toFloat()
        }
        RectF((cw - bw) / 2f, (ch - bh) / 2f, (cw + bw) / 2f, (ch + bh) / 2f)
      }
      LayerKind.SHAPE -> {
        val p = layer.shape ?: studio.noorcut.app.core.model.ShapeProps()
        val sw = cw * (if (p.w > 0f) p.w else p.size)
        val sh = ch * (if (p.h > 0f) p.h else p.size)
        RectF((cw - sw) / 2f, (ch - sh) / 2f, (cw + sw) / 2f, (ch + sh) / 2f)
      }
      LayerKind.IMAGE -> {
        val iw = (layer.image?.width ?: 1).coerceAtLeast(1).toFloat()
        val ih = (layer.image?.height ?: 1).coerceAtLeast(1).toFloat()
        val target = cw * 0.7f
        val s = if (iw >= ih) target / iw else (ch * 0.7f) / ih
        val bw = iw * s
        val bh = ih * s
        RectF((cw - bw) / 2f, (ch - bh) / 2f, (cw + bw) / 2f, (ch + bh) / 2f)
      }
      LayerKind.DRAWING -> RectF(0f, 0f, cw, ch)
      LayerKind.BACKGROUND -> RectF(0f, 0f, cw, ch)
    }
  }

  private fun blendPorterDuff(mode: String): android.graphics.PorterDuff.Mode? = when (mode) {
    "multiply" -> android.graphics.PorterDuff.Mode.MULTIPLY
    "screen" -> android.graphics.PorterDuff.Mode.SCREEN
    "overlay" -> android.graphics.PorterDuff.Mode.OVERLAY
    "darken" -> android.graphics.PorterDuff.Mode.DARKEN
    "lighten" -> android.graphics.PorterDuff.Mode.LIGHTEN
    else -> null
  }

  private fun drawLayer(canvas: Canvas, doc: Doc, layer: LayerModel, assetsDir: File) {
    if (layer.kind == LayerKind.BACKGROUND) {
      drawBackgroundLayer(canvas, doc, layer, assetsDir)
      return
    }
    val b = boundsOf(doc, layer)
    val cx = b.centerX() + layer.transform.x
    val cy = b.centerY() + layer.transform.y
    val alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).toInt()
    val xfer = blendPorterDuff(layer.blendMode)
    val saved = if (xfer != null) {
      val layerPaint = Paint().apply { xfermode = android.graphics.PorterDuffXfermode(xfer) }
      canvas.saveLayer(0f, 0f, doc.width.toFloat(), doc.height.toFloat(), layerPaint)
    } else {
      canvas.save()
    }
    val fx = if (layer.transform.flipX) -1f else 1f
    val fy = if (layer.transform.flipY) -1f else 1f
    canvas.translate(cx, cy)
    canvas.rotate(layer.transform.rotation)
    canvas.scale(layer.transform.scale * fx, layer.transform.scale * fy)
    when (layer.kind) {
      LayerKind.TEXT -> drawTextLayer(canvas, doc, layer, alpha)
      LayerKind.SHAPE -> drawShapeLayer(canvas, layer, b.width(), b.height(), alpha, assetsDir)
      LayerKind.IMAGE -> drawImageLayer(canvas, layer, b.width(), b.height(), assetsDir, alpha)
      LayerKind.DRAWING -> drawDrawingLayer(canvas, doc, layer, alpha)
      LayerKind.BACKGROUND -> Unit
    }
    canvas.restoreToCount(saved)
  }

  private fun drawDrawingLayer(canvas: Canvas, doc: Doc, layer: LayerModel, alpha: Int) {
    val strokes = layer.drawing?.strokes ?: return
    if (strokes.isEmpty()) return
    val halfW = doc.width / 2f
    val halfH = doc.height / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }
    val path = Path()
    for (s in strokes) {
      val pts = s.points
      if (pts.isEmpty()) continue
      paint.color = s.color
      paint.alpha = alpha
      paint.strokeWidth = s.width.coerceAtLeast(1f)
      if (pts.size == 1) {
        paint.style = Paint.Style.FILL
        canvas.drawCircle(pts[0].x - halfW, pts[0].y - halfH, s.width / 2f, paint)
        paint.style = Paint.Style.STROKE
        continue
      }
      path.reset()
      path.moveTo(pts[0].x - halfW, pts[0].y - halfH)
      for (i in 1 until pts.size) {
        val prev = pts[i - 1]
        val cur = pts[i]
        val mx = (prev.x + cur.x) / 2f - halfW
        val my = (prev.y + cur.y) / 2f - halfH
        path.quadTo(prev.x - halfW, prev.y - halfH, mx, my)
      }
      val last = pts.last()
      path.lineTo(last.x - halfW, last.y - halfH)
      canvas.drawPath(path, paint)
    }
  }

  private fun drawBackgroundLayer(canvas: Canvas, doc: Doc, layer: LayerModel, assetsDir: File) {
    val assetId = layer.image?.assetId ?: return
    if (assetId.isEmpty()) return
    val bmp = decodeSampled(File(assetsDir, assetId), doc.width) ?: return
    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).toInt() }
    val dst = RectF(0f, 0f, doc.width.toFloat(), doc.height.toFloat())
    val docAspect = doc.width.toFloat() / doc.height.toFloat()
    val imgAspect = bmp.width.toFloat() / bmp.height.toFloat()
    val src: android.graphics.Rect = if (imgAspect > docAspect) {
      val w = (bmp.height * docAspect).toInt()
      val left = (bmp.width - w) / 2
      android.graphics.Rect(left, 0, left + w, bmp.height)
    } else {
      val h = (bmp.width / docAspect).toInt()
      val top = (bmp.height - h) / 2
      android.graphics.Rect(0, top, bmp.width, top + h)
    }
    canvas.save()
    canvas.translate(layer.transform.x, layer.transform.y)
    canvas.rotate(layer.transform.rotation, doc.width / 2f, doc.height / 2f)
    canvas.drawBitmap(bmp, src, dst, paint)
    canvas.restore()
  }

  /** The line system: every line packed at its own size, justification by widening the gaps
   *  between words (never between letters - that would break the Arabic joins), and an optional
   *  ramp of size or leading across the lines. */
  private fun drawManualLines(
    canvas: Canvas, doc: Doc, layer: LayerModel,
    p: studio.noorcut.app.core.model.TextProps, alpha: Int
  ) {
    val boxW = (doc.width * p.boxWidth).coerceAtLeast(1f)
    val paint = paintFor(doc, layer, alpha)
    val rtl = isArabic(p.text)
    val words = p.text.split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return
    val sizeRamp = p.sizeGradient.coerceIn(-0.8f, 0.8f)
    val leadRamp = p.leadGradient.coerceIn(-0.8f, 0.8f)
    fun sizeAt(i: Int, n: Int): Float {
      val t = if (n <= 1) 0f else i.toFloat() / (n - 1).toFloat()
      return (p.fontSize * (1f + sizeRamp * (t - 0.5f) * 2f)).coerceAtLeast(4f)
    }
    fun pack(estimate: Int): Pair<List<List<String>>, List<Float>> {
      val out = mutableListOf<List<String>>()
      val sizes = mutableListOf<Float>()
      var cur = mutableListOf<String>()
      var idx = 0
      fun widthOf(ws: List<String>, sz: Float): Float {
        if (ws.isEmpty()) return 0f
        paint.textSize = sz
        var t = 0f
        for ((k, w) in ws.withIndex()) { t += paint.measureText(w); if (k < ws.size - 1) t += paint.measureText(" ") }
        return t
      }
      for (w in words) {
        val sz = sizeAt(idx, estimate)
        if (cur.isNotEmpty() && widthOf(cur + w, sz) > boxW) {
          out.add(cur); sizes.add(sz); idx++; cur = mutableListOf(w)
        } else cur = (cur + w).toMutableList()
      }
      if (cur.isNotEmpty()) { out.add(cur); sizes.add(sizeAt(idx, estimate)) }
      return out to sizes
    }
    val guess = pack(1).first.size.coerceAtLeast(1)
    val packed = pack(guess)
    val lines = packed.first
    val sizes = packed.second
    val n = lines.size
    if (n == 0) return
    fun leadAt(i: Int): Float {
      val t = if (n <= 1) 0f else i.toFloat() / (n - 1).toFloat()
      return (1f + leadRamp * (t - 0.5f) * 2f).coerceAtLeast(0.4f)
    }
    var total = 0f
    // floor the gap at the line's own size so a ramp can never let descenders touch
    fun lineHeight(i: Int): Float = (sizes[i] * p.lineSpacing * leadAt(i)).coerceAtLeast(sizes[i] * 1.08f)
    for (i in 0 until n) total += lineHeight(i)
    var y = -total / 2f
    for (i in 0 until n) {
      val sz = sizes[i]
      paint.textSize = sz
      val fm = paint.fontMetrics
      val baseline = y - fm.ascent
      val ws = lines[i]
      val spaceW = paint.measureText(" ")
      var natural = 0f
      for ((k, w) in ws.withIndex()) { natural += paint.measureText(w); if (k < ws.size - 1) natural += spaceW }
      val stretch = p.justify && i < n - 1 && ws.size > 1
      val extra = if (stretch) ((boxW - natural) / (ws.size - 1)).coerceAtLeast(0f) else 0f
      val lineW = natural + extra * (ws.size - 1)
      val left = when (p.align) {
        0 -> if (rtl) boxW / 2f - lineW else -boxW / 2f
        2 -> if (rtl) -boxW / 2f else boxW / 2f - lineW
        else -> -lineW / 2f
      }
      // a menu row: the last word is the price, pushed to the tab stop, with a leader between
      if (p.leader != 0 && ws.size >= 2) {
        val price = ws.last()
        val name = ws.dropLast(1).joinToString(" ")
        val priceW = paint.measureText(price)
        val nameW = paint.measureText(name)
        val boxLeft = -boxW / 2f
        val boxRight = boxW / 2f
        val tabX = boxLeft + boxW * p.tab.coerceIn(0.05f, 0.95f)
        if (rtl) {
          canvas.drawText(name, boxRight - nameW, baseline, paint)
          canvas.drawText(price, tabX, baseline, paint)
          val from = tabX + priceW + 10f
          val to = boxRight - nameW - 10f
          if (to > from) drawLeader(canvas, paint, from, to, baseline, sz, p.leader)
        } else {
          canvas.drawText(name, boxLeft, baseline, paint)
          canvas.drawText(price, tabX, baseline, paint)
          val from = boxLeft + nameW + 10f
          val to = tabX - 10f
          if (to > from) drawLeader(canvas, paint, from, to, baseline, sz, p.leader)
        }
      } else {
        var cursor = if (rtl) left + lineW else left
        for (w in ws) {
          val ww = paint.measureText(w)
          if (rtl) {
            canvas.drawText(w, cursor - ww, baseline, paint)
            cursor -= ww + spaceW + extra
          } else {
            canvas.drawText(w, cursor, baseline, paint)
            cursor += ww + spaceW + extra
          }
        }
      }
      y += lineHeight(i)
    }
  }

  /** Fills the gap between a name and its price: dots, or a hairline rule. */
  private fun drawLeader(canvas: Canvas, paint: TextPaint, from: Float, to: Float, baseline: Float, size: Float, mode: Int) {
    if (mode == 2) {
      val y = baseline - size * 0.28f
      canvas.drawLine(from, y, to, y, Paint(paint).apply { strokeWidth = (size * 0.05f).coerceAtLeast(1f) })
    } else {
      val dot = "."
      val dw = paint.measureText(dot + " ")
      var x = from
      while (x < to - dw) {
        canvas.drawText(dot, x, baseline, paint)
        x += dw * 1.8f
      }
    }
  }

  /** Dark plate behind a text block when the line system is drawing the text itself. */
  private fun drawTextScrim(
    canvas: Canvas, doc: Doc, layer: LayerModel,
    p: studio.noorcut.app.core.model.TextProps, alpha: Int
  ) {
    val k = p.scrim.coerceIn(0f, 1f)
    val pad = (p.fontSize * (0.07f + 0.11f * k)).coerceAtLeast(3f)
    val w = (doc.width * p.boxWidth).coerceAtLeast(1f)
    val h = p.fontSize * p.lineSpacing * 1.6f
    val sc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = p.scrimColor
      this.alpha = ((70f + 160f * k) * alpha / 255f).toInt().coerceIn(0, 255)
    }
    canvas.drawRoundRect(-w / 2f, -h / 2f, w / 2f, h / 2f, pad * 0.9f, pad * 0.9f, sc)
  }

  private fun drawTextLayer(canvas: Canvas, doc: Doc, layer: LayerModel, alpha: Int) {
    val p = layer.text ?: return
    if (p.text.isEmpty()) return
    if (p.justify || p.sizeGradient != 0f || p.leadGradient != 0f || p.leader != 0) {
      if (p.scrim > 0f) drawTextScrim(canvas, doc, layer, p, alpha)
      drawManualLines(canvas, doc, layer, p, alpha)
      return
    }
    val mainLayout = textLayout(doc, layer) ?: return
    if (p.scrim > 0f) {
      // plate strength follows the slider; it is a tint, not an opaque band
      val k = p.scrim.coerceIn(0f, 1f)
      val pad = (p.fontSize * (0.07f + 0.11f * k)).coerceAtLeast(3f)
      val sc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = p.scrimColor
        this.alpha = ((70f + 160f * k) * alpha / 255f).toInt().coerceIn(0, 255)
      }
      val fm = mainLayout.paint.fontMetrics
      // cover the whole line box: ascent through descent, plus the dots and descenders below the baseline
      val below = (fm.descent.coerceAtLeast(p.fontSize * 0.22f))
      // hug the text itself, not the box: a label chip should end where the words end
      var widest = 0f
      var mid = 0f
      if (mainLayout.lineCount > 0) {
        for (i in 0 until mainLayout.lineCount) widest = widest.coerceAtLeast(mainLayout.getLineWidth(i))
        val i0 = mainLayout.lineCount / 2
        mid = (mainLayout.getLineLeft(i0) + mainLayout.getLineRight(i0)) / 2f - mainLayout.width / 2f
      }
      if (widest <= 0f) widest = mainLayout.width.toFloat()
      val l = mid - widest / 2f - pad
      val t = -mainLayout.height / 2f - pad * 0.55f
      val r = mid + widest / 2f + pad
      val b = mainLayout.height / 2f + below * 0.85f + pad * 0.55f
      canvas.drawRoundRect(l, t, r, b, pad * 0.9f, pad * 0.9f, sc)
    }
    if (p.stroke > 0f) {
      val strokePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = p.fontSize
        color = p.strokeColor
        this.alpha = alpha
        style = Paint.Style.STROKE
        strokeWidth = p.stroke
        typeface = typeface(p.fontFamily, p.bold)
        // the outline copy must measure exactly like the fill, or the two drift apart and the
        // line looks like broken, colliding letters (Arabic shows this first)
        val sls = if (isArabic(p.text)) p.letterSpacing.coerceAtLeast(0f) else p.letterSpacing
        if (sls != 0f) letterSpacing = sls
      }
      val w = (doc.width * p.boxWidth).toInt().coerceAtLeast(1)
      val align = when (p.align) {
        0 -> Layout.Alignment.ALIGN_NORMAL
        2 -> Layout.Alignment.ALIGN_OPPOSITE
        else -> Layout.Alignment.ALIGN_CENTER
      }
      val dir = if (isArabic(p.text)) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR
      val strokeCs = styledText(p, alpha)
      val layout = StaticLayout.Builder.obtain(strokeCs, 0, strokeCs.length, strokePaint, w)
        .setAlignment(align).setLineSpacing(0f, p.lineSpacing).setIncludePad(false).setTextDirection(dir).build()
      canvas.save()
      canvas.translate(-layout.width / 2f, -layout.height / 2f)
      layout.draw(canvas)
      canvas.restore()
    }
    val layout = mainLayout
    layout.paint.alpha = alpha
    canvas.save()
    canvas.translate(-layout.width / 2f, -layout.height / 2f)
    layout.draw(canvas)
    canvas.restore()
  }

  fun shapePath(shape: String, w: Float, h: Float, corner: Float): Path {
    val path = Path()
    val left = -w / 2f
    val top = -h / 2f
    val right = w / 2f
    val bottom = h / 2f
    when (shape) {
      "circle" -> path.addOval(RectF(left, top, right, bottom), Path.Direction.CW)
      "pill" -> path.addRoundRect(RectF(left, top, right, bottom), minOf(w, h) / 2f, minOf(w, h) / 2f, Path.Direction.CW)
      "triangle" -> {
        path.moveTo(0f, top)
        path.lineTo(right, bottom)
        path.lineTo(left, bottom)
        path.close()
      }
      "diamond" -> {
        path.moveTo(0f, top)
        path.lineTo(right, 0f)
        path.lineTo(0f, bottom)
        path.lineTo(left, 0f)
        path.close()
      }
      "hex" -> {
        val r = minOf(w, h) / 2f
        for (i in 0 until 6) {
          val a = Math.toRadians((i * 60 - 90).toDouble())
          val x = (r * Math.cos(a)).toFloat()
          val y = (r * Math.sin(a)).toFloat()
          if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
      }
      "star" -> {
        val outer = minOf(w, h) / 2f
        val inner = outer * 0.45f
        for (i in 0 until 10) {
          val r = if (i % 2 == 0) outer else inner
          val a = Math.toRadians((i * 36 - 90).toDouble())
          val x = (r * Math.cos(a)).toFloat()
          val y = (r * Math.sin(a)).toFloat()
          if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
      }
      "burst" -> {
        val outer = minOf(w, h) / 2f
        val inner = outer * 0.72f
        for (i in 0 until 24) {
          val r = if (i % 2 == 0) outer else inner
          val a = Math.toRadians((i * 15 - 90).toDouble())
          val x = (r * Math.cos(a)).toFloat()
          val y = (r * Math.sin(a)).toFloat()
          if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
      }
      "heart" -> {
        path.moveTo(0f, bottom)
        path.cubicTo(left * 1.4f, h * 0.1f, left * 0.6f, top * 1.2f, 0f, top + h * 0.22f)
        path.cubicTo(-left * 0.6f, top * 1.2f, -left * 1.4f, h * 0.1f, 0f, bottom)
        path.close()
      }
      "arrow" -> {
        val shaftTop = top + h * 0.3f
        val shaftBottom = bottom - h * 0.3f
        path.moveTo(left, shaftTop)
        path.lineTo(right - w * 0.3f, shaftTop)
        path.lineTo(right - w * 0.3f, top)
        path.lineTo(right, 0f)
        path.lineTo(right - w * 0.3f, bottom)
        path.lineTo(right - w * 0.3f, shaftBottom)
        path.lineTo(left, shaftBottom)
        path.close()
      }
      "line" -> {
        path.moveTo(left, 0f)
        path.lineTo(right, 0f)
      }
      "leader" -> {
        path.moveTo(left, 0f)
        path.lineTo(right, 0f)
      }
      "dotsline" -> path.addRect(RectF(left, -h / 2f, right, h / 2f), Path.Direction.CW)
      "ribbon" -> {
        val notch = minOf(w * 0.12f, h * 0.42f)
        path.moveTo(left, top)
        path.lineTo(right, top)
        path.lineTo(right - notch, 0f)
        path.lineTo(right, bottom)
        path.lineTo(left, bottom)
        path.lineTo(left + notch, 0f)
        path.close()
      }
      "seal" -> {
        val cx0 = 0f
        val cy0 = 0f
        val outer = minOf(w, h) / 2f
        val steps = 24
        for (i in 0 until steps * 2) {
          val rr = if (i % 2 == 0) outer else outer * 0.9f
          val a = Math.toRadians((i * 180.0 / steps) - 90.0)
          val x = cx0 + (rr * Math.cos(a)).toFloat()
          val y = cy0 + (rr * Math.sin(a)).toFloat()
          if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
      }
      "badge" -> {
        val r0 = minOf(w, h) / 2f
        path.addCircle(0f, 0f, r0, Path.Direction.CW)
        val tail = Path()
        tail.moveTo(-r0 * 0.35f, r0 * 0.86f)
        tail.lineTo(-r0 * 0.62f, r0 * 1.5f)
        tail.lineTo(-r0 * 0.05f, r0 * 0.98f)
        tail.close()
        path.addPath(tail)
        val tail2 = Path()
        tail2.moveTo(r0 * 0.35f, r0 * 0.86f)
        tail2.lineTo(r0 * 0.62f, r0 * 1.5f)
        tail2.lineTo(r0 * 0.05f, r0 * 0.98f)
        tail2.close()
        path.addPath(tail2)
      }
      "ring" -> {
        path.addCircle(0f, 0f, minOf(w, h) / 2f, Path.Direction.CW)
        path.addCircle(0f, 0f, minOf(w, h) * 0.36f, Path.Direction.CCW)
      }
      "chevron" -> {
        val t = h * 0.34f
        path.moveTo(left, top)
        path.lineTo(left + w * 0.35f, top)
        path.lineTo(right, 0f)
        path.lineTo(left + w * 0.35f, bottom)
        path.lineTo(left, bottom)
        path.lineTo(left + w * 0.3f, 0f)
        path.close()
      }
      "sparkle" -> {
        val outer = minOf(w, h) / 2f
        val inner = outer * 0.18f
        for (i in 0 until 8) {
          val rr = if (i % 2 == 0) outer else inner
          val a = Math.toRadians((i * 45 - 90).toDouble())
          val x = (rr * Math.cos(a)).toFloat()
          val y = (rr * Math.sin(a)).toFloat()
          if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
      }
      "crown" -> {
        val base = bottom
        val peak = top
        path.moveTo(left, base)
        path.lineTo(left, peak + h * 0.28f)
        path.lineTo(left + w * 0.25f, peak + h * 0.52f)
        path.lineTo(0f, peak)
        path.lineTo(right - w * 0.25f, peak + h * 0.52f)
        path.lineTo(right, peak + h * 0.28f)
        path.lineTo(right, base)
        path.close()
      }
      "quote" -> {
        val cw0 = w * 0.42f
        val chh = h * 0.42f
        path.moveTo(left, bottom - chh)
        path.cubicTo(left, top + chh * 0.1f, left + cw0 * 0.5f, top, left + cw0, top)
        path.lineTo(left + cw0, top + chh)
        path.cubicTo(left + cw0 * 0.45f, top + chh, left + cw0 * 0.2f, top + chh * 1.1f, left + cw0 * 0.15f, bottom - chh)
        path.close()
        path.moveTo(0f + w * 0.02f, bottom - chh)
        path.cubicTo(0f + w * 0.02f, top + chh * 0.1f, right - cw0 * 0.5f, top, right, top)
        path.lineTo(right, top + chh)
        path.cubicTo(right - cw0 * 0.45f, top + chh, right - cw0 * 0.8f, top + chh * 1.1f, right - cw0 * 0.85f, bottom - chh)
        path.close()
      }
      else -> path.addRoundRect(RectF(left, top, right, bottom), corner, corner, Path.Direction.CW)
    }
    return path
  }

  private fun drawShapeLayer(canvas: Canvas, layer: LayerModel, w: Float, h: Float, alpha: Int, assetsDir: File) {
    val p = layer.shape ?: return
    val path = shapePath(p.shape, w, h, p.corner)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = p.fill
      this.alpha = alpha
      style = Paint.Style.FILL
    }
    if (p.gradient != 0) {
      paint.shader = LinearGradient(-w / 2f, -h / 2f, w / 2f, h / 2f, p.fill, p.gradient, Shader.TileMode.CLAMP)
    }
    if (p.shadow > 0f) {
      val k = p.shadow.coerceIn(0f, 1f)
      val soft = p.shadowBlur.coerceIn(0f, 1f)
      paint.setShadowLayer(
        (minOf(w, h) * (0.02f + 0.20f * soft) * k).coerceAtLeast(1f),
        0f,
        (minOf(w, h) * 0.10f * p.shadowDy.coerceIn(-1f, 1f) * k).coerceAtLeast(-400f),
        withAlpha(0xFF000000.toInt(), (120 + 110 * k).toInt().coerceIn(0, 255))
      )
    }
    val hasFill = p.fill != 0 || p.gradient != 0
    if (p.imageAsset.isNotEmpty()) {
      val bmp = decodeSampled(File(assetsDir, p.imageAsset), w.toInt().coerceAtLeast(1))
      if (bmp != null) {
        canvas.save()
        canvas.clipPath(path)
        // cover-fit: fill the shape, then apply the photo's own scale and offset
        val cover = maxOf(w / bmp.width, h / bmp.height) * p.imageScale.coerceIn(0.2f, 4f)
        val dw = bmp.width * cover
        val dh = bmp.height * cover
        val cx = p.imageDx * w
        val cy = p.imageDy * h
        val dst = RectF(cx - dw / 2f, cy - dh / 2f, cx + dw / 2f, cy + dh / 2f)
        val paint2 = Paint(Paint.FILTER_BITMAP_FLAG).apply { this.alpha = alpha }
        shapeFilterOf(p)?.let { paint2.colorFilter = ColorMatrixColorFilter(it) }
        canvas.drawBitmap(bmp, null, dst, paint2)
        canvas.restore()
        if (p.stroke > 0f) {
          val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.strokeColor
            this.alpha = alpha
            style = Paint.Style.STROKE
            strokeWidth = p.stroke
          }
          canvas.drawPath(path, strokePaint)
        }
        drawShapeLabel(canvas, p, w, h, alpha)
        return
      }
    }
    if (p.pattern.isNotEmpty()) {
      canvas.save()
      canvas.clipPath(path)
      if (hasFill) canvas.drawRect(-w / 2f, -h / 2f, w / 2f, h / 2f, paint)
      drawPattern(canvas, p.pattern, w, h, alpha)
      canvas.restore()
      if (p.stroke > 0f) {
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = p.strokeColor
          this.alpha = alpha
          style = Paint.Style.STROKE
          strokeWidth = p.stroke
        }
        canvas.drawPath(path, strokePaint)
      }
      drawShapeLabel(canvas, p, w, h, alpha)
      return
    }
    if (p.shape == "leader") {
      // thin callout leader: hairline with a dot on the pointed end
      val sw = if (p.stroke > 0f) p.stroke else (h * 0.05f).coerceAtLeast(2f)
      paint.style = Paint.Style.STROKE
      paint.strokeWidth = sw
      paint.strokeCap = Paint.Cap.ROUND
      canvas.drawPath(path, paint)
      paint.style = Paint.Style.FILL
      canvas.drawCircle(w / 2f, 0f, (sw * 1.9f).coerceAtLeast(3f), paint)
      drawShapeLabel(canvas, p, w, h, alpha)
      return
    }
    if (p.shape == "line") {
      paint.style = Paint.Style.STROKE
      paint.strokeWidth = (h * 0.12f).coerceAtLeast(2f)
      paint.strokeCap = Paint.Cap.ROUND
    }
    if (p.shape == "dotsline") {
      val dot = (h * 0.5f).coerceAtLeast(1f)
      val gap = dot * 2.1f
      var x = -w / 2f + dot / 2f
      while (x < w / 2f) {
        canvas.drawCircle(x, 0f, dot / 2f, paint)
        x += gap
      }
    } else if (hasFill) {
      canvas.drawPath(path, paint)
    }
    if (p.stroke > 0f && p.shape != "line") {
      val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = p.strokeColor
        this.alpha = alpha
        style = Paint.Style.STROKE
        strokeWidth = p.stroke
      }
      canvas.drawPath(path, strokePaint)
    }
    drawShapeLabel(canvas, p, w, h, alpha)
  }

  /** Text that lives inside a shape: it moves, scales and rotates with the shape as one object. */
  private fun drawShapeLabel(canvas: Canvas, p: studio.noorcut.app.core.model.ShapeProps, w: Float, h: Float, alpha: Int) {
    if (p.label.isEmpty()) return
    var size = if (p.labelSize > 0f) p.labelSize else minOf(h * 0.42f, w * 0.22f)
    size = size.coerceAtLeast(6f)
    val boxW = (w * 0.84f).toInt().coerceAtLeast(1)
    fun build(sz: Float): StaticLayout {
      val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sz
        color = p.labelColor
        this.alpha = alpha
        typeface = typeface(p.labelFont, p.labelBold)
        isAntiAlias = true
      }
      val dir = if (isArabic(p.label)) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR
      return StaticLayout.Builder.obtain(p.label, 0, p.label.length, tp, boxW)
        .setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setIncludePad(false)
        .setLineSpacing(0f, 1f)
        .setTextDirection(dir)
        .build()
    }
    var layout = build(size)
    if (layout.height > h * 0.92f && layout.height > 0) {
      size *= (h * 0.92f) / layout.height
      layout = build(size)
    }
    val pad = (h * p.labelPad.coerceIn(0f, 0.45f))
    val topEdge = -h / 2f + pad
    val bottomEdge = h / 2f - pad
    val ty = when (p.labelAlign) {
      0 -> topEdge
      2 -> bottomEdge - layout.height
      else -> (topEdge + bottomEdge) / 2f - layout.height / 2f
    }
    canvas.save()
    canvas.clipPath(shapePath(p.shape, w, h, p.corner))
    canvas.translate(-boxW / 2f, ty)
    layout.draw(canvas)
    canvas.restore()
  }

  fun drawPattern(canvas: Canvas, pattern: String, w: Float, h: Float, alpha: Int) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = 0x33FFFFFF
      this.alpha = alpha
      style = Paint.Style.FILL
    }
    val step = minOf(w, h) / 12f
    when (pattern) {
      "dots" -> {
        var y = -h / 2f
        var row = 0
        while (y < h / 2f) {
          var x = -w / 2f + if (row % 2 == 0) 0f else step / 2f
          while (x < w / 2f) {
            canvas.drawCircle(x, y, step * 0.16f, paint)
            x += step
          }
          y += step
          row++
        }
      }
      "stripes" -> {
        paint.strokeWidth = step * 0.22f
        paint.style = Paint.Style.STROKE
        var x = -w
        while (x < w) {
          canvas.drawLine(x, -h, x + h, h, paint)
          x += step
        }
      }
      "grid" -> {
        paint.strokeWidth = step * 0.08f
        paint.style = Paint.Style.STROKE
        var x = -w / 2f
        while (x < w / 2f) {
          canvas.drawLine(x, -h / 2f, x, h / 2f, paint)
          x += step
        }
        var y = -h / 2f
        while (y < h / 2f) {
          canvas.drawLine(-w / 2f, y, w / 2f, y, paint)
          y += step
        }
      }
      "waves" -> {
        paint.strokeWidth = step * 0.14f
        paint.style = Paint.Style.STROKE
        var y = -h / 2f
        while (y < h / 2f) {
          val path = Path()
          path.moveTo(-w / 2f, y)
          var x = -w / 2f
          var up = true
          while (x < w / 2f) {
            path.quadTo(x + step / 2f, y + if (up) -step / 2f else step / 2f, x + step, y)
            x += step
            up = !up
          }
          canvas.drawPath(path, paint)
          y += step
        }
      }
    }
  }

  /** One colour matrix for the whole filter stack; null when every control is neutral. */
  private fun filterOf(img: ImageProps?): ColorMatrix? =
    if (img == null) null
    else matrixOf(img.brightness, img.contrast, img.saturation, img.grayscale, img.sepia, img.warmth, img.fade)

  private fun shapeFilterOf(p: studio.noorcut.app.core.model.ShapeProps): ColorMatrix? =
    matrixOf(p.brightness, p.contrast, p.saturation, p.grayscale, p.sepia, p.warmth, p.fade)

  private fun matrixOf(
    brightness: Float, contrast: Float, saturation: Float, grayscale: Float,
    sepia: Float, warmth: Float, fade: Float
  ): ColorMatrix? {
    val neutral = brightness == 1f && contrast == 1f && saturation == 1f &&
      grayscale == 0f && sepia == 0f && warmth == 0f && fade == 0f
    if (neutral) return null
    val m = ColorMatrix()
    m.setSaturation(saturation.coerceIn(0f, 2f))
    if (grayscale > 0f) {
      val g = ColorMatrix(); g.setSaturation(1f - grayscale.coerceIn(0f, 1f)); m.postConcat(g)
    }
    if (sepia > 0f) {
      val t = sepia.coerceIn(0f, 1f)
      val sepArr = floatArrayOf(
        0.393f, 0.769f, 0.189f, 0f, 0f,
        0.349f, 0.686f, 0.168f, 0f, 0f,
        0.272f, 0.534f, 0.131f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f)
      val idArr = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f)
      for (i in 0 until 20) sepArr[i] = idArr[i] * (1f - t) + sepArr[i] * t
      m.postConcat(ColorMatrix(sepArr))
    }
    val c = contrast.coerceIn(0.2f, 2.5f)
    val b = brightness.coerceIn(0.2f, 2.5f)
    val lift = fade.coerceIn(0f, 1f) * 255f * 0.18f
    val scale = c * b
    val trans = 128f * (1f - c) + lift
    val warm = warmth.coerceIn(-1f, 1f) * 26f
    m.postConcat(ColorMatrix(floatArrayOf(
      scale, 0f, 0f, 0f, trans + warm,
      0f, scale, 0f, 0f, trans,
      0f, 0f, scale, 0f, trans - warm,
      0f, 0f, 0f, 1f, 0f)))
    return m
  }

  private fun drawImageLayer(canvas: Canvas, layer: LayerModel, w: Float, h: Float, assetsDir: File, alpha: Int) {
    val img = layer.image ?: return
    val assetId = img.assetId
    if (assetId.isEmpty()) return
    val bmp = decodeSampled(File(assetsDir, assetId), w.toInt().coerceAtLeast(1)) ?: return
    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { this.alpha = alpha }
    filterOf(img)?.let { paint.colorFilter = ColorMatrixColorFilter(it) }
    val dst = RectF(-w / 2f, -h / 2f, w / 2f, h / 2f)
    val strokes = img.eraseStrokes
    if (strokes.isEmpty()) {
      canvas.drawBitmap(bmp, null, dst, paint)
      return
    }
    val saved = canvas.saveLayer(dst, null)
    canvas.drawBitmap(bmp, null, dst, paint)
    drawEraseStrokes(canvas, strokes, w, h)
    canvas.restoreToCount(saved)
  }

  private fun drawEraseStrokes(canvas: Canvas, strokes: List<EraseStroke>, w: Float, h: Float) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = 0xFF000000.toInt()
      xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT)
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }
    val path = Path()
    for (s in strokes) {
      val pts = s.points
      if (pts.isEmpty()) continue
      val strokeW = (s.width * w).coerceAtLeast(1f)
      paint.strokeWidth = strokeW
      if (pts.size == 1) {
        val px = (pts[0].x - 0.5f) * w
        val py = (pts[0].y - 0.5f) * h
        paint.style = Paint.Style.FILL
        canvas.drawCircle(px, py, strokeW / 2f, paint)
        paint.style = Paint.Style.STROKE
        continue
      }
      path.reset()
      val x0 = (pts[0].x - 0.5f) * w
      val y0 = (pts[0].y - 0.5f) * h
      path.moveTo(x0, y0)
      for (i in 1 until pts.size) {
        val prevX = (pts[i - 1].x - 0.5f) * w
        val prevY = (pts[i - 1].y - 0.5f) * h
        val curX = (pts[i].x - 0.5f) * w
        val curY = (pts[i].y - 0.5f) * h
        val mx = (prevX + curX) / 2f
        val my = (prevY + curY) / 2f
        path.quadTo(prevX, prevY, mx, my)
      }
      val lastX = (pts.last().x - 0.5f) * w
      val lastY = (pts.last().y - 0.5f) * h
      path.lineTo(lastX, lastY)
      canvas.drawPath(path, paint)
    }
  }

  private fun decodeSampled(file: File, targetWidth: Int): Bitmap? {
    if (!file.exists()) return null
    return try {
      val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(file.absolutePath, opts)
      var sample = 1
      val tw = targetWidth.coerceAtLeast(1)
      while (opts.outWidth / (sample * 2) >= tw && sample < 32) sample *= 2
      val key = "${file.absolutePath}@s=$sample"
      bitmapCache.get(key)?.let { return it }
      val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
      val raw = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
      val rot = readExifRotation(file)
      val bmp = if (rot != 0) {
        val m = android.graphics.Matrix().apply { postRotate(rot.toFloat()) }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
        if (rotated !== raw) raw.recycle()
        rotated
      } else raw
      bitmapCache.put(key, bmp)
      bmp
    } catch (t: Throwable) {
      null
    }
  }

  private fun readExifRotation(file: File): Int = try {
    val exif = android.media.ExifInterface(file.absolutePath)
    when (exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)) {
      android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
      android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
      android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
      else -> 0
    }
  } catch (_: Throwable) {
    0
  }

  fun hitTest(doc: Doc, x: Float, y: Float): LayerModel? {
    for (layer in doc.layers.asReversed()) {
      if (!layer.visible || layer.locked) continue
      if (layer.kind == LayerKind.BACKGROUND || layer.kind == LayerKind.DRAWING) continue
      val b = boundsOf(doc, layer)
      val cx = b.centerX() + layer.transform.x
      val cy = b.centerY() + layer.transform.y
      val dx = x - cx
      val dy = y - cy
      val rad = -Math.toRadians(layer.transform.rotation.toDouble())
      val lx = (dx * kotlin.math.cos(rad) - dy * kotlin.math.sin(rad)).toFloat()
      val ly = (dx * kotlin.math.sin(rad) + dy * kotlin.math.cos(rad)).toFloat()
      val hw = b.width() * layer.transform.scale / 2f
      val hh = b.height() * layer.transform.scale / 2f
      if (layer.kind == LayerKind.TEXT) {
        android.util.Log.i("NoorCraft", "hitTest pt=($x,$y) layer=${layer.id} c=($cx,$cy) half=($hw,$hh) local=($lx,$ly)")
      }
      if (lx >= -hw && lx <= hw && ly >= -hh && ly <= hh) return layer
      // text ink can sit outside the layout box (a justified block, marks above the ascent):
      // a tap on what the eye can see must select the object, so the ink box counts too
      if (layer.kind == LayerKind.TEXT) {
        val ib = inkBoundsOf(doc, layer)
        val icx = ib.centerX() + layer.transform.x
        val icy = ib.centerY() + layer.transform.y
        val idx = x - icx
        val idy = y - icy
        val ilx = (idx * kotlin.math.cos(rad) - idy * kotlin.math.sin(rad)).toFloat()
        val ily = (idx * kotlin.math.sin(rad) + idy * kotlin.math.cos(rad)).toFloat()
        val ihw = ib.width() * layer.transform.scale / 2f
        val ihh = ib.height() * layer.transform.scale / 2f
        if (ilx >= -ihw && ilx <= ihw && ily >= -ihh && ily <= ihh) return layer
      }
    }
    return null
  }

  fun clearCache() = bitmapCache.evictAll()
}
