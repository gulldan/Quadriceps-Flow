# Quadriceps Flow

**English** · [Русский](README.ru.md) · [简体中文](README.zh-CN.md)

**Free voice typing for Android that works offline.** Tap the floating microphone in any app, speak English or Russian, and tap ✓. The text appears at the cursor, with punctuation.

It is a free alternative to [Wispr Flow](https://wisprflow.ai/) that recognizes speech on your phone. There is no account, no word limit and no internet permission.

<p align="center">
<img src="docs/preview/demo.webp" width="300" alt="Animation: a tap on a message field shows the microphone button, a sentence is spoken, a tap on the check mark types it into the message">
<br><em>Recorded in real time on a Pixel 9a with synthetic speech.</em>
</p>

<p align="center">
<img src="docs/preview/recording.png" width="32%" alt="Recording panel above the keyboard: cancel, waveform, four-second timer and the finish button">
<img src="docs/preview/transcript.png" width="32%" alt="The dictated English message inserted into the text field">
<img src="docs/preview/history.png" width="32%" alt="History of recent dictations with a Copy button">
</p>

*Synthetic speech dictated through the microphone of a Galaxy S24 Ultra. The transcripts are unedited.*

## How it differs from Wispr Flow

| | Quadriceps Flow | Wispr Flow |
| --- | --- | --- |
| Price | Free, no limits | Free with a weekly allowance, or $15 a month |
| Speech recognition | On the phone | In the cloud |
| Without internet | Works | Does not work |
| Languages | English and Russian | 100+ |
| Removes filler words and rewrites text | No, it types what you say | Yes |
| Platforms | Android 10 and later | Android, iOS, Mac, Windows, Linux |

Wispr Flow details come from its [pricing page](https://wisprflow.ai/pricing), [website](https://wisprflow.ai/) and [documentation](https://docs.wisprflow.ai/) as of 30 December 2026. The two projects are not affiliated.

## Dictate

1. Open the app and tap **Turn on**. Read what the accessibility service can access, tap **Agree**, then switch on **Quadriceps Flow** in Android settings.
2. Allow the microphone.
3. Tap a text field in any app, then the floating microphone. Drag the button if it covers something.
4. Speak for up to five minutes. Tap **✓** to insert the text or **✕** to discard the recording.

If a field refuses the text, the app copies it to the clipboard. The button stays hidden in password fields. History keeps the last 100 texts and 20 recordings, so you can copy a text again or repeat the recognition.

## Speed on a Galaxy S24 Ultra

| Recording | Recognition time |
| --- | ---: |
| 3 seconds | 0.13 s |
| 10 seconds, English | 0.4 s |
| 5 minutes, Russian | 12 s |

The model loads in 1 to 3 seconds when you start recording and leaves memory after 30 seconds without use. [Models, accuracy and memory measurements](docs/recognition.md)

## Privacy

Audio, texts and history stay in the app’s private storage and are excluded from Android backups. The app has no analytics and cannot open a network connection, because it does not request the internet permission. [Privacy policy](PRIVACY.md)

## Build

You need Git LFS, JDK 21 and the Android SDK with `platforms;android-37.2`, `build-tools;37.0.0` and `ndk;30.0.16248370`. Set `JAVA_HOME` and `ANDROID_HOME`, then connect an ARM64 phone or start an ARM64 emulator with Android 10 or later.

```sh
git clone https://github.com/gulldan/Quadriceps-Flow.git
cd Quadriceps-Flow
git lfs install --local
git lfs pull
./gradlew :app:installDebug
```

The debug build installs next to the release build as `com.gigaflow.voice.debug`. To run the tests and lint checks and build a release APK:

```sh
./gradlew :app:test :app:lintRelease :app:assembleRelease
```

Without an upload key, release builds are signed with your debug key. [Signing and publishing on Google Play](docs/google-play.md)

## Built with

[GigaAM v4](https://huggingface.co/ai-sage/GigaAM-v4) recognizes speech and detects pauses, [ONNX Runtime](https://onnxruntime.ai/) runs both models on the CPU, and the interface uses Kotlin and Jetpack Compose. GigaAM and ONNX Runtime use the MIT license.
