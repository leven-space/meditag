# MediTag 设备端 UI/UX 升级 Code Review（review.md）

> - 日期：2026-12-20 · 方法论：superpowers Code Review 阶段
> - 范围：深色配色 / 返回导航 / AI 识别接入（拍照+扫码）三阶段全部改动
> - 依据：`docs/设备端UI升级_design.md`、`docs/设备端UI升级_plan.md`、根级 `AGENTS.md`

---

## 1. 结论

**无 Critical 问题，可以进入真机验证。** 1 项 Major 已在实现中修正（AI 仓储超时实例），2 项 Minor 登记为后续优化。

## 2. 分级问题清单

### Critical（阻断，必须修复后才能继续）

无。

### Major（重要，已在实现中修正）

**M1 — AI 识别走错超时实例（已修正）**
- 问题：初次实现时 `AiRecognitionRepositoryImpl` 注入普通 `MeditagApi`（30s call timeout），图片上传+云端推理可能超时。
- 修正：新增 `@Named("ai") MeditagApi` provider（75s 长超时），AI 仓储改注入该实例。
- 验证：`:app:assembleDebug` 通过，Hilt 图无 MissingBinding。

**M2 — 候选预填竞态（已修正）**
- 问题：初版用 `_uiState.value = copy(...).also { applyCandidateOn(...) }`，外层赋值会覆盖内层候选预填，导致字段丢失。
- 修正：改为 `applyCandidate(candidate)` 后再 `update { copy(recognizing=false, ...) }`，纯函数式顺序更新。
- 验证：`RecognizeMedicineTest` 5 用例 + `EntryViewModelTest` 1 用例全绿。

### Minor（后续优化，不阻断）

**m1 — 拍照临时文件清理时机**
- 现状：`compressImage` 在压缩成功后删除 Uri；若压缩/上传失败，临时文件残留到下次系统清理。
- 影响：容量极小（单张 ≤8MB），累积可忽略；隐私上照片仍在应用缓存内。
- 建议：后续在 `onCleared` 或页面退出时批量清理 `cacheDir/camera`。

**m2 — 扫码库依赖重复声明**
- 现状：`zxing-android-embedded` 同时出现在 `data` 与 `app` 的 build.gradle.kts。
- 影响：无功能影响，Gradle 会去重。
- 建议：后续收敛到 app 模块（扫码 UI 属于 app 层），data 模块移除该依赖。

## 3. 规范符合性检查

| 检查项 | 结果 |
|---|---|
| domain 不依赖 Android/Hilt | ✅ 配色常量、AI 仓储接口、use case 均为纯 Kotlin |
| UI 只渲染状态与回调 | ✅ EntryScreen 无业务逻辑，识别/导航均通过回调 |
| 云端优先，无离线缓存/补报队列 | ✅ 识别实时调云端，失败提示重试 |
| AI 候选不自动落库 | ✅ 只预填，必须点「确认入库」；低置信度字段过滤 |
| 适老化字号 ≥24sp / 按钮 ≥64dp | ✅ 新按钮均走 `ElderlySizes.ButtonHeight` / `BodyText` |
| WCAG AA 对比度 ≥4.5:1 | ✅ `ColorContrastTest` 守门，6 前景 × 3 背景全绿 |
| 测试先行（TDD） | ✅ 三阶段均先写 Red 测试再实现，domain 38 + presentation 1 全绿 |
| 敏感信息扫描 | ✅ 无密钥硬编码；照片压缩后即删，不长期留存 |

## 4. 验证证据

- `./gradlew :domain:test`：38 tests / 0 failures
- `./gradlew :presentation:testDebugUnitTest`：1 test / 0 failures
- `./gradlew :app:assembleDebug`：BUILD SUCCESSFUL（86 tasks）
- 对比度测试覆盖：`onSurface`/`primary`/`valid`/`expiring`/`expired`/`unknown` × 3 层深色背景 + 按钮文字

## 5. 待真机验证（无法在沙箱完成）

- 深色配色在真实屏幕的可读性（尤其阳光下）
- 拍照识别：系统相机授权 → 拍摄 → 压缩 → 上传 → 候选预填全链路
- 扫码识别：zxing 在 targetSdk 34 下的相机权限与扫描框
- 返回主页按钮：录入页/识别页点击后回主页，且 NFC 不再误触发写标签

---

## 6. 迭代修订评审（2026-12-20，合并入口 + 6 面 + 闪退修复）

**闪退根因（Critical，已修复）**：真机 crash buffer 显示
`SecurityException: Permission Denial ... act=android.media.action.IMAGE_CAPTURE ... with revoked permission android.permission.CAMERA`。
Manifest 声明了 `CAMERA` 却从未请求运行时权限 → 系统相机 Intent 被拒 → 进程崩溃。修复：`RequestPermission` 授权后再 `launchCamera()`；拒绝时大字提示去系统设置。

**其他修正**
- M3：`compressImage` 原在主线程解码原图（1200 万像素有 OOM 风险）→ 改 `Thread` 后台执行 + `inSampleSize` 按长边 2048px 降采样；`finally` 删除临时文件。
- M4：一次上传 6 面需后端放宽上限 → `max-images` 4→6、`AiProperties` 默认 6、提示词明确 6 面含条形码并升 `prompt-version` v2；契约同步。
- m3：合并入口后 `recognizeCode`/`ScanContract`/app 侧 zxing 依赖成为死代码 → 已移除；domain/data 的 `recognizeByCode` 保留（契约 `code` 参数能力仍在）。

**验证**：domain 39 / presentation 6 / server 88 全绿；assembleDebug 成功；新 APK 已安装到真机；后端重启加载新配置。
**待用户真机验证**：授权弹窗 → 逐面拍 6 张 → 开始识别（需配置 `DASHSCOPE_API_KEY`，否则后端返回 503 并大字提示「识别服务暂不可用，请手动填写」）。
