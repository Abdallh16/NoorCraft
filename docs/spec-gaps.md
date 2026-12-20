# Spec coverage: what is built, what is not

Snapshot of the app against the master prompt, taken from the code on the day it was written.
"Built" means the code exists and compiles; almost nothing here has been verified on a device
since the emulator became unusable, so treat the built column as unverified.

## Built and exercised in earlier builds

- Editor canvas with a non-destructive layer list, undo/redo with step counters, autosave
  (debounced, atomic temp file + rename, saved/unsaved state in the top bar). Spec 11, 5.
- Text layer with font family, bold, alignment, size, colour, shadow (blur, offset), outline and
  outline colour, text background, size gradient, justification, leader connectors, per-selection
  styling. Spec 6, largely.
- Shape layer: rect/round/ellipse/triangle/star/line/polygon, corner radius, gradient, patterns,
  text inside the shape, image inside the shape with filters, repeat grid. Spec 7.
- Image layer with filter stack (brightness, contrast, saturation, grayscale, sepia, warmth, fade).
  Spec 9 partially.
- Layers panel: reorder, lock, hide, multi-select, group/ungroup, align, distribute.
- Export to gallery with size presets, PNG/JPG and transparent background. Spec 12 partially.
- Projects screen: list, thumbnails, rename, duplicate, delete, new project.
- Six-slot rail, sub-strips, contextual pill, unified panel sheets.

## Not built

- Project file format: no .noorcut ZIP container, no assets/ or previews/ inside a project, no
  archive validation or migration beyond the schema-2 shape-height fix. Spec 11.
- AI background removal: engine written behind an interface in the full flavor, no model file, no
  UI path, chip disabled. Spec 4.
- Bulk background removal. Spec 13.
- Blend modes: no blend mode on any layer. Spec 8.
- Quality modes (Compatibility / Balanced / High Quality): the export dialog has size and format
  only, no memory-aware quality tier. Spec 3.
- Free drawing: the chip exists and is disabled; there is no DrawingLayer. Spec 5, 7.
- Subject cutout layer, foreground overlay layer, watermark layer, gradient background layer.
  Spec 5.
- Retouching, background replacement, bokeh behind a subject, manual mask correction. Spec 9.
- Subject-aware text placement (text behind or in front of a subject). Spec 6, 9.
- Template browser and asset packs: the elements library exists, templates do not. Spec 10.
- Accessibility pass: content descriptions are partial, no dynamic type or contrast audit.
  Spec 14.
