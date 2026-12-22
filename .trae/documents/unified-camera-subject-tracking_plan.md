# 统一 AI 相机（视频+扫码融合）与药盒主体动态追踪 实施计划

> 对应需求：视频识别与条码识别融合为「一体化 AI 识别」（扫码是 AI 相机内置能力，相机内仅保留次要「扫码模式」应对特殊场景）；在统一相机页新增动态追踪选择框，实时锁定整个药盒/药板主体；手持红米与固定扫描台俯拍双姿态兼顾。
> 落地顺序：**方案 B——先融合统一相机管线，再在新管线上接主体追踪**；追踪采集策略采用「引导框默认种子 + OpenCV 端侧跟踪 + 多源纠偏 + 点按兜底」，引入 OpenCV 做 Spike。
> 本文件是实施计划；批准后第一步按 AGENTS.md §8 在 `docs/` 产出正式设计文档，再改代码。

---

## 一、Repository Research（调研结论）

### 1. 现状两条互斥链路

| 维度 | 视频 AI 识别 | 条码识别 |
|---|---|---|
| 入口 | [EntryScreen.kt](../../../device/presentation/src/main/java/com/meditag/presentation/EntryScreen.kt) 中「开始录像识别」→ `vm.startCapture()`，`UiState.captureMode=true` | 录入表单卡「扫码」→ `showScanDialog=true`，弹出 [BarcodeScanDialog.kt](../../../device/presentation/src/main/java/com/meditag/presentation/BarcodeScanDialog.kt) |
| 相机 | [AutoCaptureViewfinder.kt](../../../device/app/src/main/java/com/meditag/app/camera/AutoCaptureViewfinder.kt)：Preview + VideoCapture + ImageAnalysis 三路，绑定失败降级两路；分析线程 200ms 节流做亮度/清晰度/稳定度，非采集态 `analyze` 直接 return | [BarcodeScanViewfinder.kt](../../../device/app/src/main/java/com/meditag/app/camera/BarcodeScanViewfinder.kt)：独立 `CameraSession`，Preview + ImageAnalysis；ZXing 每 300ms、ML Kit 中文 OCR 每 600ms；`STRATEGY_KEEP_ONLY_LATEST` |
| 状态/编排 | [CaptureController.kt](../../../device/presentation/src/main/java/com/meditag/presentation/CaptureController.kt)（录制会话/抽帧/质量/实时引导）+ [EntryViewModel.kt](../../../device/presentation/src/main/java/com/meditag/presentation/EntryViewModel.kt) | 扫码结果卡状态（scanned/epoch）目前是 Dialog 内 `remember` 局部状态；确认后 `vm.onBarcodeScanned(BarcodeResult)` → `recognizeByCode` |
| 结果 | 录完抽最多 6 帧 → `recognizeCaptured()` → `RecognizeMedicine.recognizeByImage` → 结果确认页 | `onBarcodeScanned` → 码查说明书 + `recognizeByCode` → 同一人工确认面板 |
| 取景框 | [CaptureGuidanceOverlay.kt](../../../device/presentation/src/main/java/com/meditag/presentation/CaptureGuidanceOverlay.kt) Compose Canvas **静态比例圆角框**（`RoiSpec`：left/right 0.10、top 0.20、bottom 0.18，见 [FrameRoi.kt](../../../device/app/src/main/java/com/meditag/app/camera/FrameRoi.kt)） | [BarcodeScanDialog.kt](../../../device/presentation/src/main/java/com/meditag/presentation/BarcodeScanDialog.kt) 静态居中框（宽 0.78、高 0.24） |

