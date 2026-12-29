package studio.noorcut.app.core.storage

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.serialization.json.Json
import studio.noorcut.app.core.model.Doc
import studio.noorcut.app.core.model.ImageProps
import java.io.File
import java.util.UUID

class ProjectStore(private val context: Context) {

  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

  val root: File get() = File(context.filesDir, "projects").apply { mkdirs() }

  fun dirFor(id: String): File = File(root, id).apply { mkdirs() }

  fun assetsDir(id: String): File = assetsDirParent(id).apply { mkdirs() }

  private fun assetsDirParent(id: String): File = File(dirFor(id), "assets")

  fun newId(): String = UUID.randomUUID().toString()

  /** A cached preview of the project, so the projects screen never shows an empty box. */
  fun thumbFile(id: String): File = File(File(dirFor(id), "previews"), "thumb.png")

  fun loadThumb(id: String): android.graphics.Bitmap? = try {
    val f = thumbFile(id)
    if (!f.exists() || f.length() == 0L) null else android.graphics.BitmapFactory.decodeFile(f.absolutePath)
  } catch (t: Throwable) {
    android.util.Log.e("NCRAFT", "thumb read failed for $id: ${t.javaClass.simpleName}: ${t.message}")
    null
  }

  fun saveThumb(id: String, bmp: android.graphics.Bitmap) {
    try {
      val f = thumbFile(id)
      f.parentFile?.mkdirs()
      f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
    } catch (t: Throwable) {
      // a preview that never lands is invisible; say why instead of swallowing it
      android.util.Log.e("NCRAFT", "thumb write failed for $id: ${t.javaClass.simpleName}: ${t.message}")
    }
  }

  fun save(doc: Doc): Boolean = try {
    val dir = dirFor(doc.id)
    val target = File(dir, "project.json")
    val tmp = File(dir, "project.json.tmp")
    tmp.writeText(json.encodeToString(Doc.serializer(), doc.copy(updatedAt = System.currentTimeMillis())))
    if (target.exists()) target.delete()
    tmp.renameTo(target)
    thumbFile(doc.id).delete()
  } catch (t: Throwable) {
    false
  }

  fun load(id: String): Doc? = try {
    val f = File(dirFor(id), "project.json")
    if (!f.exists()) null else migrate(json.decodeFromString(Doc.serializer(), f.readText()))
  } catch (t: Throwable) {
    null
  }

  /** Schema 1 measured a shape's height against the canvas width. From schema 2 it is measured
   *  against the canvas height, so an old document's heights are converted on load. */
  private fun migrate(doc: Doc): Doc {
    if (doc.schema >= 2) return doc
    val ratio = doc.width.toFloat() / doc.height.toFloat()
    val layers = doc.layers.map { l ->
      val sh = l.shape
      if (sh != null && sh.h > 0f) l.copy(shape = sh.copy(h = sh.h * ratio)) else l
    }
    return doc.copy(layers = layers, schema = 2)
  }

  fun list(): List<Doc> {
    val out = ArrayList<Doc>()
    root.listFiles()?.forEach { dir ->
      if (dir.isDirectory) {
        val f = File(dir, "project.json")
        if (f.exists()) {
          try {
            out.add(migrate(json.decodeFromString(Doc.serializer(), f.readText())))
          } catch (_: Throwable) {
          }
        }
      }
    }
    return out.sortedByDescending { it.updatedAt }
  }

  fun delete(id: String): Boolean = try {
    File(root, id).deleteRecursively()
  } catch (t: Throwable) {
    false
  }

  /** Duplicates a project together with its assets folder so images never break in the copy. */
  fun duplicate(src: Doc, newName: String): Doc? = try {
    val newId = newId()
    val srcAssets = assetsDirParent(src.id)
    if (srcAssets.exists() && srcAssets.isDirectory) {
      val dstAssets = assetsDir(newId)
      srcAssets.listFiles()?.forEach { f ->
        if (f.isFile) {
          f.copyTo(File(dstAssets, f.name), overwrite = true)
        }
      }
    }
    val copy = src.copy(
      id = newId,
      name = newName.trim().ifEmpty { src.name },
      updatedAt = System.currentTimeMillis()
    )
    if (save(copy)) copy else {
      delete(newId)
      null
    }
  } catch (_: Throwable) {
    null
  }

  fun importAsset(docId: String, uri: Uri): ImageProps? = try {
    val resolver = context.contentResolver
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    if (opts.outWidth <= 0 || opts.outHeight <= 0) null
    else {
      val assetId = "img_" + UUID.randomUUID().toString().take(8) + ".jpg"
      val target = File(assetsDir(docId), assetId)
      resolver.openInputStream(uri)?.use { input ->
        target.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
      }
      if (target.length() > 0) {
        val rot = readExifRotation(target)
        val w = if (rot == 90 || rot == 270) opts.outHeight else opts.outWidth
        val h = if (rot == 90 || rot == 270) opts.outWidth else opts.outHeight
        ImageProps(assetId = assetId, width = w, height = h)
      } else null
    }
  } catch (t: Throwable) {
    null
  }

  private fun readExifRotation(file: File): Int = try {
    val exif = android.media.ExifInterface(file.absolutePath)
    when (exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)) {
      android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
      android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
      android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
      else -> 0
    }
  } catch (_: Throwable) {
    0
  }
}
