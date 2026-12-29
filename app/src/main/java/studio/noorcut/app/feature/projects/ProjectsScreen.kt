package studio.noorcut.app.feature.projects

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.noorcut.app.core.AppActions
import studio.noorcut.app.core.model.Doc
import studio.noorcut.app.core.render.DocRenderer
import studio.noorcut.app.core.storage.ProjectStore
import studio.noorcut.app.ui.Line
import studio.noorcut.app.ui.T
import studio.noorcut.app.ui.Teal
import studio.noorcut.app.ui.TealSoft
import java.util.UUID

private val Presets = listOf(
  "1:1" to (1080 to 1080),
  "4:5" to (1080 to 1350),
  "9:16" to (1080 to 1920),
  "16:9" to (1920 to 1080),
  "A4" to (2480 to 3508)
)

@Composable
fun ProjectsScreen(t: T, onOpen: (String) -> Unit, onSettings: () -> Unit = {}) {
  val context = LocalContext.current
  val store = remember { ProjectStore(context) }
  var items by remember { mutableStateOf<List<Doc>>(emptyList()) }
  val thumbs = remember { mutableStateMapOf<String, Bitmap>() }
  var showNew by remember { mutableStateOf(false) }
  var renameTarget by remember { mutableStateOf<Doc?>(null) }
  var menuFor by remember { mutableStateOf<String?>(null) }

  val scope = rememberCoroutineScope()
  // reading and parsing every project.json is disk work, not main-thread work
  fun reload() {
    scope.launch { items = withContext(Dispatchers.IO) { store.list() } }
  }

  LaunchedEffect(Unit) { reload() }

  LaunchedEffect(items) {
    if (items.isEmpty()) return@LaunchedEffect
    // a cached preview first, so the list is never a wall of empty boxes
    withContext(Dispatchers.IO) {
      items.forEach { doc ->
        if (thumbs[doc.id] == null) store.loadThumb(doc.id)?.let { bmp -> thumbs[doc.id] = bmp }
      }
    }
    val missing = items.filter { thumbs[it.id] == null }
    if (missing.isEmpty()) return@LaunchedEffect
    val rendered = withContext(Dispatchers.Default) {
      missing.mapNotNull { doc ->
        try {
          val bmp = DocRenderer.render(doc, 180, store.assetsDir(doc.id))
          store.saveThumb(doc.id, bmp)
          doc.id to bmp
        } catch (t: Throwable) {
          // a thumbnail that silently disappears is invisible in the UI, so say why in the log
          android.util.Log.e("NCRAFT", "thumb failed for ${doc.id}: ${t.javaClass.simpleName}: ${t.message}")
          null
        }
      }
    }
    rendered.forEach { (id, bmp) -> thumbs[id] = bmp }
  }

  val templatePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      scope.launch {
        val id = withContext(Dispatchers.IO) { AppActions.newDocFromTemplate(context, uri) }
        if (id != null) {
          reload()
          onOpen(id)
        }
      }
    }
  }

  Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Row(
      Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(Modifier.weight(1f)) {
        Text("NoorCraft", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
          if (items.isEmpty()) t.noProjects else "${items.size} ${t.projectsCount}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
      IconButton(onClick = onSettings, modifier = Modifier.size(40.dp)) {
        Icon(Icons.Filled.Settings, contentDescription = t.settings, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
      }
      Button(
        onClick = { showNew = true },
        shape = RoundedCornerShape(50),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
        modifier = Modifier.height(40.dp)
      ) {
        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(t.newDesign, maxLines = 1)
      }
    }

    if (items.isEmpty()) {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(t.noProjects, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Spacer(Modifier.height(10.dp))
          Button(onClick = { showNew = true }, shape = RoundedCornerShape(50)) { Text(t.newDesign) }
        }
      }
    } else {
      LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
        modifier = Modifier.fillMaxSize()
      ) {
        items(items, key = { it.id }) { doc ->
          ProjectCard(
            t = t,
            doc = doc,
            thumb = thumbs[doc.id],
            menuOpen = menuFor == doc.id,
            onOpen = { onOpen(doc.id) },
            onMenu = { menuFor = if (menuFor == doc.id) null else doc.id },
            onRename = { menuFor = null; renameTarget = doc },
            onDuplicate = {
              menuFor = null
              scope.launch {
                withContext(Dispatchers.IO) {
                  val taken = store.list().map { it.name }.toSet()
                  var n = 2
                  while (taken.contains(doc.name + " " + n)) n++
                  store.duplicate(doc, doc.name + " " + n)
                }
                reload()
              }
            },
            onDelete = {
              menuFor = null
              scope.launch {
                withContext(Dispatchers.IO) { store.delete(doc.id) }
                thumbs.remove(doc.id)
                reload()
              }
            }
          )
        }
      }
    }
  }

  if (showNew) {
    NewProjectDialog(
      t = t,
      onDismiss = { showNew = false },
      onCreate = { w, h ->
        showNew = false
        scope.launch {
          val id = withContext(Dispatchers.IO) { AppActions.newDoc(context, w, h) }
          reload()
          onOpen(id)
        }
      },
      onTemplate = {
        showNew = false
        templatePicker.launch("image/*")
      }
    )
  }

  renameTarget?.let { doc ->
    var name by remember(doc.id) { mutableStateOf(doc.name) }
    AlertDialog(
      onDismissRequest = { renameTarget = null },
      title = { Text(t.rename) },
      text = {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(t.name) }, singleLine = true, shape = RoundedCornerShape(12.dp))
      },
      confirmButton = {
        TextButton(onClick = {
          val nextName = name.trim().ifEmpty { doc.name }
          renameTarget = null
          scope.launch {
            withContext(Dispatchers.IO) { store.save(doc.copy(name = nextName)) }
            reload()
          }
        }) { Text(t.save) }
      },
      dismissButton = { TextButton(onClick = { renameTarget = null }) { Text(t.cancel) } }
    )
  }
}

