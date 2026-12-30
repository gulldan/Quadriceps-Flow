# Quadriceps Flow

[English](README.md) · [Русский](README.ru.md) · **简体中文**

**免费的 Android 离线语音输入应用。** 在任意应用中点按悬浮麦克风，说英语或俄语，再点按 ✓，带标点的文字就会出现在光标处。

它是 [Wispr Flow](https://wisprflow.ai/) 的免费替代品，语音识别在手机上完成。无需账号，没有字数限制，应用也没有联网权限。

<p align="center">
<img src="docs/preview/demo.webp" width="300" alt="动画：点按短信输入框后出现麦克风按钮，说出一句话，点按对勾后文字输入到短信中">
<br><em>在 Pixel 9a 上实时录制，语音为合成语音。</em>
</p>

<p align="center">
<img src="docs/preview/recording.png" width="32%" alt="键盘上方的录音面板：取消、波形、四秒计时和完成按钮">
<img src="docs/preview/transcript.png" width="32%" alt="听写的英文消息已插入文本框">
<img src="docs/preview/history.png" width="32%" alt="最近的听写记录和复制按钮">
</p>

*合成语音通过 Galaxy S24 Ultra 的麦克风录入，识别结果未经修改。应用界面提供英语和俄语。*

## 与 Wispr Flow 的区别

| | Quadriceps Flow | Wispr Flow |
| --- | --- | --- |
| 价格 | 免费，无限制 | 免费版有每周额度，或每月 15 美元 |
| 语音识别 | 在手机上 | 在云端 |
| 无网络时 | 可用 | 不可用 |
| 语言 | 英语和俄语 | 100 多种 |
| 去除口头语并改写文字 | 否，按原话输入 | 是 |
| 平台 | Android 10 及更高版本 | Android、iOS、Mac、Windows、Linux |

Wispr Flow 的信息来自其[价格页](https://wisprflow.ai/pricing)、[网站](https://wisprflow.ai/)和[文档](https://docs.wisprflow.ai/)，查阅日期为 2026 年 12 月 30 日。两个项目没有关联。

## 开始听写

1. 打开应用，点按 **Turn on**。阅读无障碍服务可访问的内容，点按 **Agree**，然后在 Android 设置中启用 **Quadriceps Flow**。
2. 允许使用麦克风。
3. 在任意应用中点按文本框，再点按悬浮麦克风。按钮挡住内容时，可以拖动它。
4. 每次最长可说五分钟。点按 **✓** 插入文字，或点按 **✕** 放弃录音。

如果文本框无法接收文字，应用会将其复制到剪贴板。密码框中不会显示按钮。历史记录保留最近 100 条文字和 20 段录音，可以再次复制文字或重新识别录音。

## Galaxy S24 Ultra 上的速度

| 录音 | 识别耗时 |
| --- | ---: |
| 3 秒 | 0.13 秒 |
| 10 秒，英语 | 0.4 秒 |
| 5 分钟，俄语 | 12 秒 |

开始录音时，模型会在 1 到 3 秒内加载，闲置 30 秒后从内存中释放。[模型、准确率与内存测量](docs/recognition.zh-CN.md)

## 隐私

音频、文字和历史记录只保存在应用的私有存储中，不会进入 Android 备份。应用没有分析统计，也不申请联网权限，因此无法建立网络连接。[隐私政策（英文）](PRIVACY.md)

## 构建

需要 Git LFS、JDK 21，以及安装了 `platforms;android-37.2`、`build-tools;37.0.0` 和 `ndk;30.0.16248370` 的 Android SDK。设置 `JAVA_HOME` 和 `ANDROID_HOME`，然后连接 ARM64 手机，或启动 Android 10 及更高版本的 ARM64 模拟器。

```sh
git clone https://github.com/gulldan/Quadriceps-Flow.git
cd Quadriceps-Flow
git lfs install --local
git lfs pull
./gradlew :app:installDebug
```

调试版以 `com.gigaflow.voice.debug` 安装，可与发布版并存。运行测试、lint 检查并构建发布版 APK：

```sh
./gradlew :app:test :app:lintRelease :app:assembleRelease
```

没有上传密钥时，发布版使用你的调试密钥签名。[签名并发布到 Google Play（英文）](docs/google-play.md)

## 技术组成

[GigaAM v4](https://huggingface.co/ai-sage/GigaAM-v4) 识别语音并检测停顿，[ONNX Runtime](https://onnxruntime.ai/) 在 CPU 上运行两个模型，界面使用 Kotlin 和 Jetpack Compose。GigaAM 与 ONNX Runtime 采用 MIT 许可证。
