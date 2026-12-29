package studio.noorcut.app.feature.editor

import android.app.Application
import android.content.ContentValues
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.noorcut.app.core.model.Doc
import studio.noorcut.app.core.model.ImageProps
import studio.noorcut.app.core.model.LayerKind
import studio.noorcut.app.core.model.LayerModel
import studio.noorcut.app.core.model.LayerTransform
import studio.noorcut.app.core.model.ShapeProps
import studio.noorcut.app.core.model.TextProps
import studio.noorcut.app.core.render.DocRenderer
import studio.noorcut.app.core.storage.ProjectStore
import java.io.File
import java.util.UUID

data class EditorState(
  val doc: Doc,
  val selectedId: String? = null,
  val canUndo: Boolean = false,
  val canRedo: Boolean = false,
  val undoDepth: Int = 0,
  val redoDepth: Int = 0,
  val saved: Boolean = true,
  val message: String? = null
)

class EditorViewModel(app: Application, val docId: String) : AndroidViewModel(app) {

  private val store = ProjectStore(app)
  private val initial = collapseBackgrounds(store.load(docId) ?: Doc(id = docId))
  private val _state = MutableStateFlow(EditorState(doc = initial))
  val state: StateFlow<EditorState> = _state

  private val undoStack = ArrayDeque<Doc>()
  private val redoStack = ArrayDeque<Doc>()
  private var saveJob: Job? = null

  val assetsDir get() = store.assetsDir(docId)

  fun selected(): LayerModel? = _state.value.doc.layers.firstOrNull { it.id == _state.value.selectedId }

  private fun commit(rawDoc: Doc, selected: String? = _state.value.selectedId) {
    val newDoc = autoContrastOverShapes(rawDoc)
    undoStack.addLast(_state.value.doc)
    while (undoStack.size > 20) undoStack.removeFirst()
    redoStack.clear()
    _state.value = _state.value.copy(
      doc = newDoc,
      selectedId = selected,
      canUndo = true,
      canRedo = false,
      undoDepth = undoStack.size,
      redoDepth = 0,
      saved = false
    )
    scheduleSave(newDoc)
  }

  private fun scheduleSave(doc: Doc) {
    saveJob?.cancel()
    saveJob = viewModelScope.launch {
      delay(600)
      val ok = withContext(Dispatchers.IO) { store.save(doc) }
      if (ok) _state.value = _state.value.copy(saved = true)
    }
  }

  /** Flushes any pending debounced save immediately so edits are never lost on navigation/exit. */
  fun flushSave() {
    if (_state.value.saved && saveJob?.isActive != true) return
    saveJob?.cancel()
    val doc = _state.value.doc
    if (store.save(doc)) {
      _state.value = _state.value.copy(saved = true)
    }
  }

  override fun onCleared() {
    flushSave()
    super.onCleared()
  }

  fun select(id: String?) {
    _state.value = _state.value.copy(selectedId = id)
  }

  fun tapAt(x: Float, y: Float) {
    val hit = DocRenderer.hitTest(_state.value.doc, x, y)
    _state.value = _state.value.copy(selectedId = hit?.id)
  }

  /** Text and shapes default to a colour that actually shows on the current background. */
  private fun contrastColor(): Int {
    val bg = _state.value.doc.background
    val r = (bg shr 16) and 0xFF
    val g = (bg shr 8) and 0xFF
    val b = bg and 0xFF
    val luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
    return if (luminance < 0.55) 0xFFFFFFFF.toInt() else 0xFF1F2933.toInt()
  }

  /**
   * A text layer sitting on a shape follows the shape: when the fill and the words are too close
   * in luminance the words flip to white or dark so a label stays readable when the shape moves,
   * grows or changes colour. It only fires when the pair is actually unreadable.
   */
  private fun autoContrastOverShapes(doc: Doc): Doc {
    var changed = false
    val layers = doc.layers.mapIndexed { i, l ->
      if (l.kind != LayerKind.TEXT) return@mapIndexed l
      val p = l.text ?: return@mapIndexed l
      if (p.text.isEmpty()) return@mapIndexed l
      val b = DocRenderer.boundsOf(doc, l)
      var fill: Int? = null
      for (j in i - 1 downTo 0) {
        val s = doc.layers[j]
        if (s.kind != LayerKind.SHAPE || !s.visible || s.opacity < 0.6f) continue
        if (!s.shape?.imageAsset.isNullOrEmpty()) continue
        val sb = DocRenderer.boundsOf(doc, s)
        if (sb.contains(b.centerX(), b.centerY())) { fill = s.shape?.fill; break }
      }
      val f = fill ?: return@mapIndexed l
      val lumBg = luminance(f)
      val lumText = luminance(p.color)
      if (kotlin.math.abs(lumBg - lumText) > 0.42f) return@mapIndexed l
      val want = if (lumBg < 0.55f) 0xFFFFFFFF.toInt() else 0xFF1F2933.toInt()
      if (want == p.color) return@mapIndexed l
      changed = true
      l.copy(text = p.copy(color = want))
    }
    return if (changed) doc.copy(layers = layers) else doc
  }

  /**
   * A line wider than the text box means a word is running past the frame and will be cut at the
   * canvas edge, so the editor says so instead of letting the export surprise him.
   */
  fun textOverflows(layer: LayerModel): Boolean {
    val p = layer.text ?: return false
    if (layer.kind != LayerKind.TEXT || p.text.isEmpty()) return false
    if (p.justify || p.leader != 0) return false
    val doc = _state.value.doc
    val lay = DocRenderer.textLayout(doc, layer) ?: return false
    val box = (doc.width * p.boxWidth).coerceAtLeast(1f)
    for (i in 0 until lay.lineCount) {
      if (lay.getLineWidth(i) > box + 2f) return true
    }
    return lay.height > doc.height * 0.98f
  }

  private fun luminance(c: Int): Float {
    val r = (c shr 16) and 0xFF
    val g = (c shr 8) and 0xFF
    val b = c and 0xFF
    return ((0.299 * r + 0.587 * g + 0.114 * b) / 255.0).toFloat()
  }

  private fun accentColor(): Int {
    val bg = _state.value.doc.background
    val r = (bg shr 16) and 0xFF
    val g = (bg shr 8) and 0xFF
    val b = bg and 0xFF
    val luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
    return if (luminance < 0.55) 0xFFF59E0B.toInt() else 0xFF0F766E.toInt()
  }

  fun addText(text: String = "") {
    // a new layer starts empty: a placeholder word is real content and used to land in exports
    val label = if (text.isBlank()) "نص" else if (text.length > 14) text.take(14) + "…" else text
    val layer = LayerModel(
      id = UUID.randomUUID().toString(),
      kind = LayerKind.TEXT,
      name = label,
      text = TextProps(text = text, color = contrastColor())
    )
    commit(_state.value.doc.copy(layers = _state.value.doc.layers + layer), layer.id)
  }

  /** An emoji sticker: a text layer holding one symbol, big enough to see and drag like any element. */
  fun addEmoji(symbol: String) {
    val layer = LayerModel(
      id = UUID.randomUUID().toString(),
      kind = LayerKind.TEXT,
      name = symbol,
      text = TextProps(text = symbol, fontSize = 220f, color = 0xFF1F2933.toInt(), bold = false)
    )
    commit(_state.value.doc.copy(layers = _state.value.doc.layers + layer), layer.id)
  }