- 打开扫码 Dialog 时 `cameraVisible=false`，底层 `AutoCaptureViewfinder` 被移出组合以释放相机（历史教训：双 CameraX 会话抢占）。
- 事后融合已部分存在：[DirectAiRecognitionRepository.kt](../../../device/data/src/main/java/com/meditag/data/repository/DirectAiRecognitionRepository.kt) `decodeCodes()` 会对视频抽帧用 ZXing 解码并把码作为可信数据附进 AI 提示词；但**拍摄过程中不跑实时码检测，扫码链路也不留药品照片**。
- [BarcodeResult.kt](../../../device/domain/src/main/java/com/meditag/domain/scan/BarcodeResult.kt) 仅保留文本/格式/类型，ZXing `ResultPoints` 与 OCR `boundingBox` 的位置信息全部丢弃。
- 坐标基础设施：[RoiGeometry.kt](../../../device/domain/src/main/java/com/meditag/domain/capture/RoiGeometry.kt) 已有显示↔传感器 FILL_CENTER 映射与 ROI 裁切；本地 Gradle 缓存的 `camera-view-1.3.4.aar` 已确认包含 `androidx.camera.view.transform.CoordinateTransform` / `ImageProxyTransformFactory` / `OutputTransform`。
- 依赖现状（[libs.versions.toml](../../../device/gradle/libs.versions.toml)）：CameraX 1.3.4、ML Kit text-recognition-chinese 16.0.1（bundled）、ZXing core 3.5.3、Compose BOM 2024.10.01；**无 OpenCV、无任何物体检测/跟踪库**。
- 装配：[MainActivity.kt](../../../device/app/src/main/java/com/meditag/app/MainActivity.kt) `Screen.ENTRY` 分别注入 `autoCaptureViewfinder` 与 `scanViewfinder` 两个 composable lambda；[MeditagApplication.kt](../../../device/app/src/main/java/com/meditag/app/MeditagApplication.kt) 为 `@HiltAndroidApp`。
- 照片落盘：`CapturedPhoto(face: MedicineFace, bytes, label, capturedAtMs)` → 确认入库时随档案持久化；`MedicineFace` 枚举位于 domain model，新增枚举值会由编译穷尽检查暴露所有 when 分支。

### 2. 技术选型调研结论（2026-12-22，仓库均经 API/Web 核验）

- **ML Kit Object Detection & Tracking 排除主线**：官方文档明确为「非捆绑库，必须先下载」，模型经 Play 服务下发；国行红米 HyperOS 无 GMS 风险高，且有 googlesamples/mlkit#59 模型不下发实证。
- **预训练 YOLO / MediaPipe EfficientDet 不能直接检出药盒**：COCO 80 类无药盒/包装盒；药品检测开源项目（MedPackID 1444 图、Kaggle 药包集、Melikeda/yolocilin MIT）均需自训。Ultralytics 权重为 AGPL-3.0；YOLO-World 无成熟安卓部署。自训 YOLO/NanoDet 保留为二期备选，不进入本次实施。
- **本期追踪路线（零训练）**：引导框默认种子 + OpenCV（Apache-2.0，`org.opencv:opencv:4.13.0` 官方 AAR，全 ABI 约 122MB，仅打 `arm64-v8a`）LK 金字塔光流 + 前后向误差 + RANSAC 相似变换（可输出旋转四边形），必要时融合 TrackerMIL/KCF；Kotlin 层做关联/平滑/丢失状态机。重点参考 **lightfeather721/LiveTracker**（Apache-2.0，CameraX+Compose+OpenCV 混合跟踪与坐标映射，仅借鉴算法思路，自行实现，不复制无 license 仓库代码）。
- **多源纠偏信号（融合管线顺手获得）**：实时 ZXing 条码角点外扩、ML Kit OCR 文字块聚合、固定俯拍台 MOG2/帧差+最大轮廓；云端 bbox 锚点仅预留接口，本期不接。

### 3. 已确认的产品决策

1. 主入口只有一个「AI 识别」相机；视频引导、实时条码/OCR、主体追踪在同一相机会话内自动运行。
2. 相机内提供次要模式切换：**AI 识别（默认）/ 扫码模式**（特殊场景专注读码，保留「读到码→结果卡→开始识别」的确认节奏，避免误扫直接改表单）。
3. 动态框只追踪整个药盒/药板主体；无多物品选择、无 trackId 列表、不做结果照片点选。
4. 采集策略按推荐：引导框默认给种 + 端侧跟踪 + 多源纠偏 + 点按兜底；OpenCV 用于 Spike/实现。
5. 落地顺序方案 B：先统一相机融合，再接追踪。

