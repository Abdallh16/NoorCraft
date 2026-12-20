package studio.noorcut.app.core.ai

/** The lite flavor ships no native runtime, so no model can run in it. */
@Suppress("UNUSED_PARAMETER")
fun createSegmentationEngine(model: ModelInfo): BackgroundRemovalEngine? = null
