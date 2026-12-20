# 设备端 AI 自动拍照 · 语音引导与重复面拦截

> - 日期：2026-12-20
> - 需求：AI 识别的录入页加入语音引导与交互；取景框内端侧判定 OK 自动拍照；自动引导下一面；检测重复面避免对同一面反复拍。
> - 用户确认：① 端侧实时判定（ML Kit 中文 OCR + 画质/稳定度，6 面拍完仍走现有云端 AI 一次识别）；② 语音引导 + 可点重听（系统 TTS 即时播报，配「手动拍照 / 跳过这面 / 重听」，不做语音口令）。
> - 依赖：CameraX 1.3.4（core/camera2/lifecycle/view）、ML Kit `text-recognition-chinese:16.0.1`（bundled，可离线，不依赖 Google Play 服务）；系统 `TextToSpeech`。

---

## 1. 交互流程（横屏录入页）

```
点「开始拍照识别」→ 进入实时取景（左侧卡片 300dp）→ 语音：请把药盒的正面放进框里，拿稳一点，会自动拍照
  ↓ 每 ~200ms 端侧评估一帧（取景框 ROI）
  ├─ 不达标：框线变橙、提示条+语音按具体原因纠正（太暗/反光/晃动/模糊/太空白/没看到字）
  ├─ 连续 3 帧达标（~0.6s）：框线变绿「很好，保持不动…」→ 自动 ImageCapture 拍照
  │     → 转正/压缩/算 dHash → 与已拍各面比对
  │        ├─ 重复：暂停自动拍，框线橙 + 语音「这一面和刚才拍的第 N 面很像…」→「仍然拍 / 翻到下一面」
  │        └─ 新面：收下照片 → 当前面推进到下一面 → 语音「第 N 面拍好了，请翻到背面，放进框里」
  ├─ 6 面处理完（拍下或跳过）：自动退出取景 → 语音「6 面都拍好了，正在帮您识别，请稍等」→ 云端一次识别
  └─ 识别成功：语音「信息已经填好，请核对药名和有效期」；失败：保留照片，「重新识别 / 重新拍摄」+ 语音提示
```

兜底：任意时刻可点「手动拍照」（绕过画质判定，仍做重复检测）、「跳过这面」、「重听」；左上「← 主页」退出并停止语音。

## 2. 端侧「判定 OK」口径（`domain/capture`，纯 JVM 可单测）

对取景框 ROI 亮度平面计算 5 项归一化指标，由 `AutoCaptureJudge` 聚合：

| 指标 | 计算 | 默认合格线 | 不达标提示 |
|---|---|---|---|
| 亮度 `brightness` | 均值 / 255 | 0.20 – 0.93 | 这里有点暗 / 反光太强 |
| 稳定度 `stability` | 与上一帧 32×24 块均值网格的平均差，1=完全静止 | ≥ 0.72 | 请拿稳手机，不要晃动 |
| 清晰度 `sharpness` | 平均 \|拉普拉斯\| / 255 | ≥ 0.030 | 画面有点糊，请拿稳或靠近一点 |
| 细节 `detail` | 明显边缘采样点占比（相邻灰度差之和 ≥ 48） | ≥ 0.025 | 框里太空白，请把药盒放进框里 |
| 文字覆盖 `textCoverage` | ML Kit 中文 OCR 文本块面积 / ROI 面积（约 300ms 一次） | ≥ 0.015 | 请把药盒有字的一面朝上，放进框里 |

- 判定顺序：太暗 → 反光 → 晃动 → 模糊 → 太空白 → 没看到字；任一不合格清零连续达标计数。
- 连续 `requiredGoodFrames = 3` 帧达标触发 `CaptureRequest`（采样间隔 200ms ≈ 0.6s）。
- 语音防打扰：同一问题连续出现 2 帧才播报一次，换问题或恢复后复位；换面后有 650ms 稳定期（只刷新 OCR 不判帧），避免旧覆盖率误报。
- 阈值集中在 `CaptureConfig`，真机首次联调若偏严/偏松只改这一处；任何情况下都可「手动拍照」兜底。

