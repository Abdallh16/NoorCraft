package studio.noorcut.app.feature.background

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import studio.noorcut.app.core.ai.ModelManager
import studio.noorcut.app.ui.T
import java.io.File

@Composable
fun RemoveBgScreen(t: T, onBack: () -> Unit) {
  BackHandler(onBack = onBack)
  val context = LocalContext.current
  val models = remember { ModelManager(File(context.filesDir, "models")).installed() }

  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
    TextButton(onClick = onBack) {
      Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t.back, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(4.dp))
      Text(t.projects)
    }
    Text(t.removeBg, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(14.dp))
    if (models.isEmpty()) {
      Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
          Text(t.modelMissing, fontWeight = FontWeight.SemiBold)
          Spacer(Modifier.height(6.dp))
          Text(t.modelMissingBody, style = MaterialTheme.typography.bodyMedium)
        }
      }
    } else {
      Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
          Text("موديل متثبت: " + models.first().id, fontWeight = FontWeight.SemiBold)
          Text("${models.first().file.length() / (1024 * 1024)} MB", style = MaterialTheme.typography.bodySmall)
        }
      }
    }
  }
}
