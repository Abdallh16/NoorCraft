package studio.noorcut.app.core.render

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/** Fonts the user brings in from their own device. They live in the app's private storage
 *  and are reloaded at every start, so an imported font behaves exactly like a bundled one. */
object UserFonts {
  private const val DIR = "fonts"
  private const val INDEX = "index.txt"

  /** key -> label, in import order. Key is "user:<slug>". */
  @Volatile
  var fonts: List<Triple<String, String, String>> = emptyList()
    private set

  fun dir(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

  private fun indexFile(context: Context) = File(dir(context), INDEX)

  fun load(context: Context) {
    val f = indexFile(context)
    fonts = if (!f.exists()) emptyList() else f.readLines().mapNotNull { line ->
      val p = line.split('|')
      if (p.size >= 3 && p[0].isNotBlank()) Triple(p[0], p[1], p[2]) else null
    }
  }

  private fun save(context: Context) {
    indexFile(context).writeText(fonts.joinToString("\n") { "${it.first}|${it.second}|${it.third}" })
  }

  /** Copies the picked font in and registers it. Returns the family key, or null if unreadable. */
  fun import(context: Context, uri: Uri): String? {
    val original = displayName(context, uri) ?: "font_${System.currentTimeMillis()}.ttf"
    val ext = original.substringAfterLast('.', "ttf").lowercase().let {
      if (it == "otf" || it == "ttf") it else "ttf"
    }
    val baseName = original.substringBeforeLast('.')
    val hash = (original.hashCode() and 0x7FFFFFFF).toString(36)
    val ascii = baseName.replace(Regex("[^A-Za-z0-9._-]"), "").take(20).lowercase()
    val slug = if (ascii.isNotEmpty()) "${ascii}_$hash" else "font_$hash"
    val safe = "$slug.$ext"
    val dest = File(dir(context), safe)
    val ok = try {
      context.contentResolver.openInputStream(uri)?.use { input ->
        dest.outputStream().use { out -> input.copyTo(out) }
      } != null
    } catch (_: Throwable) {
      false
    }
    val validTypeface = ok && dest.length() >= 1000 && try {
      android.graphics.Typeface.createFromFile(dest) != null
    } catch (_: Throwable) {
      false
    }
    if (!validTypeface) {
      dest.delete()
      return null
    }
    val key = "user:$slug"
    val label = baseName.ifBlank { slug }
    fonts = fonts.filterNot { it.first == key } + Triple(key, label, safe)
    save(context)
    return key
  }

  private fun displayName(context: Context, uri: Uri): String? =
    try {
      context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (i >= 0 && c.moveToFirst()) c.getString(i) else null
      }
    } catch (_: Throwable) {
      null
    }
}
