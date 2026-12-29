package studio.noorcut.app.core.model

import kotlinx.serialization.Serializable

@Serializable
data class LayerTransform(
  val x: Float = 0f,
  val y: Float = 0f,
  val scale: Float = 1f,
  val rotation: Float = 0f,
  val flipX: Boolean = false,
  val flipY: Boolean = false
)

@Serializable
enum class LayerKind { TEXT, SHAPE, IMAGE, BACKGROUND, DRAWING }

@Serializable
data class DrawPoint(
  val x: Float = 0f,
  val y: Float = 0f
)

@Serializable
data class DrawStroke(
  val points: List<DrawPoint> = emptyList(),
  val color: Int = 0xFF0F172A.toInt(),
  val width: Float = 10f
)

@Serializable
data class DrawingProps(
  val strokes: List<DrawStroke> = emptyList()
)

/** Style for one character range inside a text layer. Ranges are UTF-16 offsets into the
 *  layer's text, so Arabic shaping and the RTL run order are untouched: the platform
 *  layout engine still sees one continuous string. */
@Serializable
data class TextSpan(
  val start: Int = 0,
  val end: Int = 0,
  val color: Int = 0,
  val weight: Int = 0,   // 0 = inherit, 1 = bold, 2 = regular
  val size: Float = 0f   // 0 = inherit, otherwise a multiplier of the layer size
)

@Serializable
data class TextProps(
  val text: String = "",
  val fontSize: Float = 40f,
  val color: Int = 0xFF1F2933.toInt(),
  val bold: Boolean = true,
  val align: Int = 1,
  val boxWidth: Float = 0.8f,
  val lineSpacing: Float = 1.08f,
  val stroke: Float = 0f,
  val strokeColor: Int = 0xFF0F172A.toInt(),
  val fontFamily: String = "system",
  val letterSpacing: Float = 0f,
  val shadow: Float = 0f,
  val shadowBlur: Float = 0.5f,
  val shadowDy: Float = 0.5f,
  val shadowColor: Int = 0xFF000000.toInt(),
  // dark plate behind the text block so a caption stays readable on a photo (0 = off)
  val scrim: Float = 0f,
  val scrimColor: Int = 0xFF0B1220.toInt(),
  // line system: justify every line but the last, and a ramp across the lines
  val justify: Boolean = false,
  val sizeGradient: Float = 0f,   // -1 .. 1, first line small to last line big and the reverse
  val leadGradient: Float = 0f,   // -1 .. 1, tight leading at the top to airy at the bottom
  // price/menu rows: the last word of each line is pushed to a tab stop and a leader fills the gap
  val leader: Int = 0,            // 0 none, 1 dots, 2 rule
  val tab: Float = 0.42f,         // where the tab stop sits across the text box
  val spans: List<TextSpan> = emptyList()
)

@Serializable
data class ShapeProps(
  val shape: String = "rect",
  val fill: Int = 0xFF0F766E.toInt(),
  val corner: Float = 32f,
  val size: Float = 0.35f,
  val stroke: Float = 0f,
  val strokeColor: Int = 0xFF0F172A.toInt(),
  val gradient: Int = 0,
  val pattern: String = "",
  // independent width/height as a fraction of canvas width; 0 falls back to size
  val w: Float = 0f,
  val h: Float = 0f,
  val label: String = "",
  val labelSize: Float = 0f,
  val labelColor: Int = 0xFFFFFFFF.toInt(),
  val labelBold: Boolean = true,
  val labelFont: String = "tajawal",
  val imageAsset: String = "",
  val imageScale: Float = 1f,
  val imageDx: Float = 0f,
  val imageDy: Float = 0f,
  val labelAlign: Int = 1,   // 0 = top, 1 = middle, 2 = bottom
  val labelPad: Float = 0f,  // fraction of the shape height kept clear above and below the label
  val shadow: Float = 0f,
  val shadowBlur: Float = 0.5f,
  val shadowDy: Float = 0.5f,
  // filter stack for the photo inside the shape; neutral defaults keep old projects unchanged
  val brightness: Float = 1f,
  val contrast: Float = 1f,
  val saturation: Float = 1f,
  val grayscale: Float = 0f,
  val sepia: Float = 0f,
  val warmth: Float = 0f,
  val fade: Float = 0f
)

@Serializable
data class EraseStroke(
  val points: List<DrawPoint> = emptyList(),
  val width: Float = 0.08f
)

@Serializable
data class ImageProps(
  val assetId: String = "",
  val width: Int = 0,
  val height: Int = 0,
  // filter stack, neutral at these defaults so old projects render unchanged
  val brightness: Float = 1f,   // 0.4 .. 1.8
  val contrast: Float = 1f,     // 0.4 .. 2.0
  val saturation: Float = 1f,   // 0 .. 2
  val grayscale: Float = 0f,    // 0 .. 1
  val sepia: Float = 0f,        // 0 .. 1
  val warmth: Float = 0f,       // -1 (cool) .. 1 (warm)
  val fade: Float = 0f,         // 0 .. 1, lifts the blacks like a print
  val eraseStrokes: List<EraseStroke> = emptyList()
)

@Serializable
data class LayerModel(
  val id: String,
  val kind: LayerKind,
  val name: String = "",
  val visible: Boolean = true,
  val locked: Boolean = false,
  val opacity: Float = 1f,
  val groupId: String? = null,
  val blendMode: String = "normal",
  val transform: LayerTransform = LayerTransform(),
  val text: TextProps? = null,
  val shape: ShapeProps? = null,
  val image: ImageProps? = null,
  val drawing: DrawingProps? = null
)

@Serializable
data class Doc(
  val id: String,
  val name: String = "NoorCraft",
  val width: Int = 1080,
  val height: Int = 1080,
  val background: Int = 0xFFFFFFFF.toInt(),
  /** Optional second colour for a gradient background; 0 keeps the background solid. */
  val background2: Int = 0,
  val backgroundAngle: Float = 135f,
  /** Colours this design has actually used, newest first; travels with the project. */
  val palette: List<Int> = emptyList(),
  val layers: List<LayerModel> = emptyList(),
  /** Layers a crop left outside the smaller canvas. They are not a mistake the user made, so the
   *  out-of-bounds banner stays quiet about them until he moves one himself. */
  val cropMuted: List<String> = emptyList(),
  val updatedAt: Long = 0L,
  val schema: Int = 1
)
