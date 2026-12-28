**English** · [Русский](README.ru.md)

# Quadriceps Flow

Dictate a message in Russian without switching keyboards. Tap the floating button, speak, then tap ✓. Flow turns speech into text on your Android phone and inserts it at the cursor, even in airplane mode.

<p align="center">
<img src="docs/preview/recording.png" width="32%" alt="Floating controls with a three-second recording, cancel and finish buttons">
<img src="docs/preview/transcript.png" width="32%" alt="Russian transcript in the text field above the keyboard">
<img src="docs/preview/settings.png" width="32%" alt="Settings for spacing, capitalization and the floating button">
</p>

*“Let’s meet tomorrow at 10 at the park entrance.” Flow transcribed a synthetic voice sample on an Android emulator. The history contains sample messages.*

[GigaAM v3](https://github.com/salute-developers/GigaAM) runs on the device through [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx). Recognition starts when you finish recording.

## Try a short dictation

Allow microphone access and enable **Quadriceps Flow — голосовой ввод** in Android accessibility settings. The service reads the active field to place text and draws an accessibility overlay. It does not need a separate permission to draw over other apps. Try the field on the main screen first.

| State | What happens |
| --- | --- |
| Ready | Focus a text field to open the keyboard. Tap the floating button. The service hides the button for fields Android marks as passwords. |
| Recording | A waveform and timer appear. Say “открой гит хаб”. Tap ✓ to finish or ✕ to cancel. Recordings are limited to five minutes. |
| Processing | The model decodes the clip. The [correction dictionary](app/src/main/java/com/gigaflow/voice/dictation/BrandCorrector.kt) maps forms such as `гит хаб` to `GitHub`. Check the text at the cursor before sending it. |

## Where audio and text go

- **Recordings.** The app saves up to 20 mono WAV files in its private `filesDir/recordings/` directory, including clips that failed recognition. [Audio storage](app/src/main/java/com/gigaflow/voice/data/AudioStore.kt)
- **History.** [DataStore](app/src/main/java/com/gigaflow/voice/data/HistoryStore.kt) retains up to 100 recent entries. An older transcript can outlive its recording. In **Недавнее** (Recent), use **Ещё → Удалить** to remove one entry and its remaining audio, or **Очистить** to clear entries and recordings. Cumulative usage counters remain.
- **Clipboard.** [Text insertion](app/src/main/java/com/gigaflow/voice/overlay/TextInserter.kt) tries direct editing first. If the field rejects it, the app puts the transcript on the clipboard and requests a paste. With no suitable field, you can paste it manually. Copying or successfully re-transcribing a history item also writes to the system clipboard. Clearing history does not erase clipboard contents or text already inserted in another app.

## Build and install

Use JDK 17+, Android SDK platform 37 and an ARM64 device or emulator running Android 10 or later (API 29+). Set `JAVA_HOME` and `ANDROID_HOME`.

```bash
git clone https://github.com/gulldan/Quadriceps-Flow.git
cd Quadriceps-Flow
```

The [Android library](app/libs/sherpa-onnx-1.13.2.aar) is included. The model is excluded from Git. Place [these four model files](https://github.com/gulldan/asrcpp-gigaam/tree/e2926128768497e728c54160a33d34779d4e873c/models/sherpa-onnx-nemo-transducer-punct-giga-am-v3-russian-2025-12-16) under the repository root before building. Use the actual ONNX files if downloading through Git LFS.

```text
models/sherpa-onnx-nemo-transducer-punct-giga-am-v3-russian-2025-12-16/
├── encoder.int8.onnx
├── decoder.onnx
├── joiner.onnx
└── tokens.txt
```

Connect the device with USB debugging enabled or start an ARM64 emulator.

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:installDebug
```

The [recognizer](app/src/main/java/com/gigaflow/voice/asr/AsrEngine.kt) looks for a complete copy under `getExternalFilesDir(null)/models/sherpa-onnx-nemo-transducer-punct-giga-am-v3-russian-2025-12-16/` first, then uses the APK assets. The model takes about 220 MB and the original APK was about 258 MB. The release configuration uses a debug signing key. Use your own release signing setup before distributing builds.

## Implementation

Flow sometimes inserted the field’s placeholder text into a dictated message. I [fixed the insertion logic](https://github.com/gulldan/Quadriceps-Flow/commit/6abb045cc97c8cec12a30c9c28f435c62e7ad746) and made Flow release the speech recognizer when idle.

- [Dictation controller](app/src/main/java/com/gigaflow/voice/dictation/DictationController.kt) coordinates recording, recognition, insertion and retries. The NeMo transducer uses 16 kHz audio, 64 features and greedy decoding.
- [App configuration](app/build.gradle.kts) sets `com.gigaflow.voice`, target SDK 36, `arm64-v8a` and uncompressed ONNX assets. [Build versions](gradle/libs.versions.toml) include AGP 9.2.1, Kotlin 2.4.0 and Compose BOM 2026.05.01. The [Gradle wrapper](gradle/wrapper/gradle-wrapper.properties) uses 9.5.1.
- One Samsung device took roughly 150–270 ms to recognize a few seconds of audio in the original test. Timing depends on the phone, clip and model state.
