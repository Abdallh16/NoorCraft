package studio.noorcut.app.core.ai

/** The full flavor carries ONNX Runtime, so it can actually run a segmentation model. */
fun createSegmentationEngine(model: ModelInfo): BackgroundRemovalEngine? = OnnxBackgroundRemoval(model)
