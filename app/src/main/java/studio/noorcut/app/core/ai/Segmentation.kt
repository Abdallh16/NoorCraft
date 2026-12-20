package studio.noorcut.app.core.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer

data class ModelInfo(
  val id: String,
  val file: File,
  val inputSize: Int,
  val license: String
)

class ModelManager(private val dir: File) {
  fun installed(): List<ModelInfo> {
    dir.mkdirs()
    return dir.listFiles { f -> f.isFile && f.extension.equals("onnx", true) }
      ?.map { ModelInfo(id = it.nameWithoutExtension, file = it, inputSize = 512, license = "see models/README") }
      ?: emptyList()
  }

  fun hasModel(): Boolean = installed().isNotEmpty()
}

interface BackgroundRemovalEngine {
  suspend fun removeBackground(src: Bitmap, onStage: (String) -> Unit): Bitmap
}

class ModelMissingException(message: String) : Exception(message)
