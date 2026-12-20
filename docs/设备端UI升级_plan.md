# MediTag 设备端 UI/UX 升级实施计划（plan.md）

> - 生成：2026-12-20 · 方法论：superpowers（Implementation Planning）
> - 依据：`docs/设备端UI升级_design.md`（已确认三项决策）
> - 规约：TDD Red-Green-Refactor；小步提交；domain 不依赖 Android；尺寸走 `ElderlySizes`

---

## 阶段 A · 深色高端医疗配色（先做，影响所有页面视觉）

- [ ] **A1（Red）** 新增 `device/domain/src/test/java/com/meditag/domain/theme/ColorContrastTest.kt`：断言深色背景 `#121A1A` 与正文 `#E8F1EF`、主色 `#4DD0C1`、四个语义色对比度 ≥4.5:1。此测试纯 JVM，domain 层只放颜色常量 `ElderlyPalette`。
- [ ] **A2（Green）** 新增 `device/domain/src/main/java/com/meditag/domain/theme/ElderlyPalette.kt`：深色配色常量（ARGB Long 值，不依赖 Android Color）。
- [ ] **A3** 改 `device/presentation/.../theme/ElderlyTheme.kt`：`lightColorScheme` → `darkColorScheme`，引用 `ElderlyPalette` 常量；`ElderlyColors` 五个状态色改深底适配版；字号/尺寸常量不动。
- [ ] **A4** 跑 `:domain:test` + `:app:assembleDebug`，确认全绿。

## 阶段 B · 返回主页导航

- [ ] **B1（Red）** 新增/补 `EntryViewModelTest`：`cancelTagWrite()` 后 `awaitingTagWrite=false`、`bindingTag=false`、`tagWriteMessage=null`。
- [ ] **B2（Green）** `EntryViewModel` 加 `cancelTagWrite()`。
- [ ] **B3** `EntryScreen` 签名加 `onBack: () -> Unit`，顶部加「返回主页」大按钮（≥64dp，走 `ElderlySizes.ButtonHeight`）。
- [ ] **B4** `RecognitionScreen` 的返回按钮文案统一为「返回主页」。
- [ ] **B5** `MainActivity.AppNavigation`：`Screen.ENTRY -> EntryScreen(entryViewModel, onBack = { entryViewModel.cancelTagWrite(); screen = Screen.HOME })`；`Screen.RECOGNITION` 的 `onBack` 也调 `cancelTagWrite()`。
- [ ] **B6** 跑 `:domain:test` + `:presentation:test` + `:app:assembleDebug`。

## 阶段 C · AI 识别接入（拍照 + 扫码）

- [ ] **C1（Red）** 新增 `device/domain/src/test/java/com/meditag/domain/usecase/RecognizeMedicineTest.kt`：
  - 正常候选：`fields` 全字段高置信度 → 候选完整预填；
  - 低置信度过滤：confidence <0.5 的字段不进候选；
  - 上游异常 → `AiRecognitionException`；
  - 空 fields → 空 `MedicineCandidate`。
- [ ] **C2（Green）** 新增 `device/domain/src/main/java/com/meditag/domain/repository/AiRecognitionRepository.kt`：`suspend fun recognizeByImage(images: List<ByteArray>): MedicineCandidate`、`recognizeByCode(code: String): MedicineCandidate`；异常 `AiRecognitionException`。
- [ ] **C3** 新增 `device/domain/src/main/java/com/meditag/domain/usecase/RecognizeMedicine.kt`：编排仓储调用 + 低置信度过滤（阈值 0.5 常量化）。
- [ ] **C4** `device/data/.../remote/MeditagApi.kt` 加 `@Multipart @POST("api/v1/ai/recognize") suspend fun recognize(@Part images: List<MultipartBody.Part>, @Part("code") code: RequestBody?, @Query("mode") mode: String? = null): AiRecognitionDto`。
- [ ] **C5** 新增 `device/data/.../dto/AiRecognitionDto.kt`（kotlinx.serialization）：`fields: Map<String, FieldDto>`、`FieldDto(value: String?, confidence: Double?)`。
- [ ] **C6** 新增 `device/data/.../repository/AiRecognitionRepositoryImpl.kt`：multipart 构造、DTO→domain 映射、异常分类（401 走设备令牌失效、503/429 走重试提示）。
- [ ] **C7** `device/data/.../di/NetworkModule.kt` 注入 `AiRecognitionRepository`。
- [ ] **C8** 实现 `BarcodeScanner`（`device/data/.../scan/BarcodeScanner.kt`）：用 zxing-android-embedded 的 `IntentIntegrator`，`scan()` 返回 GS1/条码字符串；`Result` 封装异常。
- [ ] **C9** `EntryViewModel`：注入 `RecognizeMedicine`，加 `recognizing: Boolean`、`recognizePhoto(uri)`、`recognizeCode(code)`、`onRecognitionError`；成功后 `applyCandidate`。
- [ ] **C10（app 层）** `MainActivity`：
  - `ActivityResultContracts.TakePicture()` 回调 → 压缩 Uri → `entryViewModel.recognizePhoto(bytes)`；
  - zxing `IntentIntegrator` 回调 → `entryViewModel.recognizeCode(code)`；
  - FileProvider 配置（AndroidManifest `provider` + `file_paths.xml`）。