@Composable
private fun ProjectCard(
  t: T,
  doc: Doc,
  thumb: Bitmap?,
  menuOpen: Boolean,
  onOpen: () -> Unit,
  onMenu: () -> Unit,
  onRename: () -> Unit,
  onDuplicate: () -> Unit,
  onDelete: () -> Unit
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 1.dp,
    modifier = Modifier.fillMaxWidth().border(1.dp, Line, RoundedCornerShape(16.dp)).clickable { onOpen() }
  ) {
    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(
        Modifier.size(52.dp).clip(RoundedCornerShape(8.dp))
          .background(Color.White)
          .border(1.dp, Line, RoundedCornerShape(8.dp))
          .padding(2.dp),
        contentAlignment = Alignment.Center
      ) {
        if (thumb != null) {
          Image(
            bitmap = thumb.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)),
            contentScale = ContentScale.Fit
          )
        } else {
          Box(Modifier.size(18.dp).clip(RoundedCornerShape(4.dp)).background(TealSoft))
        }
      }
      Spacer(Modifier.width(12.dp))
      Column(Modifier.weight(1f)) {
        Text(doc.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(
          "${doc.width} × ${doc.height} · ${doc.layers.size} ${t.layersCount}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
      Box {
        IconButton(onClick = onMenu, modifier = Modifier.size(36.dp)) {
          Icon(Icons.Filled.MoreVert, contentDescription = t.more, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenu() }) {
          DropdownMenuItem(text = { Text(t.open) }, onClick = onOpen)
          DropdownMenuItem(text = { Text(t.rename) }, onClick = onRename)
          DropdownMenuItem(text = { Text(t.duplicate) }, onClick = onDuplicate)
          DropdownMenuItem(
            text = { Text(t.delete, color = Color(0xFFDC2626)) },
            onClick = onDelete
          )
        }
      }
    }
  }
}

@Composable
private fun NewProjectDialog(t: T, onDismiss: () -> Unit, onCreate: (Int, Int) -> Unit, onTemplate: () -> Unit) {
  var preset by remember { mutableStateOf(0) }
  var custom by remember { mutableStateOf(false) }
  var w by remember { mutableStateOf("1080") }
  var h by remember { mutableStateOf("1080") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(t.newDesign) },
    text = {
      Column(Modifier.fillMaxWidth()) {
        FlowPresets(preset, custom) { index ->
          custom = false
          preset = index
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          FilterChip(
            selected = custom,
            onClick = { custom = true },
            label = { Text(t.custom, fontSize = 12.sp, maxLines = 1) }
          )
        }
        if (custom) {
          Spacer(Modifier.height(6.dp))
          Row(Modifier.fillMaxWidth()) {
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
          }
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onTemplate) {
          Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(t.fromTemplate)
        }
        Text(t.templateHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    },
    confirmButton = {
      TextButton(onClick = {
        if (custom) {
          val wi = w.toIntOrNull() ?: 1080
          val hi = h.toIntOrNull() ?: 1080
          onCreate(wi, hi)
        } else {
          val size = Presets[preset].second
          onCreate(size.first, size.second)
        }
      }) { Text(t.create) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(t.cancel) } }
  )
}

@Composable
private fun FlowPresets(selected: Int, custom: Boolean, onSelect: (Int) -> Unit) {
  Column {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Presets.take(3).forEachIndexed { i, (label, _) ->
        FilterChip(
          selected = !custom && selected == i,
          onClick = { onSelect(i) },
          label = { Text(label, fontSize = 12.sp) },
          modifier = Modifier.weight(1f)
        )
      }
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Presets.drop(3).forEachIndexed { j, (label, _) ->
        val i = j + 3
        FilterChip(
          selected = !custom && selected == i,
          onClick = { onSelect(i) },
          label = { Text(label, fontSize = 12.sp) },
          modifier = Modifier.weight(1f)
        )
      }
    }
  }
}