## 3. 重复面拦截

- 每条指南（ROI 比例 16%–84% 宽、14%–62% 高，与屏幕引导框对齐）→ 经 `RoiGeometry` 旋转映射从横屏传感器 Y 平面裁剪 → 转灰度 90×45 → `ImageFingerprint.dhash` 得 64 位差分感知哈希。
- 拍照后同样对转正照片的 ROI 算 dHash；与已拍各面 `hammingDistance ≤ 12`（64 位中 ≤19%）判为重复。
- 重复时不丢当前面、不覆盖旧面：暂停自动拍照，语音与字幕说明「和刚才拍的第 N 面很像」，等用户选择：
  - **仍然拍**：以 `allowDuplicate = true` 直接重拍并收下（白底药盒不同面本来就长得像时用）；
  - **翻到下一面**：跳过当前面推进（不保存）。
- 空白/无字面哈希可能相近，所以采用「拦截 + 一键覆盖」而不是硬拒绝，避免把真正另一面永久挡住。

## 4. 分层实现

| 层 | 文件 | 职责 |
|---|---|---|
| domain | `model/MedicineFace.kt` | 六面顺序与中文标签（正面→背面→左侧→右侧→顶面→底面） |
| domain | `capture/CaptureModels.kt` `FrameSampler.kt` `AutoCaptureJudge.kt` | 帧指标、合格判定与连续帧状态机（纯 Kotlin） |
| domain | `capture/ImageFingerprint.kt` `RoiGeometry.kt` | dHash/汉明距离、屏幕 ROI ↔ 传感器旋转映射 |
| presentation | `speech/VoiceGuide.kt` | 语音引导端口（app 层注入 TTS 实现） |
| presentation | `EntryViewModel.kt` | 采集状态机：`capturedFaces`/`currentFace`/`guidance`/`frameHint`/`frameTone`/`captureRequest`/`duplicate`；自动推进、重复拦截、完成自动识别、语音文案与防打扰 |
| presentation | `EntryScreen.kt` | 取景卡片叠层：压暗 + 引导框（白/绿/橙）+ 面/进度胶囊 + 实时提示 + 控制按钮（手动拍照 / 跳过这面 / 重听；重复态 仍然拍 / 翻到下一面）；`viewfinder` 插槽接收 app 层相机组件 |
| app | `camera/AutoCaptureViewfinder.kt` | CameraX 预览 + ImageAnalysis（ROI 裁剪、节流 OCR、采样回传）+ ImageCapture（拍照回调） |
| app | `camera/FrameRoi.kt` `PhotoProcessor.kt` | Y 平面旋转裁剪、JPEG 转正/≤2048/≤8MB、ROI dHash |
| presentation | `speech/GuidanceSpeech.kt` | 全部播报文案单一来源（29 句固定短句 + 动态句构造）；改动需同步预渲染脚本并重跑 |
| app | `speech/AssetVoiceGuide.kt` + `speech/SystemTtsVoiceGuide.kt` + `di/SpeechPlayerModule.kt` | 优先播放 `assets/voice/*.m4a` 预渲染短句（MediaPlayer 本地即播）；未收录文案/资源失败退回系统 TTS（异步初始化、只保留最新待播、静默降级）；Hilt 绑定 |
| app | `MainActivity.kt` | 移除系统相机 `TakePicture`/`FileProvider` 拍照链路；向 EntryScreen 注入 `AutoCaptureViewfinder` |

说明：`takePicture` 使用 `ImageCapture.OnImageCapturedCallback` 内存回调，不再落盘临时文件（隐私最小化）；压缩/指纹放分析线程，结果回主线程。

## 4.1 语音方案：预渲染短句为主，系统 TTS 兜底

取景引导是 29 句封闭短句（各面起句、拍好承接、6 类取景问题、5 类重复拦截、固定提示/错误），
不需要在手机上实时跑 TTS 模型，也不依赖各 ROM 自带语音引擎：