- [ ] **C11** `EntryScreen` 顶部加两个大按钮「拍照识别」「扫码识别」（≥64dp），识别中显示「正在识别，请稍候」大字，失败显示错误大字 + 重试按钮。
- [ ] **C12** 跑 `:domain:test` + `:app:assembleDebug`，真机安装验证拍照/扫码两条路径。

## 阶段 D · 收尾

- [ ] **D1** 全量测试：`:domain:test`、`:presentation:test`、`:app:assembleDebug`、server 88 项、web 8 项（确认无回归）。
- [ ] **D2** 真机验证三场景：拍照识别 → 预填 → 确认入库；扫码识别 → 预填；返回主页。
- [ ] **D3** Code Review → `docs/设备端UI升级_review.md`（Critical/Major/Minor 分级）。
- [ ] **D4** 更新 `docs/开发计划.md` §5 与 `docs/产品完善方案.md` §10 进度；按子项目小步本地提交。

---

## 验收命令

```bash
cd /Users/leven/Workspace/meditag/device
./gradlew :domain:test :presentation:test :app:assembleDebug
```

## 风险与兜底

- **无 AI Key**：后端 `/ai/recognize` 返回 503，设备端显示「识别暂不可用，请手动填写」，手动录入路径不受影响。
- **深色对比度**：若 `ColorContrastTest` 发现某语义色 <4.5:1，调整明度而非降低字号；宁可牺牲"高级感"也不牺牲可读性。
- **相机权限**：Manifest 已有 CAMERA；Android 6+ 运行时权限由 `TakePicture` 契约触发系统授权，无需额外代码。
- **扫码库**：zxing-android-embedded 已引入但从未使用，需验证 `IntentIntegrator` 在 targetSdk 34 下可用；若不可用以 `ActivityResultContracts` + 显式 Intent 兜底。

---

## 阶段 E · 迭代修订（2026-12-20 真机反馈）

用户反馈：拍照与扫码要**合并成一个「AI 识别」**；拍照识别**闪退**；识别流程应为**先拍 6 面照片 → 分析包括条形码在内的所有图片**。

- [x] **E1（Red→Green）** `RecognizeMedicineTest` 新增「6 面图片全部透传仓储」用例。
- [x] **E2（Red→Green）** `EntryViewModelTest` 新增采集状态机 5 用例：进入采集态、最多 6 张/拒绝空照片、清空重拍、取消、无照片不可识别、权限被拒提示。
- [x] **E3** `EntryViewModel`：新增 `MAX_CAPTURE_IMAGES=6`、`captureMode`/`capturedImages`/`captureHint` 与 `startCapture/addCapturedImage/clearCapturedImages/cancelCapture/onCameraPermissionDenied/recognizeCaptured`；删除 `recognizePhoto/recognizeCode`（UI 合并）。
- [x] **E4** `EntryScreen`：移除「扫码识别」按钮，改为单个「AI 识别（拍药盒 6 面）」→ 采集面板（已拍 N/6、拍第 N+1 面、开始识别、清空重拍、取消）。
- [x] **E5** `MainActivity`：补 `RequestPermission(CAMERA)`（**闪退根因**：声明了 CAMERA 未授权，`IMAGE_CAPTURE` 抛 `SecurityException`）；移除 zxing `ScanContract` 与 app 侧依赖；拍照回调后台线程压缩 + `inSampleSize` 降采样（长边 ≤2048px）。
- [x] **E6** 后端：`max-images` 4→**6**（`application.yml` + `AiProperties.maxImagesOrDefault`）；提示词明确「最多 6 面含条形码面，综合全部照片」；`prompt-version` 默认 **v2**；同步 `docs/contracts/api.md`。
- [x] **E7** 验证：domain 39 + presentation 6 全绿；`:app:assembleDebug` 成功；server 88 全绿；真机安装新 APK + 后端重启。
