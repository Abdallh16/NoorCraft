package studio.noorcut.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import android.graphics.Color as AndroidColor

val Ivory = Color(0xFFF7F3EC)
val PanelWhite = Color(0xFFFFFFFF)
val Charcoal = Color(0xFF1F2933)
val Teal = Color(0xFF0F766E)
val TealSoft = Color(0xFFCCFBF1)
val Muted = Color(0xFF6B7280)
val Sand = Color(0xFFF1ECE3)
val Line = Color(0xFFDDD5C7)
// The chrome borrows one colour from the artwork instead of imposing a house colour.
// Only lightness is corrected, so the hue stays the design's own; a design with no hue
// at all (white, grey, black) has nothing to borrow and keeps the app's own hue.
fun accentFor(dominant: Int): Color {
  val hsv = FloatArray(3)
  AndroidColor.colorToHSV(dominant, hsv)
  var h = hsv[0]; var sat = hsv[1]; var v = hsv[2]
  if (sat < 0.12f) { h = 174.4f; sat = 0.62f }
  if (sat < 0.35f) sat = 0.5f
  if (v > 0.66f) v = 0.66f
  if (v < 0.34f) v = 0.4f
  return Color(AndroidColor.HSVToColor(floatArrayOf(h, sat, v)))
}

private val LightColors = lightColorScheme(
  primary = Teal,
  onPrimary = Color.White,
  primaryContainer = TealSoft,
  onPrimaryContainer = Color(0xFF0B3B36),
  secondary = Color(0xFFB45309),
  onSecondary = Color.White,
  background = Ivory,
  onBackground = Charcoal,
  surface = PanelWhite,
  onSurface = Charcoal,
  surfaceVariant = Sand,
  onSurfaceVariant = Color(0xFF4B5563),
  outline = Line
)

private val DarkColors = darkColorScheme(
  primary = Color(0xFF5EEAD4),
  onPrimary = Color(0xFF00201C),
  primaryContainer = Color(0xFF115E59),
  onPrimaryContainer = Color(0xFFCCFBF1),
  background = Color(0xFF14181C),
  onBackground = Color(0xFFE6E8EB),
  surface = Color(0xFF1C2126),
  onSurface = Color(0xFFE6E8EB),
  surfaceVariant = Color(0xFF262C33),
  onSurfaceVariant = Color(0xFF9AA3AD),
  outline = Color(0xFF39414A)
)

@Composable
// The light theme is the designed one. Dark mode is not designed yet, so the app does not follow
// the system setting: a half-styled dark theme reads as unfinished, which is worse than no dark mode.
fun NoorCutTheme(dark: Boolean = false, content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
