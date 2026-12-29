package studio.noorcut.app.core.ai

/** Carries ONNX Runtime, so it can run a segmentation model when installed. */
fun createSegmentationEngine(model: ModelInfo): BackgroundRemovalEngine? = OnnxBackgroundRemoval(model)
