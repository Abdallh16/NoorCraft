# NoorCut Studio (native Android)

Kotlin + Jetpack Compose, minSdk 24, armeabi-v7a first-class.

## Build
1. JDK 17, Android SDK 34, Gradle 8.7
2. `gradle :app:assembleDebug`
3. `adb install -r app/build/outputs/apk/debug/app-debug.apk`

## What is real in 0.1.0
- Home (Arabic RTL), editor with text/shape/image layers, move/scale/rotate, layer list with visibility/lock/reorder, undo/redo, autosave to project JSON, export PNG/JPEG to MediaStore.
- One renderer (DocRenderer, android.graphics) is used for both the preview and the export, so export cannot drift from the preview.
- ONNX Runtime 1.17.1 packaged; verified it contains armeabi-v7a + arm64-v8a .so.
- Background removal is gated: no model is installed, so the app says so instead of faking a cutout.

## Known limitations (0.1.0)
- No model file bundled yet; OnnxBackgroundRemovalEngine is implemented but unexercised.
- Canvas pinch-zoom/pan of the viewport is not implemented; pinch transforms the selected layer.
- No Room/DataStore yet (project JSON on disk), no .noorcut zip, no batch, no templates, no custom fonts.
- Bottom tool rail label wraps on 1080px width (cosmetic bug).
