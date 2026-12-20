# NoorCraft - source for build 24

- App name: NoorCraft (application id `studio.noorcut.app`)
- Source commit: `69e7206` ("hide the AI card on home, disable the AI background-removal chip until a model ships")
- Build: 24
- versionName 0.1.0, versionCode 1

## What it needs

- JDK 17 (this project is compiled with `jvmTarget = 17`)
- Gradle 8.7. There is no Gradle wrapper in this archive; in Android Studio set
  Settings > Build, Execution, Deployment > Build Tools > Gradle > Use Gradle from:
  "Specified location" and point it at a Gradle 8.7 install, or run `gradle wrapper` once
  with Gradle 8.7 and use the generated wrapper.
- Android SDK Platform 34 and the matching build-tools (compileSdk 34, targetSdk 34, minSdk 24)
- No Google services, no API keys, no accounts. The app is offline by design.
- There is no `local.properties` in this archive on purpose: it holds a machine-specific SDK path.
  Set `ANDROID_HOME` to your SDK, or let Android Studio create `local.properties` when it opens
  the project.

## Build the lite debug APK

From the project root:

    ANDROID_HOME=/path/to/android-sdk JAVA_HOME=/path/to/jdk-17 gradle assembleLiteDebug

The APK lands at:

    app/build/outputs/apk/lite/debug/app-lite-debug.apk

`./gradlew assembleLiteDebug` works too if you generate the wrapper first.

## Flavors

- `lite` (the one shipped to the device): no native inference runtime. This is the build above.
- `full`: adds ONNX Runtime (`com.microsoft.onnxruntime:onnxruntime-android:1.17.1`, pulled from
  Maven at build time) for AI background removal. The engine code is in
  `app/src/full/java/.../OnnxBackgroundRemoval.kt`. It needs a segmentation model file that is not
  included in this archive, and the AI controls are disabled in the UI until one ships.

## Signing

Nothing here is signed with a release key and no keystore is included. Debug builds use the
standard Android debug keystore that Android Studio or Gradle generates locally.

## State of this build

Compile-verified only. It has not been verified running on a device from this machine, so the
things worth checking on a phone are: the text panel scrolling to its last row, a small selection
showing a thin outline with the scale and rotate handles outside the object (and still scaling when
dragged), the three font tabs (English / عربي / خطوطي), the typed مقاس field, and the save sheet
that opens when you tap the project name in the top bar.

`docs/spec-gaps.md` lists what is built and what is not against the master prompt;
`docs/ai-background-removal.md` is the plan for the AI piece.