  /** Appends a freehand vector stroke to the topmost drawing layer (or creates one). */
  fun addDrawingStroke(points: List<studio.noorcut.app.core.model.DrawPoint>, color: Int, width: Float) {
    if (points.isEmpty()) return
    val stroke = studio.noorcut.app.core.model.DrawStroke(
      points = points,
      color = color,
      width = width.coerceIn(1f, 120f)
    )
    val doc = _state.value.doc
    val last = doc.layers.lastOrNull()
    val layers = if (last != null && last.kind == LayerKind.DRAWING && !last.locked) {
      val existing = last.drawing?.strokes ?: emptyList()
      doc.layers.dropLast(1) + last.copy(drawing = studio.noorcut.app.core.model.DrawingProps(existing + stroke))
    } else {
      doc.layers + LayerModel(
        id = UUID.randomUUID().toString(),
        kind = LayerKind.DRAWING,
        name = "رسم حر",
        drawing = studio.noorcut.app.core.model.DrawingProps(listOf(stroke))
      )
    }
    commit(doc.copy(layers = layers), _state.value.selectedId)
  }

  /** Appends one continuous erase mask stroke to the target image layer as a single undo step. */
  fun addEraseStroke(layerId: String, points: List<studio.noorcut.app.core.model.DrawPoint>, width: Float) {
    if (points.isEmpty()) return
    val doc = _state.value.doc
    val target = doc.layers.firstOrNull { it.id == layerId } ?: return
    if (target.kind != LayerKind.IMAGE || target.locked) return
    val img = target.image ?: return
    val stroke = studio.noorcut.app.core.model.EraseStroke(
      points = points,
      width = width.coerceIn(0.002f, 2f)
    )
    val layers = doc.layers.map {
      if (it.id == layerId) it.copy(image = img.copy(eraseStrokes = img.eraseStrokes + stroke)) else it
    }
    commit(doc.copy(layers = layers), _state.value.selectedId)
  }

  /** Clears all erase strokes on the target image layer as a single undo step. */
  fun clearEraseMask(layerId: String) {
    val doc = _state.value.doc
    val target = doc.layers.firstOrNull { it.id == layerId } ?: return
    if (target.kind != LayerKind.IMAGE || target.locked) return
    val img = target.image ?: return
    if (img.eraseStrokes.isEmpty()) return
    val layers = doc.layers.map {
      if (it.id == layerId) it.copy(image = img.copy(eraseStrokes = emptyList())) else it
    }
    commit(doc.copy(layers = layers), _state.value.selectedId)
  }

  /** Ready-made pieces from the element library: each one lands as a group, so it moves,
   *  scales and duplicates as a single object instead of three loose layers. */
  fun addGroupPreset(key: String) {
    val gid = UUID.randomUUID().toString()
    fun sh(name: String, shape: String, x: Float, y: Float, w: Float, h: Float, fill: Int,
           corner: Float = 0f, label: String = "", labelSize: Float = 0f, labelColor: Int = -1,
           rotation: Float = 0f, stroke: Float = 0f, strokeColor: Int = -16777216): LayerModel =
      LayerModel(id = UUID.randomUUID().toString(), kind = LayerKind.SHAPE, name = name, groupId = gid,
        transform = LayerTransform(x = x, y = y, rotation = rotation),
        shape = ShapeProps(shape = shape, fill = fill, corner = corner, w = w, h = h, label = label,
          labelSize = labelSize, labelColor = labelColor, stroke = stroke, strokeColor = strokeColor))

    fun tx(name: String, text: String, x: Float, y: Float, size: Float, color: Int, bw: Float = 0.8f): LayerModel =
      LayerModel(id = UUID.randomUUID().toString(), kind = LayerKind.TEXT, name = name, groupId = gid,
        transform = LayerTransform(x = x, y = y),
        text = TextProps(text = text, fontSize = size, color = color, bold = true, boxWidth = bw))

    val ink = 0xFF0F172A.toInt()
    val cream = 0xFFFFF7ED.toInt()
    val accent = accentColor()
    val parts: List<LayerModel> = when (key) {
      "ribbon" -> listOf(
        sh("ribbon", "ribbon", 0f, 0f, 0.62f, 0.10f, ink, label = "خصم ٢٥٪", labelSize = 34f),
        tx("ribbon-cap", "لفترة محدودة", 0f, 80f, 26f, accent)
      )
      "badge" -> listOf(
        sh("badge-ring", "circle", 0f, 0f, 0.26f, 0.208f, accent),
        sh("badge-face", "circle", 0f, 0f, 0.22f, 0.176f, cream),
        tx("badge-top", "جديد", 0f, -22f, 34f, ink),
        tx("badge-bottom", "وصل حديثاً", 0f, 30f, 22f, ink)
      )
      "button" -> listOf(
        sh("button-bg", "pill", 0f, 0f, 0.58f, 0.075f, ink, label = "اطلب دلوقتي", labelSize = 30f),
        sh("button-arrow", "leader", 140f, 0f, 0.10f, 0.02f, accent)
      )
      "card" -> listOf(
        sh("card-bg", "round", 0f, 0f, 0.34f, 0.34f, cream, corner = 28f),
        sh("card-photo", "round", 0f, -70f, 0.30f, 0.20f, accent, corner = 20f),
        sh("card-price", "pill", -80f, 60f, 0.16f, 0.05f, ink, label = "٤٥ ج", labelSize = 24f),
        tx("card-name", "اسم المنتج", 40f, 62f, 28f, ink, bw = 0.26f)
      )
      "bg:paper" -> listOf(
        sh("bg-paper", "rect", 0f, 0f, 1f, 1f, 0xFFF5EDE0.toInt())
      )
      "bg:grid" -> listOf(
        sh("bg-paper", "rect", 0f, 0f, 1f, 1f, 0xFFF5EDE0.toInt()),
        sh("bg-grid", "rect", 0f, 0f, 1f, 1f, 0x220F766E, stroke = 1.5f, strokeColor = 0x330F766E)
      )
      "bg:bands" -> listOf(
        sh("bg-top", "rect", 0f, -400f, 1f, 0.40f, 0xFF0F172A.toInt()),
        sh("bg-mid", "rect", 0f, 0f, 1f, 0.20f, accent),
        sh("bg-bottom", "rect", 0f, 400f, 1f, 0.40f, 0xFFF5EDE0.toInt())
      )
      "bg:gradient" -> listOf(
        LayerModel(id = UUID.randomUUID().toString(), kind = LayerKind.SHAPE, name = "bg-gradient", groupId = gid,
          shape = ShapeProps(shape = "rect", fill = 0xFF0F172A.toInt(), gradient = 0xFF0E7490.toInt(), w = 1f, h = 1f))
      )
      "badge:seal" -> listOf(
        sh("seal-ring", "circle", 0f, 0f, 0.30f, 0.24f, accent),
        sh("seal-face", "circle", 0f, 0f, 0.25f, 0.20f, cream),
        tx("seal-top", "١٠٠٪", 0f, -20f, 34f, ink),
        tx("seal-bottom", "طبيعي", 0f, 26f, 22f, ink)
      )
      "badge:star" -> listOf(
        sh("star-burst", "burst", 0f, 0f, 0.26f, 0.208f, accent),
        sh("star-face", "circle", 0f, 0f, 0.16f, 0.128f, cream),
        tx("star-label", "جديد", 0f, 0f, 24f, ink)
      )
      "tag:price" -> listOf(
        sh("price-pill", "pill", 0f, -14f, 0.30f, 0.062f, ink, label = "٢٤٠ ج", labelSize = 28f),
        sh("price-point", "triangle", 0f, 30f, 0.05f, 0.024f, ink, rotation = 180f)
      )
      "tag:callout" -> listOf(
        sh("callout-line", "leader", 0f, 0f, 0.34f, 0.014f, accent),
        sh("callout-chip", "pill", -60f, -46f, 0.26f, 0.055f, cream, label = "شوف هنا", labelSize = 24f,
          labelColor = ink, stroke = 1.5f, strokeColor = accent)
      )
      "line:divider" -> listOf(
        sh("divider", "line", 0f, 0f, 0.66f, 0.006f, 0xFF0F172A.toInt()),
        sh("divider-dot", "circle", 0f, 0f, 0.014f, 0.014f, accent)
      )
      "tag:number" -> listOf(
        sh("num-circle", "circle", 0f, 0f, 0.07f, 0.056f, accent),
        tx("num-label", "١", 0f, 2f, 30f, 0xFFFFFFFF.toInt(), bw = 0.07f)
      )
      "tag:label" -> listOf(
        sh("label-chip", "pill", 0f, 0f, 0.30f, 0.05f, cream, label = "ملف المناخ", labelSize = 22f, labelColor = ink)
      )
      "tag:sale" -> listOf(
        sh("sale-old", "pill", -70f, 0f, 0.16f, 0.045f, 0x330F172A, label = "٣٠٠ ج", labelSize = 20f, labelColor = 0x990F172A.toInt()),
        sh("sale-new", "pill", 80f, 0f, 0.18f, 0.05f, 0xFFB91C1C.toInt(), label = "٢٢٥ ج", labelSize = 24f, labelColor = -1)
      )
      "card:quote" -> listOf(
        sh("quote-bg", "round", 0f, 0f, 0.44f, 0.34f, cream, corner = 24f),
        tx("quote-mark", "❝", 0f, -70f, 90f, accent),
        tx("quote-text", "الجودة مش صدفة", 0f, 20f, 30f, ink, bw = 0.34f),
        tx("quote-by", "— نوركرافت", 0f, 80f, 22f, accent)
      )
      else -> emptyList()
    }
    if (parts.isEmpty()) return
    // a background goes under the design, but above whatever background the canvas already has,
    // otherwise it lands behind an opaque full-canvas rectangle and is never seen
    val layers = if (key.startsWith("bg:")) {
      // a design has ONE background: picking a new one replaces the old instead of stacking
      val cur = _state.value.doc.layers.filterNot { isCanvasBackground(it) }
      val at = 0
      // a background that swallows the type is a failure, not a look: keep every text layer readable
      val bgLum = when (key) {
        "bg:paper", "bg:grid" -> 0.92f
        "bg:bands", "bg:gradient" -> 0.16f
        else -> 0.5f
      }
      (cur.take(at) + parts + cur.drop(at)).map { l ->
        val tp = l.text
        if (l.kind == LayerKind.TEXT && tp != null) {
          val lum = (0.299f * ((tp.color shr 16) and 0xFF) + 0.587f * ((tp.color shr 8) and 0xFF) + 0.114f * (tp.color and 0xFF)) / 255f
          if (kotlin.math.abs(bgLum - lum) < 0.35f) {
            l.copy(text = tp.copy(color = if (bgLum > 0.55f) 0xFF1F2933.toInt() else 0xFFFFFFFF.toInt()))
          } else l
        } else l
      }
    } else _state.value.doc.layers + parts
    commit(_state.value.doc.copy(layers = layers), parts.last().id)
  }

