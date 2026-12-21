# device · 设备侧专项约定

> 覆盖根级 `AGENTS.md`；仅适用于 `device/` 目录。技术栈：Kotlin + Jetpack Compose，多模块 Clean Architecture。

## 模块与依赖方向（不越界）
```
app → presentation → domain ← data → app
domain：纯 Kotlin，绝不依赖 Android / 框架
```
- `domain/`：模型 + UseCase（`CalculateExpiryStatus`、`RecognizeMedicine`、`ReadTaggedMedicine`、`QueryMedicineInventory`）+ 纯逻辑（`ai/RecognitionPrompt` 提示词 v5（视频抽帧 + 字段证据帧）、响应解析、`nfc/NfcMedicinePayload` 标签载荷、`config/AiSettings` 规范化），纯 JVM 可单测。
- `data/`：设备端单机实现——直连 OpenAI 兼容多模态模型（`DirectAiRecognitionRepository` + `OpenAiCompatibleChatClient`，HTTP 请求/取消统一走 `AiHttpSupport`）、ZXing 条码解码、加密 AI 配置（`AiSettingsStore`，进程内缓存避免重复解密）、本地药品档案（JSON 文件 + 媒体文件）、NFC 读写（`NfcTagWriter`）。云端/配对遗留实现已移除（单机模式无调用方，需要时从 Git 历史恢复）。
- `presentation/`：Compose 适老化主题 + ViewModel（UDF + 不可变 State）；`EntryViewModel` 只做编排，采集状态机拆到 `CaptureController`、结果页语音问答拆到 `QaController`；公共视觉/弹层/表单/状态卡片集中在 `components/HealthComponents.kt`；结果页语音问答通过 `speech/SpeechInput`（流式 ASR 端口）、`speech/StreamingSpeechSynthesizer`（流式 TTS 端口）与 `MedicineQaRepository`（问答端口，带 `onDelta` 流式回调）解耦；「我的药箱」库存查询由 `InventoryViewModel` + `InventoryScreen` 承载（过期/临期置顶 + 状态筛选）。
- `app/`：MainActivity + Manifest + 导航装配 + 系统 TTS 兜底 + DashScope 实时 ASR/TTS（`DashScopeSpeechRecognizer` / `DashScopeSpeechSynthesizer`，OkHttp WebSocket + AudioRecord/AudioTrack）；相机公共能力（权限/预览/分析分辨率/补光灯）在 `camera/CameraCommon.kt`。

## 铁律
- **当前阶段：单机模式（不依赖后台）**，详见 `docs/设备端单机模式_直连AI与NFC.md`。
  - AI 识别：设备直连 OpenAI 兼容接口（Key 仅存本机 `EncryptedSharedPreferences`，绝不硬编码、不回显、不写日志）；界面只给候选，**人工确认才入库**；低置信度（<0.5）不预填。
  - 标签：写入**自包含载荷**（`NfcMedicinePayload`，JSON：v/n/p/e/t），写完必须回读校验；读取时载荷优先、历史 UID 走本地档案反查；播报走系统 TTS。
  - 档案：本地 JSON 文件持久化，不做后台同步、不做待报队列/断网补报；失败明确提示重试。
- **切回云端模式**（后续）：后台代码仍保留在 `server/`；设备端需按需重新引入云端仓储与 `StandaloneModule` 绑定，并遵循「标签只写 UID + `GET /api/v1/resolve?uid=` 实时反查」，不做离线全量。
- 过期判断口径与后台一致（`valid/expiring/expired/unknown`），解析失败 `unknown` 绝不放行；关键逻辑必须有单测。
- 适老化：字号 ≥24sp、按钮 ≥64dp，尺寸/字号走 `ElderlyTheme` 常量，不写魔法数字。
- 依赖版本统一在 `gradle/libs.versions.toml`，模块 build 用 `libs.*` 别名。

## 环境提醒
- 本机 Android SDK：`/opt/homebrew/share/android-commandlinetools`（`local.properties` 已配置）；可跑 `:app:assembleDebug`。
- `domain` 为纯 JVM 模块，可独立跑 `./gradlew :domain:test`。
- 真机验收需用户自备可用的 AI Key 与 NFC 标签。

## 命令（在 device/ 目录）
- 构建：`./gradlew :app:assembleDebug`
- 测试：`./gradlew test`（或仅 `:domain:test` / `:presentation:testDebugUnitTest`）
- 规范：`./gradlew ktlintCheck`