### 4. 采用的工作假设（审批本计划时可纠正）

- A1：一次采集对应一个包装主体（一盒药**或**一板药）。录制中翻转/由盒换药板时，跟踪器按「丢失→用码/轮廓/点按重捕」处理，不做显式盒/板切换按钮；视频阶段引导文案维持现有正面/旋转/背面节奏。
- A2：保留录入页「开始 AI 识别」大按钮作为采集起点；进入全屏统一相机后所有分析自动运行。不把分析提前到录入页待机预览（守住「非采集态不跑分析/补光」的省电与发热约定）。
- A3：主体追踪仅在 AI 模式启用；扫码模式保持现有静态取景框（条码动态框不做，因需求明确只追主体）。
- A4：OpenCV 仅打包 `arm64-v8a`（目标真机）；如后续需 x86_64 模拟器调试再补 ABI。
- A5：AI 模式实时扫到的码只作为**候选证据与空缺字段填补**，不覆盖 AI/用户已确认字段；最终一律走人工确认面板（现有铁律）。

---

## 二、Files and Modules（改动清单）

### 文档（批准后第一步）
- 新增 `docs/设备端_统一采集与主体追踪设计.md`：统一相机 IA、模式状态机、帧扇出节拍与线程模型、追踪状态机与种子策略、坐标映射方案、码证据合并规则、照片/face 落盘、真机验收指标；并在 `docs/设备端UI_Health风格重构.md` 或新文档记录动态框视觉规范（状态色沿用 `ElderlyPalette`：LOCKED 堇紫 `#6A48D6`、STABLE 加深绿 `#0B7A49`、LOST 灰蓝 `#5A6B82`）。

### domain（纯 Kotlin，必须配单测）
- 新增 `domain/.../tracking/TrackingModels.kt`：`NormPoint`、`TrackedSubject(quad: List<NormPoint>, confidence, timestampMs, source)`、`TrackingPhase { SEARCHING, LOCKED, STABLE, LOST }`、`SubjectTrackState(phase, subject, hint)`。
- 新增 `domain/.../tracking/TrackGeometry.kt`：归一化四边形/矩形的中心点、宽高、旋转角、内外扩、越界裁剪、与引导框的居中度/稳定度判定（纯函数）。
- 新增 `domain/.../tracking/TrackSmoother.kt`：四边形/矩形 EMA 或 One-Euro 滤波、异常跳变拒绝（+ `TrackSmootherTest`）。
- 新增 `domain/.../tracking/SubjectSeedPolicy.kt`：默认引导框种子、点按种子、条码角点外扩种子、轮廓种子的优先级/有效性/冷却时间（+ `SubjectSeedPolicyTest`）。
- 扩展 [RoiGeometry.kt](../../../device/domain/src/main/java/com/meditag/domain/capture/RoiGeometry.kt)：补全「分析帧（rotation/crop）→ 预览/Compose 视口」正向映射纯函数（现有以逆向裁切为主），保持 FILL_CENTER 语义（+ 映射往返单测）。
- 新增 `domain/.../scan/CodeEvidenceMerger.kt`：输入 AI `MedicineCandidate` + 实时 `BarcodeResult`（复用现有 GS1/追溯码解析器），输出合并后候选与证据来源标记；码内生产日期/效期/traceCode 仅在原字段为空或低置信时填入，冲突保留 AI 值并标记待人工裁决（+ `CodeEvidenceMergerTest`）。
- 修改 [BarcodeResult.kt](../../../device/domain/src/main/java/com/meditag/domain/scan/BarcodeResult.kt)：增加 `points: List<NormPoint> = emptyList()`（归一化到原始分析帧，默认空兼容旧构造/测试）。
- 修改 `domain/.../model/MedicineFace.kt`：新增 `CODE("条码面")`（枚举命名以现有风格为准），编译驱动修正所有 when 分支、照片命名 `<face>_<photoId>.jpg` 与 AI 帧标签。

