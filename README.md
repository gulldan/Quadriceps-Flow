# Quadriceps Flow — on-device voice typing for Android

A floating bubble over any app → tap → dictate → the recognized text is inserted into
the focused field. Speech recognition runs **fully on-device**
([GigaAM v3](https://github.com/salute-developers/GigaAM) — a NeMo transducer with
punctuation) via [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx); no audio leaves
the device.

The architecture mirrors Wispr Flow on Android: it is **not a keyboard (IME)** but a
floating overlay backed by an Accessibility Service.

## How it works

- **`FlowAccessibilityService`** is the only system integration point: it draws the
  bubble (`TYPE_ACCESSIBILITY_OVERLAY` — no "draw over other apps" permission needed),
  shows it while the keyboard is up, hides it in password fields, and inserts text
  (`ACTION_SET_TEXT` honoring the cursor → `ACTION_PASTE` → clipboard fallback).
- **Flow**: tap → recording pill `✕ | waveform | timer | ✓` → `✓` → recognition →
  insert. `✕` cancels. Recording is capped at 5 minutes. There is no streaming — the
  whole clip is sent to the model at once.
- **History**: each dictation's audio is stored (WAV, last 20); every entry has a
  "Copy" action and a menu with "Re-transcribe" / "Delete".

## Structure

```
app/src/main/java/com/quadricepsflow/voice/
├── QuadricepsFlowApp.kt    # composition root (manual DI)
├── MainActivity.kt         # screen: try field, settings, history
├── asr/                    # AsrEngine (sherpa-onnx) + AudioRecorder
├── dictation/              # DictationController, TranscriptFormatter, BrandCorrector
├── overlay/                # AccessibilityService, overlay window, text insertion
├── ui/                     # Compose / Material 3
└── data/                   # DataStore (settings, history) + AudioStore (unit-tested)
```

> Package id `com.quadricepsflow.voice`, display name "Quadriceps Flow".

## Model

Loaded from `models/sherpa-onnx-nemo-transducer-punct-giga-am-v3-russian-2025-12-16/`
(bundled as uncompressed assets; **not committed to git** — `encoder.int8.onnx` is 214 MB,
over GitHub's 100 MB limit). Config: `nemo_transducer`, `greedy_search`, 16 kHz,
feature_dim 64. APK ≈ 258 MB (model ≈ 220 MB).

## Correction

Recognized text is post-processed before insertion by **`BrandCorrector`** (always on,
<1 ms): a curated dictionary that restores English brand/tech names the ASR writes in
Cyrillic (`гит хаб` → `GitHub`, `гугл хром` → `Google Chrome`). Extend it via its
`DICTIONARY`.

## Build

Requires a JDK (17+) and the Android SDK; point `JAVA_HOME` and `ANDROID_HOME` at them.

```bash
./gradlew :app:testDebugUnitTest   # unit tests
./gradlew :app:installDebug        # build + install
```

Stack: AGP 9.2.1, Gradle 9.5.1, Kotlin 2.4.0, Compose BOM 2026.05.01, compileSdk 37,
targetSdk 36, minSdk 29, sherpa-onnx 1.13.2 (AAR in `app/libs/`). ABI: arm64-v8a only.

Tested on a Samsung device: a few seconds of speech is recognized in ~150–270 ms
on-device.