  /** A .json element file: the layers of a saved design, brought in as one group. */
  fun importElementBundle(json: String) {
    val parsed = try {
      kotlinx.serialization.json.Json.decodeFromString<studio.noorcut.app.core.model.Doc>(json)
    } catch (_: Throwable) {
      null
    }
    if (parsed == null || parsed.layers.isEmpty()) {
      _state.value = _state.value.copy(message = "element-failed")
      return
    }
    val gid = UUID.randomUUID().toString()
    val parts = parsed.layers.map { it.copy(id = UUID.randomUUID().toString(), groupId = gid) }
    val cur = _state.value.doc
    // an empty project takes the imported canvas with it: size, background and name come along,
    // so a design authored as JSON opens exactly as it was drawn
    val base = if (cur.layers.isEmpty()) {
      cur.copy(
        width = parsed.width.coerceAtLeast(1),
        height = parsed.height.coerceAtLeast(1),
        background = parsed.background,
        name = parsed.name.ifBlank { cur.name }
      )
    } else cur
    commit(base.copy(layers = base.layers + parts), parts.last().id)
  }

  /** Keeps the palette with the design, so a project reopens with the colours it was built from. */
  fun rememberColor(color: Int) {
    val cur = _state.value.doc.palette
    val next = (listOf(color) + cur).distinct().take(16)
    if (next != cur) commit(_state.value.doc.copy(palette = next), _state.value.selectedId)
  }

  fun addShape(shape: String, pattern: String = "", gradient: Int = 0) {
    val layer = LayerModel(
      id = UUID.randomUUID().toString(),
      kind = LayerKind.SHAPE,
      name = if (pattern.isEmpty()) shape else pattern,
      shape = ShapeProps(shape = shape, fill = accentColor(), pattern = pattern, gradient = gradient)
    )
    commit(_state.value.doc.copy(layers = _state.value.doc.layers + layer), layer.id)
  }

  fun addImage(uri: Uri) {
    viewModelScope.launch {
      val props: ImageProps? = withContext(Dispatchers.IO) { store.importAsset(docId, uri) }
      if (props == null) {
        _state.value = _state.value.copy(message = "image-failed")
        return@launch
      }
      val layer = LayerModel(
        id = UUID.randomUUID().toString(),
        kind = LayerKind.IMAGE,
        name = "Image",
        image = props
      )
      commit(_state.value.doc.copy(layers = _state.value.doc.layers + layer), layer.id)
    }
  }

  /** True for a shape that covers the whole canvas - the app's background plate. */
  private fun isCanvasBackground(l: LayerModel): Boolean =
    l.kind == LayerKind.SHAPE && (l.shape?.w ?: 0f) >= 0.99f && (l.shape?.h ?: 0f) >= 0.99f

  /** Older projects could hold several stacked background plates; the newest one wins. */
  private fun collapseBackgrounds(doc: Doc): Doc {
    var kept = false
    val out = doc.layers.filter { l ->
      if (!isCanvasBackground(l)) true
      else if (!kept) { kept = true; true } else false
    }
    return if (out.size == doc.layers.size) doc else doc.copy(layers = out)
  }

  /** Sets the picked picture as a locked background layer and matches the canvas to it. */
  fun setBackgroundImage(uri: Uri) {
    viewModelScope.launch {
      val props: ImageProps? = withContext(Dispatchers.IO) { store.importAsset(docId, uri) }
      if (props == null) {
        _state.value = _state.value.copy(message = "image-failed")
        return@launch
      }
      val doc = _state.value.doc
      val newHeight = (doc.width.toFloat() * props.height.toFloat() / props.width.toFloat()).toInt().coerceIn(1, 8192)
      val layer = LayerModel(
        id = UUID.randomUUID().toString(),
        kind = LayerKind.BACKGROUND,
        name = "الخلفية",
        locked = true,
        image = props
      )
      val layers = listOf(layer) + doc.layers.filterNot { it.kind == LayerKind.BACKGROUND }
      commit(doc.copy(width = doc.width, height = newHeight, layers = layers), null)
    }
  }

