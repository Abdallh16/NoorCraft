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

## Known structural problem: gesture layers claiming each other's touches

Not a bug list. One design fault that keeps producing bugs.

The design card stacks several independent pointer handlers over the same area: the canvas gesture
layer (select, drag, resize, rotate, pan, free draw), the selection pill, and the crop frame. Each
one decides for itself what a touch means, and a handler that is not on top can still claim the
touch stream, because being drawn above something does not stop the thing below from consuming
the movement. `zIndex` fixes what the user sees, not who receives the touch.

Three separate defects in one afternoon came from this, each of which looked like broken wiring:

- the pill's four buttons were laid out and labelled but never received a tap;
- the AI rail slot looked live because the slot itself was not disabled, only the entry in the
  chip list was;
- the crop frame drew with its four handles and never moved, because the canvas gesture layer
  started panning on the first movement of the drag and marked it taken.

The patches so far are local: raise the pill, disable the slot, and stop composing the gesture
layer while the crop frame is up. They work or they are being verified one at a time. They do not
remove the fault.

The fix, when the tool work is finished and the user is not installing every hour: one gesture
layer for the design area that switches behaviour by mode (idle, selected, crop, draw, text edit)
and hands the touch to exactly one of them. Every other handler becomes a passive view. Until
then, treat any new control placed over the canvas as suspect until it is seen responding on a
device.

## Crop: built, disabled, not understood

The crop tool exists in the source and is out of the rail in 0.3.7. It draws a frame over the
document with four handles on the edges, and the handles do not receive touches.

What was ruled out on a device, one attempt each:

- the handles being drawn in the wrong place (they are on the card edges now);
- the canvas gesture layer taking the drag (it is not composed while crop is open);
- the frame sitting in the wrong parent (it is back in the card, and its scale matches the card);
- the app hanging in crop mode (the sheet's buttons respond immediately).

What is observed: with the crop overlay composed, nothing inside the design card receives a touch
at all, and the log inside the handle's drag handler never fires. Outside crop mode the same card
takes taps and drags normally.

That is where it was left, after four attempts. The next person to pick it up should start from
"the overlay's presence blocks the card", not from the frame's geometry, which is now right.
