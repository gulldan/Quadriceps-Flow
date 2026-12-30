# Android 端语音识别

[English](recognition.md) · [Русский](recognition.ru.md) · **简体中文**

## 内置模型

APK 内置两个在 CPU 上运行的 ONNX 模型。模型权重采用 MIT 许可证。[模型目录](../app/src/main/assets/gigaam-v4-ctc) · [许可证](../app/src/main/assets/gigaam-v4-ctc/LICENSE)

- `ctc.int8.onnx` 接收 16 kHz 单声道 PCM 音频，输出带标点的 UTF-8 文本。文件的 SHA-256 为 `d6f7af6d83272f2be3e11d45537efb1030a25b62e7598ed3f7a9e3a94729459c`。[配套 C++ 项目的导出脚本](https://github.com/gulldan/asrcpp-gigaam/blob/e2926128768497e728c54160a33d34779d4e873c/scripts/export-gigaam-v4.py)
- `vad.onnx` 以 8 位格式存储编码器的卷积和矩阵权重，文件大小为 1,725,803 字节（1.65 MiB）。它以 10 秒为窗口，每 40 毫秒输出一次语音概率。文件的 SHA-256 为 `7347cada056000b94b2b34262578d9706d9627c5d9023c06bb9a514dd91abcec`。运行 `uv run scripts/export-gigaam-vad.py` 即可重新导出模型，并将输出与 PyTorch 的结果核对。[GigaAM 原始权重](https://huggingface.co/ai-sage/GigaAM-v4/tree/5b81216afa29c8b5a1a3e64c424c8416e18c1e5b)

识别器每次处理最长 30 秒的语音。空闲 30 秒后，应用会释放两个模型。要在调试版中测试其他模型，请将同名文件放入应用外部文件目录下的 `models/gigaam-v4-ctc/`。调试版还支持通过 adb 识别 WAV 文件。[adb 命令示例](../app/src/debug/java/com/gigaflow/voice/debug/DebugTranscribeReceiver.kt)

插入文字前，应用会通过词典还原俄语听写中的常见品牌名，例如将“гит хаб”写为“GitHub”。词典也会修正模型混用两种字母写出的名称，例如“Teleграм”。1.3 版使用 Kotlin 2.5.0、Android Gradle Plugin 9.5.3 和 ONNX Runtime 1.32.0。[纠错词典](../app/src/main/java/com/gigaflow/voice/dictation/BrandCorrector.kt) · [依赖版本](../gradle/libs.versions.toml)

## Android 测试结果

### Galaxy S24 Ultra 上的速度

1.3 版，Android 17，模型预热后将 WAV 文件直接传给识别器。加载两个模型耗时 1.0–2.7 秒。范围为多次运行的结果，五分钟的文件只运行了一次。

| 录音 | 耗时 |
| --- | ---: |
| 英语或俄语，约 3 秒 | 126–133 毫秒 |
| 英语，10.4 秒 | 376–420 毫秒 |
| 俄语，12.7 秒 | 459–482 毫秒 |
| 俄语，5 分钟 | 11,969 毫秒 |

识别五分钟文件时，进程私有内存（匿名内存与交换）峰值为 698 MiB。模型释放且应用界面关闭后，进程 PSS 为 43 MiB。

### Galaxy S24 Ultra 的内存占用

在 Android 17 上，同一进程连续完成三轮测试，每轮识别两段五分钟录音。每轮空闲 33 秒后，1.2 版的进程 PSS 为 329–331 MiB，1.2.1 版为 65–66 MiB。两版在三轮测试中测得的最高 PSS 分别为 754 MiB 和 752 MiB。空闲 30 秒后，应用关闭两个 ONNX 会话，并将本地堆中未使用的内存页归还给 Android。[Android 内存测量方法](https://developer.android.com/tools/dumpsys#meminfo)

### 模拟器配置

测试在 Apple M4 Max 上的 Android 16 ARM64 模拟器中进行，模拟器配置了四个虚拟 CPU。计时在模型预热后开始。手机硬件和宿主机负载都会影响耗时。

### GigaAM v3 与 v4

两版交替运行，每个模型在每段录音上运行 12 次，表中为中位数。v3 对应提交 `6abb045`。此轮测试的 v4 使用原始 FP32 检测器，耗时包括语音活动检测。随后在宿主机高负载下重复了测试。

| 俄语录音 | v3 | v4 含 VAD | 高负载下的 v3 | 高负载下的 v4 含 VAD |
| --- | ---: | ---: | ---: | ---: |
| 合成听写，3.02 秒 | 98.5 ms | 80.5 ms | 184 ms | 186 ms |
| 真人朗读，11.29 秒 | 272 ms | 225.5 ms | 683 ms | 756.5 ms |

### 语音活动检测器

发布版使用编码器权重为 8 位的 GigaAM VAD。所有方案均在单独的测试包中运行，使用相同的 GigaAM v4 CTC 识别器、分段规则和阈值（起点 0.50，终点 0.35）。各方案在同一段 11.29 秒的录音上运行 24 次，表中为中位数。总耗时包括语音活动检测、识别和文本解码。

| 检测器 | 大小（MiB） | VAD（ms） | 总耗时（ms） | 原始录音 WER（%） | 加噪录音 WER（%） | 背景误触发数（共 50 段） |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| GigaAM VAD，原始 FP32 | 7.73 | 49.22 | 175.07 | 2.46 | 10.87 | 2 |
| GigaAM，精简位置表 | 5.35 | 49.16 | 175.24 | 2.46 | 10.87 | 2 |
| **GigaAM，8 位权重（APK 内置）** | 1.65 | 48.23 | 174.34 | 2.46 | 10.87 | 2 |
| Silero VAD 6.3 | 1.19 | 19.89 | 145.91 | 2.53 | 11.21 | 8 |
| FireRedVAD | 2.51 | 21.58 | 146.44 | 3.42 | 17.57 | 16 |
| TEN VAD | 0.52 | 23.39 | 149.34 | 3.76 | 13.88 | 38 |

词错误率（WER）为替换、删除和插入的词数之和除以参考文本的总词数。我们使用同一组 80 段俄语录音，分别测试原始录音和以 0 dB 信噪比混入环境声的录音。最后一列表示检测器将纯背景声送入识别器的次数，每个 ESC-50 类别取一段。[FLEURS 语音语料](https://huggingface.co/datasets/google/fleurs) · [ESC-50 环境声](https://github.com/karolpiczak/ESC-50)

两个精简版 GigaAM 都只保留每个窗口用到的 250 帧位置表。无损版本在全部 250 种输出长度上得到的语音概率均与原版逐位一致。8 位版本还将矩阵和卷积权重以 8 位格式存储，计算时还原为 FP32。表中大小包括各检测器额外需要的原生库。Sber 还在更大的测试集上将各模型的语音召回率统一为 95%，比较了它们的表现。[Sber 评测文章，图 15–17](https://habr.com/ru/companies/sberbank/articles/1112846/)

[返回 README](../README.zh-CN.md)