  fun setCanvasSize(width: Int, height: Int) {
    val w = width.coerceIn(64, 8192)
    val h = height.coerceIn(64, 8192)
    commit(_state.value.doc.copy(width = w, height = h), _state.value.selectedId)
  }

  fun rename(name: String) {
    val clean = name.trim()
    if (clean.isEmpty()) return
    commit(_state.value.doc.copy(name = clean), _state.value.selectedId)
  }

  /** Save a copy of this project under a new name (including assets), leaving the open project untouched. */
  fun duplicateProject(name: String) {
    val src = _state.value.doc
    val clean = name.trim().ifEmpty { src.name }
    viewModelScope.launch {
      val copy = withContext(Dispatchers.IO) { store.duplicate(src, clean) }
      _state.value = _state.value.copy(message = if (copy != null) "duplicated" else "duplicate-failed")
    }
  }

  /** Ids that move together: every layer sharing the selected layer's group, or just the layer. */
  // the layers panel keeps its own multi-selection; align and distribute have to see it,
  // because memberIds only ever knows the single selected layer or a group
  private var multiIds: List<String> = emptyList()

  fun setMulti(ids: Collection<String>) {
    multiIds = ids.toList()
  }

  fun activeIds(): Set<String> =
    if (multiIds.size >= 2) multiIds.toSet() else memberIds().toSet()

  fun memberIds(doc: Doc = _state.value.doc, id: String? = _state.value.selectedId): List<String> {
    if (id == null) return emptyList()
    val layer = doc.layers.firstOrNull { it.id == id } ?: return listOf(id)
    val g = layer.groupId ?: return listOf(id)
    return doc.layers.filter { it.groupId == g }.map { it.id }
  }

  fun isGrouped(): Boolean = selected()?.groupId != null

  /** Groups the given layers (plus the selected one) under a fresh group id. */
  fun groupSelection(extra: Set<String>) {
    val doc = _state.value.doc
    val ids = (extra + listOfNotNull(_state.value.selectedId)).filter { id -> doc.layers.any { it.id == id } }.toSet()
    if (ids.size < 2) return
    val gid = UUID.randomUUID().toString()
    val layers = doc.layers.map { if (it.id in ids) it.copy(groupId = gid) else it }
    commit(doc.copy(layers = layers), _state.value.selectedId)
  }

  fun ungroup() {
    val doc = _state.value.doc
    val ids = memberIds().toSet()
    if (ids.size < 2) return
    val layers = doc.layers.map { if (it.id in ids) it.copy(groupId = null) else it }
    commit(doc.copy(layers = layers), _state.value.selectedId)
  }

  private fun updateSelected(transform: (LayerModel) -> LayerModel) {
    val sel = _state.value.selectedId ?: return
    val layers = _state.value.doc.layers.map { if (it.id == sel) transform(it) else it }
    commit(_state.value.doc.copy(layers = layers), sel)
  }

  fun setText(text: String) = updateSelected { l -> l.copy(text = (l.text ?: TextProps()).copy(text = text)) }
  fun setFontSize(size: Float) = updateSelected { l -> l.copy(text = (l.text ?: TextProps()).copy(fontSize = size)) }
  fun setLineSpacing(value: Float) = updateSelected { l -> l.copy(text = (l.text ?: TextProps()).copy(lineSpacing = value.coerceIn(0.6f, 3f))) }
  fun setTextColor(color: Int) = updateSelected { l -> l.copy(text = (l.text ?: TextProps()).copy(color = color)) }
  fun setFontFamily(family: String) = updateSelected { l -> l.copy(text = (l.text ?: TextProps()).copy(fontFamily = family)) }
  fun setBold(bold: Boolean) = updateSelected { l -> l.copy(text = (l.text ?: TextProps()).copy(bold = bold)) }
  fun setAlign(align: Int) = updateSelected { l -> l.copy(text = (l.text ?: TextProps()).copy(align = align)) }
  fun setShapeColor(color: Int) = updateSelected { l -> l.copy(shape = (l.shape ?: ShapeProps()).copy(fill = color)) }
  fun setShapeCorner(corner: Float) = updateSelected { l -> l.copy(shape = (l.shape ?: ShapeProps()).copy(corner = corner)) }
  fun updateShapeSize(frac: Float) = updateSelected { l -> l.copy(shape = (l.shape ?: ShapeProps()).copy(size = frac.coerceIn(0.05f, 1f))) }
  fun setOpacity(value: Float) = updateSelected { l -> l.copy(opacity = value) }

  private fun effW(p: ShapeProps) = if (p.w > 0f) p.w else p.size
  private fun effH(p: ShapeProps) = if (p.h > 0f) p.h else p.size

  fun setShapeW(frac: Float) = updateSelected { l ->
    val p = l.shape ?: ShapeProps()
    l.copy(shape = p.copy(w = frac.coerceIn(0.02f, 1.3f), h = effH(p)))
  }

  fun setShapeH(frac: Float) = updateSelected { l ->
    val p = l.shape ?: ShapeProps()
    l.copy(shape = p.copy(h = frac.coerceIn(0.02f, 1.3f), w = effW(p)))
  }

  fun setShapeLabel(text: String) = updateSelected { l ->
    l.copy(shape = (l.shape ?: ShapeProps()).copy(label = text))
  }

  fun setShapeLabelSize(size: Float) = updateSelected { l ->
    l.copy(shape = (l.shape ?: ShapeProps()).copy(labelSize = size.coerceIn(6f, 400f)))
  }

  fun setShapeLabelColor(color: Int) = updateSelected { l ->
    l.copy(shape = (l.shape ?: ShapeProps()).copy(labelColor = color))
  }

  fun setShapeLabelAlign(align: Int) = updateSelected { l ->
    l.copy(shape = (l.shape ?: ShapeProps()).copy(labelAlign = align))
  }

  fun setShapeLabelPad(value: Float) = updateSelected { l ->
    l.copy(shape = (l.shape ?: ShapeProps()).copy(labelPad = value.coerceIn(0f, 0.45f)))
  }

  /** Repeats the selected layer into a rows x cols grid, evenly spaced, so a product grid or a
   *  price list does not have to be positioned by hand. */
  fun repeatGrid(rows: Int, cols: Int, gapX: Float, gapY: Float) {
    val sel = selected() ?: return
    if (rows < 1 || cols < 1 || rows * cols < 2) return
    val doc = _state.value.doc
    val b = DocRenderer.boundsOf(doc, sel)
    val stepX = b.width() * sel.transform.scale + gapX
    val stepY = b.height() * sel.transform.scale + gapY
    val cx = (cols - 1) / 2f
    val cy = (rows - 1) / 2f
    val extra = ArrayList<LayerModel>()
    for (r in 0 until rows) for (c in 0 until cols) {
      if (r == 0 && c == 0) continue
      extra.add(
        sel.copy(
          id = UUID.randomUUID().toString(),
          transform = sel.transform.copy(
            x = sel.transform.x + (c - cx) * stepX,
            y = sel.transform.y + (r - cy) * stepY
          )
        )
      )
    }
    commit(doc.copy(layers = doc.layers + extra), sel.id)
  }