### data
- 修改 [ZxingBarcodeScanner.kt](../../../device/data/src/main/java/com/meditag/data/scan/ZxingBarcodeScanner.kt)：解码成功时从 `Result.resultPoints` 提取角点；旋转重试路径把点位反向变换回**原始帧坐标**后归一化，填入 `BarcodeResult.points`（点位变换为纯数学，可抽函数单测）。

### app（相机/CV/装配）
- 修改 [libs.versions.toml](../../../device/gradle/libs.versions.toml) 与 [app/build.gradle.kts](../../../device/app/build.gradle.kts)：新增 `org.opencv:opencv:4.13.0`；`defaultConfig.ndk.abiFilters += "arm64-v8a"`；打出 debug 包记录 APK 体积增量。
- 修改 [MeditagApplication.kt](../../../device/app/src/main/java/com/meditag/app/MeditagApplication.kt)：`OpenCVLoader.initLocal()` 初始化（失败要捕获并降级，不崩溃）。
- 新增 `app/camera/scan/BarcodeAnalysisEngine.kt`：从 `BarcodeScanViewfinder` 抽出的纯帧分析编排（ZXing 300ms + OCR 600ms + 普通码等待 OCR 700ms 窗口 + 追溯码优先 + 亮度/补光判定），输入 `ImageProxy`，输出 `BarcodeResult?`；OCR 路径同时回填文字块坐标（本期坐标可仅用于调试日志，主体种子优先用条码角点）。
- 新增 `app/camera/unified/UnifiedCaptureViewfinder.kt`（可含 `UnifiedCameraSession`）：**唯一** CameraX 会话，绑定 Preview + ImageAnalysis（+ VideoCapture，沿用三路失败降级两路）；analyzer 按 `vm.uiState` 模式门控并扇出：
  - 普通预览态（非 capture/scan）：不分析（维持现状）；
  - AI 采集态：现有质量采样/补光/实时帧门控（200ms）+ `BarcodeAnalysisEngine` 节拍 + 主体跟踪 Hub（约 20–30fps 灰度跟踪，重检测降频）；
  - 扫码模式：仅 `BarcodeAnalysisEngine` + 亮度补光（等价旧扫码会话）。
  - 触摸：在现有 `installTapToFocus` 的同一 OnTouchListener 中，ACTION_UP 同时触发对焦与 `trackerHub.onTapSeed(viewX, viewY)`（按 PreviewView 宽高归一化），不新增叠层手势，避免与按钮冲突。
  - 坐标：优先用扩展后的 `RoiGeometry` 纯映射；用 `CoordinateTransform`（ImageProxyTransformFactory + PreviewView.outputTransform）做真机对照，若纯映射在真机有偏差则以 CoordinateTransform Matrix 为准并把换算收回 app 层。
- 新增 `app/camera/tracking/OpenCvSubjectTracker.kt`：Y 灰度 Mat（复用 [FrameRoi.kt](../../../device/app/src/main/java/com/meditag/app/camera/FrameRoi.kt) 的 luma 读取，避免重复拷贝）+ 种子矩形 → `goodFeaturesToTrack`（种子区内上限约 150 点）→ `calcOpticalFlowPyrLK` → 前后向误差过滤 → `estimateAffinePartial2D`/`estimateAffine2D` + RANSAC 得旋转/缩放四边形；可靠点不足或变换异常判丢失；如官方 AAR 含 `org.opencv.tracking` 则加 TrackerMIL 位移/尺度融合（先 `jar tf` 核验，不含则不做）。
- 新增 `app/camera/tracking/SubjectTrackerHub.kt`：节拍节流、种子来源（默认引导框/点按/条码角点外扩）、调用 tracker、输出归一化 `TrackedSubject?` 回调主线程；OpenCV 调用全部 confined 到相机分析线程，Mat 及时 release。
- 删除 [BarcodeScanViewfinder.kt](../../../device/app/src/main/java/com/meditag/app/camera/BarcodeScanViewfinder.kt)：逻辑迁出并验证后删除，避免两套会话回潮。
- 修改 [MainActivity.kt](../../../device/app/src/main/java/com/meditag/app/MainActivity.kt)：`Screen.ENTRY` 只注入一个 `unifiedViewfinder`（替换 `autoCaptureViewfinder` + `scanViewfinder` 两个参数）；`barcodeScanner` 仍注入给统一相机使用。