- **资产**：`device/app/src/main/assets/voice/*.m4a`（AAC-LC 48kbps 22.05kHz 单声道，29 句合计约 1.1MB）+ `manifest.json`（文案 → 文件）；`app/build.gradle.kts` 对 `m4a` 设 `noCompress`，`AssetVoiceGuide` 用 `AssetFileDescriptor#openFd` 直接读取，不落临时文件。
- **播放**：`AssetVoiceGuide`（`VoiceGuide` 主实现）按文案精确匹配，`MediaPlayer` 同步 prepare 后即播（单段 <80KB，延迟毫秒级）；`interrupt=true` 打断并清空队列，`false` 顺序排队；播报前停掉系统 TTS，避免双重声音。
- **兜底**：未收录文案（如云端识别失败原因等动态错误）或 manifest/资源异常时自动退回 `SystemTtsVoiceGuide`，任何情况下不哑火；manifest 损坏时整表降级。
- **文案单一来源**：`GuidanceSpeech.kt` 构造全部播报句；`GuidanceSpeechTest` 锁定 29 句去重、关键句原文、以及每一句都能在 `assets/voice/manifest.json` 中找到并对应存在的音频文件（文案漂移会直接测试失败）。
- **重渲染脚本**：`device/scripts/prerender_voice_guidance.py`
  - 当前仓库资产由 macOS 自带中文语音生成（占位音源，环境受限未能在本机装成 MLX 推理栈）：
    `python3 device/scripts/prerender_voice_guidance.py --engine say --voice Tingting --rate 165`
  - 换开源 **Qwen3-TTS**（Apache-2.0，经 mlx-audio 在 Apple Silicon 本机离线合成，预置音色无需克隆真人）：
    ```bash
    uv venv .venv-tts && uv pip install --python .venv-tts/bin/python mlx-audio
    HF_ENDPOINT=https://hf-mirror.com .venv-tts/bin/python device/scripts/prerender_voice_guidance.py \
      --engine qwen3 --model mlx-community/Qwen3-TTS-12Hz-0.6B-CustomVoice-8bit \
      --speaker Vivian --instruct "温暖亲切的普通话女声，像家人一样耐心，语速偏慢"
    ```
  - 脚本重写 29 个 m4a 与 manifest.json；`--engine qwen3` 路径按 mlx-audio Qwen3-TTS 文档实现，本仓库构建环境网络受限未实跑，首次使用请核对 `mlx_audio` 版本 API。
- **识别结果页的动态朗读**（药名 + 有效期整句）仍走现有云端合成 `SpeechRepository`/`SpeechPlayer`，不受本次改动影响。

## 5. 测试与验收

- 新增 domain 测试 21 项：`FrameSamplerTest`(6)、`AutoCaptureJudgeTest`(4)、`ImageFingerprintTest`(4)、`RoiGeometryTest`(6)、`MedicineFaceTest`(1)。domain 合计 64 项。
- 重写 `EntryViewModelTest` 18 项 + `ElderlySizesTest` 2 项：自动触发、坏帧语音防打扰、面推进、重复拦截/覆盖/跳过、空照片、跳过全部、六面自动识别成功/失败语音、权限被拒、重听、取消/清空。
- 构建：`:app:assembleDebug` 成功；APK 11MB → 54MB（ML Kit 中文 OCR bundled 模型，换离线可用的代价；中国区 ROM 无 Google Play 服务时必须 bundled）。

## 6. 待真机校准（无设备时无法验证）

- 阈值 `minSharpness/minDetail/minTextCoverage/minStability` 为保守经验值，需真机对白底药盒、深色处方瓶、反光铝箔袋三类实拍微调；
- 系统 TTS 中文引擎在 Redmi/HyperOS 上的可用性与语速；无引擎时仅字幕不播报；
- 摄像头 4:3 FILL_CENTER 下引导框与 ROI 的像素对齐（已留 16%–84%/14%–62% 容差）；
- CameraX 1.3.4 在该机型的对焦/曝光速度与首帧耗时。
