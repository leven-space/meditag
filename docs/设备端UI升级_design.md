# MediTag 设备端 UI/UX 升级设计（design.md）

> - 生成：2026-12-20 · 方法论：superpowers（Brainstorming + Design Validation）
> - 触发：真机测试反馈三项缺陷——录入无 AI 识别、无返回导航、配色不够高级
> - 目标平台：Android（Kotlin + Jetpack Compose），横屏固定在药盒翻盖
> - 决策来源：用户 2026-12-20 三项确认（AI 拍照+扫码都要 / 每页返回主页大按钮 / 深色高端医疗风）
> - **2026-12-20 晚更新**：§2.3 深色配色已被 `docs/设备端UI_Health风格重构.md` 的 iPhone 健康风格浅色体系取代；其余流程与交互结论仍有效。

---

## 1. 真实目标与边界

用户表层诉求是「加 AI 识别、加返回、改配色」，深层目标是：**让老人能独立完成录入并随时退出，同时界面看起来是可信的现代产品**。

不变量（不可协商，来自根级 AGENTS.md 与适老化规范）：
- 云端优先：AI 识别实时调云端，不做离线缓存/补报队列，失败大字提示重试。
- AI 候选绝不自动落库：识别结果只预填，**必须人工大字确认**后入库。
- 适老化：字号 ≥24sp、按钮 ≥64dp、尺寸走 `ElderlySizes` 常量，不写魔法数字。
- 对比度：深色方案下正文对背景 ≥4.5:1（WCAG AA），状态色白字底 ≥4.5:1。
- 分层不越界：domain 纯 Kotlin 不依赖 Android；UI 只渲染状态与回调。

---

## 2. 三项设计

### 2.1 AI 识别接入（拍照 + 扫码）

**现状根因**：后端 `POST /api/v1/ai/recognize` 已真实可用（multipart 多图 + `code` 参数，返回 `fields{field:{value,confidence}}`），但设备端 `MeditagApi` 无该接口、`BarcodeScanner` 是空接口、`EntryScreen` 只有三个手填框，`EntryViewModel.applyCandidate` 从未被调用。

**目标流程**（录入页新增两个大按钮）：
```
[拍照识别] → 系统相机取图 → 压缩 → multipart 上传 → 候选字段预填 → 大字确认 → 入库
[扫码识别] → zxing 扫 GS1/条码 → code 参数上传 → 候选字段预填 → 大字确认 → 入库
```

> **2026-12-20 迭代修订（真机反馈后）**：拍照/扫码两个入口**合并为单个「AI 识别」**，流程改为**先拍 6 面照片 → 一次上传分析全部图片（含条形码面）**。
> - 入口：仅保留「AI 识别」大按钮；移除「扫码识别」按钮与 zxing 扫码调用（条形码在拍某一面时进入图片，由云端视觉模型读出 `traceCode`）。
> - 6 面采集：`EntryViewModel` 新增 `captureMode` / `capturedImages`（最多 6 张）；采集态显示「已拍 N / 6 面」、按钮「拍第 N+1 面」「开始识别」「清空重拍」「取消」。
> - **闪退根因**：Manifest 声明了 `CAMERA` 但未请求运行时权限 → 系统相机 `IMAGE_CAPTURE` 抛 `SecurityException: Permission Denial ... with revoked permission android.permission.CAMERA`。修复：启动相机前 `RequestPermission(CAMERA)`，授权后再拉起。
> - 压缩加固：`compressImage` 加 `inSampleSize` 降采样（长边 ≤2048px）+ 后台线程执行，避免主线程解码大图 OOM/ANR。
> - 后端配套：`max-images` 4 → **6**；提示词明确「综合最多 6 面（含条形码面）」，`prompt-version` 升 **v2**。

关键约束：
- AI 候选只预填 `name`/`productionDate`/`expiryDate`/`traceCode`，置信度 <0.5 的字段**不预填**（视觉红线：认不准就明说）。
- 识别失败（网络异常/无 Key 503/限流 429）→ 大字提示「识别失败，请重试或手动填写」，不阻塞手动录入。
- 拍照走 `ActivityResultContracts.TakePicture()`（系统相机，无需自定义 CameraX UI），Uri 由 FileProvider 提供；压缩到 ≤8MB/张（与后端 `max-image-bytes` 一致）。
- 扫码用已引入的 `zxing-android-embedded`（`libs.zxing.android.embedded` 4.3.0），无需新增依赖。

**分层设计**：
| 层 | 新增/改动 | 职责 |
|----|-----------|------|
| domain | `RecognizeMedicine` use case + `AiRecognitionRepository` 接口 | 编排：调仓储识别 → 过滤低置信度 → 返回 `MedicineCandidate` |
| data | `AiRecognitionRepositoryImpl` + `MeditagApi.recognize(multipart)` | multipart 上传、DTO→domain 映射、错误分类 |
| presentation | `EntryViewModel.recognizePhoto/recognizeCode`、`UiState.recognizing` | 状态机：识别中/成功/失败，候选预填 |
| presentation | `EntryScreen` 顶部两个大按钮 + 候选确认横幅 | 触发与展示 |
| app | `MainActivity` 相机/扫码 ActivityResult 桥接 | 系统组件回调转 ViewModel 调用 |