### presentation
- 新增 `presentation/.../tracking/SubjectTrackingController.kt`：仿 [CaptureController.kt](../../../device/presentation/src/main/java/com/meditag/presentation/CaptureController.kt) 的协作类，持有**独立高频状态**（`StateFlow<SubjectTrackState?>` 或 Compose State），不经 `EntryViewModel.UiState`（避免 20–30fps 触发整屏重组）；内部接 `TrackSmoother`/`SubjectSeedPolicy`，提供 `onTrackUpdate`/`onTapSeed`/`reset`。
- 修改 [EntryViewModel.kt](../../../device/presentation/src/main/java/com/meditag/presentation/EntryViewModel.kt)：
  - `UiState` 增加相机模式（如 `cameraMode: CameraMode { AI, SCAN }`，与 `captureMode` 互斥协同）、`pendingBarcode: BarcodeResult?`（扫码模式结果卡状态，替代 Dialog 内 remember）、`scanEpoch: Int`、`detectedCodes: List<BarcodeResult>`（AI 模式去重实时码证据）、`codeEvidencePhotos: List<CapturedPhoto>`（码命中帧，`MedicineFace.CODE`）；
  - 新增 `enterScanMode()` / `exitScanMode()` / `onScanCodeFound(BarcodeResult)` / `consumePendingBarcode()` / `rescanBarcode()`；现有 `onBarcodeScanned` 识别流程保持不变；
  - AI 采集态实时码命中：去重收集 + 抓取当前帧 JPEG 存 `codeEvidencePhotos`（CODE face）+ 轻提示；`recognizeCaptured()` 组装照片时合并证据帧（注意现有 `onFramesReady` 会整体覆盖 `capturedPhotos`，证据帧走独立字段并在识别/入库组装时合并，避免被覆盖）；识别成功后用 `CodeEvidenceMerger` 合并码证据与候选，再进结果页；确认入库时证据照片随 `recognitionPhotos` 一并落盘；
  - 构造函数按需增加 `SubjectTrackingController`（在 VM 内 new，与 CaptureController 同模式，避免 Hilt 图改动）。
- 修改 [EntryScreen.kt](../../../device/presentation/src/main/java/com/meditag/presentation/EntryScreen.kt)：
  - 移除 `BarcodeScanDialog` 托管与 `scanViewfinder` 参数，相机区只挂 unifiedViewfinder（保持全屏相机底层 + 悬浮卡的已定稿布局）；
  - 新增相机内顶部模式切换（AI 识别 / 扫码，适老大控件，复用 `ElderlyPalette` 与现有 chip/按钮规范）；`AiCaptureCard` 的「扫码」按钮改为 `vm.enterScanMode()`（不再弹 Dialog）；
  - AI 模式挂现有 `CaptureGuidanceOverlay` + 新 `SubjectTrackingOverlay`；扫码模式挂新 `ScanModeOverlay`。
- 新增 `presentation/.../ScanModeOverlay.kt`：由 [BarcodeScanDialog.kt](../../../device/presentation/src/main/java/com/meditag/presentation/BarcodeScanDialog.kt) 演化的全屏扫码 overlay（顶部返回/模式切换/闪光灯、中部静态扫描框与提示、底部码结果卡 + 「开始识别 / 重扫 / 手动输入」），逻辑改读 VM 状态；删除 `BarcodeScanDialog.kt`。
- 新增 `presentation/.../SubjectTrackingOverlay.kt`：Compose Canvas 绘制动态圆角四边形/矩形 + 四角强调 + 状态色；用 `Animatable`/`animateRect` 或订阅 controller 平滑后状态做阻尼跟随；SEARCHING 显示呼吸静态引导框文案，LOCKED 堇紫，STABLE 变绿并提示「保持稳定」，LOST 灰蓝虚线 + 「请把药盒放回框内，或点一下药盒」；与 `CaptureGuidanceOverlay` 约定交接：LOCKED/STABLE 时静态框淡出，SEARCHING/LOST 时静态框接管。
- 修改 [CaptureGuidanceOverlay.kt](../../../device/presentation/src/main/java/com/meditag/presentation/CaptureGuidanceOverlay.kt)：接收追踪阶段，控制静态框透明度/文案，避免双框重叠。
- 测试：扩展 `EntryViewModelTest.kt` / `EntryViewModelStandaloneTest.kt`（模式互斥、扫码结果卡状态、AI 模式码证据去重与合并、证据照片不被抽帧覆盖）；现有 fake `AiRecognitionRepository` 接口签名尽量不动（合并放在 VM/domain 层）。

