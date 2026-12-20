package studio.noorcut.app.core.ai

import android.graphics.Bitmap
import java.io.File

/** Lite build: no inference runtime packaged; the UI says so instead of pretending. */
class OnnxBackgroundRemovalEngine(
  private val model: File,
  private val inputSize: Int = 512
) : BackgroundRemovalEngine {
  override suspend fun removeBackground(src: Bitmap, onStage: (String) -> Unit): Bitmap {
    throw ModelMissingException("this build has no inference runtime")
  }
}
