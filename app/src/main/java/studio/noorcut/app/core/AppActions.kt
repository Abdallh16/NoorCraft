package studio.noorcut.app.core

import android.content.Context
import android.net.Uri
import studio.noorcut.app.core.model.Doc
import studio.noorcut.app.core.model.LayerKind
import studio.noorcut.app.core.model.LayerModel
import studio.noorcut.app.core.storage.ProjectStore
import java.util.UUID

object AppActions {
  fun newDoc(context: Context, width: Int, height: Int, name: String = "NoorCraft"): String {
    val store = ProjectStore(context)
    val id = store.newId()
    store.save(Doc(id = id, name = name, width = width, height = height))
    return id
  }

  /** A picture used as a template: it becomes a locked background layer and the canvas takes its aspect. */
  fun newDocFromTemplate(context: Context, uri: Uri, name: String = "NoorCraft"): String? {
    val store = ProjectStore(context)
    val id = store.newId()
    val props = store.importAsset(id, uri) ?: return null
    val width = 1080
    val height = (width.toFloat() * props.height.toFloat() / props.width.toFloat()).toInt().coerceIn(1, 8192)
    val layer = LayerModel(
      id = UUID.randomUUID().toString(),
      kind = LayerKind.BACKGROUND,
      name = "القالب",
      locked = true,
      image = props
    )
    store.save(Doc(id = id, name = name, width = width, height = height, layers = listOf(layer)))
    return id
  }
}
