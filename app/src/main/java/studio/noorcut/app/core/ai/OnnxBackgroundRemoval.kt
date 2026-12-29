package studio.noorcut.app.core.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer

/**
 * Saliency-based cutout with ONNX Runtime. Works with the usual general segmentation exports
 * (u2net / u2netp / isnet family): 1x3xHxW float input normalised with ImageNet stats, one
 * saliency channel out. The model file is supplied by ModelManager; nothing is downloaded here.
 */
class OnnxBackgroundRemoval(private val model: ModelInfo) : BackgroundRemovalEngine {

  override suspend fun removeBackground(src: Bitmap, onStage: (String) -> Unit): Bitmap =
    withContext(Dispatchers.Default) {
      onStage("load")
      val env = OrtEnvironment.getEnvironment()
      val opts = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
      val session = env.createSession(model.file.absolutePath, opts)
      try {
        val size = model.inputSize.coerceIn(64, 1024)
        onStage("prepare")
        val scaled = Bitmap.createScaledBitmap(src, size, size, true)
        val pixels = IntArray(size * size)
        scaled.getPixels(pixels, 0, size, 0, 0, size, size)
        val plane = size * size
        val chw = FloatArray(3 * plane)
        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = floatArrayOf(0.229f, 0.224f, 0.225f)
        for (i in 0 until plane) {
          val p = pixels[i]
          chw[i] = (((p shr 16) and 0xFF) / 255f - mean[0]) / std[0]
          chw[plane + i] = (((p shr 8) and 0xFF) / 255f - mean[1]) / std[1]
          chw[2 * plane + i] = ((p and 0xFF) / 255f - mean[2]) / std[2]
        }

        onStage("infer")
        val tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(chw), longArrayOf(1, 3, size.toLong(), size.toLong()))
        val result = session.run(mapOf(session.inputNames.first() to tensor))
        val flat = FloatArray(plane)
        try {
          flatten(result[0].value, flat)
        } finally {
          result.close()
          tensor.close()
        }

        // a saliency map is not calibrated: stretch it before it becomes alpha
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        for (v in flat) {
          if (v < lo) lo = v
          if (v > hi) hi = v
        }
        val span = (hi - lo).takeIf { it > 1e-6f } ?: 1f
        onStage("refine")
        val maskSmall = IntArray(plane)
        for (i in 0 until plane) {
          val a = (((flat[i] - lo) / span).coerceIn(0f, 1f) * 255f).toInt()
          maskSmall[i] = (a shl 24) or 0x00FFFFFF
        }
        val mask = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        mask.setPixels(maskSmall, 0, size, 0, 0, size, size)
        val maskFull = Bitmap.createScaledBitmap(mask, src.width, src.height, true)

        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width
        val h = out.height
        val srcPx = IntArray(w * h)
        val maskPx = IntArray(w * h)
        out.getPixels(srcPx, 0, w, 0, 0, w, h)
        maskFull.getPixels(maskPx, 0, w, 0, 0, w, h)
        for (i in srcPx.indices) {
          val m = (maskPx[i] ushr 24) and 0xFF
          val a = ((srcPx[i] ushr 24) and 0xFF) * m / 255
          srcPx[i] = (a shl 24) or (srcPx[i] and 0x00FFFFFF)
        }
        out.setPixels(srcPx, 0, w, 0, 0, w, h)
        mask.recycle()
        maskFull.recycle()
        if (scaled !== src) scaled.recycle()
        onStage("done")
        out
      } finally {
        session.close()
      }
    }

  private fun flatten(value: Any?, out: FloatArray) {
    var i = 0
    fun walk(v: Any?) {
      when (v) {
        is FloatArray -> for (f in v) { if (i < out.size) out[i++] = f }
        is Array<*> -> for (e in v) walk(e)
        is Float -> if (i < out.size) out[i++] = v
      }
    }
    walk(value)
  }
}
