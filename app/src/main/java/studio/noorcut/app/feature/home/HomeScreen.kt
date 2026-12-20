package studio.noorcut.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import studio.noorcut.app.core.AppActions
import studio.noorcut.app.core.storage.ProjectStore
import studio.noorcut.app.ui.T
import studio.noorcut.app.ui.Teal

@Composable
fun HomeScreen(
  t: T,
  onOpenEditor: (String) -> Unit,
  onProjects: () -> Unit,
  onDiagnostics: () -> Unit,
  onRemoveBg: () -> Unit
) {
  val context = LocalContext.current
  val projects = remember { ProjectStore(context).list().take(3) }

  LazyColumn(
    modifier = Modifier.fillMaxSize().padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    item {
      Column(Modifier.padding(top = 16.dp, bottom = 8.dp)) {
        Text("NoorCraft", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text(
          "استوديو تصميم وصور على الموبايل",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
    item {
      ActionCard(t.createPoster, "تصميم ١٠٨٠×١٠٨٠ + نص عربي", Color(0xFFB45309)) {
        onOpenEditor(AppActions.newDoc(context, 1080, 1080, "بوستر"))
      }
    }
    item {
      ActionCard(t.editPhoto, "ستوري ١٠٨٠×١٩٢٠", Color(0xFF0F766E)) {
        onOpenEditor(AppActions.newDoc(context, 1080, 1920, "ستوري"))
      }
    }
    item {
      ActionCard(t.transparent, "خلفية شفافة PNG", Color(0xFF334155)) {
        val id = AppActions.newDoc(context, 1080, 1080, "شفاف")
        val store = ProjectStore(context)
        store.load(id)?.let { store.save(it.copy(background = 0)) }
        onOpenEditor(id)
      }
    }
    if (projects.isNotEmpty()) {
      item {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text(t.recent, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
          TextButton(onClick = onProjects) { Text(t.projects) }
        }
      }
      items(projects) { doc ->
        Card(modifier = Modifier.fillMaxWidth().clickable { onOpenEditor(doc.id) }, shape = RoundedCornerShape(16.dp)) {
          Column(Modifier.padding(14.dp)) {
            Text(doc.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text("${doc.width} × ${doc.height}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
    }
    item { TextButton(onClick = onDiagnostics, modifier = Modifier.padding(top = 6.dp)) { Text(t.diagnostics) } }
  }
}

@Composable
private fun ActionCard(title: String, subtitle: String, accent: Color, onClick: () -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
  ) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Box(Modifier.size(18.dp).clip(RoundedCornerShape(6.dp)).background(accent))
      }
      Spacer(Modifier.width(14.dp))
      Column {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}