### 明确不做（本次范围外）
- 不引入 YOLO/NanoDet/MediaPipe/SAM；不做自训练与数据集标注（二期备选）。
- 不做云端 bbox 锚点接入（仅留种子接口）。
- 不做条码/文字区域动态框、不做结果照片多物品点选、不做多目标 trackId。
- 不改 server/web/NFC 载荷协议；不做离线缓存/补报。

---

## 三、Implementation Steps（依赖顺序）

1. **写设计文档**：新增 `docs/设备端_统一采集与主体追踪设计.md`（状态机、帧节拍、线程、坐标、合并、落盘、验收指标），必要时在产品规划文档加一行链接；提交评审（文档先行）。
2. **建立绿色基线**：`cd device && ./gradlew test :app:assembleDebug`，记录当前 APK 体积与测试数；确认真机 adb 连接（无真机则全程以单测 + 构建为门禁，真机项标注待验）。
3. **融合准备（不改 UI 行为）**：抽 `BarcodeAnalysisEngine`，让 ZXing/OCR 编排脱离独立 Session；为 `BarcodeResult.points` 与 ZXing 点位变换补 domain/data 单测。
4. **统一相机会话**：新增 `UnifiedCaptureViewfinder`/`UnifiedCameraSession`，按模式门控扇出（质量+录像 / 条码 / 未来追踪）；先保持两个旧入口可用，用开关或直接在 ENTRY 后替换装配。
5. **模式与状态迁移**：VM 增加 `cameraMode/pendingBarcode/scanEpoch` 等；新增 `ScanModeOverlay`；EntryScreen/MainActivity 切到统一 viewfinder；「扫码」按钮进入扫码模式；删除 `BarcodeScanDialog`、`BarcodeScanViewfinder` 与双 viewfinder 注入；ADB 回归扫码与录像两条旧路径。
6. **AI 模式实时码证据**：`detectedCodes` 去重、CODE 证据帧抓取与独立保存、`CodeEvidenceMerger` 合并、证据照片随入库落盘；补 VM 与 merger 单测；ADB 验证「录像中扫到追溯码」端到端。
7. **追踪 domain 层**：TrackingModels/TrackGeometry/TrackSmoother/SubjectSeedPolicy/RoiGeometry 正向映射 + 全套单测（先纯 JVM 把几何与平滑做扎实）。
8. **OpenCV 接入与 Spike**：加依赖/abiFilters/初始化；`OpenCvSubjectTracker` + `SubjectTrackerHub`；默认引导框种子 + 点按种子；在统一相机 AI 模式接出 normalized 轨迹并打日志；真机量：跟踪帧率、单帧耗时 P50/P95、APK 增量、发热、框漂移/丢失次数、旋转与反光表现（用 `android-adb-capture` skill 截图/录屏）。
9. **追踪 UI 与状态交接**：`SubjectTrackingController` + `SubjectTrackingOverlay` + 高频独立状态；动态框/静态框交接、状态色与提示、点按重置；适老对比度走 `ElderlyPalette` 并过 `ColorContrastTest` 规则（实色状态白字 ≥4.5:1）。
10. **多源种子（按 Spike 数据裁剪）**：条码角点外扩种子（依赖步骤 3 点位）必做；俯拍 MOG2/轮廓种子在有固定台/支架条件时做，否则保留接口并在文档标注待硬件真机调参。
11. **全量验证与文档收尾**：`./gradlew test`、`:app:assembleDebug`、lint 类检查（工程实际无 ktlint/detekt 门禁）；按第五节清单真机回归；更新设计文档实测数据与 `docs/设备端UI_Health风格重构.md`（如视觉规范变化）；更新项目记忆；**不自动 git commit/push**，完成后向用户报告并询问是否本地提交。