**TDD 用例**（domain 层，纯 JVM 可测）：
- `RecognizeMedicineTest`：正常候选全字段预填；低置信度字段被过滤；上游异常 → 领域异常；空 fields → 空候选。

### 2.2 返回主页导航

**现状根因**：`MainActivity.AppNavigation` 中 `Screen.ENTRY -> EntryScreen(entryViewModel)` 未传 `onBack`，而 `Screen.RECOGNITION -> RecognitionScreen(..., onBack=...)` 已传。用户选择「每页加返回主页大按钮」，不做系统返回键重写、不做底部导航。

**设计**：
- `EntryScreen(viewModel, onBack: () -> Unit)`：顶部加 `Button`（≥64dp）「返回主页」。
- `RecognitionScreen` 已有 `onBack`（当前文案需确认是「返回」还是「返回主页」，统一为「返回主页」）。
- `MainActivity` 给 `Screen.ENTRY` 传 `onBack = { screen = Screen.HOME }`。
- 返回时清理瞬时状态：Entry 的 `error`/`tagWriteMessage` 可保留（用户可能回来继续），但 `awaitingTagWrite` 应取消（避免返回后 NFC 事件误写标签）。

**TDD 用例**：presentational 状态测试覆盖 `EntryViewModel.cancelTagWrite()` 清除 `awaitingTagWrite`。

### 2.3 深色高端医疗配色

**现状**：`ElderlyTheme` 用 `lightColorScheme`，深青绿 `#00564A` + 暖白 `#FFFBF8`。用户选择「深色高端医疗风」——视觉高级但适老化风险高，需重新验证对比度。

**设计方向**（基于 UI/UX Pro Max 的 Medical Clinic / Senior Care 配色数据，按深色场景调整）：
- 背景：深墨绿灰 `#121A1A`（不是纯黑，降低眩光与"洞感"）
- 主色：亮医疗 teal `#4DD0C1`（深色底上的强调，白字对比需验证）
- 表面层：`surface = #1E2A2A`、`surfaceVariant = #2A3A38`（卡片分层，避免大面积平涂）
- 正文：`onSurface = #E8F1EF`（近白，对深底对比 >10:1）
- 状态色：有效 `#66BB6A`、临期 `#FFB74D`、过期/错误 `#FF8A80`、未知 `#90A4AE`（保持语义，适配深底）
- 控件：按钮用 `primary` 亮 teal + `onPrimary` 深色字（深底上亮按钮更醒目）。

**对比度实测（设计阶段已验证，纳入 TDD 断言）**：
| 组合 | 比值 | 结论 |
|---|---|---|
| 正文 `#E8F1EF` / 背景 `#121A1A` | 15.37:1 | ✅ |
| 主色 `#4DD0C1` / 表面 `#1E2A2A` | 7.82:1 | ✅ |
| 有效 `#66BB6A` / 表面 | 6.26:1 | ✅ |
| 临期 `#FFB74D` / 表面 | 8.55:1 | ✅ |
| 过期/错误 `#FF8A80` / 表面 | 6.48:1 | ✅（原 `#EF5350` 仅 4.24:1 不达标，已替换） |
| 未知 `#90A4AE` / 表面 | 5.71:1 | ✅ |
| 深字 `#0A1414` / 主色按钮 | 9.89:1 | ✅ |

**分层改动**：
- `ElderlyTheme.kt`：`lightColorScheme` → `darkColorScheme`，`ElderlyColors` 五个状态色改深底适配版。
- 可能受影响：`EntryScreen`/`RecognitionScreen`/`PairingScreen` 中硬编码的 `ElderlyColors.Valid/Error` 文本色——改主题后自动生效，无需逐个改。
- 对比度验证：写一个 `ColorContrastTest`（纯 JVM，kotlin Color 计算 luminance）断言每个语义色对背景 ≥4.5:1；这是 TDD 的 Red 用例。

**适老化红线**：字号与按钮尺寸常量不变；深色仅改配色，不改布局与交互。

---

## 3. 验收标准

1. `device ./gradlew :domain:test` 全绿（含新增 `RecognizeMedicineTest`、`ColorContrastTest`）。
2. `device ./gradlew :app:assembleDebug` 编译通过。
3. 真机安装后：录入页可见「拍照识别」「扫码识别」「返回主页」三个大按钮；识别结果预填且需手动确认；返回主页可用。
4. 深色配色下所有主操作路径文字可读（对比度测试全绿 + 真机目视）。
5. 后端 `/api/v1/ai/recognize` 实际调用成功（需 `DASHSCOPE_API_KEY`，未配置时不阻塞手动录入）。
