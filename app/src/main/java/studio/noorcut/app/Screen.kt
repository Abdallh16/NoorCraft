package studio.noorcut.app

sealed class Screen {
  data object Home : Screen()
  data object Projects : Screen()
  data object Diagnostics : Screen()
  data object RemoveBg : Screen()
  data class Editor(val docId: String) : Screen()
}
