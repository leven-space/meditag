# device · 设备侧专项约定

> 覆盖根级 `AGENTS.md`；仅适用于 `device/` 目录。技术栈：Kotlin + Jetpack Compose，多模块 Clean Architecture。

## 模块与依赖方向（不越界）
```
app → presentation → domain ← data → app
domain：纯 Kotlin，绝不依赖 Android / 框架
```
- `domain/`：三层模型（`Drug` 药组 / `Pack` 批次（一盒）/ `Board` 药板）+ UseCase（`CalculateExpiryStatus`、`RecognizeMedicine`、`ReadTaggedMedicine`、`QueryMedicineInventory`、`RegisterMedicine`、`UpdateMedicine`、`DeletePack`、`BindTag`、`BuildExpiryReminderNotice`）+ 纯逻辑（`ai/RecognitionPrompt` 提示词 v5（视频抽帧 + 字段证据帧）、响应解析、`nfc/NfcMedicinePayload` 新版标签载荷（v/n/s/m/p/e/t/b）与容量降级、`config/AiSettings` 规范化、`DrugMatcher` 药组匹配），纯 JVM 可单测。
- `data/`：设备端单机实现——直连 OpenAI 兼容多模态模型（`DirectAiRecognitionRepository` + `OpenAiCompatibleChatClient`，HTTP 请求/取消统一走 `AiHttpSupport`）、ZXing 条码解码、加密 AI 配置（`AiSettingsStore`，进程内缓存避免重复解密）、本地药品档案（新 schema `medicines.json`：`drugs[] + packs[]（内嵌 photos[]/boards[]）`，照片按 `pack.id` 目录；无旧格式迁移；支持并入药组/编辑/删批次/板数槽位/按药板绑定 UID/照片路径解析）、说明书要点本机缓存（`LocalInstructionCache`，按追溯码/药名缓存 30 天）、NFC 读写（`NfcTagWriter` 按容量降级写入并回读校验）。云端/配对遗留实现已移除（单机模式无调用方，需要时从 Git 历史恢复）。
- `presentation/`：Compose 适老化主题 + ViewModel（UDF + 不可变 State）；`EntryViewModel` 只做编排，采集状态机拆到 `CaptureController`、药品语音问答拆到 `QaController`（`QaUiState` 与页面解耦，录入结果页与碰一碰识别页共用）；公共视觉/弹层/表单/状态卡片/问答助手集中在 `components/`；结果页与碰一碰识别页均支持说明书要点与语音问答；录入页保存后填药板数（默认 1）并连续写多板（自动下一板、可暂停）；「我的药箱」由 `InventoryViewModel` + `InventoryScreen` 承载（按药组卡片「×N 盒 + 最紧急效期」+ 状态筛选 + 搜索 + 详情列批次及「已贴 X/Y 板」：入库照片、编辑、删批次、单板补写/重写 NFC 标签）；入库/编辑统一走 `MedicineFormValidator` 校验药名与日期，仅同追溯码提示重复扫同一盒。
- `app/`：MainActivity + Manifest + 导航装配 + 系统 TTS 兜底 + DashScope 实时 ASR/TTS（`DashScopeSpeechRecognizer` / `DashScopeSpeechSynthesizer`，OkHttp WebSocket + AudioRecord/AudioTrack）；相机公共能力（权限/预览/分析分辨率/补光灯）在 `camera/CameraCommon.kt`；临期/过期本地提醒在 `reminder/ExpiryReminder.kt`（每日 9 点 AlarmManager 检查 + 通知渠道 + 开机重建）。

## 铁律
- **当前阶段：单机模式（不依赖后台）**，详见 `docs/设备端单机模式_直连AI与NFC.md`。
  - AI 识别：设备直连 OpenAI 兼容接口（Key 仅存本机 `EncryptedSharedPreferences`，绝不硬编码、不回显、不写日志）；界面只给候选，**人工确认才入库**；低置信度（<0.5）不预填。
  - 标签：写入**新版自包含载荷**（`NfcMedicinePayload`，JSON：`v/n/s/m/p/e/t/b`，`b` 为板号如 `1/3`），每板写完整药品信息；写入前按容量降级（优先省略 `m`、`b`，保留 `n/s/p/e/t`），写完必须回读校验；读取只认新版载荷（非 MediTag 标签明确提示，不做 UID 反查兜底），再按 UID 定位本地药板展示同药信息并校验档案一致性；播报走系统 TTS。
  - 档案：三层模型（药组 → 批次（盒）→ 药板），本地 JSON 新 schema 持久化（无旧格式迁移），不做后台同步、不做待报队列/断网补报；失败明确提示重试。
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
