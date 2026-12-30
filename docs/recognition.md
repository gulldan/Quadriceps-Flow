# Speech recognition on Android

**English** · [Русский](recognition.ru.md) · [简体中文](recognition.zh-CN.md)

## Bundled models

The APK contains two ONNX graphs that run on the CPU. The weights use the MIT license. [Model directory](../app/src/main/assets/gigaam-v4-ctc) · [License](../app/src/main/assets/gigaam-v4-ctc/LICENSE)

- `ctc.int8.onnx` takes 16 kHz mono PCM and returns formatted UTF-8 text. Its SHA-256 is `d6f7af6d83272f2be3e11d45537efb1030a25b62e7598ed3f7a9e3a94729459c`. [Companion C++ project’s export](https://github.com/gulldan/asrcpp-gigaam/blob/e2926128768497e728c54160a33d34779d4e873c/scripts/export-gigaam-v4.py)
- `vad.onnx` stores its encoder’s convolution and matrix weights in 8 bits and occupies 1,725,803 bytes (1.65 MiB). It returns a speech probability every 40 ms, using 10-second windows. Its SHA-256 is `7347cada056000b94b2b34262578d9706d9627c5d9023c06bb9a514dd91abcec`. Run `uv run scripts/export-gigaam-vad.py` to rebuild the graph and check it against PyTorch. [GigaAM checkpoint](https://huggingface.co/ai-sage/GigaAM-v4/tree/5b81216afa29c8b5a1a3e64c424c8416e18c1e5b)

The recognizer processes speech in segments of up to 30 seconds. After 30 seconds of inactivity the app releases both models. To test a different graph in a debug build, place it under `models/gigaam-v4-ctc/` in the app’s external files directory using the bundled filename. They can also transcribe a WAV file through adb. [Debug receiver and command](../app/src/debug/java/com/gigaflow/voice/debug/DebugTranscribeReceiver.kt)

Before insertion, a dictionary restores common brand names in Russian dictation, such as “гит хаб” → “GitHub”. It also fixes names the model writes in two alphabets, such as “Teleграм”. Version 1.3 uses Kotlin 2.5.0, Android Gradle Plugin 9.5.3 and ONNX Runtime 1.32.0. [Correction dictionary](../app/src/main/java/com/gigaflow/voice/dictation/BrandCorrector.kt) · [Dependency versions](../gradle/libs.versions.toml)

## Android measurements

### Speed on a Galaxy S24 Ultra

Version 1.3, Android 17, WAV files passed straight to the recognizer after model warm-up. Loading both models took 1.0–2.7 s. Each range covers repeated runs; the five-minute file ran once.

| Recording | Time |
| --- | ---: |
| English or Russian, about 3 s | 126–133 ms |
| English, 10.4 s | 376–420 ms |
| Russian, 12.7 s | 459–482 ms |
| Russian, 5 min | 11,969 ms |

During the five-minute file, private memory (anonymous plus swap) peaked at 698 MiB. After the models were released, process PSS was 43 MiB with the app screen closed.

### Memory on a Galaxy S24 Ultra

On Android 17, each of three cycles processed two five-minute recordings in the same process. After 33 seconds of idle time, process PSS was 329–331 MiB in 1.2 and 65–66 MiB in 1.2.1. The highest sampled PSS during the cycles was 754 MiB and 752 MiB, respectively. When the 30-second idle timeout expires, the app closes both ONNX sessions and returns unused native heap pages to Android. [Android memory measurements](https://developer.android.com/tools/dumpsys#meminfo)

### Emulator setup

Tests ran on an Android 16 ARM64 emulator with four virtual CPUs on an Apple M4 Max. The measurements cover recognition after model warm-up. Phone hardware and host load affect the timings.

### GigaAM v3 and v4

Medians of 12 alternating runs per model and recording. The v3 build was `6abb045`. These v4 runs used the original FP32 detector and include its processing time. The comparison was repeated under heavy host load.

| Russian recording | v3 | v4 + VAD | v3 under load | v4 + VAD under load |
| --- | ---: | ---: | ---: | ---: |
| Synthesized dictation, 3.02 s | 98.5 ms | 80.5 ms | 184 ms | 186 ms |
| Read speech, 11.29 s | 272 ms | 225.5 ms | 683 ms | 756.5 ms |

### Voice activity detectors

The release bundles the GigaAM VAD with 8-bit encoder weights. A separate build compared all variants with the same GigaAM v4 CTC recognizer, segmentation rules and thresholds (0.50 to start, 0.35 to end). Times are medians of 24 runs per detector on the same 11.29-second recording. Total time includes detection, recognition and decoding.

| Detector | Size (MiB) | VAD (ms) | Total (ms) | Clean WER (%) | Noisy WER (%) | Background triggers (of 50) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| GigaAM VAD, original FP32 | 7.73 | 49.22 | 175.07 | 2.46 | 10.87 | 2 |
| GigaAM, trimmed table | 5.35 | 49.16 | 175.24 | 2.46 | 10.87 | 2 |
| **GigaAM, 8-bit weights (bundled)** | 1.65 | 48.23 | 174.34 | 2.46 | 10.87 | 2 |
| Silero VAD 6.3 | 1.19 | 19.89 | 145.91 | 2.53 | 11.21 | 8 |
| FireRedVAD | 2.51 | 21.58 | 146.44 | 3.42 | 17.57 | 16 |
| TEN VAD | 0.52 | 23.39 | 149.34 | 3.76 | 13.88 | 38 |

Word error rate (WER) counts substitutions, deletions and insertions per reference word. We tested the same 80 Russian utterances clean and mixed with environmental noise at 0 dB. For the background column, we counted clips that sent any audio to the recognizer, one clip per ESC-50 class. [FLEURS recordings](https://huggingface.co/datasets/google/fleurs) · [ESC-50 sounds](https://github.com/karolpiczak/ESC-50)

The smaller GigaAM exports trim its position table to the 250 frames used per window. The lossless export gave bit-identical probabilities at all 250 possible output lengths. The 8-bit export also packs the learned matrix and convolution weights and expands them to FP32 for inference. The Android sizes include each detector’s additional native libraries. Sber published a larger background comparison at a matched speech recall of 95%. [Sber’s evaluation, figures 15–17](https://habr.com/ru/companies/sberbank/articles/1112846/)

[Back to the README](../README.md)