  /** Puts a photo inside the selected shape. The photo is clipped to the shape and can be
   *  re-framed inside it without moving the shape itself. */
  fun setShapeImage(uri: Uri) {
    val sel = selected() ?: return
    if (sel.kind != LayerKind.SHAPE) return
    viewModelScope.launch {
      val props: ImageProps? = withContext(Dispatchers.IO) { store.importAsset(docId, uri) }
      if (props == null) {
        _state.value = _state.value.copy(message = "image-failed")
        return@launch
      }
      updateSelected { l -> l.copy(shape = (l.shape ?: ShapeProps()).copy(imageAsset = props.assetId)) }
    }
  }

  fun setShapeImageScale(v: Float) = updateSelected { l ->
    l.copy(shape = (l.shape ?: ShapeProps()).copy(imageScale = v.coerceIn(0.2f, 4f)))
  }

  fun setShapeImageOffset(dx: Float, dy: Float) = updateSelected { l ->
    val p = l.shape ?: ShapeProps()
    l.copy(shape = p.copy(imageDx = (p.imageDx + dx).coerceIn(-1.5f, 1.5f), imageDy = (p.imageDy + dy).coerceIn(-1.5f, 1.5f)))
  }

  fun clearShapeImage() = updateSelected { l ->
    l.copy(shape = (l.shape ?: ShapeProps()).copy(imageAsset = "", imageDx = 0f, imageDy = 0f, imageScale = 1f))
  }

  fun setGradient(color: Int) = updateSelected { l ->
    l.copy(shape = (l.shape ?: ShapeProps()).copy(gradient = color))
  }

  fun setPattern(pattern: String) = updateSelected { l ->
    l.copy(shape = (l.shape ?: ShapeProps()).copy(pattern = pattern))
  }

