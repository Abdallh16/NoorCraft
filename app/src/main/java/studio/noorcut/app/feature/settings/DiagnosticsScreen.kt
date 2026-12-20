package studio.noorcut.app.feature.settings

import android.os.Build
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
fun DiagnosticsScreen(t: T, onBack: () -> Unit) {
  BackHandler(onBack = onBack)
  val context = LocalContext.current
  val models = remember { ModelManager(File(context.filesDir, "models")).installed() }
  val ortAvailable = remember {
    try {
      Class.forName("ai.onnxruntime.OrtEnvironment")
      true
    } catch (e: Throwable) {
      false
    }
  }
  val abis = remember { Build.SUPPORTED_ABIS.joinToString(", ") }
  val maxMem = remember { Runtime.getRuntime().maxMemory() / (1024 * 1024) }

  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
    TextButton(onClick = onBack) {
      Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t.back, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(4.dp))
      Text(t.projects)
    }
    Text(t.diagnostics, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(12.dp))
    DiagRow("ABI", abis)
    DiagRow("Android API", Build.VERSION.SDK_INT.toString())
    DiagRow("Device", Build.MANUFACTURER + " " + Build.MODEL)
    DiagRow("Heap limit", "$maxMem MB")
    DiagRow("ONNX Runtime", if (ortAvailable) "present" else "missing")
    DiagRow("Models installed", models.size.toString())
    DiagRow("App version", "0.1.0 (1)")
    Spacer(Modifier.height(16.dp))
    Text("لا يتم تسجيل أي صور أو مسارات ملفات هنا.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
private fun DiagRow(label: String, value: String) {
  Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, fontWeight = FontWeight.Medium)
  }
  HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
}
