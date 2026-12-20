package studio.noorcut.app.core.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer

class OnnxBackgroundRemovalEngine(
  private val model: File,
  private val inputSize: Int = 512
) : BackgroundRemovalEngine {

  override suspend fun removeBackground(src: Bitmap, onStage: (String) -> Unit): Bitmap = withContext(Dispatchers.Default) {
    if (!model.exists()) throw ModelMissingException("model not installed")
    onStage("loading")
    val env = ai.onnxruntime.OrtEnvironment.getEnvironment()
    val opts = ai.onnxruntime.OrtSession.SessionOptions()
    opts.setIntraOpNumThreads(1)
    val session = env.createSession(model.absolutePath, opts)
    try {
      val input = preprocess(src)
      val shape = longArrayOf(1L, 3L, inputSize.toLong(), inputSize.toLong())
      ai.onnxruntime.OnnxTensor.createTensor(env, input, shape).use { tensor ->
        onStage("processing")
        val inputName = session.inputNames.iterator().next()
        session.run(mapOf(inputName to tensor)).use { result ->
          val out = result.get(0) as ai.onnxruntime.OnnxTensor
          val buffer = out.floatBuffer
          val mask = FloatArray(buffer.remaining())
          buffer.get(mask)
          onStage("refining")
          applyMask(src, mask)
        }
      }
    } finally {
      session.close()
      opts.close()
    }
  }

  private fun preprocess(src: Bitmap): FloatBuffer {
    val scaled = Bitmap.createScaledBitmap(src, inputSize, inputSize, true)
    val pixels = IntArray(inputSize * inputSize)
    scaled.getPixels(pixels, 0, inputSize, 0, 0, inputSize, inputSize)
    val buffer = FloatBuffer.allocate(3 * inputSize * inputSize)
    for (c in 0 until 3) {
      for (i in pixels.indices) {
        val p = pixels[i]
        val v = when (c) {
          0 -> (p shr 16) and 0xFF
          1 -> (p shr 8) and 0xFF
          else -> p and 0xFF
        }
        buffer.put(((v / 255f) - 0.5f) / 0.5f)
      }
    }
    buffer.rewind()
    return buffer
  }

  private fun applyMask(src: Bitmap, mask: FloatArray): Bitmap {
    val mw = inputSize
    val mh = inputSize
    val alphaMask = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888)
    val px = IntArray(mw * mh)
    for (i in px.indices) {
      val a = (mask.getOrElse(i) { 0f }.coerceIn(0f, 1f) * 255f).toInt()
      px[i] = (a shl 24) or 0x00FFFFFF
    }
    alphaMask.setPixels(px, 0, mw, 0, 0, mw, mh)
    val scaledMask = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    Canvas(scaledMask).drawBitmap(alphaMask, null, Rect(0, 0, src.width, src.height), Paint(Paint.FILTER_BITMAP_FLAG))

    val w = src.width
    val h = src.height
    val srcPixels = IntArray(w * h)
    val maskPixels = IntArray(w * h)
    src.copy(Bitmap.Config.ARGB_8888, false)?.getPixels(srcPixels, 0, w, 0, 0, w, h)
    scaledMask.getPixels(maskPixels, 0, w, 0, 0, w, h)
    for (i in srcPixels.indices) {
      val a = (maskPixels[i] ushr 24) and 0xFF
      srcPixels[i] = (srcPixels[i] and 0x00FFFFFF) or (a shl 24)
    }
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(srcPixels, 0, w, 0, 0, w, h)
    return out
  }
}
