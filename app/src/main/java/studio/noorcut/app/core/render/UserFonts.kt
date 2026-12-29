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

  /** Registers an already-extracted font file under [label]. Returns the key, or null. */
  private fun register(context: Context, src: File, label: String, ext: String): String? {
    if (src.length() < 1000) return null
    val okTypeface = try {
      android.graphics.Typeface.createFromFile(src) != null
    } catch (_: Throwable) {
      false
    }
    if (!okTypeface) return null
    val hash = (label.hashCode() and 0x7FFFFFFF).toString(36)
    val ascii = label.replace(Regex("[^A-Za-z0-9._-]"), "").take(20).lowercase()
    val slug = if (ascii.isNotEmpty()) "${ascii}_$hash" else "font_$hash"
    val safe = "$slug.$ext"
    val dest = File(dir(context), safe)
    try {
      src.inputStream().use { input -> dest.outputStream().use { out -> input.copyTo(out) } }
    } catch (_: Throwable) {
      return null
    }
    val key = "user:$slug"
    fonts = fonts.filterNot { it.first == key } + Triple(key, label, safe)
    save(context)
    return key
  }

  /**
   * A zip of fonts. Every .ttf/.otf/.ttc anywhere inside is taken, nested folders included,
   * and registered under the family name read from the font itself rather than the file name.
   * Anything that is not a font is skipped. Returns the labels that landed; an empty list means
   * the archive held nothing usable, which the caller says out loud instead of failing quietly.
   */
  fun importArchive(context: Context, uri: Uri): List<String> {
    val added = mutableListOf<String>()
    val tmpDir = File(context.cacheDir, "fontzip").apply { mkdirs() }
    try {
      context.contentResolver.openInputStream(uri)?.use { raw ->
        java.util.zip.ZipInputStream(raw.buffered()).use { zip ->
          var entry = zip.nextEntry
          var guard = 0
          while (entry != null && guard < 500) {
            guard++
            val name = entry.name
            val lower = name.lowercase()
            val isFont = !entry.isDirectory && !name.contains("__MACOSX") &&
              (lower.endsWith(".ttf") || lower.endsWith(".otf") || lower.endsWith(".ttc"))
            if (isFont) {
              val ext = lower.substringAfterLast('.')
              val tmp = File(tmpDir, "in_$guard.$ext")
              val wrote = try {
                tmp.outputStream().use { out -> zip.copyTo(out, 16 * 1024 * 1024) }
                true
              } catch (_: Throwable) {
                false
              }
              if (wrote) {
                val label = familyName(tmp) ?: name.substringAfterLast('/').substringBeforeLast('.')
                if (register(context, tmp, label.ifBlank { "font_$guard" }, ext) != null) added += label
                tmp.delete()
              }
            }
            zip.closeEntry()
            entry = zip.nextEntry
          }
        }
      }
    } catch (_: Throwable) {
    }
    tmpDir.deleteRecursively()
    return added
  }

  /** The family name from the font's own name table (nameID 1), UTF-16BE Windows or Mac Roman. */
  private fun familyName(file: File): String? = try {
    java.io.RandomAccessFile(file, "r").use { raf ->
      if (raf.length() < 12) return null
      val tag = ByteArray(4).also { raf.readFully(it) }
      if (String(tag) == "ttcf") return null   // a collection: fall back to the file name
      raf.seek(4)
      val numTables = readU16(raf)
      var nameOffset = -1L
      var nameLength = 0
      raf.seek(12)
      val rec = ByteArray(16)
      for (i in 0 until numTables) {
        raf.readFully(rec)
        if (String(rec, 0, 4) == "name") {
          nameOffset = readU32(rec, 8)
          nameLength = readU32(rec, 12).toInt()
          break
        }
      }
      if (nameOffset < 0) return null
      raf.seek(nameOffset)
      val header = ByteArray(6)
      raf.readFully(header)
      val count = ((header[2].toInt() and 0xFF) shl 8) or (header[3].toInt() and 0xFF)
      val stringOffset = ((header[4].toInt() and 0xFF) shl 8) or (header[5].toInt() and 0xFF)
      val strings = ByteArray(nameLength)
      raf.seek(nameOffset)
      raf.readFully(strings, 0, minOf(nameLength, strings.size))
      var best: String? = null
      val r = ByteArray(12)
      for (i in 0 until count) {
        val at = 6 + i * 12
        if (at + 12 > strings.size) break
        System.arraycopy(strings, at, r, 0, 12)
        val platform = ((r[0].toInt() and 0xFF) shl 8) or (r[1].toInt() and 0xFF)
        val nameId = ((r[6].toInt() and 0xFF) shl 8) or (r[7].toInt() and 0xFF)
        if (nameId != 1) continue
        val len = ((r[8].toInt() and 0xFF) shl 8) or (r[9].toInt() and 0xFF)
        val off = ((r[10].toInt() and 0xFF) shl 8) or (r[11].toInt() and 0xFF)
        val start = stringOffset + off
        if (start + len > strings.size) continue
        val text = if (platform == 3) {
          String(strings, start, len, Charsets.UTF_16BE)
        } else if (platform == 1) {
          String(strings, start, len, Charsets.ISO_8859_1)
        } else continue
        if (text.isNotBlank() && (best == null || platform == 3)) best = text.trim()
        if (platform == 3 && text.isNotBlank()) break
      }
      best
    }
  } catch (_: Throwable) {
    null
  }

  private fun readU16(raf: java.io.RandomAccessFile): Int {
    val b = ByteArray(2); raf.readFully(b)
    return ((b[0].toInt() and 0xFF) shl 8) or (b[1].toInt() and 0xFF)
  }

  private fun readU32(b: ByteArray, at: Int): Long =
    ((b[at].toLong() and 0xFF) shl 24) or ((b[at + 1].toLong() and 0xFF) shl 16) or
      ((b[at + 2].toLong() and 0xFF) shl 8) or (b[at + 3].toLong() and 0xFF)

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
