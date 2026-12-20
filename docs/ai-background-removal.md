# AI background removal: plan and constraints

Status: plan only. Nothing in this document is implemented or verified on a device.

## What exists today

- `core/ai/Segmentation.kt`: `ModelManager` scans `files/models/*.onnx` and reports what is
  installed. `BackgroundRemovalEngine` is an interface with no implementation. There is no
  inference code and no bundled model.
- `feature/background/RemoveBgScreen.kt`: shows either "model missing" or the installed model's
  name and size. It cannot cut anything out yet.
- The editor's AI slot runs `onRemoveBg()`, which only opens that screen.
- `app/build.gradle.kts` already carries `com.microsoft.onnxruntime:onnxruntime-android:1.17.1`
  in the `full` flavor, and the artifact is present in the offline Gradle cache.

## The runtime decision

ML Kit Subject Segmentation (one-time model download through Play services, then offline) cannot
be built in this sandbox: the artifact is not in the offline Gradle cache and the build runs
`--offline`. Adding it would need one online build.

What can be built here is ONNX Runtime, which is already a dependency. The same user-facing
behaviour holds: the model file is fetched once, stored in app files, and every later run is
offline. The difference is who supplies the model (us or the user) and that Play services are not
involved.

## Model

- Portrait matting: MODNet (MIT), ~25 MB, 512x512 input, fast on ARMv7 CPU. Person-only, and it
  must not be presented as general object segmentation.
- General foreground: U^2-Net or ISNet (Apache-2.0 variants exist), 320x320 to 1024x1024, heavier;
  expect seconds per image on an ARMv7 J6-class device.
- Ship at most one model in the APK; keep others installable into `files/models` so the APK stays
  small. Record the license next to each model in `models/README`.
- Verify a downloaded model by SHA-256 before use, and never load a model from an untrusted path.

## Pipeline

1. Decode the source image at working resolution, honouring EXIF rotation.
2. Letterbox to the model input size; normalise per model (MODNet: mean 0.5, std 0.5).
3. Run the ORT session on the CPU EP. NNAPI may be attempted first, but ARMv7 must work without
   it. One session per model, reused.
4. Take the alpha output, resize back to the working image, feather the edge by 1-2 px.
5. Apply alpha to a copy of the image, keep the original layer untouched, and add the cutout as a
   new IMAGE layer so it stays undoable.
6. Report progress stages to the UI: load, infer, refine.

## Constraints to respect

- ARMv7 first-class: no assumptions about NNAPI, no float16-only kernels, no 64-bit-only code.
- Memory: cap the working resolution (long side 1600 px) and tile if a model needs a fixed large
  input, so a 2 GB phone does not get killed.
- The spec forbids colour-threshold tricks as the primary algorithm; the ONNX path satisfies that,
  and a threshold fallback must not be shipped as if it were the feature.
- The AI slot's other chips stay disabled placeholders until each has a real engine behind it.

## Open decision

Which model ships first. Portrait matting is small and fast but narrow; general segmentation is
broader but slow on his device. The user's actual use (poster text, product cutouts, portraits)
decides this, and the first real test should be one of his own images.
