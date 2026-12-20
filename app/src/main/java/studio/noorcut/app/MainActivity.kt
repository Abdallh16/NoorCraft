package studio.noorcut.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import studio.noorcut.app.core.render.DocRenderer
import studio.noorcut.app.feature.background.RemoveBgScreen
import studio.noorcut.app.feature.editor.EditorScreen
import studio.noorcut.app.feature.projects.ProjectsScreen
import studio.noorcut.app.feature.settings.DiagnosticsScreen
import studio.noorcut.app.ui.Lang
import studio.noorcut.app.ui.NoorCutTheme
import studio.noorcut.app.ui.T

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // fonts load in the background: the first frame must not wait on ten typefaces
    DocRenderer.preloadFontsAsync(applicationContext)
    setContent {
      var screen by remember { mutableStateOf<Screen>(Screen.Projects) }
      val lang = Lang.AR
      val t = remember(lang) { T(lang) }
      NoorCutTheme {
        CompositionLocalProvider(
          LocalLayoutDirection provides if (lang == Lang.AR) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
          Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when (val s = screen) {
              is Screen.Home -> ProjectsScreen(t, onOpen = { screen = Screen.Editor(it) }, onSettings = { screen = Screen.Diagnostics })
              is Screen.Projects -> ProjectsScreen(
                t,
                onOpen = { screen = Screen.Editor(it) },
                onSettings = { screen = Screen.Diagnostics }
              )
              is Screen.Diagnostics -> DiagnosticsScreen(t, onBack = { screen = Screen.Projects })
              is Screen.RemoveBg -> RemoveBgScreen(t, onBack = { screen = Screen.Projects })
              is Screen.Editor -> EditorScreen(
                t,
                s.docId,
                onBack = { screen = Screen.Projects },
                onRemoveBg = { screen = Screen.RemoveBg }
              )
            }
          }
        }
      }
    }
  }
}