  /** Shadow strength on whichever kind of layer is selected. */
  fun setScrim(value: Float) = updateSelected { l ->
    val tp = l.text ?: TextProps()
    val c = tp.color
    val lum = (0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)) / 255f
    // a dark plate under dark text is the same failure as white text on ice
    val color = if (value > 0.05f && lum < 0.45f) 0xFFFFFFFF.toInt() else c
    l.copy(text = tp.copy(scrim = value, color = color))
  }

  fun setShadow(value: Float) = updateSelected { l ->
    when (l.kind) {
      LayerKind.TEXT -> l.copy(text = (l.text ?: TextProps()).copy(shadow = value))
      else -> l.copy(shape = (l.shape ?: ShapeProps()).copy(shadow = value))
    }
  }

  /** Shadow depth: softness is how far the shadow bleeds, offset is how far it drops. */
  fun setLeader(mode: Int) = updateSelected { l ->
    val tp = l.text ?: return@updateSelected l
    l.copy(text = tp.copy(leader = mode))
  }

  fun setTab(value: Float) = updateSelected { l ->
    val tp = l.text ?: return@updateSelected l
    l.copy(text = tp.copy(tab = value))
  }

  fun setJustify(on: Boolean) = updateSelected { l ->
    val tp = l.text ?: return@updateSelected l
    l.copy(text = tp.copy(justify = on))
  }

  fun setSizeGradient(value: Float) = updateSelected { l ->
    val tp = l.text ?: return@updateSelected l
    l.copy(text = tp.copy(sizeGradient = value))
  }

  fun setLeadGradient(value: Float) = updateSelected { l ->
    val tp = l.text ?: return@updateSelected l
    l.copy(text = tp.copy(leadGradient = value))
  }

  fun setShadowBlur(value: Float) = updateSelected { l ->
    when (l.kind) {
      LayerKind.TEXT -> l.copy(text = (l.text ?: TextProps()).copy(shadowBlur = value))
      else -> l.copy(shape = (l.shape ?: ShapeProps()).copy(shadowBlur = value))
    }
  }

  fun setShadowOffset(value: Float) = updateSelected { l ->
    when (l.kind) {
      LayerKind.TEXT -> l.copy(text = (l.text ?: TextProps()).copy(shadowDy = value))
      else -> l.copy(shape = (l.shape ?: ShapeProps()).copy(shadowDy = value))
    }
  }

  /** One control per filter; they compose in the renderer into a single colour matrix. */
  fun setImageFilter(field: String, value: Float) = updateSelected { l ->
    val img = l.image ?: return@updateSelected l
    val next = when (field) {
      "brightness" -> img.copy(brightness = value)
      "contrast" -> img.copy(contrast = value)
      "saturation" -> img.copy(saturation = value)
      "grayscale" -> img.copy(grayscale = value)
      "sepia" -> img.copy(sepia = value)
      "warmth" -> img.copy(warmth = value)
      "fade" -> img.copy(fade = value)
      else -> img
    }
    l.copy(image = next)
  }

  fun setShapeFilter(field: String, value: Float) = updateSelected { l ->
    val sp = l.shape ?: return@updateSelected l
    val next = when (field) {
      "brightness" -> sp.copy(brightness = value)
      "contrast" -> sp.copy(contrast = value)
      "saturation" -> sp.copy(saturation = value)
      "grayscale" -> sp.copy(grayscale = value)
      "sepia" -> sp.copy(sepia = value)
      "warmth" -> sp.copy(warmth = value)
      "fade" -> sp.copy(fade = value)
      else -> sp
    }
    l.copy(shape = next)
  }

  fun resetShapeFilters() = updateSelected { l ->
    val sp = l.shape ?: return@updateSelected l
    l.copy(shape = sp.copy(brightness = 1f, contrast = 1f, saturation = 1f, grayscale = 0f, sepia = 0f, warmth = 0f, fade = 0f))
  }

  fun resetImageFilters() = updateSelected { l ->
    val img = l.image ?: return@updateSelected l
    l.copy(image = img.copy(brightness = 1f, contrast = 1f, saturation = 1f, grayscale = 0f, sepia = 0f, warmth = 0f, fade = 0f))
  }

  /** Styles one character range of the selected text layer. Ranges are clamped to the
   *  current text so an edit that shortens the string can never corrupt the document. */
  fun styleSpan(start: Int, end: Int, color: Int? = null, weight: Int? = null, size: Float? = null) = updateSelected { l ->
    val tp = l.text ?: TextProps()
    val a = minOf(start, end).coerceIn(0, tp.text.length)
    val b = maxOf(start, end).coerceIn(0, tp.text.length)
    if (a >= b) l else l.copy(text = tp.copy(spans = tp.spans + studio.noorcut.app.core.model.TextSpan(
      start = a, end = b, color = color ?: 0, weight = weight ?: 0, size = size ?: 0f
    )))
  }

  fun clearSpans() = updateSelected { l -> l.copy(text = (l.text ?: TextProps()).copy(spans = emptyList())) }

  fun setTextStroke(width: Float) = updateSelected { l ->
    l.copy(text = (l.text ?: TextProps()).copy(stroke = width.coerceIn(0f, 40f)))
  }

  fun setTextStrokeColor(color: Int) = updateSelected { l ->
    l.copy(text = (l.text ?: TextProps()).copy(strokeColor = color))
  }

  /** Absolute placement used by the drag gesture once snapping has decided the final spot. */
  private fun boundsCentre(doc: Doc, l: LayerModel): Pair<Float, Float> {
    val b = DocRenderer.boundsOf(doc, l)
    return Pair(b.centerX(), b.centerY())
  }

  private fun groupCentre(doc: Doc, ids: Set<String>): Pair<Float, Float> {
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
    for (l in doc.layers) {
      if (l.id !in ids) continue
      // the frame wraps the ink, not the layout box
      val b = DocRenderer.paintedBoundsOf(doc, l)
      val s = l.transform.scale
      val cx = b.centerX() + l.transform.x
      val cy = b.centerY() + l.transform.y
      val hw = b.width() * s / 2f
      val hh = b.height() * s / 2f
      minX = minOf(minX, cx - hw); maxX = maxOf(maxX, cx + hw)
      minY = minOf(minY, cy - hh); maxY = maxOf(maxY, cy + hh)
    }
    if (minX > maxX) return Pair(0f, 0f)
    return Pair((minX + maxX) / 2f, (minY + maxY) / 2f)
  }

  fun dragTo(x: Float, y: Float, zoom: Float, rotation: Float) {
    val doc = _state.value.doc
    // once he moves it himself, it is his doing again and the banner may speak
    if (doc.cropMuted.isNotEmpty()) {
      val moved = _state.value.selectedId
      if (moved != null && moved in doc.cropMuted) {
        _state.value = _state.value.copy(doc = doc.copy(cropMuted = doc.cropMuted - moved))
      }
    }
    val sel = selected() ?: return
    val ids = memberIds().toSet()
    if (ids.size <= 1) {
      updateSelected { l ->
        l.copy(
          transform = LayerTransform(
            x = x.coerceIn(-doc.width / 2f, doc.width / 2f),
            y = y.coerceIn(-doc.height / 2f, doc.height / 2f),
            scale = (l.transform.scale * zoom).coerceIn(0.1f, 6f),
            rotation = l.transform.rotation + rotation
          )
        )
      }
      return
    }
    val dx = x - sel.transform.x
    val dy = y - sel.transform.y
    val centre = groupCentre(doc, ids)
    val rad = Math.toRadians(rotation.toDouble())
    val layers = doc.layers.map { l ->
      if (l.id !in ids) l else {
        val bc = boundsCentre(doc, l)
        val rx = (l.transform.x + bc.first) - centre.first
        val ry = (l.transform.y + bc.second) - centre.second
        val nrx = (rx * Math.cos(rad) - ry * Math.sin(rad)).toFloat()
        val nry = (rx * Math.sin(rad) + ry * Math.cos(rad)).toFloat()
        l.copy(
          transform = LayerTransform(
            x = (centre.first + nrx * zoom - bc.first + dx).coerceIn(-doc.width / 2f, doc.width / 2f),
            y = (centre.second + nry * zoom - bc.second + dy).coerceIn(-doc.height / 2f, doc.height / 2f),
            scale = (l.transform.scale * zoom).coerceIn(0.1f, 6f),
            rotation = l.transform.rotation + rotation
          )
        )
      }
    }
    commit(doc.copy(layers = layers), sel.id)
  }

  /** Bounding box of everything selected right now, for the on-canvas selection frame. */
  fun selectionBounds(): android.graphics.RectF? {
    val doc = _state.value.doc
    val ids = memberIds().toSet()
    if (ids.isEmpty()) return null
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
    for (l in doc.layers) {
      if (l.id !in ids) continue
      val b = DocRenderer.inkBoundsOf(doc, l)
      val s = l.transform.scale
      val cx = b.centerX() + l.transform.x
      val cy = b.centerY() + l.transform.y
      val hw = b.width() * s / 2f
      val hh = b.height() * s / 2f
      minX = minOf(minX, cx - hw); maxX = maxOf(maxX, cx + hw)
      minY = minOf(minY, cy - hh); maxY = maxOf(maxY, cy + hh)
    }
    if (minX > maxX) return null
    return android.graphics.RectF(minX, minY, maxX, maxY)
  }
  fun setRotation(value: Float) = updateSelected { l -> l.copy(transform = l.transform.copy(rotation = value)) }
  fun setScale(value: Float) = updateSelected { l -> l.copy(transform = l.transform.copy(scale = value.coerceIn(0.1f, 6f))) }
  fun flipHorizontal() = updateSelected { l -> l.copy(transform = l.transform.copy(flipX = !l.transform.flipX)) }
  fun flipVertical() = updateSelected { l -> l.copy(transform = l.transform.copy(flipY = !l.transform.flipY)) }
  fun setBlendMode(mode: String) = updateSelected { l -> l.copy(blendMode = mode) }
  fun setLayerColor(color: Int) = updateSelected { l ->
    if (l.kind == LayerKind.TEXT) l.copy(text = (l.text ?: TextProps()).copy(color = color))
    else l.copy(shape = (l.shape ?: ShapeProps()).copy(fill = color))
  }

  fun gesture(dx: Float, dy: Float, zoom: Float, rotation: Float) = updateSelected { l ->
    val doc = _state.value.doc
    val nx = (l.transform.x + dx).coerceIn(-doc.width / 2f, doc.width / 2f)
    val ny = (l.transform.y + dy).coerceIn(-doc.height / 2f, doc.height / 2f)
    l.copy(
      transform = LayerTransform(
        x = nx,
        y = ny,
        scale = (l.transform.scale * zoom).coerceIn(0.1f, 6f),
        rotation = l.transform.rotation + rotation
      )
    )
  }

  fun toggleVisible(id: String) {
    val layers = _state.value.doc.layers.map { if (it.id == id) it.copy(visible = !it.visible) else it }
    commit(_state.value.doc.copy(layers = layers), _state.value.selectedId)
  }

  fun toggleLock(id: String) {
    val layers = _state.value.doc.layers.map { if (it.id == id) it.copy(locked = !it.locked) else it }
    commit(_state.value.doc.copy(layers = layers), _state.value.selectedId)
  }

  /** Removes one layer straight from the layers list, without selecting it on the canvas first. */
  fun deleteLayer(id: String) {
    val doc = _state.value.doc
    if (doc.layers.none { it.id == id }) return
    if (id in multiIds) multiIds = multiIds.filterNot { it == id }
    commit(doc.copy(layers = doc.layers.filterNot { it.id == id }), if (_state.value.selectedId == id) null else _state.value.selectedId)
  }

  /**
   * Deleting used to clear the selection and drop the layers in the same change list, which took
   * the sheet, the pill and the selection frame out of the composition while the document changed
   * underneath them. Compose removed a node twice and the app died (NullPointerException in
   * LayoutNode.onChildRemoved). The selection is cleared first, on its own frame, and the layer is
   * removed on the next one, so each change list only does one job.
   */
  fun deleteSelected() {
    val sel = _state.value.selectedId ?: return
    val ids = memberIds().toSet()
    if (ids.isEmpty()) return
    _state.value = _state.value.copy(selectedId = null)
    viewModelScope.launch {
      delay(60)
      val doc = _state.value.doc
      val layers = doc.layers.filterNot { it.id in ids }
      if (layers.size == doc.layers.size) return@launch
      commit(doc.copy(layers = layers), null)
    }
  }

  fun duplicateSelected() {
    val sel = selected() ?: return
    val doc = _state.value.doc
    val ids = memberIds().toSet()
    if (ids.size <= 1) {
      val copy = sel.copy(
        id = UUID.randomUUID().toString(),
        transform = sel.transform.copy(x = sel.transform.x + 40f, y = sel.transform.y + 40f)
      )
      commit(doc.copy(layers = doc.layers + copy), copy.id)
      return
    }
    // a group duplicates as a whole under a fresh group id, so a card stays a card
    val gid = UUID.randomUUID().toString()
    val copies = doc.layers.filter { it.id in ids }.map { l ->
      l.copy(
        id = UUID.randomUUID().toString(),
        groupId = gid,
        transform = l.transform.copy(x = l.transform.x + 40f, y = l.transform.y + 40f)
      )
    }
    commit(doc.copy(layers = doc.layers + copies), copies.first().id)
  }

  /** Drag reorder: positive steps move the row down the list, which is one step back in the stack. */
  /** Align the current selection to its own bounding box, or to the canvas. */
  fun alignSelection(mode: String, toCanvas: Boolean = false) {
    val ids = activeIds()
    if (ids.isEmpty()) return
    val doc = _state.value.doc
    val cw = doc.width.toFloat(); val ch = doc.height.toFloat()
    data class Box(val id: String, val cx: Float, val cy: Float, val hw: Float, val hh: Float)
    val boxes = doc.layers.filter { it.id in ids }.map { l ->
      val b = DocRenderer.boundsOf(doc, l)
      val sc = l.transform.scale
      Box(l.id, b.centerX() + l.transform.x, b.centerY() + l.transform.y, b.width() * sc / 2f, b.height() * sc / 2f)
    }
    if (boxes.isEmpty()) return
    val left = if (toCanvas) -cw / 2f else boxes.minOf { it.cx - it.hw }
    val right = if (toCanvas) cw / 2f else boxes.maxOf { it.cx + it.hw }
    val top = if (toCanvas) -ch / 2f else boxes.minOf { it.cy - it.hh }
    val bottom = if (toCanvas) ch / 2f else boxes.maxOf { it.cy + it.hh }
    val midX = (left + right) / 2f
    val midY = (top + bottom) / 2f
    val layers = doc.layers.map { l ->
      val b = boxes.firstOrNull { it.id == l.id } ?: return@map l
      val dx = when (mode) {
        "left" -> left - (b.cx - b.hw)
        "right" -> right - (b.cx + b.hw)
        "center" -> midX - b.cx
        else -> 0f
      }
      val dy = when (mode) {
        "top" -> top - (b.cy - b.hh)
        "bottom" -> bottom - (b.cy + b.hh)
        "middle" -> midY - b.cy
        else -> 0f
      }
      l.copy(transform = l.transform.copy(x = l.transform.x + dx, y = l.transform.y + dy))
    }
    commit(doc.copy(layers = layers), _state.value.selectedId)
  }

  /** Spread the selection evenly between its outermost two objects. */
  fun distributeSelection(horizontal: Boolean) {
    val ids = activeIds()
    if (ids.size < 3) return
    val doc = _state.value.doc
    val boxes = doc.layers.filter { it.id in ids }.map { l ->
      val b = DocRenderer.boundsOf(doc, l)
      Triple(l, b.centerX() + l.transform.x, b.centerY() + l.transform.y)
    }.sortedBy { if (horizontal) it.second else it.third }
    val first = if (horizontal) boxes.first().second else boxes.first().third
    val last = if (horizontal) boxes.last().second else boxes.last().third
    val step = (last - first) / (boxes.size - 1)
    var i = 0
    val moved = doc.layers.map { l ->
      val idx = boxes.indexOfFirst { it.first.id == l.id }
      if (idx < 0) return@map l
      val target = first + step * idx
      if (horizontal) l.copy(transform = l.transform.copy(x = l.transform.x + (target - boxes[idx].second)))
      else l.copy(transform = l.transform.copy(y = l.transform.y + (target - boxes[idx].third)))
    }
    i++
    commit(doc.copy(layers = moved), _state.value.selectedId)
  }

  fun moveLayerBy(id: String, steps: Int) {
    if (steps == 0) return
    val layers = _state.value.doc.layers.toMutableList()
    val index = layers.indexOfFirst { it.id == id }
    if (index < 0) return
    val target = (index - steps).coerceIn(0, layers.size - 1)
    if (target == index) return
    val item = layers.removeAt(index)
    layers.add(target, item)
    commit(_state.value.doc.copy(layers = layers), id)
  }

  fun moveLayer(id: String, up: Boolean) {
    val layers = _state.value.doc.layers.toMutableList()
    val index = layers.indexOfFirst { it.id == id }
    if (index < 0) return
    val target = if (up) index + 1 else index - 1
    if (target < 0 || target >= layers.size) return
    val item = layers.removeAt(index)
    layers.add(target, item)
    commit(_state.value.doc.copy(layers = layers), id)
  }

  /** Trims the document to [rect] (canvas coordinates) and shifts every layer so the
   *  design that was visible inside that rect stays exactly where it was. Any layer
   *  that ends up completely outside the new canvas is moved back inside, nearest to
   *  where it was, without changing its size, rotation or opacity. */
  fun applyCrop(left: Float, top: Float, width: Float, height: Float) {
    val doc = _state.value.doc
    val w = width.toInt().coerceIn(64, 8192)
    val h = height.toInt().coerceIn(64, 8192)
    val dx = doc.width / 2f - (left + w / 2f)
    val dy = doc.height / 2f - (top + h / 2f)
    // Every layer is positioned relative to the canvas centre, so the crop offset dx/dy keeps
    // them where they were in the artwork. Drawings are the exception: their strokes are stored in
    // absolute canvas coordinates, so a centre-relative shift moves them by half the size change
    // on top of the crop - that is why a stroke drawn after a crop landed away from the finger.
    val shifted = doc.layers.map { l ->
      if (l.kind == LayerKind.DRAWING) {
        l.copy(transform = l.transform.copy(x = l.transform.x - left, y = l.transform.y - top))
      } else {
        l.copy(transform = l.transform.copy(x = l.transform.x + dx, y = l.transform.y + dy))
      }
    }
    val cropped = doc.copy(width = w, height = h, layers = shifted, cropMuted = emptyList())
    val cw = w.toFloat()
    val ch = h.toFloat()
    val reachable = shifted.map { l ->
      val wb = layerWorldBounds(cropped, l) ?: return@map l
      val outside = wb.right <= 0f || wb.left >= cw || wb.bottom <= 0f || wb.top >= ch
      if (!outside) return@map l
      val shiftX = shiftAxisInto(wb.left, wb.right, cw)
      val shiftY = shiftAxisInto(wb.top, wb.bottom, ch)
      if (shiftX == 0f && shiftY == 0f) l
      else l.copy(transform = l.transform.copy(x = l.transform.x + shiftX, y = l.transform.y + shiftY))
    }
    commit(cropped.copy(layers = reachable, cropMuted = emptyList()), _state.value.selectedId)
  }

  /** Axis-aligned bounds of [layer] in [doc] canvas coordinates, matching DocRenderer.drawLayer. */
  private fun layerWorldBounds(doc: Doc, layer: LayerModel): android.graphics.RectF? {
    val pivotX: Float
    val pivotY: Float
    val content: android.graphics.RectF
    val scale: Float
    val fx: Float
    val fy: Float
    when (layer.kind) {
      LayerKind.DRAWING -> {
        val strokes = layer.drawing?.strokes ?: return null
        var sMinX = Float.POSITIVE_INFINITY
        var sMinY = Float.POSITIVE_INFINITY
        var sMaxX = Float.NEGATIVE_INFINITY
        var sMaxY = Float.NEGATIVE_INFINITY
        for (s in strokes) {
          val halfStroke = s.width.coerceAtLeast(1f) / 2f
          for (pt in s.points) {
            sMinX = minOf(sMinX, pt.x - halfStroke)
            sMinY = minOf(sMinY, pt.y - halfStroke)
            sMaxX = maxOf(sMaxX, pt.x + halfStroke)
            sMaxY = maxOf(sMaxY, pt.y + halfStroke)
          }
        }
        if (sMinX > sMaxX || sMinY > sMaxY) return null
        pivotX = doc.width / 2f
        pivotY = doc.height / 2f
        content = android.graphics.RectF(sMinX, sMinY, sMaxX, sMaxY)
        scale = layer.transform.scale
        fx = if (layer.transform.flipX) -1f else 1f
        fy = if (layer.transform.flipY) -1f else 1f
      }
      LayerKind.BACKGROUND -> {
        val b = DocRenderer.boundsOf(doc, layer)
        pivotX = b.centerX()
        pivotY = b.centerY()
        content = b
        scale = 1f
        fx = 1f
        fy = 1f
      }
      LayerKind.TEXT -> {
        val b = DocRenderer.boundsOf(doc, layer)
        pivotX = b.centerX()
        pivotY = b.centerY()
        content = DocRenderer.inkBoundsOf(doc, layer)
        scale = layer.transform.scale
        fx = if (layer.transform.flipX) -1f else 1f
        fy = if (layer.transform.flipY) -1f else 1f
      }
      LayerKind.SHAPE, LayerKind.IMAGE -> {
        val b = DocRenderer.boundsOf(doc, layer)
        pivotX = b.centerX()
        pivotY = b.centerY()
        content = b
        scale = layer.transform.scale
        fx = if (layer.transform.flipX) -1f else 1f
        fy = if (layer.transform.flipY) -1f else 1f
      }
    }
    val cx = pivotX + layer.transform.x
    val cy = pivotY + layer.transform.y
    val rad = Math.toRadians(layer.transform.rotation.toDouble())
    val cos = Math.cos(rad).toFloat()
    val sin = Math.sin(rad).toFloat()
    val sx = scale * fx
    val sy = scale * fy
    val l = (content.left - pivotX) * sx
    val r = (content.right - pivotX) * sx
    val t = (content.top - pivotY) * sy
    val bo = (content.bottom - pivotY) * sy
    val xs = floatArrayOf(
      cx + (l * cos - t * sin),
      cx + (r * cos - t * sin),
      cx + (r * cos - bo * sin),
      cx + (l * cos - bo * sin)
    )
    val ys = floatArrayOf(
      cy + (l * sin + t * cos),
      cy + (r * sin + t * cos),
      cy + (r * sin + bo * cos),
      cy + (l * sin + bo * cos)
    )
    val minX = minOf(xs[0], xs[1], xs[2], xs[3])
    val maxX = maxOf(xs[0], xs[1], xs[2], xs[3])
    val minY = minOf(ys[0], ys[1], ys[2], ys[3])
    val maxY = maxOf(ys[0], ys[1], ys[2], ys[3])
    if (!minX.isFinite() || !minY.isFinite() || !maxX.isFinite() || !maxY.isFinite()) return null
    return android.graphics.RectF(minX, minY, maxX, maxY)
  }

  private fun shiftAxisInto(min: Float, max: Float, limit: Float): Float = when {
    max - min <= limit -> when {
      min < 0f -> -min
      max > limit -> limit - max
      else -> 0f
    }
    else -> when {
      min > 0f -> -min
      max < limit -> limit - max
      else -> 0f
    }
  }

  fun setBackground(color: Int) {
    commit(_state.value.doc.copy(background = color, background2 = 0), _state.value.selectedId)
  }

  fun setBackgroundGradient(color1: Int, color2: Int, angle: Float = 135f) {
    commit(_state.value.doc.copy(background = color1, background2 = color2, backgroundAngle = angle), _state.value.selectedId)
  }

  fun undo() {
    val prev = undoStack.removeLastOrNull() ?: return
    redoStack.addLast(_state.value.doc)
    _state.value = _state.value.copy(doc = prev, canUndo = undoStack.isNotEmpty(), canRedo = true, undoDepth = undoStack.size, redoDepth = redoStack.size, saved = false)
    scheduleSave(prev)
  }

  fun redo() {
    val next = redoStack.removeLastOrNull() ?: return
    undoStack.addLast(_state.value.doc)
    _state.value = _state.value.copy(doc = next, canUndo = true, canRedo = redoStack.isNotEmpty(), undoDepth = undoStack.size, redoDepth = redoStack.size, saved = false)
    scheduleSave(next)
  }

  fun export(jpeg: Boolean) = export("original", jpeg, false, "balanced")

  /** Batch export: the same design at another size, format, quality tier or with a transparent background. */
  fun export(spec: String, jpeg: Boolean, transparent: Boolean, quality: String = "balanced") {
    viewModelScope.launch {
      val doc = _state.value.doc
      val result = withContext(Dispatchers.Default) {
        var bmp: Bitmap? = null
        try {
          val rawDims = when (spec) {
            "story" -> 1080 to 1920
            "square" -> 1080 to 1080
            "print" -> doc.width * 2 to doc.height * 2
            else -> doc.width to doc.height
          }
          val dims = DocRenderer.safeExportDims(rawDims.first, rawDims.second, quality)
          bmp = DocRenderer.renderOn(doc, dims.first, dims.second, transparent && !jpeg, assetsDir)
          saveToGallery(bmp, jpeg, quality)
        } catch (t: Throwable) {
          null
        } finally {
          bmp?.recycle()
        }
      }
      _state.value = _state.value.copy(message = if (result != null) "exported" else "export-failed")
    }
  }

  private fun saveToGallery(bmp: Bitmap, jpeg: Boolean, quality: String = "balanced"): String? {
    val resolver = getApplication<Application>().contentResolver
    val ext = if (jpeg) ".jpg" else ".png"
    val name = "NoorCraft_" + System.currentTimeMillis() + ext
    val values = ContentValues().apply {
      put(MediaStore.Images.Media.TITLE, name.substringBeforeLast('.'))
      put(MediaStore.Images.Media.DISPLAY_NAME, name)
      put(MediaStore.Images.Media.MIME_TYPE, if (jpeg) "image/jpeg" else "image/png")
      if (Build.VERSION.SDK_INT >= 29) {
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/NoorCraft")
        put(MediaStore.Images.Media.IS_PENDING, 1)
      } else {
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "NoorCraft").apply { mkdirs() }
        put(MediaStore.MediaColumns.DATA, File(dir, name).absolutePath)
      }
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    val jpegQuality = when (quality) {
      "compat" -> 86
      "high" -> 98
      else -> 94
    }
    var flattened: Bitmap? = null
    return try {
      // JPEG has no alpha: flatten onto white rather than let transparent pixels turn black
      val outBmp = if (jpeg && bmp.hasAlpha()) {
        Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888).also {
          flattened = it
          val c = android.graphics.Canvas(it)
          c.drawColor(0xFFFFFFFF.toInt())
          c.drawBitmap(bmp, 0f, 0f, null)
        }
      } else bmp
      val wrote = resolver.openOutputStream(uri)?.use { out ->
        outBmp.compress(if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, jpegQuality, out)
      } ?: false
      if (!wrote) {
        resolver.delete(uri, null, null)
        return null
      }
      if (Build.VERSION.SDK_INT >= 29) {
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
      }
      uri.toString()
    } catch (_: Throwable) {
      try { resolver.delete(uri, null, null) } catch (_: Throwable) {}
      null
    } finally {
      flattened?.recycle()
    }
  }

  fun clearMessage() {
    _state.value = _state.value.copy(message = null)
  }
}

class EditorViewModelFactory(private val app: Application, private val docId: String) : ViewModelProvider.Factory {
  override fun <T : ViewModel> create(modelClass: Class<T>): T {
    @Suppress("UNCHECKED_CAST")
    return EditorViewModel(app, docId) as T
  }
}
