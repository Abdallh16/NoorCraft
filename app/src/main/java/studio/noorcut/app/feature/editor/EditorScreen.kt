@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package studio.noorcut.app.feature.editor

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import kotlin.math.roundToInt
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Crop
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import studio.noorcut.app.core.model.LayerKind
import studio.noorcut.app.core.model.LayerModel
import studio.noorcut.app.core.render.DocRenderer
import studio.noorcut.app.ui.T
import studio.noorcut.app.ui.Teal
import studio.noorcut.app.ui.TealSoft
import studio.noorcut.app.ui.accentFor

private val CanvasBackdrop = Color(0xFFE9E3D6)
private val DotInk = Color(0x1F2B2B2B)
private val SheetHeight = 260.dp
// the layer list used to float over the canvas at 440dp, which hid the poster he was judging.
// it is a browsing panel now: shorter, scrolling, and the canvas keeps the room above it
private val LayersSheetHeight = 300.dp
private val LayersSheetMinHeight = 180.dp
private val GuideColor = Color(0xFF7C3AED)
// off by his call: their chrome samples a colour from the artwork, ours keeps its own
private const val USE_DERIVED_ACCENT = false
// the colour the chrome borrows from the design: the biggest fill on the canvas, with the
// background weighted as if it covered most of it, so a big photo or plate wins
private fun dominantColor(doc: studio.noorcut.app.core.model.Doc): Int {
  val canvas = doc.width.toFloat() * doc.height.toFloat()
  val weight = HashMap<Int, Float>()
  weight[doc.background] = canvas * 0.55f
  for (l in doc.layers) {
    val c = l.shape?.fill ?: l.text?.color ?: continue
    val area = (l.shape?.w ?: 0.3f) * (l.shape?.h ?: 0.08f) * canvas * l.transform.scale
    weight[c] = (weight[c] ?: 0f) + area
  }
  return weight.maxByOrNull { it.value }?.key ?: doc.background
}