---

## 四、Dependencies and Considerations

- **OpenCV 体积/ABI**：官方 AAR 全 ABI ~122MB，仅 `arm64-v8a` 后预期 APK 增量数十 MB（以步骤 2/8 实测为准并记录）；若增量不可接受，fallback 为移除 OpenCV、用纯 Kotlin 实现 Y 平面 LK 光流/帧差轮廓（工作量上升、能力下降），需用户重新拍板。
- **线程模型**：所有 ImageProxy 处理在现有单相机分析线程串行（`Executors.newSingleThreadExecutor`），OpenCV 调用不得阻塞超过帧间隔；跟踪与条码用各自时间节流；`ImageProxy.close()` 与 Mat `release()` 用 try/finally 保证；不得跨线程持有 ImageProxy。
- **帧节拍**：延续 KEEP_ONLY_LATEST；质量 200ms、ZXing 300ms、OCR 600ms、跟踪 ~33–50ms（可按真机降到 10–15fps 输出 + 渲染插值）、实时 AI 门控沿用 `RealtimeGuidanceEngine`；录像期间三路 use case 并发失败时沿用现有降级。
- **坐标对齐（历史坑）**：ROI/追踪框必须与 PreviewView 的 FILL_CENTER 裁切、sensor orientation、cropRect 对齐；纯函数映射有往返单测，真机用 ADB 截图叠加十字/已知位置物体校准；优先使用 CameraX `CoordinateTransform` 做权威转换。
- **高频状态不进 UiState**：追踪坐标走独立 StateFlow/Compose State，overlay 局部订阅；`UiState` 只放低频相位/提示。
- **相机资源纪律（历史坑）**：任何模式/弹窗切换都要确保旧 analyzer 停止、补光灯复位、会话 unbind；统一为单会话后不再有双会话抢占，但仍要在退出采集/扫码模式时复位 torch 与分析门控，遵守「非采集态不跑采集逻辑」。
- **手势冲突**：点按给种与点击对焦复用同一 touch 处理；顶部按钮/底部卡片区域由 Compose 消费触摸，不穿透到 PreviewView。
- **分层**：domain 不依赖 Android/OpenCV（模型与纯几何/策略/合并器可 JVM 单测）；OpenCV、YUV、CameraX 转换留在 app；presentation 只持有状态与 Compose；data 负责 ZXing/网络/存储。
- **依赖兼容**：OpenCV 4.13 minSdk 24 与项目 minSdk 26 兼容；R8/混淆若开 release minify 需补 OpenCV/ML Kit 规则（本期门禁为 debug，release 规则在文档列出并尽量验证 `:app:assembleRelease` 不强制）。
- **许可**：OpenCV Apache-2.0、CameraX/ML Kit/ZXing 现有许可不变；不引入 AGPL 代码；参考仓库代码不直接搬运（crysxd 仓无 license、nihui 示例仓无 LICENSE）。
- **测试后门**：不允许通过放宽/删除现有断言让测试变绿；EntryViewModel 既有测试覆盖的识别/入库/重复码/NFC 行为必须保持。

---

## 五、Validation（验证计划）

### 自动化
- `cd device && ./gradlew test` 全模块全绿（含新增 TrackSmoother/SubjectSeedPolicy/TrackGeometry 往返/CodeEvidenceMerger/Zxing 点位变换单测，以及 EntryViewModel 模式与证据流程测试）。
- `./gradlew :app:assembleDebug` 成功；记录 APK 体积与 OpenCV 初始化结果。
- 如条件允许，跑 `:app:assembleRelease` 验证混淆规则；失败则在文档记录为已知项。

