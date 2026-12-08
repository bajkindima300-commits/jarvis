# Upstream import and build audit

## Source
- Imported from: https://github.com/tokenarc/open-jarvis
- Upstream branch: `main`
- Upstream tree: `04873998933830ce582018fe4664ebce5ec64d2f`
- Upstream license: MIT (see `LICENSE`)
- Imported into this repository as a baseline; changes are being made on `jarvis/mi-note-10-lite-offline`.

## Important: upstream is not build-ready
The source tree has a public upstream report documenting 354 Kotlin compile errors across 33 source files, in addition to missing build configuration:
https://github.com/tokenarc/open-jarvis/issues/3

Known config gaps from that report:
- no Gradle wrapper files
- no `gradle.properties` enabling AndroidX
- missing XML Material Components dependency

This branch adds `gradle.properties`, adds `com.google.android.material:material:1.11.0`, and includes a GitHub Actions build workflow using Gradle 8.5. These changes address only the reported configuration gaps. They do **not** claim that the Kotlin compilation errors are fixed.

## Product-specific gaps to address
- The current model manager changes UI state to Loaded without invoking an inference runtime. A real local LLM backend still needs to be integrated.
- The current STT engine uses Android `SpeechRecognizer`; offline operation is not guaranteed.
- The current TTS engine selects `Locale.US`, not Russian.
- There is no verified always-on Russian wake-word detector for «Джарвис».
- The manifest does not declare a microphone foreground service; background microphone operation must be implemented within Android 12+ restrictions and tested on MIUI 13.

## Target device
Xiaomi Mi Note 10 Lite, Android 12 / MIUI 13, Snapdragon 730G, 6 GB RAM.

## Build status
Not yet verified. CI is intended to expose the remaining compile failures; no APK should be considered available until a clean build succeeds.