@Composable
fun EditorScreen(t: T, docId: String, onBack: () -> Unit, onRemoveBg: () -> Unit = {}) {
  val context = LocalContext.current
  val app = context.applicationContext as Application
  val vm: EditorViewModel = viewModel(factory = EditorViewModelFactory(app, docId))
  val state by vm.state.collectAsState()
  val doc = state.doc
  val selected: LayerModel? = doc.layers.firstOrNull { it.id == state.selectedId }
  // The chrome keeps the app's own palette: he asked for their arrangement, not their
  // sampled-colour skin. The derived accent stays in the codebase behind this flag, off.
  val accent = if (USE_DERIVED_ACCENT) {
    androidx.compose.runtime.remember(doc.background, doc.layers.size, doc.updatedAt) { accentFor(dominantColor(doc)) }
  } else Teal

  var activeTool by remember { mutableStateOf("") }
  var openSlot by remember { mutableStateOf("") }
  var layersSheetHeightDp by rememberSaveable { mutableStateOf(LayersSheetHeight.value) }
  var workspaceHeightDp by remember { mutableStateOf(600f) }
  var layersRenderedHeightDp by remember { mutableStateOf(LayersSheetHeight.value) }
  val densityForSheet = androidx.compose.ui.platform.LocalDensity.current
  val maxLayersHeight = (workspaceHeightDp * 0.65f)
    .coerceAtMost(workspaceHeightDp - 150f)
    .coerceAtLeast(LayersSheetMinHeight.value)
  val clampedLayersHeightDp = layersSheetHeightDp.coerceIn(LayersSheetMinHeight.value, maxLayersHeight)
  var cropRect by remember { mutableStateOf<android.graphics.RectF?>(null) }
  // crop runs on its own screen, so nothing in the editor competes for the gesture
  var cropScreen by remember { mutableStateOf(false) }
  val sheetOpen = activeTool.isNotEmpty() || selected != null
  // A tap must put the frame and the pill under his finger immediately. Building the settings
  // sheet for the new element type in the same frame is what made selection feel heavy on a J6,
  // so the sheet is held back one frame and the canvas gets the first one.
  var sheetHeld by remember { mutableStateOf(false) }
  androidx.compose.runtime.LaunchedEffect(selected?.id, activeTool) {
    if (selected != null || activeTool.isNotEmpty()) {
      sheetHeld = true
      withFrameNanos { }
      sheetHeld = false
    }
  }
  var showExport by remember { mutableStateOf(false) }
  var showSave by remember { mutableStateOf(false) }
  var pendingExport by remember { mutableStateOf<Triple<String, Boolean, Boolean>?>(null) }
  var pendingExportQuality by remember { mutableStateOf("balanced") }
  var recents by remember { mutableStateOf(listOf<Int>()) }

  var dragBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var dragInk by remember { mutableStateOf<android.graphics.RectF?>(null) }
  var dragId by remember { mutableStateOf<String?>(null) }
  var dragPan by remember { mutableStateOf(Offset.Zero) }
  var guidesV by remember { mutableStateOf(listOf<Float>()) }
  var guidesH by remember { mutableStateOf(listOf<Float>()) }
  var dragZoom by remember { mutableStateOf(1f) }
  var dragRot by remember { mutableStateOf(0f) }
  var rotCenter by remember { mutableStateOf(Offset.Zero) }
  var rotStart by remember { mutableStateOf(0f) }
  var rotBase by remember { mutableStateOf(0f) }

  var drawColor by remember { mutableStateOf(0xFF0F172A.toInt()) }
  var drawWidth by remember { mutableStateOf(12f) }
  var liveStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
  val isDrawing = activeTool == "draw"

  var eraseWidth by remember { mutableStateOf(48f) }
  val liveErasePendingPts = remember { ArrayList<studio.noorcut.app.core.model.DrawPoint>() }
  var liveErasePendingDirty by remember { mutableStateOf(false) }
  var isEraseDragging by remember { mutableStateOf(false) }
  var eraseDragTick by remember { mutableIntStateOf(0) }
  var liveEraseNormWidth by remember { mutableStateOf(0.08f) }
  var liveEraseCursor by remember { mutableStateOf<Offset?>(null) }
  var eraseFinalizedLayer by remember { mutableStateOf<LayerModel?>(null) }
  var eraseFinalizedComposite by remember { mutableStateOf<Bitmap?>(null) }
  val clearLiveErase: () -> Unit = {
    liveErasePendingDirty = false
    liveErasePendingPts.clear()
    isEraseDragging = false
    liveEraseCursor = null
  }
  val isErasing = activeTool == "erase" && selected?.kind == LayerKind.IMAGE
  LaunchedEffect(isEraseDragging) {
    if (!isEraseDragging) return@LaunchedEffect
    while (isEraseDragging) {
      withFrameNanos {
        if (liveErasePendingDirty) {
          liveErasePendingDirty = false
          eraseDragTick++
        }
      }
    }
  }
  LaunchedEffect(activeTool, selected?.id, selected?.kind) {
    if (activeTool == "erase" && (selected == null || selected.kind != LayerKind.IMAGE)) {
      activeTool = ""
      clearLiveErase()
      eraseFinalizedLayer = null
      eraseFinalizedComposite = null
      if (openSlot == "obj:مسح") openSlot = ""
    }
  }

  val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) vm.addImage(uri)
  }
  var fontTick by remember { mutableStateOf(0) }
  // one import surface for everything a person can bring from their device
  val importAny = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      val displayName = try {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
          if (c.moveToFirst()) c.getString(0) else null
        }
      } catch (_: Throwable) { null } ?: uri.lastPathSegment ?: ""
      val mime = context.contentResolver.getType(uri)?.lowercase() ?: ""
      val ext = displayName.substringAfterLast('.', "").lowercase()
      when {
        ext == "ttf" || ext == "otf" || mime.contains("font") -> {
          val key = studio.noorcut.app.core.render.UserFonts.import(context, uri)
          if (key == null) {
            Toast.makeText(context, "الخط مش مقروء", Toast.LENGTH_SHORT).show()
          } else {
            studio.noorcut.app.core.render.DocRenderer.registerUserFonts(context)
            fontTick += 1
            Toast.makeText(context, "اتضاف الخط", Toast.LENGTH_SHORT).show()
          }
        }
        ext in listOf("png", "jpg", "jpeg", "webp") || mime.startsWith("image/") -> vm.addImage(uri)
        ext == "json" || mime.contains("json") -> {
          val body = try {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
          } catch (_: Throwable) {
            null
          }
          if (body == null) Toast.makeText(context, "الملف مش مقروء", Toast.LENGTH_SHORT).show()
          else vm.importElementBundle(body)
        }
        ext == "zip" || mime.contains("zip") -> {
          val added = try {
            studio.noorcut.app.core.render.UserFonts.importArchive(context, uri)
          } catch (t: Throwable) {
            emptyList()
          }
          if (added.isEmpty()) {
            Toast.makeText(context, "الملف مفيهوش خطوط", Toast.LENGTH_LONG).show()
          } else {
            studio.noorcut.app.core.render.DocRenderer.registerUserFonts(context)
            fontTick += 1
            Toast.makeText(context, "اتضاف ${added.size} خط", Toast.LENGTH_SHORT).show()
          }
        }
        else -> Toast.makeText(context, "الصيغة دي مش مدعومة لسه", Toast.LENGTH_SHORT).show()
      }
    }
  }
  val pickBackground = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) vm.setBackgroundImage(uri)
  }
  val pickShapeImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) vm.setShapeImage(uri)
  }
  val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    val p = pendingExport
    if (granted && p != null) vm.export(p.first, p.second, p.third, pendingExportQuality)
    else Toast.makeText(context, t.exportFailed, Toast.LENGTH_SHORT).show()
  }

  val exitEditor = {
    vm.flushSave()
    onBack()
  }

  androidx.activity.compose.BackHandler(enabled = true) {
    if (activeTool == "erase") {
      activeTool = ""
      openSlot = ""
      clearLiveErase()
      eraseFinalizedLayer = null
      eraseFinalizedComposite = null
    } else if (sheetOpen) {
      activeTool = ""
      vm.select(null)
    } else {
      exitEditor()
    }
  }

  LaunchedEffect(state.message) {
    state.message?.let { msg ->
      val text = when (msg) {
        "exported" -> t.exported
        "export-failed" -> t.exportFailed
        "image-failed" -> "تعذر قراءة الصورة"
        "duplicated" -> "اتعملت نسخة بالاسم الجديد"
        "duplicate-failed" -> "تعذر عمل النسخة"
        else -> msg
      }
      Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
      vm.clearMessage()
    }
  }

  fun startExport(spec: String, jpeg: Boolean, transparent: Boolean, quality: String) {
    if (Build.VERSION.SDK_INT < 29 && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
      pendingExport = Triple(spec, jpeg, transparent)
      pendingExportQuality = quality
      permLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    } else {
      vm.export(spec, jpeg, transparent, quality)
    }
  }

  fun pickColor(color: Int) {
    recents = (listOf(color) + recents).distinct().take(8)
    vm.rememberColor(color)
  }

  // a design opens with the palette it was built from
  androidx.compose.runtime.LaunchedEffect(doc.id) {
    if (doc.palette.isNotEmpty()) recents = doc.palette.take(8)
  }

  if (cropScreen) {
    CropScreen(
      doc = doc,
      assetsDir = vm.assetsDir,
      onCancel = { cropScreen = false },
      onApply = { r ->
        cropScreen = false
        vm.applyCrop(r.left, r.top, r.width(), r.height())
      }
    )
    return
  }

  Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
    EditorTopBar(t, doc.name, state.saved, state.canUndo, state.canRedo, state.undoDepth, state.redoDepth, exitEditor, { vm.undo() }, { vm.redo() }, { showExport = true }, onNameClick = { showSave = true })

    Box(
      Modifier
        .fillMaxWidth()
        .weight(1f)
        .onSizeChanged { sz ->
          if (sz.height > 0) {
            workspaceHeightDp = with(densityForSheet) { sz.height.toDp().value }
          }
        }
        .drawBehind {
        // a quiet dot grid under the canvas, so the canvas reads as a sheet on a workspace
        drawRect(CanvasBackdrop)
        val step = 18.dp.toPx()
        val dot = 1.3.dp.toPx()
        var yy = step / 2f
        while (yy < size.height) {
          var xx = step / 2f
          while (xx < size.width) {
            drawCircle(DotInk, radius = dot, center = Offset(xx, yy))
            xx += step
          }
          yy += step
        }
      }
    ) {
      BoxWithConstraints(
        Modifier.fillMaxSize().padding(
          bottom = if (sheetOpen) {
            if (activeTool == "layers") layersRenderedHeightDp.coerceAtMost(clampedLayersHeightDp).dp
            else SheetHeight
          } else 0.dp
        ),
        contentAlignment = Alignment.Center
      ) {
        // the rect the preview is actually drawn into, and the rect that receives touches:
        // converting a touch with the touch box alone put taps a third of a page off the ink
        var imgRect by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
        var touchRect by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
        var overlayRect by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
        // touch-down to first frame with the selection drawn, so "it feels slow" has a number
        var tapAtNanos by remember { mutableStateOf(0L) }
        val aspect = doc.width.toFloat() / doc.height.toFloat()
        val availableW = maxWidth - 20.dp
        val availableH = maxHeight - 16.dp
        val cardWidth = if (availableW / availableH > aspect) availableH * aspect else availableW
        Box(
          Modifier
            .width(cardWidth)
            .height(cardWidth / aspect)
            .shadow(10.dp, RoundedCornerShape(2.dp))
            .background(if (doc.background == 0) Color.White else Color(doc.background))
        ) {
          val previewWidth = remember { DocRenderer.recommendedPreviewWidth() }
          val preview by produceState<Bitmap?>(initialValue = null, doc, vm.assetsDir, dragId, DocRenderer.fontsVersion) {
            value = withContext(Dispatchers.Default) {
              val base = if (dragId == null) doc else doc.copy(layers = doc.layers.filterNot { it.id == dragId })
              DocRenderer.render(base, previewWidth, vm.assetsDir)
            }
          }
          val eraseTargetId = if (isErasing) selected?.id else null
          val eraseOrderKey = remember(doc.layers, eraseTargetId) {
            if (eraseTargetId == null) null
            else doc.layers.indexOfFirst { it.id == eraseTargetId } to doc.layers.filterNot { it.id == eraseTargetId }
          }
          val eraseSplit by produceState<Pair<Bitmap, Bitmap>?>(
            initialValue = null,
            eraseTargetId,
            eraseOrderKey,
            doc.width,
            doc.height,
            doc.background,
            doc.background2,
            doc.backgroundAngle,
            previewWidth,
            vm.assetsDir
          ) {
            val id = eraseTargetId
            if (id == null) {
              value = null
              return@produceState
            }
            value = withContext(Dispatchers.Default) {
              val below = DocRenderer.renderBelowLayer(doc, id, previewWidth, vm.assetsDir)
              val above = DocRenderer.renderAboveLayer(doc, id, previewWidth, vm.assetsDir)
              below to above
            }
          }
          val latestEraseSplit by rememberUpdatedState(eraseSplit)
          val eraseSplitHalfHolder = remember {
            object {
              var pair: Pair<Bitmap, Bitmap>? = null
              fun release(src: Pair<Bitmap, Bitmap>? = null) {
                pair?.let { (b, a) ->
                  if (!b.isRecycled && b !== src?.first) b.recycle()
                  if (!a.isRecycled && a !== src?.second) a.recycle()
                }
                pair = null
              }
            }
          }
          val eraseSplitHalf by produceState<Pair<Bitmap, Bitmap>?>(
            initialValue = null,
            eraseSplit
          ) {
            val split = eraseSplit
            if (split == null) {
              value = null
              return@produceState
            }
            val scaled = withContext(Dispatchers.Default) {
              val hw = (split.first.width / 2).coerceAtLeast(1)
              val hh = (split.first.height / 2).coerceAtLeast(1)
              val b = Bitmap.createScaledBitmap(split.first, hw, hh, true)
              val a = Bitmap.createScaledBitmap(split.second, hw, hh, true)
              b to a
            }
            eraseSplitHalfHolder.release(split)
            eraseSplitHalfHolder.pair = scaled
            value = scaled
          }
          class EraseBufRing {
            var index = 0
            val bufs = arrayOfNulls<Bitmap>(3)
            fun release() {
              for (i in bufs.indices) {
                bufs[i]?.let { if (!it.isRecycled) it.recycle() }
                bufs[i] = null
              }
            }
          }
          val eraseBufHolder = remember { EraseBufRing() }
          val eraseHalfBufHolder = remember { EraseBufRing() }
          DisposableEffect(Unit) {
            onDispose {
              eraseBufHolder.release()
              eraseHalfBufHolder.release()
              eraseSplitHalfHolder.release()
            }
          }
          val eraseComposite = remember(
            isErasing,
            isEraseDragging,
            eraseDragTick,
            eraseSplit,
            eraseSplitHalf,
            selected,
            liveEraseNormWidth,
            doc,
            vm.assetsDir,
            eraseFinalizedLayer,
            eraseFinalizedComposite
          ) {
            val layer = selected
            if (!isErasing || layer == null || layer.kind != LayerKind.IMAGE) {
              null
            } else if (isEraseDragging) {
              val split = eraseSplitHalf ?: eraseSplit
              if (split == null) {
                null
              } else {
                val extra = if (liveErasePendingPts.isNotEmpty()) {
                  studio.noorcut.app.core.model.EraseStroke(
                    points = liveErasePendingPts.toList(),
                    width = liveEraseNormWidth
                  )
                } else null
                val holder = if (eraseSplitHalf != null) eraseHalfBufHolder else eraseBufHolder
                val nextIdx = (holder.index + 1) % holder.bufs.size
                holder.index = nextIdx
                val out = DocRenderer.renderEraseComposite(
                  doc = doc,
                  layer = layer,
                  extraStroke = extra,
                  below = split.first,
                  above = split.second,
                  assetsDir = vm.assetsDir,
                  recycleInto = holder.bufs[nextIdx]
                )
                holder.bufs[nextIdx] = out
                out
              }
            } else {
              val finalized = eraseFinalizedComposite
              val finalizedLayer = eraseFinalizedLayer
              if (finalized != null && !finalized.isRecycled && finalizedLayer != null &&
                finalizedLayer.id == layer.id &&
                finalizedLayer.image?.eraseStrokes == layer.image?.eraseStrokes &&
                finalizedLayer.transform == layer.transform &&
                finalizedLayer.opacity == layer.opacity &&
                finalizedLayer.visible == layer.visible
              ) {
                finalized
              } else {
                val split = eraseSplit
                if (split == null) {
                  null
                } else {
                  val nextIdx = (eraseBufHolder.index + 1) % eraseBufHolder.bufs.size
                  eraseBufHolder.index = nextIdx
                  val out = DocRenderer.renderEraseComposite(
                    doc = doc,
                    layer = layer,
                    extraStroke = null,
                    below = split.first,
                    above = split.second,
                    assetsDir = vm.assetsDir,
                    recycleInto = eraseBufHolder.bufs[nextIdx]
                  )
                  eraseBufHolder.bufs[nextIdx] = out
                  out
                }
              }
            }
          }
          val displayPreview = if (isErasing && eraseComposite != null) eraseComposite else preview
          displayPreview?.let {
            Image(bitmap = it.asImageBitmap(), contentDescription = null,
              modifier = Modifier.fillMaxSize().onGloballyPositioned { imgRect = it.boundsInRoot() },
              // FillBounds, not Fit: the preview bitmap is rendered at exactly the doc's aspect, so
              // stretching it onto the node makes the node rect the page rect. Fit sized it by the
              // bitmap's intrinsic dp size instead, drew the page at ~82% of the node and left every
              // touch conversion off by the margin.
              contentScale = ContentScale.FillBounds)
          }
          // while the crop frame is up it owns the design area, so the canvas gesture layer steps out
          if (activeTool != "crop") {
          Box(
            Modifier
              .matchParentSize()
              .onGloballyPositioned { touchRect = it.boundsInRoot() }
              .pointerInput(doc.id, isDrawing, drawColor, drawWidth, isErasing, eraseWidth) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                  val down = awaitFirstDown(requireUnconsumed = false)
                  tapAtNanos = System.nanoTime()
                  // one conversion for every touch: the canvas origin is wherever the preview is
                  // actually drawn, not where the touch box happens to sit
                  val ox = if (imgRect.width > 0f) imgRect.left - touchRect.left else 0f
                  val oy = if (imgRect.width > 0f) imgRect.top - touchRect.top else 0f
                  val k = if (imgRect.width > 0f) imgRect.width / doc.width.toFloat() else size.width.toFloat() / doc.width.toFloat()
                  android.util.Log.i("NoorCraft", "rects img=$imgRect touch=$touchRect ox=$ox oy=$oy k=$k")
                  if (isDrawing) {
                    val pts = mutableListOf(down.position)
                    liveStroke = pts.toList()
                    down.consume()
                    while (true) {
                      val ev = awaitPointerEvent()
                      val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                      if (!ch.pressed) break
                      val last = pts.last()
                      if ((ch.position - last).getDistance() >= 2.5f) {
                        pts.add(ch.position)
                        liveStroke = pts.toList()
                      }
                      ch.consume()
                    }
                    val docPts = pts.map {
                      studio.noorcut.app.core.model.DrawPoint(
                        x = ((it.x - ox) / k).coerceIn(0f, doc.width.toFloat()),
                        y = ((it.y - oy) / k).coerceIn(0f, doc.height.toFloat())
                      )
                    }
                    liveStroke = emptyList()
                    vm.addDrawingStroke(docPts, drawColor, drawWidth)
                    return@awaitEachGesture
                  }
                  if (isErasing) {
                    val d0 = vm.state.value.doc
                    val selId = vm.state.value.selectedId
                    val target = d0.layers.firstOrNull { it.id == selId && it.kind == LayerKind.IMAGE }
                    if (target == null || target.locked) {
                      return@awaitEachGesture
                    }
                    val b = DocRenderer.boundsOf(d0, target)
                    val bw = b.width().coerceAtLeast(1f)
                    val bh = b.height().coerceAtLeast(1f)
                    val cx = b.centerX() + target.transform.x
                    val cy = b.centerY() + target.transform.y
                    val rad = -Math.toRadians(target.transform.rotation.toDouble())
                    val cosA = kotlin.math.cos(rad).toFloat()
                    val sinA = kotlin.math.sin(rad).toFloat()
                    val fx = if (target.transform.flipX) -1f else 1f
                    val fy = if (target.transform.flipY) -1f else 1f
                    val sc = target.transform.scale.coerceAtLeast(0.01f)
                    fun toLayerUv(pos: Offset): studio.noorcut.app.core.model.DrawPoint {
                      val docX = (pos.x - ox) / k
                      val docY = (pos.y - oy) / k
                      val dx = docX - cx
                      val dy = docY - cy
                      val rx = dx * cosA - dy * sinA
                      val ry = dx * sinA + dy * cosA
                      val localX = rx / (sc * fx)
                      val localY = ry / (sc * fy)
                      return studio.noorcut.app.core.model.DrawPoint(
                        x = localX / bw + 0.5f,
                        y = localY / bh + 0.5f
                      )
                    }
                    val normWidth = eraseWidth / (sc * bw)
                    val strokeWidth = normWidth.coerceIn(0.002f, 2f)
                    val screenPts = mutableListOf(down.position)
                    val initialPt = toLayerUv(down.position)
                    val uvPts = mutableListOf(initialPt)
                    liveEraseNormWidth = strokeWidth
                    liveErasePendingPts.clear()
                    liveErasePendingPts.add(initialPt)
                    liveErasePendingDirty = false
                    isEraseDragging = true
                    liveEraseCursor = down.position
                    down.consume()
                    var lifted = false
                    try {
                      while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        val last = screenPts.last()
                        if ((ch.position - last).getDistance() >= 2.5f) {
                          screenPts.add(ch.position)
                          val pt = toLayerUv(ch.position)
                          uvPts.add(pt)
                          liveErasePendingPts.add(pt)
                          liveErasePendingDirty = true
                        }
                        liveEraseCursor = ch.position
                        ch.consume()
                      }
                      lifted = true
                      val finalPts = uvPts.toList()
                      liveErasePendingDirty = false
                      liveErasePendingPts.clear()
                      liveEraseCursor = null
                      val curDoc = vm.state.value.doc
                      val curLayer = curDoc.layers.firstOrNull { it.id == target.id && it.kind == LayerKind.IMAGE }
                      val curImg = curLayer?.image
                      val fullSplit = latestEraseSplit
                      if (curLayer != null && curImg != null && fullSplit != null && finalPts.isNotEmpty()) {
                        val stroke = studio.noorcut.app.core.model.EraseStroke(points = finalPts, width = strokeWidth)
                        val nextIdx = (eraseBufHolder.index + 1) % eraseBufHolder.bufs.size
                        eraseBufHolder.index = nextIdx
                        val fullOut = DocRenderer.renderEraseComposite(
                          doc = curDoc,
                          layer = curLayer,
                          extraStroke = stroke,
                          below = fullSplit.first,
                          above = fullSplit.second,
                          assetsDir = vm.assetsDir,
                          recycleInto = eraseBufHolder.bufs[nextIdx]
                        )
                        eraseBufHolder.bufs[nextIdx] = fullOut
                        eraseFinalizedLayer = curLayer.copy(image = curImg.copy(eraseStrokes = curImg.eraseStrokes + stroke))
                        eraseFinalizedComposite = fullOut
                      }
                      isEraseDragging = false
                      vm.addEraseStroke(target.id, finalPts, normWidth)
                    } finally {
                      if (!lifted) clearLiveErase()
                    }
                    return@awaitEachGesture
                  }
                  val d0 = vm.state.value.doc
                  val selId = vm.state.value.selectedId
                  val sel0 = d0.layers.firstOrNull { it.id == selId && !it.locked && it.kind != LayerKind.BACKGROUND && it.kind != LayerKind.DRAWING }

                  var mode = "pan"
                  var target: LayerModel? = null
                  var startScale = 1f
                  var startDist = 1f

                  if (sel0 != null) {
                    val b = DocRenderer.boundsOf(d0, sel0)
                    val cx = (b.centerX() + sel0.transform.x) * k + ox
                    val cy = (b.centerY() + sel0.transform.y) * k + oy
                    val hw = b.width() * sel0.transform.scale / 2f * k
                    val hh = b.height() * sel0.transform.scale / 2f * k
                    val hitR = 30.dp.toPx()
                    val tinyHit = hw * 2f < 64.dp.toPx() && hh * 2f < 64.dp.toPx()
                    val outHit = if (tinyHit) 24.dp.toPx() else 0f
                    val rad = Math.toRadians(sel0.transform.rotation.toDouble())
                    val cosA = kotlin.math.cos(rad).toFloat()
                    val sinA = kotlin.math.sin(rad).toFloat()
                    fun rotCorner(dx: Float, dy: Float): Offset =
                      Offset(cx + dx * cosA - dy * sinA, cy + dx * sinA + dy * cosA)
                    val tl = rotCorner(-hw, -hh)
                    val tr = rotCorner(hw, -hh)
                    val bl = if (tinyHit) rotCorner(-hw - outHit, hh + outHit) else rotCorner(-hw, hh)
                    val br = if (tinyHit) rotCorner(hw + outHit, hh + outHit) else rotCorner(hw, hh)
                    if ((down.position - br).getDistance() < hitR) {
                      mode = "rotate"
                      target = sel0
                      rotCenter = Offset(cx, cy)
                      rotStart = Math.toDegrees(kotlin.math.atan2((down.position.y - cy).toDouble(), (down.position.x - cx).toDouble())).toFloat()
                      rotBase = sel0.transform.rotation
                    } else if ((down.position - bl).getDistance() < hitR || (!tinyHit && ((down.position - tl).getDistance() < hitR || (down.position - tr).getDistance() < hitR))) {
                      mode = "resize"
                      target = sel0
                      startScale = sel0.transform.scale
                      startDist = (down.position - Offset(cx, cy)).getDistance().coerceAtLeast(1f)
                    }
                  }
                  if (mode == "pan") {
                    val hit = DocRenderer.hitTest(d0, (down.position.x - ox) / k, (down.position.y - oy) / k)
                    // a tap on an object must never be swallowed: pan is the default mode, so a
                    // plain tap selects whatever is under the finger before any move is considered
                    android.util.Log.i("NoorCraft", "tap mode=$mode hit=${hit?.id} sel=$selId drawing=$isDrawing pos=${down.position} size=$size k=$k doc=${d0.width}x${d0.height}")
                    if (hit != null) {
                      target = hit
                      if (hit.id != selId) vm.select(hit.id)
                    }
                  }

                  val tgt = target
                  // the drag ghost used to be rendered here, on every touch-down, which put a
                  // bitmap render on the path of a plain tap. it is built on the first move now.
                  if (tgt != null) dragId = tgt.id

                  var total = Offset.Zero
                  var zoom = 1f
                  var rot = 0f
                  var factor = 1f
                  var moved = false
                  var finalPos = Offset(tgt?.transform?.x ?: 0f, tgt?.transform?.y ?: 0f)

                  while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    if (tgt == null) continue
                    if (mode == "rotate") {
                      val a = Math.toDegrees(kotlin.math.atan2((ch.position.y - rotCenter.y).toDouble(), (ch.position.x - rotCenter.x).toDouble())).toFloat()
                      rot = rotBase + (a - rotStart)
                      dragRot = rot
                      moved = true
                      ch.consume()
                    } else if (mode == "resize") {
                      val b = DocRenderer.boundsOf(d0, tgt)
                      val cx = (b.centerX() + tgt.transform.x) * k
                      val cy = (b.centerY() + tgt.transform.y) * k
                      val dist = (ch.position - Offset(cx, cy)).getDistance().coerceAtLeast(1f)
                      factor = (dist / startDist).coerceIn(0.15f, 8f)
                      dragZoom = factor
                      moved = true
                      ch.consume()
                    } else {
                      total += ch.positionChange()
                      if (ev.changes.size > 1) {
                        zoom *= ev.calculateZoom()
                        rot += ev.calculateRotation()
                      }
                      if (total.getDistance() > slop) {
                        if (!moved && dragBitmap == null && tgt != null) {
                          val pv = DocRenderer.renderLayerPreview(d0, tgt, 360, vm.assetsDir)
                          dragBitmap = pv?.bitmap
                          dragInk = pv?.ink
                        }
                        moved = true
                        val px = tgt.transform.x + total.x / k
                        val py = tgt.transform.y + total.y / k
                        val snap = snapTransform(d0, tgt, px, py, 14f / k)
                        finalPos = Offset(snap.x, snap.y)
                        guidesV = snap.vGuides
                        guidesH = snap.hGuides
                        dragPan = Offset((snap.x - tgt.transform.x) * k, (snap.y - tgt.transform.y) * k)
                        dragZoom = zoom
                        dragRot = rot
                        ch.consume()
                      }
                    }
                  }

                  if (tgt != null) {
                    if (mode == "rotate") {
                      if (moved) vm.setRotation(rot)
                    } else if (mode == "resize") {
                      if (moved) vm.setScale(startScale * factor)
                    } else if (moved) {
                      vm.dragTo(finalPos.x, finalPos.y, zoom, rot)
                    }
                  } else if (total.getDistance() < slop) {
                    vm.select(null)
                  }
                  dragId = null
                  val oldDrag = dragBitmap
                  dragBitmap = null
                  dragInk = null
                  oldDrag?.recycle()
                  dragPan = Offset.Zero
                  dragZoom = 1f
                  dragRot = 0f
                  guidesV = emptyList()
                  guidesH = emptyList()
                }
              }
          )
        }
          }

          // warn, never block: an object hanging off the canvas is a mistake worth flagging
          val offCanvas = remember(doc) {
            var n = 0
            for (l in doc.layers) {
              if (!l.visible || l.kind == LayerKind.BACKGROUND) continue
              if (l.id in doc.cropMuted) continue
              val b = DocRenderer.boundsOf(doc, l)
              val hw = b.width() * l.transform.scale / 2f
              val hh = b.height() * l.transform.scale / 2f
              val cx = b.centerX() + l.transform.x
              val cy = b.centerY() + l.transform.y
              // bounds are in canvas space (0..width), not centred on zero
              if (cx - hw < -1f || cx + hw > doc.width + 1f ||
                  cy - hh < -1f || cy + hh > doc.height + 1f) n++
            }
            n
          }
          // on a small object the pill would sit on the artwork, so it docks just above the canvas edge
          val selBoxForPill = selected?.let { s -> vm.selectionBounds() ?: DocRenderer.boundsOf(doc, s) }
          val dpPerCanvasUnit = cardWidth.value / doc.width.toFloat()
          val selTopDp = selBoxForPill?.let { (it.top + (selected?.transform?.y ?: 0f)) * dpPerCanvasUnit } ?: 0f
          val selMinSideDp = selBoxForPill?.let {
            minOf(it.width(), it.height()) * dpPerCanvasUnit * (selected?.transform?.scale ?: 1f)
          } ?: 0f
          val dockPill = selected != null && selMinSideDp < 64f && selTopDp < 60f

          if (selected != null && !isErasing) {
            // the pill appears only with a selection: X closes it, the rest are the transform verbs
            Surface(
              color = Color(0xFF2A2A2A),
              shape = RoundedCornerShape(50),
              // a docked pill used to be offset above the canvas card, which put it outside its
              // parent: it drew over the top bar and every tap went to the bar instead of the pill.
              // it now docks to the bottom edge of the canvas, always inside the card and reachable.
              modifier = Modifier
                .align(if (dockPill) Alignment.BottomCenter else Alignment.TopCenter)
                .padding(if (dockPill) 10.dp else 6.dp)
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                  Modifier
                    .clip(RoundedCornerShape(topStart = 50.dp, bottomStart = 50.dp))
                    .background(Teal)
                    .clickable { vm.select(null) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Icon(Icons.Filled.Close, contentDescription = t.cancel, tint = Color.White, modifier = Modifier.size(16.dp))
                }
                // every icon in this bar does something; a bar of dead buttons is worse than no bar
                listOf(
                  Triple(Icons.Filled.ContentCopy, "نسخة") { vm.duplicateSelected() },
                  Triple(Icons.Filled.Delete, "حذف") { vm.deleteSelected() },
                  Triple(if (selected.locked) Icons.Filled.Lock else Icons.Filled.LockOpen, "قفل") { vm.toggleLock(selected.id) },
                  Triple(Icons.Filled.Layers, "طبقات") { activeTool = "layers" }
                ).forEach { (icon, label, action) ->
                  Box(
                    Modifier.clip(RoundedCornerShape(50)).clickable { action() }.padding(horizontal = 14.dp, vertical = 8.dp)
                  ) {
                    Icon(icon, contentDescription = label, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(16.dp))
                  }
                }
              }
            }
          }

          if (offCanvas > 0) {
            Surface(
              color = Color(0xFFF59E0B),
              shape = RoundedCornerShape(50),
              modifier = Modifier.align(Alignment.TopCenter).padding(top = 48.dp)
            ) {
              Text(
                "$offCanvas عنصر خارج مساحة التصميم",
                fontSize = 11.sp,
                color = Color(0xFF1F2933),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
              )
            }
          }

          if (selected != null && vm.textOverflows(selected)) {
            Surface(
              color = Color(0xFFF59E0B),
              shape = RoundedCornerShape(50),
              modifier = Modifier.align(Alignment.TopCenter).padding(top = 76.dp)
            ) {
              Text(
                "النص أوسع من الصندوق",
                fontSize = 11.sp,
                color = Color(0xFF1F2933),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
              )
            }
          }

          if (selected != null && selected.kind != LayerKind.BACKGROUND && !isErasing) {
            val frameFontsVersion = DocRenderer.fontsVersion
            // logged on every selection change so a "the frame is wrong" report can be answered
            // from the device log without another round trip
            LaunchedEffect(selected.id, doc.layers.size, frameFontsVersion) {
              val ib = DocRenderer.inkBoundsOf(doc, selected)
              val fb = vm.selectionBounds()
              android.util.Log.i("NoorCraft", "sel ${selected.id} kind=${selected.kind} ink=$ib frame=$fb doc=${doc.width}x${doc.height}")
            }
            Canvas(Modifier.matchParentSize().onGloballyPositioned { overlayRect = it.boundsInRoot() }) {
              // Ensure the canvas redraws once fonts finish loading and real ink bounds update.
              @Suppress("UNUSED_EXPRESSION") frameFontsVersion
              // the frame is drawn in the same space as the poster: the poster's rect, moved into
              // this canvas's own origin. Using the touch box put the handles beside the word.
              val k = if (imgRect.width > 0f) imgRect.width / doc.width.toFloat() else size.width / doc.width.toFloat()
              val oxo = if (imgRect.width > 0f && overlayRect.width > 0f) imgRect.left - overlayRect.left else 0f
              val oyo = if (imgRect.width > 0f && overlayRect.width > 0f) imgRect.top - overlayRect.top else 0f
              val b = vm.selectionBounds() ?: DocRenderer.boundsOf(doc, selected)
              if (tapAtNanos > 0L) {
                android.util.Log.i("NoorCraft", "frame after tap ${(System.nanoTime() - tapAtNanos) / 1000000}ms")
                tapAtNanos = 0L
              }
              val sc = dragZoom
              val singleText = selected.kind == LayerKind.TEXT && vm.memberIds().size == 1
              val baseBox = if (singleText) DocRenderer.boundsOf(doc, selected) else null
              val inkBox = if (singleText) DocRenderer.inkBoundsOf(doc, selected) else null
              val pivotX: Float
              val pivotY: Float
              val cx: Float
              val cy: Float
              val hw: Float
              val hh: Float
              if (singleText && baseBox != null && inkBox != null) {
                val fxSign = if (selected.transform.flipX) -1f else 1f
                val fySign = if (selected.transform.flipY) -1f else 1f
                val layerScale = selected.transform.scale * sc
                pivotX = (baseBox.centerX() + selected.transform.x) * k + oxo + dragPan.x
                pivotY = (baseBox.centerY() + selected.transform.y) * k + oyo + dragPan.y
                cx = pivotX + (inkBox.centerX() - baseBox.centerX()) * layerScale * fxSign * k
                cy = pivotY + (inkBox.centerY() - baseBox.centerY()) * layerScale * fySign * k
                hw = inkBox.width() * layerScale / 2f * k
                hh = inkBox.height() * layerScale / 2f * k
              } else {
                cx = b.centerX() * k + oxo + dragPan.x
                cy = b.centerY() * k + oyo + dragPan.y
                pivotX = cx
                pivotY = cy
                hw = b.width() * sc / 2f * k
                hh = b.height() * sc / 2f * k
              }
              // Four dark corner squares parked outside the real ink bounds, joined by thin
              // connecting lines — no filled/shaded rectangle and no edge-midpoint bars.
              val objMin = minOf(hw, hh) * 2f
              val handleDp = when {
                objMin < 44.dp.toPx() -> 14f
                objMin < 80.dp.toPx() -> 19f
                else -> 25f
              }
              val hs = handleDp.dp.toPx() / 2f
              val out = hs + 2.dp.toPx()
              val handleFill = Color(0xFF2A2A2A)
              val corner = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())
              fun glyphAt(x: Float, y: Float, kind: String) {
                val c = Offset(x, y)
                val r = hs * 0.54f
                when (kind) {
                  "x" -> {
                    drawLine(accent, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r), strokeWidth = 2.4f, cap = StrokeCap.Round)
                    drawLine(accent, Offset(c.x + r, c.y - r), Offset(c.x - r, c.y + r), strokeWidth = 2.4f, cap = StrokeCap.Round)
                  }
                  "scale" -> {
                    drawLine(accent, Offset(c.x - r, c.y + r), Offset(c.x + r, c.y - r), strokeWidth = 2.4f, cap = StrokeCap.Round)
                    drawLine(accent, Offset(c.x + r, c.y - r), Offset(c.x + r - r * 0.62f, c.y - r), strokeWidth = 2.4f, cap = StrokeCap.Round)
                    drawLine(accent, Offset(c.x + r, c.y - r), Offset(c.x + r, c.y - r + r * 0.62f), strokeWidth = 2.4f, cap = StrokeCap.Round)
                    drawLine(accent, Offset(c.x - r, c.y + r), Offset(c.x - r + r * 0.62f, c.y + r), strokeWidth = 2.4f, cap = StrokeCap.Round)
                    drawLine(accent, Offset(c.x - r, c.y + r), Offset(c.x - r, c.y + r - r * 0.62f), strokeWidth = 2.4f, cap = StrokeCap.Round)
                  }
                  else -> {
                    // a circular arrow: arc open at the top, head on the end that points
                    // clockwise, so it reads as "turn this" and not as a letter C
                    drawArc(accent, startAngle = -50f, sweepAngle = 250f, useCenter = false,
                      topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2f, r * 2f),
                      style = Stroke(width = 2.4f, cap = StrokeCap.Round))
                    val end = Math.toRadians(200.0)
                    val ex = c.x + (kotlin.math.cos(end) * r).toFloat()
                    val ey = c.y + (kotlin.math.sin(end) * r).toFloat()
                    val tx = (-kotlin.math.sin(end)).toFloat()
                    val ty = (kotlin.math.cos(end)).toFloat()
                    val pl = r * 0.6f
                    val bx = ex - tx * pl
                    val by = ey - ty * pl
                    val px = -ty * pl * 0.55f
                    val py = tx * pl * 0.55f
                    drawLine(accent, Offset(ex, ey), Offset(bx + px, by + py), strokeWidth = 3f, cap = StrokeCap.Round)
                    drawLine(accent, Offset(ex, ey), Offset(bx - px, by - py), strokeWidth = 3f, cap = StrokeCap.Round)
                  }
                }
              }
              val ring = Color(0xFFFFFFFF).copy(alpha = 0.85f)
              val ringW = 1.2.dp.toPx()
              fun squareAt(x: Float, y: Float, kind: String) {
                drawRoundRect(handleFill, topLeft = Offset(x - hs, y - hs), size = Size(hs * 2f, hs * 2f), cornerRadius = corner)
                drawRoundRect(ring, topLeft = Offset(x - hs, y - hs), size = Size(hs * 2f, hs * 2f), cornerRadius = corner, style = Stroke(width = ringW))
                glyphAt(x, y, kind)
              }
              val selRot = selected.transform.rotation + (if (dragId == selected.id) dragRot else 0f)
              val fx = hw + out
              val fy = hh + out
              withTransform({ rotate(selRot, Offset(pivotX, pivotY)) }) {
                drawRect(
                  color = accent,
                  topLeft = Offset(cx - fx, cy - fy),
                  size = Size(fx * 2f, fy * 2f),
                  style = Stroke(width = 1.dp.toPx())
                )
                squareAt(cx - fx, cy - fy, "scale")
                squareAt(cx + fx, cy - fy, "scale")
                squareAt(cx - fx, cy + fy, "scale")
                squareAt(cx + fx, cy + fy, "rotate")
              }
              // the object is exactly centred: say so with a full-length guide, not just a drag hint
              if (kotlin.math.abs(cx - size.width / 2f) < 1.5f) {
                drawLine(GuideColor, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), strokeWidth = 1.8f)
              }
              if (kotlin.math.abs(cy - size.height / 2f) < 1.5f) {
                drawLine(GuideColor, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), strokeWidth = 1.8f)
              }
              guidesV.forEach { gx ->
                val px = gx * k
                drawLine(GuideColor, Offset(px, 0f), Offset(px, size.height), strokeWidth = 1.6f)
              }
              guidesH.forEach { gy ->
                val py = gy * k
                drawLine(GuideColor, Offset(0f, py), Offset(size.width, py), strokeWidth = 1.6f)
              }
            }
          }

          if (isDrawing && liveStroke.isNotEmpty()) {
            Canvas(Modifier.matchParentSize()) {
              val k = size.width / doc.width.toFloat()
              val strokePx = (drawWidth * k).coerceAtLeast(1.5f)
              val path = androidx.compose.ui.graphics.Path()
              if (liveStroke.size == 1) {
                drawCircle(Color(drawColor), radius = strokePx / 2f, center = liveStroke[0])
              } else {
                path.moveTo(liveStroke[0].x, liveStroke[0].y)
                for (i in 1 until liveStroke.size) {
                  val p0 = liveStroke[i - 1]
                  val p1 = liveStroke[i]
                  path.quadraticTo(p0.x, p0.y, (p0.x + p1.x) / 2f, (p0.y + p1.y) / 2f)
                }
                path.lineTo(liveStroke.last().x, liveStroke.last().y)
                drawPath(path, Color(drawColor), style = Stroke(width = strokePx, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
              }
            }
          }

          if (isErasing && liveEraseCursor != null) {
            val cursor = liveEraseCursor ?: Offset.Zero
            Canvas(Modifier.matchParentSize()) {
              val k = if (imgRect.width > 0f) imgRect.width / doc.width.toFloat() else size.width / doc.width.toFloat()
              val r = (eraseWidth * k / 2f).coerceAtLeast(4f)
              drawCircle(Color.White, radius = r, center = cursor, style = Stroke(width = 2.5.dp.toPx()))
              drawCircle(Teal, radius = r, center = cursor, style = Stroke(width = 1.2.dp.toPx()))
            }
          }

          val dl = doc.layers.firstOrNull { it.id == dragId }
          val db = dragBitmap
          if (db != null && dl != null) {
            Canvas(Modifier.matchParentSize()) {
              val k = if (imgRect.width > 0f) imgRect.width / doc.width.toFloat() else size.width / doc.width.toFloat()
              val oxo = if (imgRect.width > 0f && overlayRect.width > 0f) imgRect.left - overlayRect.left else 0f
              val oyo = if (imgRect.width > 0f && overlayRect.width > 0f) imgRect.top - overlayRect.top else 0f
              val b = DocRenderer.boundsOf(doc, dl)
              // the preview bitmap is cropped to the ink, so it must be placed by the ink's centre,
              // not the box's - otherwise the layer visibly jumps when the drag is released
              val ink = dragInk ?: android.graphics.RectF(b.left, b.top, b.right, b.bottom)
              val sc = dl.transform.scale * dragZoom
              val cx = (ink.centerX() + dl.transform.x) * k + oxo + dragPan.x
              val cy = (ink.centerY() + dl.transform.y) * k + oyo + dragPan.y
              val w = (ink.width() * sc * k).toInt().coerceAtLeast(1)
              val h = (ink.height() * sc * k).toInt().coerceAtLeast(1)
              withTransform({ rotate(dl.transform.rotation + dragRot, Offset(cx, cy)) }) {
                drawImage(
                  image = db.asImageBitmap(),
                  dstOffset = androidx.compose.ui.unit.IntOffset((cx - w / 2f).toInt(), (cy - h / 2f).toInt()),
                  dstSize = androidx.compose.ui.unit.IntSize(w, h)
                )
              }
            }
          }

          if (activeTool == "crop") {
            // Four real handles with their own hit areas, positioned from the same numbers the
            // card itself is laid out with. One canvas with proximity maths failed three times.
            val dpPerUnit = cardWidth.value / doc.width.toFloat()
            val r = cropRect ?: android.graphics.RectF(0f, 0f, doc.width.toFloat(), doc.height.toFloat())
            Canvas(Modifier.matchParentSize().zIndex(2f)) {
              val kk = size.width / doc.width.toFloat()
              val l = r.left * kk
              val t = r.top * kk
              val rt = r.right * kk
              val bt = r.bottom * kk
              val dim = Color.Black.copy(alpha = 0.45f)
              drawRect(dim, topLeft = Offset(0f, 0f), size = Size(size.width, t))
              drawRect(dim, topLeft = Offset(0f, bt), size = Size(size.width, size.height - bt))
              drawRect(dim, topLeft = Offset(0f, t), size = Size(l, bt - t))
              drawRect(dim, topLeft = Offset(rt, t), size = Size(size.width - rt, bt - t))
              drawRect(Color.White, topLeft = Offset(l, t), size = Size(rt - l, bt - t), style = Stroke(width = 2.dp.toPx()))
            }
            val density = androidx.compose.ui.platform.LocalDensity.current
            fun dragEdge(which: String, dx: Float, dy: Float) {
              val rr = cropRect ?: android.graphics.RectF(0f, 0f, doc.width.toFloat(), doc.height.toFloat())
              val kx = dx / (dpPerUnit * density.density)
              val ky = dy / (dpPerUnit * density.density)
              val minSide = 64f
              when (which) {
                "l" -> rr.left = (rr.left + kx).coerceIn(0f, rr.right - minSide)
                "r" -> rr.right = (rr.right + kx).coerceIn(rr.left + minSide, doc.width.toFloat())
                "t" -> rr.top = (rr.top + ky).coerceIn(0f, rr.bottom - minSide)
                "b" -> rr.bottom = (rr.bottom + ky).coerceIn(rr.top + minSide, doc.height.toFloat())
              }
              cropRect = android.graphics.RectF(rr)
            }
            val cxU = (r.left + r.right) / 2f
            val cyU = (r.top + r.bottom) / 2f
            listOf(
              Triple("l", r.left, cyU),
              Triple("r", r.right, cyU),
              Triple("t", cxU, r.top),
              Triple("b", cxU, r.bottom)
            ).forEach { (which, xU, yU) ->
              val vertical = which == "l" || which == "r"
              Box(
                Modifier
                  .offset(x = (xU * dpPerUnit).dp - 22.dp, y = (yU * dpPerUnit).dp - 22.dp)
                  .size(44.dp)
                  .zIndex(4f)
                  .pointerInput(which, doc.id) {
                    detectDragGestures(
                      onDrag = { change, amount ->
                        change.consume()
                        dragEdge(which, amount.x, amount.y)
                      }
                    )
                  },
                contentAlignment = Alignment.Center
              ) {
                Box(
                  Modifier
                    .size(if (vertical) 6.dp else 22.dp, if (vertical) 22.dp else 6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Teal)
                )
              }
            }
          }
      }
      // The sheet is kept in the composition even when it is closed. Removing this whole
      // subtree in the same frame the selection clears is what crashed the app on delete:
      // a LayoutNode was torn down twice (NullPointerException in LayoutNode.onChildRemoved).
      // Collapsing it to zero height costs nothing and never removes the node.
      run {
        EditorSheet(
          modifier = Modifier.align(Alignment.BottomCenter),
          visible = sheetOpen && !sheetHeld,
          t = t,
          tool = activeTool,
          layer = selected,
          layers = doc.layers,
          selectedId = state.selectedId,
          doc = doc,
          recents = recents,
          vm = vm,
          onColor = { pickColor(it) },
          onClose = {
            if (activeTool == "erase") {
              activeTool = ""
              openSlot = ""
              clearLiveErase()
              eraseFinalizedLayer = null
              eraseFinalizedComposite = null
            } else if (activeTool.isNotEmpty()) activeTool = ""
            else vm.select(null)
          },
          onPickImage = { pickImage.launch("image/*") },
          onPickBackground = { pickBackground.launch("image/*") },
          onPickShapeImage = { pickShapeImage.launch("image/*") },
          onImport = { importAny.launch("*/*") },
          fontTick = fontTick,
          onLayerPicked = { id -> activeTool = ""; vm.select(id) },
          drawColor = drawColor,
          drawWidth = drawWidth,
          onDrawColor = { drawColor = it; pickColor(it) },
          onDrawWidth = { drawWidth = it },
          eraseWidth = eraseWidth,
          onEraseWidth = { eraseWidth = it },
          onExitErase = {
            activeTool = ""
            openSlot = ""
            clearLiveErase()
            eraseFinalizedLayer = null
            eraseFinalizedComposite = null
          },
          onRestoreErase = { selected?.let { vm.clearEraseMask(it.id) } },
          layersMaxHeight = clampedLayersHeightDp.dp,
          onLayersResizeStart = {
            if (layersRenderedHeightDp > 0f && layersSheetHeightDp > layersRenderedHeightDp) {
              layersSheetHeightDp = layersRenderedHeightDp.coerceIn(LayersSheetMinHeight.value, maxLayersHeight)
            }
          },
          onLayersResizeDelta = { deltaDp ->
            val base = layersSheetHeightDp.coerceIn(LayersSheetMinHeight.value, maxLayersHeight)
            layersSheetHeightDp = (base - deltaDp).coerceIn(LayersSheetMinHeight.value, maxLayersHeight)
          },
          onLayersRenderedHeight = { hDp ->
            layersRenderedHeightDp = hDp
          },
          onApplyCrop = {
            val r = cropRect
            // an untouched frame is not a crop: applying it would only add an undo step
            val changed = r != null && (r.left > 2f || r.top > 2f ||
              r.width() < doc.width - 2f || r.height() < doc.height - 2f)
            if (r != null && changed) vm.applyCrop(r.left, r.top, r.width(), r.height())
            cropRect = null
            activeTool = ""
          }
        )
      }
    }

    // The rail leads with adding, then shows the selected object's tools and only those.
    // Export keeps the last slot in every state.
    // when the rail switches to the selected object's tools, the old slot's strip must go
    androidx.compose.runtime.LaunchedEffect(selected?.id) { openSlot = "" }
    val slots = mutableListOf(RailSlot("add", "إضافة", Icons.Filled.Add))
    if (selected == null) {
      slots += RailSlot("crop", "قص", Icons.Filled.Crop)
      slots += RailSlot("look", "مظهر", Icons.Filled.Palette)
      slots += RailSlot("ai", "AI", Icons.Filled.AutoAwesome, enabled = false)
      slots += RailSlot("layers", "طبقات", Icons.Filled.Layers)
    } else {
      when (selected.kind) {
        LayerKind.TEXT -> listOf(
          "لون" to Icons.Filled.Palette,
          "خطوط" to Icons.Filled.TextFields,
          "حدود" to Icons.Filled.Create,
          "ظل" to Icons.Filled.Star,
          "تمييز" to Icons.Filled.Highlight
        ).forEach { (label, icon) -> slots += RailSlot("obj:$label", label, icon) }
        LayerKind.IMAGE -> listOf(
          "قص" to Icons.Filled.Create,
          "مسح" to Icons.Filled.Create,
          "حدود" to Icons.Filled.Create,
          "ظل" to Icons.Filled.Star,
          "تأثيرات" to Icons.Filled.AutoAwesome
        ).forEach { (label, icon) -> slots += RailSlot("obj:$label", label, icon) }
        else -> listOf(
          "لون" to Icons.Filled.Palette,
          "تعبئة" to Icons.Filled.Create,
          "حدود" to Icons.Filled.Create,
          "ظل" to Icons.Filled.Star,
          "عمق" to Icons.Filled.Layers
        ).forEach { (label, icon) -> slots += RailSlot("obj:$label", label, icon) }
      }
    }
    slots += RailSlot("export", "تصدير", Icons.Filled.IosShare)
    val chips: List<SubChip> = when (openSlot) {
      "add" -> listOf(
        SubChip("نص", true, Icons.Filled.TextFields) { vm.addText(); openSlot = "" },
        SubChip("خط", true, Icons.Filled.FontDownload) { activeTool = "fonts"; openSlot = "" },
        SubChip("ملصق", true, Icons.Filled.EmojiEmotions) { activeTool = "stickers"; openSlot = "" },
        SubChip("خلفية", true, Icons.Filled.Palette) { activeTool = "background"; openSlot = "" },
        SubChip(t.flipH, selected != null, Icons.Filled.Flip) { vm.flipHorizontal(); openSlot = "" },
        SubChip(t.flipV, selected != null, Icons.Filled.SwapVert) { vm.flipVertical(); openSlot = "" },
        SubChip("طبقات", true, Icons.Filled.Layers) { activeTool = "layers"; openSlot = "" },
        SubChip("تصدير", true, Icons.Filled.IosShare) { showExport = true; openSlot = "" },
        // entries he did not name, kept because they exist and work
        SubChip("صورة", true, Icons.Filled.Image) { pickImage.launch("image/*"); openSlot = "" },
        SubChip("عنصر", true, Icons.Filled.Widgets) { activeTool = "elements"; openSlot = "" },
        SubChip(t.drawFree, true, Icons.Filled.Brush) { vm.select(null); activeTool = "draw"; openSlot = "" }
      )
      "look" -> listOf(
        SubChip("خلفية", true) { activeTool = "background"; openSlot = "" },
        SubChip("لون", selected != null) { activeTool = "" },
        SubChip("ظل", selected != null) { vm.setShadow(if ((selected?.text?.shadow ?: selected?.shape?.shadow ?: 0f) > 0f) 0f else 0.35f) },
      )
      "ai" -> listOf(
        SubChip("إزالة الخلفية", false) {},
        SubChip("تحسين الصورة", false) {},
        SubChip("توسيع الإطار", false) {},
        SubChip("ملء الفراغ", false) {}
      )
      "layers" -> listOf(
        SubChip("للأمام", selected != null) { selected?.let { vm.moveLayer(it.id, true) } },
        SubChip("للخلف", selected != null) { selected?.let { vm.moveLayer(it.id, false) } },
        SubChip("قفل", selected != null) { selected?.let { vm.toggleLock(it.id) } },
        SubChip("إخفاء", selected != null) { selected?.let { vm.toggleVisible(it.id) } },
        SubChip("ترتيب", true) { activeTool = "layers"; openSlot = "" }
      )
      "export" -> listOf(SubChip("PNG", true) { showExport = true }, SubChip("JPG", true) { showExport = true })
      "obj:مسح" -> emptyList()
      else -> if (openSlot.startsWith("obj:") && selected != null) {
        listOf(
          SubChip("تدوير ٩٠", true) { vm.setRotation((selected.transform.rotation + 90f) % 360f) },
          SubChip(t.flipH, true) { vm.flipHorizontal() },
          SubChip(t.flipV, true) { vm.flipVertical() },
          SubChip("للأمام", true) { vm.moveLayer(selected.id, true) },
          SubChip("للخلف", true) { vm.moveLayer(selected.id, false) },
          SubChip("نسخة", true) { vm.duplicateSelected() },
          SubChip("حذف", true) { vm.deleteSelected(); openSlot = "" }
        )
      } else emptyList()
    }
    EditorRail(slots, openSlot, chips, onSlot = { key ->
      if (key == "obj:مسح" && selected?.kind == LayerKind.IMAGE) {
        val turningOn = activeTool != "erase"
        activeTool = if (turningOn) "erase" else ""
        openSlot = if (turningOn) "obj:مسح" else ""
        if (!turningOn) {
          clearLiveErase()
          eraseFinalizedLayer = null
          eraseFinalizedComposite = null
        }
      } else {
        openSlot = if (openSlot == key) "" else key
        if (key == "obj:خطوط") activeTool = "fonts" else if (key.startsWith("obj:")) activeTool = ""
        clearLiveErase()
        eraseFinalizedLayer = null
        eraseFinalizedComposite = null
      }
      if (key == "crop") {
        vm.select(null)
        activeTool = ""
        cropScreen = true
      }
    })
  }

  if (showSave) {
    var saveName by remember(doc.id) { mutableStateOf(doc.name) }
    AlertDialog(
      onDismissRequest = { showSave = false },
      title = { Text("حفظ") },
      text = {
        Column {
          OutlinedTextField(
            value = saveName,
            onValueChange = { saveName = it },
            label = { Text("اسم التصميم") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
          )
          Spacer(Modifier.height(8.dp))
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(if (state.saved) Teal else Color(0xFFB45309)))
            Spacer(Modifier.width(6.dp))
            Text(if (state.saved) "التعديلات متحفظة" else "فيه تعديلات لسه بتتحفظ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Spacer(Modifier.height(4.dp))
          Text("النسخة بتتحفظ كمشروع جديد بنفس المحتوى، والتصميم اللي فاتح مابيتغيرش.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      },
      confirmButton = {
        TextButton(onClick = { vm.rename(saveName); showSave = false }) { Text("حفظ الاسم") }
      },
      dismissButton = {
        TextButton(onClick = { vm.duplicateProject(saveName); showSave = false }) { Text("حفظ كنسخة") }
      }
    )
  }

  if (showExport) {
    var expSize by remember { mutableStateOf("original") }
    var expJpeg by remember { mutableStateOf(false) }
    var expTransparent by remember { mutableStateOf(false) }
    var expQuality by remember { mutableStateOf("balanced") }
    AlertDialog(
      onDismissRequest = { showExport = false },
      title = { Text(t.export) },
      text = {
        Column {
          Text("المقاس", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          FlowRow(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            listOf(
              "original" to "${doc.width}×${doc.height}",
              "story" to "ستوري ٩:١٦",
              "square" to "مربع",
              "print" to "طباعة ٢x"
            ).forEach { (k, label) ->
              FilterChip(
                selected = expSize == k,
                onClick = { expSize = k },
                label = { Text(label, fontSize = 12.sp, maxLines = 1) },
                colors = tealChipColors(),
                modifier = Modifier.padding(end = 6.dp)
              )
            }
          }
          Text(t.quality, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
          FlowRow(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            listOf(
              "compat" to t.qualityCompat,
              "balanced" to t.qualityBalanced,
              "high" to t.qualityHigh
            ).forEach { (k, label) ->
              FilterChip(
                selected = expQuality == k,
                onClick = { expQuality = k },
                label = { Text(label, fontSize = 12.sp, maxLines = 1) },
                colors = tealChipColors(),
                modifier = Modifier.padding(end = 6.dp)
              )
            }
          }
          Text("الصيغة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
          Row(Modifier.padding(top = 4.dp)) {
            FilterChip(selected = !expJpeg, onClick = { expJpeg = false }, label = { Text("PNG", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
            FilterChip(selected = expJpeg, onClick = { expJpeg = true }, label = { Text("JPG", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors())
          }
          Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("خلفية شفافة", style = MaterialTheme.typography.labelMedium, color = if (expJpeg) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Switch(checked = expTransparent && !expJpeg, onCheckedChange = { expTransparent = it }, enabled = !expJpeg)
          }
        }
      },
      confirmButton = { TextButton(onClick = { showExport = false; startExport(expSize, expJpeg, expTransparent && !expJpeg, expQuality) }) { Text(t.export) } },
      dismissButton = { TextButton(onClick = { showExport = false }) { Text(t.cancel) } }
    )
  }
}

@Composable
private fun EditorTopBar(
  t: T,
  name: String,
  saved: Boolean,
  canUndo: Boolean,
  canRedo: Boolean,
  undoDepth: Int,
  redoDepth: Int,
  onBack: () -> Unit,
  onUndo: () -> Unit,
  onRedo: () -> Unit,
  onExport: () -> Unit,
  onNameClick: () -> Unit = {}
) {
  Row(
    Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp).background(MaterialTheme.colorScheme.surface).padding(horizontal = 4.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
      Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t.projects, tint = MaterialTheme.colorScheme.onSurface)
    }
    Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { onNameClick() }.padding(horizontal = 4.dp, vertical = 2.dp)) {
      Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(if (saved) Teal else Color(0xFFB45309)))
        Spacer(Modifier.width(4.dp))
        Text(if (saved) t.saved else t.unsaved, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
    // tiny corner badge so the step count never collides with the undo/redo icon stroke
    IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(40.dp)) {
      Box(Modifier.size(28.dp)) {
        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = t.undo, tint = if (canUndo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, modifier = Modifier.size(22.dp).align(Alignment.Center))
        if (undoDepth > 0) {
          Text(
            "$undoDepth",
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            color = Teal,
            modifier = Modifier.align(Alignment.TopEnd)
          )
        }
      }
    }
    IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(40.dp)) {
      Box(Modifier.size(28.dp)) {
        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = t.redo, tint = if (canRedo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, modifier = Modifier.size(22.dp).align(Alignment.Center))
        if (redoDepth > 0) {
          Text(
            "$redoDepth",
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            color = Teal,
            modifier = Modifier.align(Alignment.TopEnd)
          )
        }
      }
    }
    Spacer(Modifier.width(2.dp))
    Button(
      onClick = onExport,
      shape = RoundedCornerShape(50),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
      modifier = Modifier.height(36.dp)
    ) {
      Text(t.export, style = MaterialTheme.typography.labelLarge)
    }
  }
}

private data class RailSlot(val key: String, val label: String, val icon: ImageVector, val enabled: Boolean = true)
private data class SubChip(val label: String, val enabled: Boolean, val icon: androidx.compose.ui.graphics.vector.ImageVector? = null, val run: () -> Unit)

@Composable
private fun EditorRail(
  slots: List<RailSlot>,
  activeSlot: String,
  chips: List<SubChip>,
  onSlot: (String) -> Unit
) {
  Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 14.dp) {
    Column(Modifier.fillMaxWidth()) {
      // the sub-strip of whichever slot is open: icon and label chips, scrollable, never clipped
      if (chips.isNotEmpty()) {
        // the strip scrolls sideways: entries stay reachable however many there are
        androidx.compose.foundation.lazy.LazyRow(
          Modifier.fillMaxWidth(),
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          items(chips.size) { i ->
            val c = chips[i]
            AssistChip(
              onClick = { if (c.enabled) c.run() },
              enabled = c.enabled,
              label = { Text(c.label, fontSize = 11.sp, maxLines = 1) },
              leadingIcon = c.icon?.let { ic ->
                { Icon(ic, contentDescription = null, modifier = Modifier.size(15.dp)) }
              }
            )
          }
        }
      }
      Row(
        Modifier.fillMaxWidth().heightIn(min = 88.dp).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        slots.forEach { item ->
          val active = activeSlot == item.key
          if (!item.enabled) {
            // nothing live behind this slot yet, so it must not read as a working control
            Column(
              Modifier.weight(1f).padding(vertical = 4.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center
            ) {
              Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center
              ) {
                Icon(item.icon, contentDescription = item.label, tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), modifier = Modifier.size(20.dp))
              }
              Spacer(Modifier.height(5.dp))
              Text(item.label, fontSize = 10.sp, maxLines = 1, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
            }
            return@forEach
          }
          Column(
            Modifier
              .weight(1f)
              .clip(RoundedCornerShape(14.dp))
              .clickable { onSlot(item.key) }
              .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
          ) {
            Box(
              Modifier.size(40.dp).clip(RoundedCornerShape(13.dp))
                .background(if (active) TealSoft else MaterialTheme.colorScheme.surfaceVariant),
              contentAlignment = Alignment.Center
            ) {
              Icon(item.icon, contentDescription = item.label, tint = if (active) Teal else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.height(5.dp))
            Text(
              item.label,
              fontSize = 10.sp,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
              color = if (active) Teal else MaterialTheme.colorScheme.onSurfaceVariant,
              fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
            )
            if (active) {
              Spacer(Modifier.height(2.dp))
              Box(Modifier.width(16.dp).height(2.5.dp).clip(RoundedCornerShape(2.dp)).background(Teal))
            }
          }
        }
      }
    }
  }
}

@Composable
private fun EditorSheet(
  modifier: Modifier = Modifier,
  t: T,
  tool: String,
  layer: LayerModel?,
  layers: List<LayerModel>,
  selectedId: String?,
  doc: studio.noorcut.app.core.model.Doc,
  recents: List<Int>,
  vm: EditorViewModel,
  onColor: (Int) -> Unit,
  onClose: () -> Unit,
  onPickImage: () -> Unit,
  onImport: () -> Unit = {},
  fontTick: Int = 0,
  onPickBackground: () -> Unit,
  onPickShapeImage: () -> Unit = {},
  onLayerPicked: (String) -> Unit,
  drawColor: Int = 0xFF0F172A.toInt(),
  drawWidth: Float = 12f,
  onDrawColor: (Int) -> Unit = {},
  onDrawWidth: (Float) -> Unit = {},
  eraseWidth: Float = 48f,
  onEraseWidth: (Float) -> Unit = {},
  onExitErase: () -> Unit = {},
  onRestoreErase: () -> Unit = {},
  layersMaxHeight: androidx.compose.ui.unit.Dp = LayersSheetHeight,
  onLayersResizeStart: () -> Unit = {},
  onLayersResizeDelta: (Float) -> Unit = {},
  onLayersRenderedHeight: (Float) -> Unit = {},
  onApplyCrop: () -> Unit = {},
  visible: Boolean = true
) {
  val isLayersSheet = visible && tool == "layers"
  val sheetDensity = androidx.compose.ui.platform.LocalDensity.current
  val sheetH = if (!visible) 0.dp else if (tool == "draw") 176.dp else if (tool == "erase") 200.dp else SheetHeight
  val latestResizeStart by rememberUpdatedState(onLayersResizeStart)
  val latestResizeDelta by rememberUpdatedState(onLayersResizeDelta)
  val dragHandleModifier = if (isLayersSheet) {
    Modifier.pointerInput("layers_resize") {
      detectVerticalDragGestures(
        onDragStart = { latestResizeStart() },
        onVerticalDrag = { change, dragAmount ->
          change.consume()
          latestResizeDelta(dragAmount / density)
        }
      )
    }
  } else Modifier
  val surfaceModifier = if (isLayersSheet) {
    modifier
      .fillMaxWidth()
      .heightIn(max = layersMaxHeight)
      .onSizeChanged { sz ->
        if (sz.height > 0) {
          onLayersRenderedHeight(with(sheetDensity) { sz.height.toDp().value })
        }
      }
  } else {
    modifier.fillMaxWidth().height(sheetH)
  }
  Surface(
    modifier = surfaceModifier,
    color = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
    shadowElevation = 18.dp
  ) {
    Column(if (isLayersSheet) Modifier.fillMaxWidth().wrapContentHeight() else Modifier.fillMaxSize()) {
      Box(
        Modifier
          .fillMaxWidth()
          .then(dragHandleModifier)
          .padding(top = if (isLayersSheet) 8.dp else 7.dp, bottom = if (isLayersSheet) 4.dp else 0.dp),
        contentAlignment = Alignment.Center
      ) {
        Box(
          Modifier
            .size(width = if (isLayersSheet) 44.dp else 36.dp, height = if (isLayersSheet) 4.5.dp else 4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.outline)
        )
      }
      Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
          Icon(Icons.Filled.Close, contentDescription = t.cancel, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
        Text(
          text = when {
            tool == "crop" -> "قص"
            tool == "fonts" -> "الخطوط"
            tool == "draw" -> t.drawFree
            tool == "erase" -> t.erase
            tool == "layers" -> t.layers
            tool == "background" -> t.background
            tool == "elements" -> "العناصر"
            tool == "stickers" -> "الملصقات"
            layer?.kind == LayerKind.TEXT -> t.text
            layer?.kind == LayerKind.SHAPE -> t.shape
            layer?.kind == LayerKind.IMAGE -> t.image
            layer?.kind == LayerKind.BACKGROUND -> t.background
            else -> t.addText
          },
          modifier = Modifier.weight(1f).then(dragHandleModifier).padding(vertical = if (isLayersSheet) 8.dp else 0.dp),
          textAlign = androidx.compose.ui.text.style.TextAlign.Center,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold
        )
        IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
          Icon(Icons.Filled.Check, contentDescription = t.ok, tint = Teal, modifier = Modifier.size(20.dp))
        }
      }
      // For layers, wrap short lists naturally without stretching; cap at layersMaxHeight and scroll otherwise.
      // For all other tools, keep the existing fixed-height scrolling body unchanged.
      val bodyModifier = if (isLayersSheet) {
        Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp).padding(bottom = 8.dp)
      } else {
        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp).padding(bottom = 8.dp)
      }
      Column(bodyModifier) {
        when {
          tool == "crop" -> {
            Text("اسحب حواف الإطار على مساحة التصميم، وبعدين اضغط تطبيق.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(onClick = onApplyCrop, modifier = Modifier.weight(1f), shape = RoundedCornerShape(50)) { Text("تطبيق القص") }
              OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f), shape = RoundedCornerShape(50)) { Text(t.cancel) }
            }
          }
          tool == "draw" -> {
            FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
              RowColors.forEach { c ->
                Swatch(c, selected = drawColor == c, 28) { onDrawColor(c) }
              }
            }
            Spacer(Modifier.height(6.dp))
            SliderRow(t.thickness, drawWidth, 2f..60f) { onDrawWidth(it) }
          }
          tool == "erase" -> {
            val imgLocked = layer?.locked == true
            val hasMask = layer?.image?.eraseStrokes?.isNotEmpty() == true
            Text(
              if (imgLocked) t.eraseLockedHint else t.eraseHint,
              style = MaterialTheme.typography.labelSmall,
              color = if (imgLocked) Color(0xFFB45309) else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Row(
              Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Box(Modifier.weight(1f)) {
                SliderRow(t.brush, eraseWidth, 12f..180f) { onEraseWidth(it) }
              }
              Spacer(Modifier.width(8.dp))
              val dotDp = (eraseWidth / 6f).coerceIn(8f, 28f).dp
              Box(
                Modifier.size(32.dp),
                contentAlignment = Alignment.Center
              ) {
                Box(
                  Modifier
                    .size(dotDp)
                    .clip(CircleShape)
                    .background(Teal.copy(alpha = 0.25f))
                    .border(1.5.dp, Teal, CircleShape)
                )
              }
            }
            Spacer(Modifier.height(8.dp))
            Row(
              Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              if (hasMask) {
                OutlinedButton(
                  onClick = onRestoreErase,
                  enabled = !imgLocked,
                  shape = RoundedCornerShape(50),
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                  Text(t.eraseRestore, maxLines = 1, fontSize = 12.sp)
                }
              }
              Button(
                onClick = onExitErase,
                shape = RoundedCornerShape(50),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
              ) {
                Text(t.eraseExit, maxLines = 1, fontSize = 12.sp)
              }
            }
          }
          tool == "stickers" -> {
            EmojiStickers(onPick = { sym -> vm.addEmoji(sym); onClose() })
            ElementLibrary(
            groups = stickerGroups,
            onPick = { key ->
              if (key.startsWith("group:")) vm.addGroupPreset(key.removePrefix("group:"))
              else if (key.startsWith("pattern:")) vm.addShape("rect", pattern = key.removePrefix("pattern:"))
              else vm.addShape(key)
              onClose()
            },
            onImport = onImport
            )
          }
          tool == "elements" -> ElementLibrary(
            onPick = { key ->
              if (key.startsWith("group:")) vm.addGroupPreset(key.removePrefix("group:"))
              else if (key.startsWith("pattern:")) vm.addShape("rect", pattern = key.removePrefix("pattern:"))
              else vm.addShape(key)
              onClose()
            },
            onImport = onImport
          )
          tool == "layers" -> LayersList(t, layers, selectedId, vm, onLayerPicked)
          tool == "background" -> BackgroundPanel(t, doc, recents, vm, onColor, onPickBackground)
          tool == "fonts" -> FontsPanel(t, layer, vm, fontTick, onImport)
          layer != null && layer.kind == LayerKind.TEXT -> TextPanel(t, layer, recents, vm, onColor, fontTick, onImport)
          layer != null && layer.kind == LayerKind.BACKGROUND -> BackgroundLayerPanel(t, layer, vm, onPickBackground)
          layer != null && layer.kind == LayerKind.SHAPE -> ShapePanel(t, layer, recents, vm, onColor, onPickShapeImage)
          layer != null -> CommonPanel(t, layer, recents, vm, onColor)
          else -> EmptyPanel(t, onPickImage)
        }
      }
    }
  }
}

@Composable
private fun TextPanel(t: T, layer: LayerModel, recents: List<Int>, vm: EditorViewModel, onColor: (Int) -> Unit, fontTick: Int = 0, onImportFont: () -> Unit = {}) {
  val tp = layer.text ?: studio.noorcut.app.core.model.TextProps()
  var tab by remember { mutableStateOf(0) }
  var colorMode by remember { mutableStateOf(false) }
  if (colorMode) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      AssistChip(onClick = { colorMode = false }, label = { Text("رجوع", fontSize = 12.sp, maxLines = 1) })
      Spacer(Modifier.width(8.dp))
      Text(t.color, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    ColorPicker(t, tp.color, recents) { onColor(it); vm.setTextColor(it) }
    return
  }
  Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
    FilterChip(
      selected = tab == 0,
      onClick = { tab = 0 },
      label = { Text("نص ولون", fontSize = 12.sp, maxLines = 1) },
      colors = tealChipColors(),
      modifier = Modifier.padding(end = 6.dp)
    )
    FilterChip(
      selected = tab == 1,
      onClick = { tab = 1 },
      label = { Text("تحويل", fontSize = 12.sp, maxLines = 1) },
      colors = tealChipColors()
    )
  }
  if (tab == 0) {
    var tfv by remember(layer.id) { mutableStateOf(TextFieldValue(tp.text, TextRange(tp.text.length))) }
    LaunchedEffect(tp.text) {
      if (tp.text != tfv.text) tfv = TextFieldValue(tp.text, TextRange(tp.text.length))
    }
    var spanColorMode by remember { mutableStateOf(false) }
    val sel = tfv.selection
    val hasSel = sel.min < sel.max
    if (spanColorMode && hasSel) {
      Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        AssistChip(onClick = { spanColorMode = false }, label = { Text("رجوع", fontSize = 12.sp, maxLines = 1) })
        Spacer(Modifier.width(8.dp))
        Text("لون الجزء المحدد", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      ColorPicker(t, tp.color, recents) { vm.styleSpan(sel.min, sel.max, color = it) }
      return
    }
    OutlinedTextField(
      value = tfv,
      onValueChange = { tfv = it; vm.setText(it.text) },
      label = { Text(t.text) },
      modifier = Modifier.fillMaxWidth(),
      maxLines = 3,
      shape = RoundedCornerShape(12.dp),
      // the hint belongs to the text field it describes, not to the row underneath it
      supportingText = {
        Text(
          if (hasSel) "الجزء المحدد: ${sel.max - sel.min} حرف" else "ظلل كلمة في النص عشان تنسقها لوحدها",
          style = MaterialTheme.typography.labelSmall,
          color = if (hasSel) Teal else MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    )
    Spacer(Modifier.height(2.dp))
    Text("الخط", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
    FontRow(t, tp, vm, fontTick, onImportFont)
    if (hasSel) {
      FlowRow(Modifier.fillMaxWidth().padding(top = 2.dp), verticalArrangement = Arrangement.Center) {
        listOf(0xFFF59E0B, 0xFF0EA5A4, 0xFFDC2626, 0xFFFFFFFF, 0xFF000000, 0xFF7C3AED).map { it.toInt() }.forEach { c ->
          Swatch(c, selected = false, 26) { vm.styleSpan(sel.min, sel.max, color = c) }
        }
        AssistChip(onClick = { spanColorMode = true }, label = { Text(t.more, maxLines = 1, fontSize = 12.sp) })
      }
      FlowRow(Modifier.fillMaxWidth().padding(top = 2.dp), verticalArrangement = Arrangement.Center) {
        FilterChip(selected = false, onClick = { vm.styleSpan(sel.min, sel.max, weight = 1) }, label = { Text("عريض", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
        FilterChip(selected = false, onClick = { vm.styleSpan(sel.min, sel.max, weight = 2) }, label = { Text("عادي", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
        FilterChip(selected = false, onClick = { vm.styleSpan(sel.min, sel.max, size = 1.35f) }, label = { Text("أكبر", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
        FilterChip(selected = false, onClick = { vm.styleSpan(sel.min, sel.max, size = 0.72f) }, label = { Text("أصغر", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
        FilterChip(selected = false, onClick = { vm.clearSpans() }, label = { Text("مسح التنسيق", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors())
      }
    } else {
      SliderRow(t.size, tp.fontSize, 8f..320f) { vm.setFontSize(it) }
      // ارتفاع: the distance from one line to the next inside this text layer
      SliderRow("ارتفاع السطر", tp.lineSpacing, 0.7f..2.2f) { vm.setLineSpacing(it) }
      // the slider is for feel, the field is for exact numbers
      // not keyed on tp.fontSize: the field must keep what the user types while it sets the size
      var sizeText by remember { mutableStateOf(tp.fontSize.roundToInt().toString()) }
      Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("مقاس", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        OutlinedTextField(
          value = sizeText,
          onValueChange = { v ->
            val digits = v.filter { it.isDigit() }.take(3)
            sizeText = digits
            digits.toFloatOrNull()?.let { vm.setFontSize(it.coerceIn(8f, 320f)) }
          },
          singleLine = true,
          modifier = Modifier.width(92.dp),
          textStyle = MaterialTheme.typography.bodySmall,
          shape = RoundedCornerShape(10.dp)
        )
      }
      ColorSection(t, tp.color, recents, onColor, { vm.setTextColor(it) }, { colorMode = true })
    }
  } else {
    SliderRow("ظل", tp.shadow, 0f..1f) { vm.setShadow(it) }
    FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
      Text("السطور", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
      FilterChip(selected = tp.justify, onClick = { vm.setJustify(!tp.justify) }, label = { Text("سطور متساوية", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors())
    }
    // the two size-gradient chips sit with the gradient slider they drive, not with the line-count chip
    SliderRow("تدرّج الحجم", tp.sizeGradient, -0.8f..0.8f) { vm.setSizeGradient(it) }
    FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
      FilterChip(selected = tp.sizeGradient < 0f, onClick = { vm.setSizeGradient(if (tp.sizeGradient < 0f) 0f else -0.5f) }, label = { Text("يبدأ كبير", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
      FilterChip(selected = tp.sizeGradient > 0f, onClick = { vm.setSizeGradient(if (tp.sizeGradient > 0f) 0f else 0.5f) }, label = { Text("يبدأ صغير", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors())
    }
    FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
      Text("وصل الكلمات", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
      FilterChip(selected = tp.leader == 0, onClick = { vm.setLeader(0) }, label = { Text("بلا", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
      FilterChip(selected = tp.leader == 1, onClick = { vm.setLeader(1) }, label = { Text("نقط", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
      FilterChip(selected = tp.leader == 2, onClick = { vm.setLeader(2) }, label = { Text("خط", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors())
    }
    if (tp.leader != 0) SliderRow("مكان الوصل", tp.tab, 0.1f..0.9f) { vm.setTab(it) }
    SliderRow("تدرّج الوصل", tp.leadGradient, -0.8f..0.8f) { vm.setLeadGradient(it) }
    if (tp.shadow > 0f) {
      SliderRow("نعومة الظل", tp.shadowBlur, 0f..1f) { vm.setShadowBlur(it) }
      SliderRow("بعد الظل", tp.shadowDy, -1f..1f) { vm.setShadowOffset(it) }
    }
    SliderRow("خلفية النص", tp.scrim, 0f..1f) { vm.setScrim(it) }
    SliderRow("حدود", tp.stroke, 0f..24f) { vm.setTextStroke(it) }
    FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
      Text("لون الحدود", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
      listOf(0xFF000000, 0xFFFFFFFF, 0xFF0F766E, 0xFFF59E0B).map { it.toInt() }.forEach { c ->
        Swatch(c, selected = tp.strokeColor == c, 24) { vm.setTextStrokeColor(c) }
      }
    }
    SliderRow(t.opacity, layer.opacity, 0f..1f) { vm.setOpacity(it) }
    SliderRow(t.rotation, layer.transform.rotation, -180f..180f) { vm.setRotation(it) }
    SliderRow(t.size, layer.transform.scale * 100f, 10f..300f) { vm.setScale(it / 100f) }
    LayerActions(t, vm)
  }
}

@Composable
private fun ShapePanel(t: T, layer: LayerModel, recents: List<Int>, vm: EditorViewModel, onColor: (Int) -> Unit, onPickShapeImage: () -> Unit = {}) {
  val p = layer.shape ?: studio.noorcut.app.core.model.ShapeProps()
  var tab by remember { mutableStateOf(0) }
  var colorMode by remember { mutableStateOf("") }
  var filterMode by remember { mutableStateOf(false) }
  if (filterMode) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      AssistChip(onClick = { filterMode = false }, label = { Text("رجوع", fontSize = 12.sp, maxLines = 1) })
      Spacer(Modifier.width(8.dp))
      Text("فلاتر الصورة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
      AssistChip(onClick = { vm.resetShapeFilters() }, label = { Text("تصفير", fontSize = 12.sp, maxLines = 1) })
    }
    SliderRow("سطوع", p.brightness, 0.4f..1.8f) { vm.setShapeFilter("brightness", it) }
    SliderRow("تباين", p.contrast, 0.4f..2f) { vm.setShapeFilter("contrast", it) }
    SliderRow("تشبّع", p.saturation, 0f..2f) { vm.setShapeFilter("saturation", it) }
    SliderRow("أبيض وأسود", p.grayscale, 0f..1f) { vm.setShapeFilter("grayscale", it) }
    SliderRow("سيبيا", p.sepia, 0f..1f) { vm.setShapeFilter("sepia", it) }
    SliderRow("دفء", p.warmth, -1f..1f) { vm.setShapeFilter("warmth", it) }
    SliderRow("باهت", p.fade, 0f..1f) { vm.setShapeFilter("fade", it) }
    return
  }
  if (colorMode.isNotEmpty()) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      AssistChip(onClick = { colorMode = "" }, label = { Text("رجوع", fontSize = 12.sp, maxLines = 1) })
      Spacer(Modifier.width(8.dp))
      Text(if (colorMode == "label") "لون النص" else t.color, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (colorMode == "label") {
      ColorPicker(t, p.labelColor, recents) { vm.setShapeLabelColor(it) }
    } else {
      ColorPicker(t, p.fill, recents) { onColor(it); vm.setLayerColor(it) }
    }
    return
  }
  Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
    FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("الشكل", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
    FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("نص", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
    FilterChip(selected = tab == 2, onClick = { tab = 2 }, label = { Text("تأثير", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors())
  }
  when (tab) {
    0 -> {
      FlowRow(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalArrangement = Arrangement.Center) {
        AssistChip(onClick = onPickShapeImage, label = { Text(if (p.imageAsset.isEmpty()) "صورة جوه الشكل" else "غيّر الصورة", maxLines = 1, fontSize = 12.sp) })
        if (p.imageAsset.isNotEmpty()) {
          Spacer(Modifier.width(6.dp))
          AssistChip(onClick = { vm.clearShapeImage() }, label = { Text("شيل الصورة", maxLines = 1, fontSize = 12.sp) })
        }
      }
      if (p.imageAsset.isNotEmpty()) {
        SliderRow("تكبير الصورة", p.imageScale * 100f, 40f..300f) { vm.setShapeImageScale(it / 100f) }
        FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
          Text("تحريك الصورة", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
          listOf("←" to (-0.05f to 0f), "→" to (0.05f to 0f), "↑" to (0f to -0.05f), "↓" to (0f to 0.05f)).forEach { (label, d) ->
            AssistChip(onClick = { vm.setShapeImageOffset(d.first, d.second) }, label = { Text(label, maxLines = 1, fontSize = 14.sp) }, modifier = Modifier.padding(end = 4.dp))
          }
        }
      }
      if (p.imageAsset.isNotEmpty()) {
        AssistChip(onClick = { filterMode = true }, label = { Text("فلاتر الصورة", maxLines = 1, fontSize = 12.sp) })
      }
      SliderRow(t.width, (if (p.w > 0f) p.w else p.size) * 100f, 2f..130f) { vm.setShapeW(it / 100f) }
      SliderRow(t.height, (if (p.h > 0f) p.h else p.size) * 100f, 2f..130f) { vm.setShapeH(it / 100f) }
      SliderRow("استدارة", p.corner, 0f..200f) { vm.setShapeCorner(it) }
      FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
        Text("زوايا جاهزة", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
        listOf(0f, 8f, 16f, 28f, 48f, 96f).forEach { c ->
          FilterChip(
            selected = kotlin.math.abs(p.corner - c) < 0.5f,
            onClick = { vm.setShapeCorner(c) },
            label = { Text(if (c == 0f) "حاد" else c.toInt().toString(), fontSize = 12.sp, maxLines = 1) },
            colors = tealChipColors(),
            modifier = Modifier.padding(end = 6.dp)
          )
        }
      }
      FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
        Text("تدرّج", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
        FilterChip(selected = p.gradient == 0, onClick = { vm.setGradient(0) }, label = { Text("بلا", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
        FilterChip(selected = p.gradient != 0 && p.gradient != mix(p.fill, 0xFF000000.toInt(), 0.45f), onClick = { vm.setGradient(mix(p.fill, 0xFFFFFFFF.toInt(), 0.45f)) }, label = { Text("أفتح", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
        FilterChip(selected = p.gradient != 0 && p.gradient == mix(p.fill, 0xFF000000.toInt(), 0.45f), onClick = { vm.setGradient(mix(p.fill, 0xFF000000.toInt(), 0.45f)) }, label = { Text("أغمق", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors())
      }
      FlowRow(Modifier.fillMaxWidth().padding(top = 2.dp), verticalArrangement = Arrangement.Center) {
        Text("نمط", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
        listOf("" to "بلا", "dots" to "نقاط", "stripes" to "خطوط", "grid" to "شبكة", "waves" to "موج").forEach { (key, label) ->
          FilterChip(selected = p.pattern == key, onClick = { vm.setPattern(key) }, label = { Text(label, fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
        }
      }
      ColorSection(t, p.fill, recents, onColor, { vm.setLayerColor(it) }, { colorMode = "fill" })
    }
    1 -> {
      OutlinedTextField(
        value = p.label,
        onValueChange = { vm.setShapeLabel(it) },
        label = { Text("نص جوه الشكل", fontSize = 12.sp) },
        modifier = Modifier.fillMaxWidth(),
        maxLines = 2,
        shape = RoundedCornerShape(12.dp)
      )
      Spacer(Modifier.height(6.dp))
      val ew = if (p.w > 0f) p.w else p.size
      val eh = if (p.h > 0f) p.h else p.size
      val auto = (minOf(eh, ew) * 1080f * 0.42f).coerceAtLeast(8f)
      SliderRow("حجم النص", if (p.labelSize > 0f) p.labelSize else auto, 8f..260f) { vm.setShapeLabelSize(it) }
      FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
        Text("مكان النص", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
        FilterChip(selected = p.labelAlign == 0, onClick = { vm.setShapeLabelAlign(0) }, label = { Text("فوق", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
        FilterChip(selected = p.labelAlign == 1, onClick = { vm.setShapeLabelAlign(1) }, label = { Text("وسط", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
        FilterChip(selected = p.labelAlign == 2, onClick = { vm.setShapeLabelAlign(2) }, label = { Text("تحت", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors())
      }
      SliderRow("الهامش", p.labelPad * 100f, 0f..40f) { vm.setShapeLabelPad(it / 100f) }
      FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
        Text("لون النص", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
        listOf(0xFFFFFFFF, 0xFF000000, 0xFFF59E0B, 0xFF0F766E, 0xFFDC2626).map { it.toInt() }.forEach { c ->
          Swatch(c, selected = p.labelColor == c, 26) { vm.setShapeLabelColor(c) }
        }
        AssistChip(onClick = { colorMode = "label" }, label = { Text(t.more, maxLines = 1, fontSize = 12.sp) })
      }
    }
    else -> {
      FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
        Text("تكرار", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
        FilterChip(selected = false, onClick = { vm.repeatGrid(2, 2, 40f, 40f) }, label = { Text("٢×٢", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
        FilterChip(selected = false, onClick = { vm.repeatGrid(3, 2, 40f, 40f) }, label = { Text("٢×٣", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors(), modifier = Modifier.padding(end = 6.dp))
        FilterChip(selected = false, onClick = { vm.repeatGrid(2, 3, 30f, 30f) }, label = { Text("٣×٢", fontSize = 12.sp, maxLines = 1) }, colors = tealChipColors())
      }
      SliderRow("ظل", p.shadow, 0f..1f) { vm.setShadow(it) }
      if (p.shadow > 0f) {
        SliderRow("نعومة الظل", p.shadowBlur, 0f..1f) { vm.setShadowBlur(it) }
        SliderRow("بعد الظل", p.shadowDy, -1f..1f) { vm.setShadowOffset(it) }
      }
      SliderRow(t.opacity, layer.opacity, 0f..1f) { vm.setOpacity(it) }
      SliderRow(t.rotation, layer.transform.rotation, -180f..180f) { vm.setRotation(it) }
      SliderRow(t.size, layer.transform.scale * 100f, 10f..300f) { vm.setScale(it / 100f) }
      LayerActions(t, vm)
    }
  }
}

@Composable
private fun CommonPanel(t: T, layer: LayerModel, recents: List<Int>, vm: EditorViewModel, onColor: (Int) -> Unit) {
  var colorMode by remember { mutableStateOf(false) }
  var filterMode by remember { mutableStateOf(false) }
  if (filterMode) {
    val img = layer.image ?: studio.noorcut.app.core.model.ImageProps()
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      AssistChip(onClick = { filterMode = false }, label = { Text("رجوع", fontSize = 12.sp, maxLines = 1) })
      Spacer(Modifier.width(8.dp))
      Text("فلاتر", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
      AssistChip(onClick = { vm.resetImageFilters() }, label = { Text("تصفير", fontSize = 12.sp, maxLines = 1) })
    }
    SliderRow("سطوع", img.brightness, 0.4f..1.8f) { vm.setImageFilter("brightness", it) }
    SliderRow("تباين", img.contrast, 0.4f..2f) { vm.setImageFilter("contrast", it) }
    SliderRow("تشبّع", img.saturation, 0f..2f) { vm.setImageFilter("saturation", it) }
    SliderRow("أبيض وأسود", img.grayscale, 0f..1f) { vm.setImageFilter("grayscale", it) }
    SliderRow("سيبيا", img.sepia, 0f..1f) { vm.setImageFilter("sepia", it) }
    SliderRow("دفء", img.warmth, -1f..1f) { vm.setImageFilter("warmth", it) }
    SliderRow("باهت", img.fade, 0f..1f) { vm.setImageFilter("fade", it) }
    return
  }
  val currentColor = layer.shape?.fill ?: 0xFF0F766E.toInt()
  if (colorMode) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      AssistChip(onClick = { colorMode = false }, label = { Text("رجوع", fontSize = 12.sp, maxLines = 1) })
      Spacer(Modifier.width(8.dp))
      Text(t.color, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    ColorPicker(t, currentColor, recents) { onColor(it); vm.setLayerColor(it) }
    return
  }
  if (layer.kind == LayerKind.SHAPE) {
    SliderRow(t.size, (layer.shape?.size ?: 0.35f) * 100f, 5f..100f) { vm.updateShapeSize(it / 100f) }
  } else {
    SliderRow(t.size, layer.transform.scale * 100f, 10f..300f) { vm.setScale(it / 100f) }
  }
  SliderRow(t.opacity, layer.opacity, 0f..1f) { vm.setOpacity(it) }
  SliderRow(t.rotation, layer.transform.rotation, -180f..180f) { vm.setRotation(it) }
  Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    FilterChip(
      selected = layer.transform.flipX,
      onClick = { vm.flipHorizontal() },
      label = { Text(t.flipH, maxLines = 1, fontSize = 11.sp) },
      colors = tealChipColors()
    )
    FilterChip(
      selected = layer.transform.flipY,
      onClick = { vm.flipVertical() },
      label = { Text(t.flipV, maxLines = 1, fontSize = 11.sp) },
      colors = tealChipColors()
    )
    if (layer.kind == LayerKind.IMAGE) {
      AssistChip(onClick = { filterMode = true }, label = { Text("فلاتر", maxLines = 1, fontSize = 11.sp) })
    }
  }
  Text(t.blendMode, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
  FlowRow(Modifier.fillMaxWidth().padding(top = 2.dp)) {
    listOf(
      "normal" to t.blendNormal,
      "multiply" to t.blendMultiply,
      "screen" to t.blendScreen,
      "overlay" to t.blendOverlay,
      "darken" to t.blendDarken,
      "lighten" to t.blendLighten
    ).forEach { (mode, label) ->
      FilterChip(
        selected = layer.blendMode == mode,
        onClick = { vm.setBlendMode(mode) },
        label = { Text(label, maxLines = 1, fontSize = 11.sp) },
        colors = tealChipColors(),
        modifier = Modifier.padding(end = 4.dp)
      )
    }
  }
  if (layer.kind != LayerKind.IMAGE) {
    ColorSection(t, currentColor, recents, onColor, { vm.setLayerColor(it) }, { colorMode = true })
  }
  LayerActions(t, vm)
}

@Composable
private fun BackgroundLayerPanel(t: T, layer: LayerModel, vm: EditorViewModel, onPickBackground: () -> Unit) {
  Text(t.templateHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  Spacer(Modifier.height(8.dp))
  Row(verticalAlignment = Alignment.CenterVertically) {
    AssistChip(onClick = { vm.toggleLock(layer.id) }, label = { Text(if (layer.locked) t.unlock else t.lock) })
    Spacer(Modifier.width(8.dp))
    AssistChip(onClick = onPickBackground, label = { Text(t.pickImage) })
  }
  Spacer(Modifier.height(6.dp))
  SliderRow(t.opacity, layer.opacity, 0f..1f) { vm.setOpacity(it) }
}

@Composable
private fun LayerActions(t: T, vm: EditorViewModel) {
  Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    TextButton(onClick = { vm.duplicateSelected() }) {
      Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
      Spacer(Modifier.width(6.dp))
      Text(t.duplicate)
    }
    Spacer(Modifier.weight(1f))
    TextButton(onClick = { vm.deleteSelected() }) {
      Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFFDC2626))
      Spacer(Modifier.width(6.dp))
      Text(t.delete, color = Color(0xFFDC2626))
    }
  }
}

@Composable
private fun EmptyPanel(t: T, onPickImage: () -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Button(onClick = onPickImage, shape = RoundedCornerShape(14.dp)) {
      Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(8.dp))
      Text(t.pickImage)
    }
  }
}

@Composable
private fun FontsPanel(t: T, layer: LayerModel?, vm: EditorViewModel, fontTick: Int, onImportFont: () -> Unit) {
  val tp = layer?.text ?: studio.noorcut.app.core.model.TextProps()
  // the section exists whether or not a text layer is selected; it only acts when there is one
  val live = layer != null && layer.kind == LayerKind.TEXT
  Column(Modifier.fillMaxWidth()) {
    if (!live) {
      Text(
        "اختار نص من التصميم عشان الخط والمقاس يتطبقوا عليه.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
      Spacer(Modifier.height(8.dp))
    }
    Box(Modifier.fillMaxWidth()) {
      Column(Modifier.fillMaxWidth().alpha(if (live) 1f else 0.4f)) {
        Text("الخط", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FontRow(t, tp, vm, fontTick, onImportFont)
        Spacer(Modifier.height(6.dp))
        SliderRow(t.size, tp.fontSize, 8f..320f) { vm.setFontSize(it) }
        SliderRow("ارتفاع السطر", tp.lineSpacing, 0.7f..2.2f) { vm.setLineSpacing(it) }
        // room under the last row, so scrolling to the end never leaves a half-cut control
        Spacer(Modifier.height(18.dp))
      }
      // inert, not hidden: taps are swallowed so nothing moves behind the hint
      if (!live) {
        Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { } })
      }
    }
  }
}

@Composable
private fun FontRow(t: T, tp: studio.noorcut.app.core.model.TextProps, vm: EditorViewModel, tick: Int = 0, onImportFont: () -> Unit = {}) {
  var fontTab by remember { mutableStateOf(1) }
  Column(Modifier.fillMaxWidth()) {
  Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.Center) {
    listOf("English", "عربي", "خطوطي").forEachIndexed { i, label ->
      FilterChip(
        selected = fontTab == i,
        onClick = { fontTab = i },
        label = { Text(label, maxLines = 1, fontSize = 11.sp) },
        colors = tealChipColors(),
        modifier = Modifier.padding(end = 6.dp)
      )
    }
  }
  FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
    val latin = listOf("system" to t.fontSystem, "mono" to t.fontMono)
    val arabic = listOf("tajawal" to t.fontTajawal, "almarai" to t.fontAlmarai, "cairo" to t.fontCairo, "kufi" to t.fontKufi, "amiri" to t.fontAmiri)
    val mine = studio.noorcut.app.core.render.UserFonts.fonts.map { it.first to it.second }
    val families = when (fontTab) { 0 -> latin; 1 -> arabic; else -> mine }
    if (tick < 0) return@FlowRow
    if (families.isEmpty()) {
      Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
          "مفيش خطوط مستوردة لسه. ضيف خط من جهازك (ttf أو otf) وهيظهر هنا.",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        FilterChip(
          selected = false,
          onClick = onImportFont,
          label = { Text("استورد خط", maxLines = 1, fontSize = 12.sp) },
          colors = tealChipColors()
        )
      }
    }
    families.forEach { (key, label) ->
      val active = tp.fontFamily == key
      FilterChip(
        selected = active,
        onClick = { vm.setFontFamily(key) },
        label = { Text(label, maxLines = 1, fontSize = 12.sp) },
        colors = tealChipColors(),
        modifier = Modifier.padding(end = 6.dp)
      )
    }
    FilterChip(
      selected = tp.bold,
      onClick = { vm.setBold(!tp.bold) },
      label = { Text(t.bold, maxLines = 1, fontSize = 12.sp) },
      colors = tealChipColors(),
      modifier = Modifier.padding(end = 6.dp)
    )
    FilterChip(
      selected = tp.align == 0,
      onClick = { vm.setAlign(0) },
      colors = tealChipColors(),
      label = { Text("يسار", maxLines = 1, fontSize = 12.sp) },
      modifier = Modifier.padding(end = 6.dp)
    )
    FilterChip(
      selected = tp.align == 1,
      onClick = { vm.setAlign(1) },
      colors = tealChipColors(),
      label = { Text("وسط", maxLines = 1, fontSize = 12.sp) },
      modifier = Modifier.padding(end = 6.dp)
    )
    FilterChip(
      selected = tp.align == 2,
      onClick = { vm.setAlign(2) },
      colors = tealChipColors(),
      label = { Text("يمين", maxLines = 1, fontSize = 12.sp) }
    )
  }
  }
}

@Composable
private fun tealChipColors() = FilterChipDefaults.filterChipColors(
  selectedContainerColor = TealSoft,
  selectedLabelColor = Teal,
  selectedLeadingIconColor = Teal
)

private val PresetColors = listOf(
  0xFF1F2933, 0xFF0F766E, 0xFF0EA5A4, 0xFFF59E0B, 0xFFDC2626, 0xFF7C3AED,
  0xFF2563EB, 0xFF059669, 0xFFDB2777, 0xFF78350F, 0xFFFFFFFF, 0xFF000000
).map { it.toInt() }

private val RowColors = listOf(
  0xFF1F2933, 0xFF0F766E, 0xFFF59E0B, 0xFFDC2626, 0xFF2563EB, 0xFF7C3AED, 0xFFFFFFFF
).map { it.toInt() }

@Composable
private fun ColorSection(t: T, current: Int, recents: List<Int>, onColor: (Int) -> Unit, onPick: (Int) -> Unit, onMore: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    RowColors.forEach { c ->
      Swatch(c, selected = c == current, size = 30) { onColor(c); onPick(c) }
    }
    Spacer(Modifier.width(2.dp))
    AssistChip(onClick = onMore, label = { Text(t.more, maxLines = 1, fontSize = 12.sp) })
  }
  if (recents.isNotEmpty()) {
    Spacer(Modifier.height(6.dp))
    FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
      Text(t.recents, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 6.dp))
      recents.take(8).forEach { c -> Swatch(c, false, 24) { onColor(c); onPick(c) } }
    }
  }
}

@Composable
private fun Swatch(color: Int, selected: Boolean, size: Int, onClick: () -> Unit) {
  Box(
    Modifier.padding(end = 8.dp).size(size.dp).clip(CircleShape)
      .background(Color(color))
      .border(if (selected) 2.dp else 1.dp, if (selected) Teal else Color(0xFF9A9488), CircleShape)
      .clickable { onClick() }
  )
}

@Composable
private fun ColorPicker(t: T, current: Int, recents: List<Int>, onPick: (Int) -> Unit) {
  val hsv = remember { FloatArray(3) }
  var hue by remember { mutableStateOf(0f) }
  var sat by remember { mutableStateOf(0f) }
  var value by remember { mutableStateOf(0f) }
  var hex by remember { mutableStateOf("") }
  var alpha by remember { mutableStateOf(255f) }
  var initialised by remember { mutableStateOf(false) }
  LaunchedEffect(current, initialised) {
    if (!initialised) {
      android.graphics.Color.colorToHSV(current, hsv)
      hue = hsv[0]
      sat = hsv[1]
      value = hsv[2]
      hex = String.format("%06X", current and 0xFFFFFF)
      alpha = ((current ushr 24) and 0xFF).toFloat()
      initialised = true
    }
  }
  fun push(h: Float, s: Float, v: Float) {
    hue = h
    sat = s
    value = v
    val base = Color.hsv(h, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)).toArgb()
    val c = (base and 0x00FFFFFF) or (alpha.toInt().coerceIn(0, 255) shl 24)
    hex = String.format("%06X", c and 0xFFFFFF)
    onPick(c)
  }
  Column(Modifier.fillMaxWidth()) {
    SliderRow("شفافية", alpha, 0f..255f) {
      alpha = it
      onPick(android.graphics.Color.HSVToColor(alpha.toInt().coerceIn(0, 255), floatArrayOf(hue, sat, value)))
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Box(
        Modifier.width(150.dp).height(96.dp).clip(RoundedCornerShape(10.dp))
          .pointerInput(Unit) {
            awaitEachGesture {
              val d = awaitFirstDown()
              fun apply(p: Offset) {
                val s = (p.x / size.width).coerceIn(0f, 1f)
                val v = 1f - (p.y / size.height).coerceIn(0f, 1f)
                push(hue, s, v)
              }
              apply(d.position)
              var go = true
              while (go) {
                val ev = awaitPointerEvent()
                val ch = ev.changes.firstOrNull() ?: break
                if (!ch.pressed) go = false else { apply(ch.position); ch.consume() }
              }
            }
          }
      ) {
        Canvas(Modifier.fillMaxSize()) {
          drawRect(Color.hsv(hue.coerceIn(0f, 360f), 1f, 1f))
          drawRect(brush = Brush.horizontalGradient(listOf(Color.White, Color.Transparent)))
          drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
          drawCircle(Color.White, radius = 7f, center = Offset(sat * size.width, (1f - value) * size.height), style = Stroke(2.5f))
        }
      }
      Spacer(Modifier.width(12.dp))
      Column(Modifier.weight(1f)) {
        OutlinedTextField(
          value = hex,
          onValueChange = { s ->
            hex = s.filter { it.isLetterOrDigit() }.take(6).uppercase()
            if (hex.length == 6) {
              try {
                val c = android.graphics.Color.parseColor("#$hex")
                onPick(c)
                android.graphics.Color.colorToHSV(c, hsv)
                hue = hsv[0]; sat = hsv[1]; value = hsv[2]
              } catch (_: Throwable) {
              }
            }
          },
          label = { Text(t.hexColor) },
          prefix = { Text("#") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(10.dp)
        )
      }
    }
    Spacer(Modifier.height(8.dp))
    Canvas(
      Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(11.dp))
        .pointerInput(Unit) {
          awaitEachGesture {
            val d = awaitFirstDown()
            fun apply(p: Offset) {
              val h = (p.x / size.width).coerceIn(0f, 1f) * 360f
              push(h, sat, value)
            }
            apply(d.position)
            var go = true
            while (go) {
              val ev = awaitPointerEvent()
              val ch = ev.changes.firstOrNull() ?: break
              if (!ch.pressed) go = false else { apply(ch.position); ch.consume() }
            }
          }
        }
    ) {
      drawRect(brush = Brush.horizontalGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
      val x = (hue / 360f) * size.width
      drawCircle(Color.White, radius = 8f, center = Offset(x, size.height / 2f), style = Stroke(2.5f))
    }
  }
}


/** One small picture per ready piece, so the library does not read as a row of identical tiles. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGroupThumb(key: String, w: Float, h: Float) {
  val l = -w / 2f
  val t = -h / 2f
  val cream = Color(0xFFF5EDE0)
  val ink = Color(0xFF0F172A)
  when (key) {
    "group:bg:paper" -> drawRoundRect(cream, Offset(l, t), Size(w, h), CornerRadius(5f, 5f))
    "group:bg:grid" -> {
      drawRoundRect(cream, Offset(l, t), Size(w, h), CornerRadius(5f, 5f))
      for (i in 1..3) {
        drawLine(Teal.copy(alpha = 0.45f), Offset(l + w * i / 4f, t), Offset(l + w * i / 4f, t + h), 1.2f)
        drawLine(Teal.copy(alpha = 0.45f), Offset(l, t + h * i / 4f), Offset(l + w, t + h * i / 4f), 1.2f)
      }
    }
    "group:bg:bands" -> {
      drawRect(ink, Offset(l, t), Size(w, h * 0.38f))
      drawRect(Teal, Offset(l, t + h * 0.38f), Size(w, h * 0.24f))
      drawRect(cream, Offset(l, t + h * 0.62f), Size(w, h * 0.38f))
    }
    "group:bg:gradient" -> drawRect(
      brush = Brush.linearGradient(listOf(ink, Teal)),
      topLeft = Offset(l, t), size = Size(w, h)
    )
    "group:badge:seal", "group:badge" -> {
      drawCircle(Teal, radius = w * 0.42f)
      drawCircle(cream, radius = w * 0.30f)
      drawLine(Teal, Offset(-w * 0.16f, 0f), Offset(w * 0.16f, 0f), 2.5f)
      drawLine(Teal, Offset(-w * 0.10f, h * 0.12f), Offset(w * 0.10f, h * 0.12f), 2f)
    }
    "group:badge:star" -> {
      drawPath(DocRenderer.shapePath("burst", w * 0.92f, h * 0.92f, 0f).asComposePath(), Teal)
      drawCircle(cream, radius = w * 0.22f)
    }
    "group:tag:price" -> {
      drawRoundRect(ink, Offset(l, -h * 0.30f), Size(w, h * 0.42f), CornerRadius(h * 0.21f, h * 0.21f))
      drawPath(DocRenderer.shapePath("triangle", w * 0.18f, h * 0.22f, 0f).asComposePath(), ink)
      drawLine(cream, Offset(-w * 0.20f, -h * 0.09f), Offset(w * 0.20f, -h * 0.09f), 2.2f)
    }
    "group:tag:callout" -> {
      drawLine(Teal, Offset(-w * 0.42f, h * 0.28f), Offset(w * 0.40f, h * 0.10f), 2f)
      drawCircle(Teal, radius = w * 0.07f, center = Offset(w * 0.40f, h * 0.10f))
      drawRoundRect(Teal.copy(alpha = 0.25f), Offset(-w * 0.34f, -h * 0.34f), Size(w * 0.5f, h * 0.3f), CornerRadius(4f, 4f))
    }
    "group:line:divider" -> {
      drawLine(ink, Offset(-w * 0.42f, 0f), Offset(w * 0.42f, 0f), 2f)
      drawCircle(Teal, radius = w * 0.05f, center = Offset(0f, 0f))
    }
    "group:tag:number" -> {
      drawCircle(Teal, radius = w * 0.24f)
      drawLine(Color.White, Offset(0f, -h * 0.10f), Offset(0f, h * 0.10f), 2.5f)
    }
    "group:tag:label" -> drawRoundRect(cream, Offset(-w * 0.40f, -h * 0.14f), Size(w * 0.8f, h * 0.28f), CornerRadius(h * 0.14f, h * 0.14f))
    "group:tag:sale" -> {
      drawRoundRect(ink.copy(alpha = 0.2f), Offset(-w * 0.44f, -h * 0.10f), Size(w * 0.34f, h * 0.2f), CornerRadius(h * 0.1f, h * 0.1f))
      drawRoundRect(Color(0xFFB91C1C), Offset(-w * 0.02f, -h * 0.12f), Size(w * 0.4f, h * 0.24f), CornerRadius(h * 0.12f, h * 0.12f))
    }
    "group:card:quote" -> {
      drawRoundRect(cream, Offset(l, t), Size(w, h), CornerRadius(6f, 6f))
      drawLine(Teal, Offset(-w * 0.16f, -h * 0.10f), Offset(w * 0.16f, -h * 0.10f), 3f)
      drawLine(ink.copy(alpha = 0.55f), Offset(-w * 0.22f, h * 0.10f), Offset(w * 0.22f, h * 0.10f), 2f)
      drawLine(ink.copy(alpha = 0.35f), Offset(-w * 0.14f, h * 0.26f), Offset(w * 0.14f, h * 0.26f), 2f)
    }
    "group:ribbon" -> {
      drawPath(DocRenderer.shapePath("ribbon", w, h * 0.62f, 6f).asComposePath(), ink)
      drawLine(cream, Offset(-w * 0.18f, 0f), Offset(w * 0.18f, 0f), 2.4f)
    }
    "group:button" -> {
      drawRoundRect(ink, Offset(l, -h * 0.22f), Size(w, h * 0.44f), CornerRadius(h * 0.22f, h * 0.22f))
      drawLine(cream, Offset(-w * 0.20f, 0f), Offset(w * 0.16f, 0f), 2.4f)
      drawCircle(Teal, radius = w * 0.07f, center = Offset(w * 0.26f, 0f))
    }
    else -> {
      drawRoundRect(Teal, Offset(l, t), Size(w, h * 0.6f), CornerRadius(5f, 5f))
      drawRoundRect(Teal.copy(alpha = 0.45f), Offset(-w * 0.35f, h * 0.16f), Size(w * 0.7f, h * 0.22f), CornerRadius(4f, 4f))
    }
  }
}

// stickers and elements are two different things and used to open the same panel with the
// same title, so the sticker tab showed shapes. Each tab now owns its own list.
private val stickerGroups = listOf(
  "أوسمة وأسعار" to listOf(
    "group:badge:seal" to "ختم", "group:badge:star" to "نجمة", "group:tag:price" to "سعر", "group:tag:callout" to "دعوة",
    "group:tag:number" to "ترقيم", "group:tag:label" to "شيب", "group:tag:sale" to "تخفيض", "group:line:divider" to "فاصل"
  ),
  "شارات وأوسمة" to listOf(
    "star" to "نجمة", "burst" to "انفجار", "seal" to "ختم", "badge" to "شارة",
    "ribbon" to "شريط", "crown" to "تاج", "sparkle" to "بريق", "ring" to "حلقة"
  ),
  "أسهم وعناصر" to listOf(
    "arrow" to "سهم", "leader" to "خط دقيق", "chevron" to "زاوية", "line" to "خط", "dotsline" to "نقاط", "quote" to "اقتباس", "heart" to "قلب"
  ),
  "كروت" to listOf(
    "group:card:quote" to "اقتباس"
  )
)

private val elementGroups = listOf(
  "خلفيات جاهزة" to listOf(
    "group:bg:paper" to "ورق", "group:bg:grid" to "شبكة", "group:bg:bands" to "شرائح", "group:bg:gradient" to "تدرّج"
  ),
  "مجموعات جاهزة" to listOf(
    "group:ribbon" to "شريط", "group:badge" to "وسام", "group:button" to "زر", "group:card" to "كارت"
  ),
  "أشكال" to listOf(
    "rect" to "مستطيل", "round" to "مستدير", "circle" to "دائرة", "pill" to "كبسولة",
    "triangle" to "مثلث", "diamond" to "معين", "hex" to "سدادس"
  ),
  "أنماط" to listOf(
    "pattern:dots" to "نقاط", "pattern:stripes" to "خطوط", "pattern:grid" to "شبكة", "pattern:waves" to "موج"
  )
)

// Emoji stickers: the set people actually put on a poster, in short rows, drawn with the
// system emoji font so nothing ships with the app. Tapping one adds it as a normal element.
private val emojiRows = listOf(
  "وجوه" to listOf("😀","😃","😄","😁","😆","😅","😂","🙂","😉","😊","😍","😘","😎","🤩","🥳","😏","😢","😭","😡","🤔"),
  "قلوب وإيدين" to listOf("❤️","🧡","💛","💚","💙","💜","🖤","🤍","💔","💯","👏","🙌","👌","✌️","🤝","👍","👎","🙏","💪","✋"),
  "رموز" to listOf("⭐","🌟","✨","⚡","🔥","💫","❗","❓","✅","❌","➕","➖","➗","♻️","🔔","📌","📎","🔗","💡","⚙️"),
  "أكل" to listOf("☕","🍵","🧃","🥤","🍰","🎂","🧁","🍩","🍪","🍫","🍕","🍔","🍟","🍎","🍊","🍋","🍉","🍇","🍓","🥑"),
  "طقس ومناسبات" to listOf("☀️","🌤️","⛅","🌧️","⛈️","❄️","🌈","🌙","🌙","🎉","🎊","🎈","🎁","🎀","🕯️","🎆","🎇","🏆","🥇","📣")
)

@Composable
private fun EmojiStickers(onPick: (String) -> Unit) {
  Column(Modifier.fillMaxWidth()) {
    emojiRows.forEach { (title, list) ->
      Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        items(list.size) { i ->
          val sym = list[i]
          Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
              .background(MaterialTheme.colorScheme.surfaceVariant)
              .clickable { onPick(sym) },
            contentAlignment = Alignment.Center
          ) { Text(sym, fontSize = 24.sp) }
        }
      }
    }
    Spacer(Modifier.height(6.dp))
  }
}

@Composable
private fun ElementLibrary(
  groups: List<Pair<String, List<Pair<String, String>>>> = elementGroups,
  onPick: (String) -> Unit,
  onImport: () -> Unit = {}
) {
  Column(Modifier.fillMaxWidth()) {
    androidx.compose.material3.OutlinedButton(
      onClick = onImport,
      modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
      shape = RoundedCornerShape(12.dp)
    ) {
      Text("استيراد من الجهاز · خط أو صورة أو عنصر", fontSize = 12.sp, maxLines = 1)
    }
    groups.forEach { (title, list) ->
      Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
      LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp),
        modifier = Modifier.fillMaxWidth()
      ) {
        items(list) { (key, label) ->
          Column(
            Modifier.width(62.dp).clip(RoundedCornerShape(12.dp))
              .background(MaterialTheme.colorScheme.surfaceVariant)
              .clickable { onPick(key) }
              .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
          ) {
            Canvas(Modifier.size(34.dp)) {
              val w = size.width * 0.78f
              val h = size.height * 0.78f
              withTransform({ translate(size.width / 2f, size.height / 2f) }) {
                if (key.startsWith("group:")) {
                  drawGroupThumb(key, w, h)
                } else if (key.startsWith("pattern:")) {
                  drawRoundRect(color = Teal, size = Size(w, h), topLeft = Offset(-w / 2f, -h / 2f), cornerRadius = CornerRadius(6f, 6f))
                } else {
                  val path = DocRenderer.shapePath(key, w, h, w * 0.22f).asComposePath()
                  drawPath(path, color = Teal, style = if (key == "line") Stroke(width = 3f) else androidx.compose.ui.graphics.drawscope.Fill)
                }
              }
            }
            Spacer(Modifier.height(4.dp))
            Text(label, fontSize = 9.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
    }
  }
}

@Composable
private fun BackgroundPanel(t: T, doc: studio.noorcut.app.core.model.Doc, recents: List<Int>, vm: EditorViewModel, onColor: (Int) -> Unit, onPickBackground: () -> Unit) {
  FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
    RowColors.forEach { c -> Swatch(c, selected = doc.background == c && doc.background2 == 0, 32) { vm.setBackground(c); onColor(c) } }
    AssistChip(onClick = { vm.setBackground(0) }, label = { Text(t.transparent, maxLines = 1, fontSize = 12.sp) })
  }
  Spacer(Modifier.height(8.dp))
  Text(t.gradientBg, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  Spacer(Modifier.height(4.dp))
  FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf(
      0xFF0F172A.toInt() to 0xFF0E7490.toInt(),
      0xFF1E3A8A.toInt() to 0xFF7C3AED.toInt(),
      0xFF9F1239.toInt() to 0xFFF59E0B.toInt(),
      0xFF064E3B.toInt() to 0xFF14B8A6.toInt(),
      0xFFFFF7ED.toInt() to 0xFFFDE68A.toInt(),
      0xFFF1F5F9.toInt() to 0xFFCBD5E1.toInt()
    ).forEach { (c1, c2) ->
      val active = doc.background == c1 && doc.background2 == c2
      Box(
        Modifier
          .size(32.dp)
          .clip(CircleShape)
          .background(Brush.linearGradient(listOf(Color(c1), Color(c2))))
          .border(if (active) 2.5.dp else 1.dp, if (active) Teal else Color.Black.copy(alpha = 0.15f), CircleShape)
          .clickable { vm.setBackgroundGradient(c1, c2, 135f) }
      )
    }
  }
  Spacer(Modifier.height(10.dp))
  Row(verticalAlignment = Alignment.CenterVertically) {
    AssistChip(onClick = onPickBackground, label = { Text(t.pickImage, maxLines = 1, fontSize = 12.sp) })
  }
  Spacer(Modifier.height(8.dp))
  SizePanel(t, doc, vm)
}

@Composable
private fun SizePanel(t: T, doc: studio.noorcut.app.core.model.Doc, vm: EditorViewModel) {
  var w by remember(doc.id) { mutableStateOf(doc.width.toString()) }
  var h by remember(doc.id) { mutableStateOf(doc.height.toString()) }
  val presets = listOf(
    "1:1" to (1080 to 1080),
    "4:5" to (1080 to 1350),
    "9:16" to (1080 to 1920),
    "16:9" to (1920 to 1080),
    "A4" to (2480 to 3508)
  )
  Text(t.canvasSize, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  Spacer(Modifier.height(4.dp))
  FlowRow(Modifier.fillMaxWidth()) {
    presets.forEach { (label, size) ->
      val active = doc.width == size.first && doc.height == size.second
      FilterChip(
        selected = active,
        onClick = {
          vm.setCanvasSize(size.first, size.second)
          w = size.first.toString()
          h = size.second.toString()
        },
        label = { Text(label, maxLines = 1, fontSize = 12.sp) },
        colors = tealChipColors(),
        modifier = Modifier.padding(end = 6.dp)
      )
    }
  }
  Spacer(Modifier.height(6.dp))
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    OutlinedTextField(
      value = w,
      onValueChange = { s -> w = s.filter { it.isDigit() }.take(4) },
      label = { Text(t.width, fontSize = 11.sp) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
      modifier = Modifier.weight(1f),
      shape = RoundedCornerShape(10.dp)
    )
    Spacer(Modifier.width(8.dp))
    OutlinedTextField(
      value = h,
      onValueChange = { s -> h = s.filter { it.isDigit() }.take(4) },
      label = { Text(t.height, fontSize = 11.sp) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
      modifier = Modifier.weight(1f),
      shape = RoundedCornerShape(10.dp)
    )
    Spacer(Modifier.width(8.dp))
    Button(
      onClick = {
        val wi = w.toIntOrNull() ?: doc.width
        val hi = h.toIntOrNull() ?: doc.height
        vm.setCanvasSize(wi, hi)
      },
      shape = RoundedCornerShape(10.dp)
    ) { Text(t.apply) }
  }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
  Row(Modifier.fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(58.dp))
    SimpleSlider(value, range, onChange, Modifier.weight(1f))
    Text(
      if (range.endInclusive <= 1f) "${(value * 100).toInt()}%" else value.toInt().toString(),
      style = MaterialTheme.typography.labelSmall,
      textAlign = TextAlign.End,
      modifier = Modifier.width(40.dp)
    )
  }
}

@Composable
private fun SimpleSlider(
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  onChange: (Float) -> Unit,
  modifier: Modifier = Modifier
) {
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val span = (range.endInclusive - range.start).takeIf { it != 0f } ?: 1f
  val frac = ((value - range.start) / span).coerceIn(0f, 1f)
  fun emit(x: Float, width: Float) {
    if (width <= 0f) return
    val f = if (rtl) 1f - (x / width) else x / width
    onChange(range.start + f.coerceIn(0f, 1f) * span)
  }
  Canvas(
    modifier
      .height(38.dp)
      .pointerInput(range, rtl) {
        detectTapGestures { off -> emit(off.x, size.width.toFloat()) }
      }
      .pointerInput(range, rtl) {
        detectHorizontalDragGestures { change, _ -> emit(change.position.x, size.width.toFloat()) }
      }
  ) {
    val cy = size.height / 2f
    val trackH = 5f
    val thumbX = if (rtl) size.width * (1f - frac) else size.width * frac
    drawRoundRect(
      color = Color(0xFFE2DED4),
      topLeft = Offset(0f, cy - trackH / 2f),
      size = Size(size.width, trackH),
      cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
    )
    val filledStart = if (rtl) thumbX else 0f
    val filledWidth = if (rtl) size.width - thumbX else thumbX
    drawRoundRect(
      color = Teal,
      topLeft = Offset(filledStart, cy - trackH / 2f),
      size = Size(filledWidth, trackH),
      cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
    )
    drawCircle(color = Color.White, radius = 11f, center = Offset(thumbX, cy))
    drawCircle(color = Teal, radius = 11f, center = Offset(thumbX, cy), style = Stroke(width = 2.5f))
  }
}

@Composable
private fun LayersList(t: T, layers: List<LayerModel>, selectedId: String?, vm: EditorViewModel, onPick: (String) -> Unit) {
  val multi = remember { mutableStateListOf<String>() }
  var multiMode by remember { mutableStateOf(false) }
  Column(Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
      FilterChip(
        selected = multiMode,
        onClick = {
          multiMode = !multiMode
          if (!multiMode) multi.clear()
          else selectedId?.let { if (it !in multi) multi.add(it) }
          vm.setMulti(multi.toList())
        },
        label = { Text(if (!multiMode) "تحديد متعدد" else "تم (${multi.size})", fontSize = 12.sp, maxLines = 1) },
        colors = tealChipColors(),
        modifier = Modifier.padding(end = 6.dp)
      )
      FilterChip(
        selected = false,
        onClick = { vm.groupSelection(multi.toSet()); multi.clear(); multiMode = false; vm.setMulti(emptyList()) },
        label = { Text("تجميع", fontSize = 12.sp, maxLines = 1) },
        colors = tealChipColors(),
        modifier = Modifier.padding(end = 6.dp)
      )
      if (vm.isGrouped()) {
        AssistChip(onClick = { vm.ungroup() }, label = { Text("فك التجميع", fontSize = 12.sp, maxLines = 1) })
      }
    }
    // align and distribute work on the whole selection, so they only take space once a
    // multi-selection exists; the rest of the time the list gets those rows back
    if (multiMode || multi.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
      Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("محاذاة", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 6.dp))
        listOf("left" to "يمين", "center" to "وسط", "right" to "شمال").forEach { (k, label) ->
          AssistChip(onClick = { vm.alignSelection(k) }, label = { Text(label, fontSize = 11.sp, maxLines = 1) }, modifier = Modifier.padding(end = 4.dp))
        }
      }
      Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("top" to "فوق", "middle" to "منتصف", "bottom" to "تحت").forEach { (k, label) ->
          AssistChip(onClick = { vm.alignSelection(k) }, label = { Text(label, fontSize = 11.sp, maxLines = 1) }, modifier = Modifier.padding(end = 4.dp))
        }
        AssistChip(onClick = { vm.alignSelection("center", toCanvas = true) }, label = { Text("مساحة التصميم", fontSize = 11.sp, maxLines = 1) })
      }
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AssistChip(onClick = { vm.distributeSelection(true) }, label = { Text("توزيع أفقي", fontSize = 11.sp, maxLines = 1) }, modifier = Modifier.padding(end = 4.dp))
        AssistChip(onClick = { vm.distributeSelection(false) }, label = { Text("توزيع رأسي", fontSize = 11.sp, maxLines = 1) })
      }
    }
    val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { 46.dp.toPx() }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    layers.asReversed().forEach { layer ->
      val isSelected = layer.id == selectedId
      val isDragging = draggingId == layer.id
      Row(
        Modifier
          .fillMaxWidth()
          .graphicsLayer { translationY = if (isDragging) dragOffset else 0f }
          .clip(RoundedCornerShape(10.dp))
          .background(if (isSelected) TealSoft else Color.Transparent)
          // long press picks the row up and it follows the finger; the arrows stay for one step
          .pointerInput(layer.id) {
            detectDragGesturesAfterLongPress(
              onDragStart = {
                draggingId = layer.id
                dragOffset = 0f
                // select without leaving the list: onPick switches the sheet to the layer's panel,
                // which is what made a long press look like "open settings" instead of a drag
                if (!multiMode) vm.select(layer.id)
              },
              onDrag = { change, amount ->
                change.consume()
                dragOffset += amount.y
              },
              onDragEnd = {
                val steps = kotlin.math.round(dragOffset / rowPx).toInt()
                if (steps != 0) vm.moveLayerBy(layer.id, steps)
                dragOffset = 0f
                draggingId = null
              },
              onDragCancel = { dragOffset = 0f; draggingId = null }
            )
          }
          .clickable {
            if (multiMode) {
              if (layer.id in multi) multi.remove(layer.id) else multi.add(layer.id)
              vm.setMulti(multi.toList())
            } else onPick(layer.id)
          }
          .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        // a picture of the layer, not just its name: recognise it by sight
        val thumb by produceState<android.graphics.Bitmap?>(initialValue = null, layer.id, layer, vm.state.value.doc.updatedAt) {
          value = withContext(Dispatchers.Default) {
            try { DocRenderer.renderLayerOnly(vm.state.value.doc, layer, 96, vm.assetsDir) } catch (t: Throwable) { null }
          }
        }
        val tb = thumb
        Box(
          Modifier.size(34.dp).clip(RoundedCornerShape(7.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
          contentAlignment = Alignment.Center
        ) {
          if (tb != null) {
            Image(
              bitmap = tb.asImageBitmap(),
              contentDescription = null,
              contentScale = ContentScale.Fit,
              modifier = Modifier.size(30.dp)
            )
          } else {
            Icon(
              when (layer.kind) {
                LayerKind.TEXT -> Icons.Filled.TextFields
                LayerKind.IMAGE -> Icons.Filled.Image
                LayerKind.BACKGROUND -> Icons.Filled.Palette
                else -> Icons.Filled.Star
              },
              contentDescription = null,
              modifier = Modifier.size(16.dp),
              tint = if (isSelected) Teal else MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
        Spacer(Modifier.width(8.dp))
        Text(
          layer.name.ifEmpty { layer.kind.name },
          style = MaterialTheme.typography.bodyMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f)
        )
        // delete straight from the list: no hunting for the button on the canvas
        IconButton(onClick = { vm.deleteLayer(layer.id) }, modifier = Modifier.size(34.dp)) {
          Icon(
            Icons.Filled.Delete,
            contentDescription = "حذف",
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp)
          )
        }
        // icons, not glyphs: the same family and optical size as the rail, same tap target as before
        @Composable
        fun rowIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
          Box(Modifier.clip(RoundedCornerShape(8.dp)).clickable { onClick() }.padding(horizontal = 6.dp, vertical = 4.dp)) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
          }
        }
        if (multiMode) {
          val on = layer.id in multi
          rowIcon(
            if (on) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
            if (on) Teal else MaterialTheme.colorScheme.onSurfaceVariant
          ) { if (on) multi.remove(layer.id) else multi.add(layer.id) }
        }
        if (layer.groupId != null) {
          Box(Modifier.padding(horizontal = 2.dp)) {
            Icon(Icons.Filled.Link, contentDescription = null, tint = Teal, modifier = Modifier.size(16.dp))
          }
        }
        rowIcon(
          if (layer.visible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
          MaterialTheme.colorScheme.onSurfaceVariant
        ) { vm.toggleVisible(layer.id) }
        rowIcon(
          if (layer.locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
          if (layer.locked) Teal else MaterialTheme.colorScheme.onSurfaceVariant
        ) { vm.toggleLock(layer.id) }
        rowIcon(Icons.Filled.KeyboardArrowUp, MaterialTheme.colorScheme.onSurfaceVariant) { vm.moveLayer(layer.id, true) }
        rowIcon(Icons.Filled.KeyboardArrowDown, MaterialTheme.colorScheme.onSurfaceVariant) { vm.moveLayer(layer.id, false) }
      }
    }
  }
}

private data class SnapResult(val x: Float, val y: Float, val vGuides: List<Float>, val hGuides: List<Float>)

/** Snaps a dragged layer to the canvas centre, the canvas edges and every other layer's
 *  centre and edges, and reports which lines to draw. */
private fun snapTransform(
  doc: studio.noorcut.app.core.model.Doc,
  moving: LayerModel,
  x: Float,
  y: Float,
  threshold: Float
): SnapResult {
  val b = DocRenderer.boundsOf(doc, moving)
  val hw = b.width() * moving.transform.scale / 2f
  val hh = b.height() * moving.transform.scale / 2f
  val cx = b.centerX() + x
  val cy = b.centerY() + y
  val cw = doc.width.toFloat()
  val ch = doc.height.toFloat()
  val vCands = mutableListOf(cw / 2f, 0f, cw)
  val hCands = mutableListOf(ch / 2f, 0f, ch)
  for (l in doc.layers) {
    if (l.id == moving.id || !l.visible || l.kind == LayerKind.BACKGROUND) continue
    val ob = DocRenderer.boundsOf(doc, l)
    val ocx = ob.centerX() + l.transform.x
    val ocy = ob.centerY() + l.transform.y
    val ohw = ob.width() * l.transform.scale / 2f
    val ohh = ob.height() * l.transform.scale / 2f
    vCands.add(ocx); vCands.add(ocx - ohw); vCands.add(ocx + ohw)
    hCands.add(ocy); hCands.add(ocy - ohh); hCands.add(ocy + ohh)
  }
  var dx = 0f
  var bestV = threshold
  for (cand in vCands) for (e in listOf(cx - hw, cx, cx + hw)) {
    val d = cand - e
    if (kotlin.math.abs(d) < bestV) { bestV = kotlin.math.abs(d); dx = d }
  }
  var dy = 0f
  var bestH = threshold
  for (cand in hCands) for (e in listOf(cy - hh, cy, cy + hh)) {
    val d = cand - e
    if (kotlin.math.abs(d) < bestH) { bestH = kotlin.math.abs(d); dy = d }
  }
  val ncx = cx + dx
  val ncy = cy + dy
  val vg = vCands.filter { c -> listOf(ncx - hw, ncx, ncx + hw).any { kotlin.math.abs(it - c) < 0.8f } }.distinct()
  val hg = hCands.filter { c -> listOf(ncy - hh, ncy, ncy + hh).any { kotlin.math.abs(it - c) < 0.8f } }.distinct()
  return SnapResult(x + dx, y + dy, vg, hg)
}

/** Blends two ARGB colours; used for the one-tap gradient presets. */
private fun mix(from: Int, to: Int, f: Float): Int {
  fun ch(c: Int, shift: Int) = (c shr shift) and 0xFF
  val r = (ch(from, 16) * (1f - f) + ch(to, 16) * f).toInt()
  val g = (ch(from, 8) * (1f - f) + ch(to, 8) * f).toInt()
  val b = (ch(from, 0) * (1f - f) + ch(to, 0) * f).toInt()
  return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}