### 真机（红米 Note 14 Pro，adb 可用时，使用 android-adb-capture skill）
1. 录入页布局无回归：全屏相机底层 + 悬浮卡片、适老字号、横屏紧凑高度不截断。
2. AI 模式全流程：开始 → 静态框/动态框交接 → 旋转药盒、前后移动、短暂遮挡、药板/药盒切换 → 框跟随与丢失提示 → 22 秒引导/手动完成 → 抽帧识别 → 结果页 → 确认入库 → 照片（含 CODE 证据帧）在应用内/存储路径可查 → NFC 写板流程不受影响。
3. 扫码模式：进入/退出/重扫/手动输入/闪光灯；ZXing 一维码与 ML Kit 追溯码 OCR 两条路径；扫到后结果卡 → 开始识别 → 与现有 `recognizeByCode` 行为一致；扫码模式下不启动录像。
4. AI 模式实时码：录像中把追溯码面对准镜头，出现去重提示且不打断录制；识别候选正确合并码内日期/traceCode；冲突场景（码日期与 AI 日期不一致）结果页保留人工裁决。
5. 追踪性能：logcat 输出跟踪帧耗时/帧率；连续运行 ≥5 分钟观察发热、内存、相机崩溃；框无明显抖动/拖影（录屏复核）；息屏/切后台/来电后相机恢复或优雅退出。
6. 相机纪律：非采集态分析停止、torch 关闭；模式快速来回切换 20 次无相机泄漏/崩溃；权限拒绝路径正常。
7. 回归：药箱库存、NFC 碰一碰、语音助手（全局球/overlay）、设置页不受影响。

### 数据交付
- 在设计文档回填：APK 增量、跟踪 P50/P95 耗时与帧率、典型场景成功率/丢失次数、坐标对齐截图证据；给出「一期达标 / 需二期检测器（自训 YOLO/NanoDet）」的明确结论与阈值建议。

---

## 六、Risks（风险与应对）

| 风险 | 影响 | 应对/Fallback |
|---|---|---|
| OpenCV AAR 体积过大或 HyperOS 兼容问题 | 包体膨胀/native 崩溃 | 仅 arm64-v8a + R8/资源裁剪；`OpenCVLoader` 失败降级为纯 Kotlin 跟踪；极端情况下移除依赖 |
| LK/MIL 在纯白药板、铝箔反光、快速旋转/运动模糊下漂移丢失 | 追踪框不可用 | 多源种子/纠偏（条码角点、OCR、MOG2、点按）+ 丢失状态提示；Spike 数据不达标则启动二期自训单类检测器（MedPackID + 自采 200–500 张，YOLO11n-INT8/NanoDet），检测降频做锚点、跟踪做插值 |
| 统一会话融合引入核心录入回归 | 阻断主流程 | 小步提交、每步跑全量 test 与 assembleDebug；先抽引擎再换 UI；保留旧路径直到新路径 ADB 验证通过才删旧文件；出问题可分步回滚 |
| 高频追踪状态导致 Compose 重组卡顿 | UI 掉帧 | 独立 StateFlow/State + overlay 局部订阅；坐标平滑在 domain/渲染层；禁止每帧写 UiState |
| 坐标映射在真机错位（历史高发坑） | 框与物体不贴合 | 纯函数往返单测 + CoordinateTransform 权威转换 + ADB 截图校准；预留真机标定常量 |
| AI 模式自动扫到无关码/误合并 | 污染药品档案 | 码仅作证据与空缺填补、不覆盖已确认字段；去重 + 置信/GS1 校验；最终人工确认；证据来源在结果页可见 |
| 录像中切换扫码模式/退出造成相机或录像状态错乱 | 崩溃/资源泄漏 | 模式互斥状态机；切出走现有 stop/cancel 与 unbind；analyzer 门控读同一不可变状态；快速切换压力测试 |
| 固定俯拍 MOG2 需硬件台，当前硬件未打印 | 俯拍策略无法充分验证 | 代码/单测先行，真机手持模拟静止背景；阈值与效果待硬件就绪后专项调参，不阻塞主流程 |
| 参考开源代码许可风险 | 法务 | 只参考 Apache-2.0 项目思路并自行实现；不拷贝无 LICENSE 仓库（nihui 示例、crysxd、ByteTrack 安卓移植）代码；不引入 AGPL 权重 |
