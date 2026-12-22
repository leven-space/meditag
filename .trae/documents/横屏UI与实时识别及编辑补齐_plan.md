# 横屏 UI 重构 · 实时智能识别引导 · 信息编辑补齐 实施计划

> 范围：`device/` Android 端（Kotlin + Compose，固定横屏适老药箱）。
> 已与用户确认的四项决策：
> 1. **安装** Google 官方 `android/skills` 的 `jetpack-compose/adaptive` skill 到本工作区，并按其清单 + 用户提供的三张设计原则图审计并修复；
> 2. 视频引导升级采用 **A 档：智能阶段式实时识别**（边录边节流送帧给多模态模型，按识别到的字段/药面动态引导，信息集齐自动完成；保留手动完成与超时兜底）；
> 3. UI 重构覆盖 **采集引导浮层、录入页、识别结果页、药箱详情/编辑与扫码面板** 全部四个场景；
> 4. 编辑能力补齐 **结果页内联编辑、大字号日期选择器、效期改后联动重写 NFC、编辑入口前置**。

---

## 一、Repository Research（调研结论与证据）

### 1. Skill 现状

- Google 官方 [android/skills](https://github.com/android/skills)（11.1k⭐，Apache-2.0）含 `jetpack-compose/adaptive/SKILL.md`（2026-12-05 更新），覆盖 letterbox 黑边治理、WindowSizeClass/MediaQuery、导航栏自适应、多窗格 list-detail、配置变更状态保存、大触控目标、键盘/鼠标适配；参考文件含 `letterboxing.md`、`foldable-tabletop.md` 等。
- TRAE 插件市场当前**没有** Android 原生 skill（只有 Web 前端类）；工作区 skill 目录为 [.trae/skills/](file:///Users/leven/Workspace/meditag/.trae/skills)（已有 `android-adb-capture`）。
- 注意：adaptive skill 前提含 Navigation 3，本项目未使用；**只采纳布局/窗口/状态原则，不升级导航、不引入无关依赖**。

### 2. UI 遮挡/信息窗口小的代码级根因

- **录入页非采集态**：[EntryScreen.kt#L158-L211](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/EntryScreen.kt#L158-L211) 在紧凑横屏把主体 Row 写死为 `bodyHeight = 视口高 - 顶栏 - padding`（最小 230dp），右栏 `MedicineFormCard` 内容超出固定高度后**列内不可滚动 → 字段/按钮被裁切**；外层 `ElderlyScreen` 的滚动与固定高度互相矛盾。
- **采集引导浮层**：[EntryScreen.kt#L304-L496](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/EntryScreen.kt#L304-L496) 使用多层 `Align` 叠加：顶部 Row、底部按钮 Row、`align(BottomCenter).padding(bottom=88dp)` 的倒计时胶囊、Canvas 引导框（top 0.25 / bottom 0.72）。矮横屏（安全区后高约 347dp）下硬偏移导致胶囊、按钮、引导框互相压占。
- **识别结果页/药箱详情**：共用 [HealthOverlayPanel#L759-L849](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/components/HealthComponents.kt#L759-L849)，虽有滚动，但全屏弹层 = 52dp 头 + 常驻三按钮底栏 + 关键信息卡 + QA 助手 + 帧卡 + 说明书长文纵向堆叠，**关键信息可视面积小**；且结果页 [KeyInfoCard](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/RecognitionResultPanel.kt#L236-L297) **只读**，改字段必须先"返回修改"。
- **扫码面板**：[BarcodeScanDialog.kt#L113-L216](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/BarcodeScanDialog.kt#L113-L216) 取景框用固定比例 + 46dp 底部 inset 居中，底部结果卡 + 三按钮在矮高度下与框间距紧张。
- 主题阈值：[ElderlyTheme.kt#L18-L54](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/theme/ElderlyTheme.kt#L18-L54) `COMPACT_HEIGHT_THRESHOLD_DP=480`、`ButtonHeight=64dp`、紧凑弹层头 52dp；Manifest 已固定 `screenOrientation="landscape"`。

### 3. 视频引导现状（机械、来不及）

- 固定 22 秒时间状态机 [VideoCapturePlan.kt](file:///Users/leven/Workspace/meditag/device/domain/src/main/java/com/meditag/domain/capture/VideoCapturePlan.kt)：正面 7s → 旋转 9s → 背面 6s，阶段/倒计时由 [CaptureController.onTick](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/CaptureController.kt#L76-L110) 按经过时间硬推进。
- 录制中 [AutoCaptureViewfinder.analyze](file:///Users/leven/Workspace/meditag/device/app/src/main/java/com/meditag/app/camera/AutoCaptureViewfinder.kt#L362-L382) 每 200ms 只做端侧亮度/清晰度/稳定度采样（`FrameSampler`/`AutoCaptureJudge`），**无任何实时 AI/OCR**；录完由 [VideoFrameExtractor](file:///Users/leven/Workspace/meditag/device/app/src/main/java/com/meditag/app/camera/VideoFrameExtractor.kt) 抽 6 帧，[EntryViewModel.recognizeCaptured](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/EntryViewModel.kt#L280-L342) 做**一次**多帧大模型识别。
- AI 仓储仅批量图片接口 [AiRecognitionRepository.recognizeByImage](file:///Users/leven/Workspace/meditag/device/domain/src/main/java/com/meditag/domain/repository/AiRecognitionRepository.kt#L14)；识别用例已内置 0.5 置信度过滤 [RecognizeMedicine.kt](file:///Users/leven/Workspace/meditag/device/domain/src/main/java/com/meditag/domain/usecase/RecognizeMedicine.kt)。
- 帧分析通道（ImageAnalysis YUV 帧 + 单线程 executor）可直接复用来编码实时送审帧，**无需新增 CameraX use case**（避免 Preview+VideoCapture+Analysis+ImageCapture 多路绑定失败）。

### 4. 编辑能力现状（已有一半，避免重复建设）

- **已存在**：药箱 → 药组详情 → 每盒"编辑"→ [EditForm](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/InventoryScreen.kt#L570-L628) 可改药名/规格/厂家/生产日期/有效期至/追溯码；[InventoryViewModel.saveEdit](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/InventoryViewModel.kt#L230-L274) → [UpdateMedicine](file:///Users/leven/Workspace/meditag/device/domain/src/main/java/com/meditag/domain/usecase/UpdateMedicine.kt) → `updatePack` 落库，含校验与单测；每块药板可[补写/重写 NFC](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/InventoryScreen.kt#L437-L463)。
- **缺口**：① 识别结果页不能内联编辑；② 全 App 无日期选择器（已全局搜索 `DatePicker` 无结果），日期纯文本手输；③ 库存编辑入口深（药箱→药组→盒→编辑），药箱卡片上的效期不可点；④ 修改效期后**不会联动重写已贴标签**，需逐板手动重写。
- Presentation 单测目录已存在：`EntryViewModelTest`、`EntryViewModelStandaloneTest`、`InventoryViewModelTest` 等，改动必须保持全绿并增补用例。

### 5. 三张设计原则图 → 本项目落地规则

- **视觉（Rule 01）**：禁止容器套容器与装饰性小字；颜色/阴影只用于状态层级；允许高信息密度但层级清晰 → 减少结果页/详情页嵌套卡片，状态色只表达 好/警告/过期/主操作。
- **交互（Rule 02）**：复杂度留底层、界面简单；操作立即反馈；二级功能按需展开 → QA/说明书/帧证据/编辑改为 Tab 或展开式；实时识别有"识别中/已找到"即时反馈；采集引导由识别状态驱动而非固定倒计时。
- **文案（Rule 03）**：说人话、一句一意、删 30%；不向老人解释内部实现 → 新引导语如"药名看到了，再把有效期那面放进框里"；UI 不出现"多模态/置信度/状态机/帧序号"等工程师词汇（"来自第 1 张画面"这类来源标注保留，属功能性信息）。
- 第 4 张图（04/04）用户未上传；若后续补发，再增量对齐。

---

## 二、Files and Modules（改动清单）

### 新增

- `.trae/skills/android-adaptive/`：从 `android/skills` 安装的 `jetpack-compose/adaptive` skill（`SKILL.md` + `references/`）。
- `device/domain/src/main/java/com/meditag/domain/capture/RealtimeGuidanceEngine.kt`：纯 JVM 实时引导决策引擎（送帧门控、目标迁移、自动完成信号、候选合并）。
- `device/domain/src/test/java/com/meditag/domain/capture/RealtimeGuidanceEngineTest.kt`。
- `device/app/src/main/java/com/meditag/app/camera/RealtimeFrameEncoder.kt`：ImageProxy(YUV) → 降采样 JPEG（最长边 1280、质量 80）。
- `device/presentation/src/main/java/com/meditag/presentation/components/ElderlyDatePicker.kt`：适老大字号日期选择（年月大格 + 可选具体日期 M3 DatePicker）。
- `device/presentation/src/main/java/com/meditag/presentation/CaptureGuidanceOverlay.kt`：从 EntryScreen 拆出的采集浮层，重构为三段式无重叠布局。

### 修改

- `docs/设备端单机模式_直连AI与NFC.md`：**先更新**——实时引导识别、横屏双栏原则、结果页内联编辑、效期变更后 NFC 重写队列。
- `device/AGENTS.md`：同步 CaptureController 不再是固定 22 秒节奏、编辑/重写队列的描述（小改）。
- `device/domain/.../capture/VideoCapturePlan.kt`：保留抽帧计划与 `sampleFrames`；固定总时长常量仅作抽帧锚点，会话硬上限改由 `RealtimeGuidanceEngine.MAX_SESSION_MS`（30s）表达；补充注释说明。
- `device/presentation/.../CaptureController.kt`：持有并驱动 `RealtimeGuidanceEngine`；新增实时帧/候选入口；`onTick` 改为引擎超时与自动完成判定；引导语音按状态变化 + 节流播报；保留质量提示与防打扰。
- `device/presentation/.../EntryViewModel.kt`：UiState 增加 `RealtimeGuidanceState`（目标/文案/色调/药名效期是否已找到/inflight/尝试次数）；新增实时帧回调与单飞识别协程（复用 `RecognizeMedicine`）；候选合并复用抽取的合并纯函数；为结果页追溯码补一个可编辑状态（以 `confirmAndSave` 实际读取链路为准）。
- `device/presentation/.../EntryScreen.kt`：非采集态改为安全区内"顶栏 + Row(weight) 双栏（左 AI 入口、右表单内部滚动 + 底部固定主按钮）"，删除固定 `bodyHeight` hack；采集态改用新 `CaptureGuidanceOverlay`；键盘自动滚动改挂右栏 scrollState。
- `device/presentation/.../RecognitionResultPanel.kt`：接入双栏；左栏关键信息支持"修改"内联编辑（含日期选择器）；右栏 Tab 按需承载 问答 / 识别依据帧 / 说明书。
- `device/presentation/.../components/HealthComponents.kt`：`HealthOverlayPanel` 增加可选 `sideContent` 与宽屏双栏模式（宽度 ≥720dp 且有 sideContent 时启用，主/侧栏各自滚动），现有调用零改动。
- `device/presentation/.../InventoryScreen.kt`：详情弹层双栏（左：药组摘要 + 批次选择；右：选中批次详情/编辑）；药箱卡片效期胶囊可点快捷编辑；接入日期选择器；效期变更后的重写引导 banner 与队列进度。
- `device/presentation/.../InventoryViewModel.kt`：增加 `selectedPackId/selectPack`、`quickEdit(group)`（定位最紧急效期批次并直接进编辑）、保存后的 `rewritePromptPackId` 与逐板重写队列（复用 `startBoardTagWrite/onTagWritten`，成功后自动推进下一已绑定板）；扩展 `InventoryViewModelTest`。
- `device/presentation/.../BarcodeScanDialog.kt`：改三段式布局，取景框在中部弹性区域内居中，压缩底部块，消除遮挡。
- `device/app/.../AutoCaptureViewfinder.kt`：分析回调中经 `RealtimeFrameEncoder` 编码并触发 `viewModel.onRealtimeFrameCaptured`（由引擎门控是否真正送帧）；会话上限跟随引擎；编码异常单帧跳过。
- 现有测试：`EntryViewModelTest`、`EntryViewModelStandaloneTest` 适配新状态/回调；如抽取候选合并函数则补对应单测。

---

## 三、Implementation Steps（依赖排序）

### 阶段 0 · Skill 安装与文档对齐

1. 调用 skill-creator，将 `android/skills` 仓库的 `jetpack-compose/adaptive` 安装到 [.trae/skills/android-adaptive/](file:///Users/leven/Workspace/meditag/.trae/skills/android-adaptive)；若不支持子目录安装，用 `git sparse-checkout` 拉到 `/tmp` 后复制。安装后阅读其 `SKILL.md` 与 `references/letterboxing.md`，把适用检查项（WindowInsets、尺寸类、多窗格、状态保存、触控目标）作为实现 checklist。
2. 若 ADB 有真机连接，先用 `android-adb-capture` 截取四个场景的**现状图**存 `/tmp/meditag_before/`（不进仓库），作为修复后对比基线。
3. 按 AGENTS.md「先更新文档再改代码」：更新 `docs/设备端单机模式_直连AI与NFC.md` 与 `device/AGENTS.md` 相关段落。

### 阶段 1 · UI 骨架与遮挡修复（纯 UI，可独立构建验证）

4. `HealthOverlayPanel` 增加可选双栏能力（默认行为不变）。
5. 重构 `EntryScreen` 非采集态双栏：左 AI 识别/扫码/相册，右表单（内部滚动 + 固定"确认入库"主按钮）；删除固定高度 hack；键盘避让与聚焦滚动迁移到右栏。
6. 新建 `CaptureGuidanceOverlay.kt` 三段式浮层（顶部状态 chips / 中部弹性取景+引导气泡 / 底部提示+操作），Canvas 取景框按中部区域换算；移除 88dp 硬偏移与重叠；倒计时弱化为辅助信息。
7. `BarcodeScanDialog` 同步三段式改造。
8. 视觉克制清理：去掉重复反馈行与装饰性小字，统一状态色与 `ElderlySizes` 常量（仅收敛本次触碰文件，不做全库魔法数字运动）。
9. 编译 + 真机截图验证四场景无裁切/无重叠，再进入功能阶段。

### 阶段 2 · 智能阶段式实时识别（A 档）

10. domain 新增 `RealtimeGuidanceEngine` 与候选合并纯函数：
    - 门控：预热 1200ms；质量必须通过 `AutoCaptureJudge`（过暗/模糊/晃动不送）；两次送帧间隔 ≥3000ms；单次录制最多 5 次；in-flight 单飞；会话硬上限 30s。
    - 目标迁移：`LOOK_NAME`（无药名）→ `LOOK_EXPIRY`（有药名缺效期）→ `READY`（药名+效期齐全且稳定 800ms，发出**一次性**自动完成信号）；药名/效期任一已找到即在 chips 上反馈。
    - 合并语义沿用现有 `applyCandidate` 的"空字段保留旧值"，实时结果只预填、不自动入库。
11. `CaptureController` 接入引擎：`onSample` 喂质量、`onTick` 处理超时/自动完成、候选到达后更新引导与语音（变化才播、节流防打扰；关键节点"找到药名/找到效期/自动完成"播报一次）。
12. `EntryViewModel` 增加实时状态与 `onRealtimeFrameCaptured(bytes)`：单飞协程调 `RecognizeMedicine.recognizeByImage(listOf(MedicinePhoto(FRONT, bytes, "实时画面")))`，成功回灌 `capture.onRealtimeCandidate` 并预填字段；失败静默降级（只保留质量提示，不打断录制，最终仍有 6 帧权威识别）。
13. `AutoCaptureViewfinder.analyze` 接 `RealtimeFrameEncoder`：引擎判定抓帧时在 analysis 线程完成 YUV→JPEG 降采样并回调；确保 `ImageProxy.close()` 在编码完成后执行。
14. 保留并复用录制→抽 6 帧→最终多帧识别→结果页的权威链路；实时识别仅用于引导与预填，最终结果以录完后的多帧识别为准（证据帧标注不受影响）。
15. 增补/更新 JVM 单测（引擎门控、迁移、自动完成一次性、合并空保留、现有 Capture/Entry 测试适配）。

### 阶段 3 · 信息编辑与日期选择

16. 新增 `ElderlyDatePicker`（年月 3×4 大格 + 年份切换；次级入口 M3 日期选择器选具体日），以尾部日历按钮形式接入三个日期入口：录入表单、库存 EditForm、结果页内联编辑；保留文本可手输。
17. `RecognitionResultPanel` 左栏加"修改"编辑态：药名/生产期/有效期/追溯码直接绑定 ViewModel 字段（追溯码补编辑状态并确保进入 `confirmAndSave` 链路）。
18. `InventoryScreen` 详情双栏化 + `selectedPackId`；药箱卡片效期胶囊快捷进入该盒编辑（`quickEdit`）。
19. 效期等关键字段保存变更后：若该盒存在已绑定板，显示"标签还是旧信息"引导条 → 进入逐板重写队列，复用现有 NFC 写入与回读校验，成功一块自动推进下一块；明确提示需逐板把标签靠近手机（NFC 物理限制，不存在一次批量写）。
20. 扩展 `InventoryViewModelTest`（批次选择、快捷编辑定位、重写队列推进/中断）。

### 阶段 4 · 全量验证与真机回归

21. `cd device && ./gradlew :domain:test :presentation:testDebugUnitTest`，再 `./gradlew :app:assembleDebug`、`./gradlew ktlintCheck`；失败先修到全绿，不放宽断言。
22. ADB 真机安装 debug，按场景截图回归：录入页双栏/键盘弹起、采集实时引导（chips 变化、动态语音、自动完成）、结果页双栏+内联编辑+日期选择器、药箱双栏+快捷编辑+重写引导、扫码面板；过滤 logcat 确认无崩溃、无 CameraX 绑定异常。
23. AI 实时识别、NFC 重写的端到端验收需要用户自备可用 Key 与标签，列为用户验收项；若无连接真机，明确标注该项未实测并交付构建产物。

---

## 四、Dependencies and Considerations

- 模块依赖方向不变：引擎/合并逻辑放 `domain`（纯 Kotlin/JVM 单测），Android 帧编码放 `app`，状态机与 Compose 放 `presentation`。
- 不引入 ML Kit、不升级 Navigation 3、不动 server/web；不做离线队列/补报（遵守 AGENTS.md 架构铁律，实时调用失败即降级/提示）。
- 所有新文案遵循三图原则；字号 ≥24sp、主触控 ≥64dp，尺寸优先使用 `ElderlySizes`。
- 双栏启用判据：宽度 ≥720dp **且** 非紧凑高度冲突；窄宽/键盘弹出自动退化为单栏滚动，复用 `imePadding` 与聚焦滚动。
- 工作区当前有未提交的"药组-批次-药板"三层模型改动；本次**不执行 git commit/push**，完成后汇总改动范围，由用户决定提交。

## 五、Validation（验收标准）

- 单测：新增引擎/合并测试全绿；`EntryViewModelTest`、`EntryViewModelStandaloneTest`、`InventoryViewModelTest`、`RecognitionResultTextTest` 等现有测试不回归。
- 构建：`:app:assembleDebug` 成功；`ktlintCheck` 通过。
- UI（真机截图前后对比）：四个场景在固定横屏（含矮高度紧凑模式）下**无信息裁切、无浮层重叠**；软键盘弹出时正在编辑的字段可见；主按钮始终可点。
- 实时引导：录制中可见"实时识别中/药名已找到/效期已找到"状态；引导语随识别结果变化；药名+效期集齐后能自动收尾，也始终可手动"提前完成"；弱网/AI 失败时录制与最终识别仍可完成。
- 编辑：结果页可直接改药名/效期并入库；日期选择器可回填 `yyyy-MM` 与 `yyyy-MM-dd`；库存效期胶囊可直达编辑；改效期保存后出现 NFC 重写引导并能逐板重写成功（需标签）。
- 文档与实现一致。

## 六、Risks（风险与对策）

1. **实时模型调用延迟/流量/费用**：3s 节流 + 最多 5 次 + 质量门控 + 单飞可取消；失败静默降级；最终 6 帧识别兜底，不改变权威结果链路。
2. **CameraX 帧编码线程/关闭时机**：复用 analysis 单线程串行编码，编码完成再 `close()`；降采样限内存；单帧异常跳过不影响录制。
3. **状态机重构回归**：保留 `VideoCapturePlan` 抽帧与最终识别管线，仅替换推进决策；小步修改并同步跑现有测试。
4. **双栏/键盘/适老尺寸碎片**：宽度+高度双判据，保留单栏退化与 ime 避让；以 ADB 真机截图为准，不仅靠预览。
5. **NFC 无法一次批量重写多标签**：队列化逐板引导，文案明确物理操作，不承诺"批量写"。
6. **adaptive skill 与项目 Compose/导航版本不完全匹配**：只取布局、窗口、状态保存原则，不盲目执行其 Navigation 3 迁移前提。
7. **第 4 张设计原则图缺失**：先按已确认三图执行，用户补发后如有冲突再做增量调整。

## 七、明确不做（Out of Scope）

- 方案 B（ML Kit 端侧 OCR 双轨）；
- server 后台与 web 看板改动、云端模式恢复；
- 第 4 张规则图相关的未知要求；
- 未经用户确认的 git commit / push / PR；
- 全库级别的魔法数字清理与无关重构。

---

## 八、完成审计与收尾验证（2026-12-22 00:40 自动续跑审计）

### 8.1 需求逐项证据核对

| 需求 | 状态 | 权威证据 |
|------|------|----------|
| 安装 adaptive skill 到本工作区 | ✅ 已证实 | `.trae/skills/adaptive/` 18 个文件；安装前后 SHA-256 清单 `diff` 一致；`SKILL.md` frontmatter 合法（name=adaptive） |
| 用 skill 清单审计并修复四场景 | ⚠️ 代码完成、像素未验证 | 已应用 WindowInsets/尺寸类/多窗格/状态保存/大触控原则；代码改动见第二、三节；**无真机/模拟器截图证据** |
| 设计原则参考三张图 | ✅ 代码层落实 | 去容器套容器、删装饰小字、二级内容 Tab 按需展开、操作即反馈、文案口语化；见 `docs/设备端单机模式_直连AI与NFC.md` 第 10 节 |
| 信息窗口太小/被按钮与上下边框遮挡 | ⚠️ 结构性修复完成、渲染未验证 | 删除 EntryScreen 写死 `bodyHeight` 裁切；采集浮层改流式三段布局并删除 88dp 悬浮胶囊；扫码面板改中部弹性取景框；弹层宽屏双栏。单测不覆盖像素几何 |
| 实时视频流智能引导（A 档） | ⚠️ 逻辑与单测完成、端到端未验证 | `RealtimeGuidanceEngine`（11 单测）、`CaptureController` 接线、`RealtimeFrameEncoder`、相机分析回调；APK dex 含新类。**AI Key + 相机真机链路未跑** |
| 识别结果/药品库信息修改补充（含效期） | ⚠️ 功能与 VM 单测完成、UI 未截图 | 结果页内联编辑 + `ElderlyDatePicker`（三处共用）；库存效期胶囊 `quickEdit`；保存后 NFC 逐板重写队列；`InventoryViewModelTest` 13 项（含 2 新增） |
| 先对齐需求再改 | ✅ | AskUserQuestion 四决策确认 + 本计划 NotifyUser 批准 |
| 自动化质量门禁 | ✅ 全绿 | `./gradlew test :app:assembleDebug` BUILD SUCCESSFUL；presentation 108 测试 / domain 引擎 11 测试 0 失败；IDE GetDiagnostics 0；APK 57,977,949 字节（00:33） |

### 8.2 当前环境缺口（阻塞最终视觉/端到端验收）

- `adb devices` 空（含 `adb mdns services` 与 `android-adb-capture` 脚本均报 no devices/emulators）：无安卓真机；
- 本机无 emulator 二进制（`/opt/homebrew/share/android-commandlinetools/emulator` 不存在，无 `~/Library/Android/sdk`，无 Android Studio）；
- 无 system-images；Gradle 缓存无 Robolectric / `ui-test-junit4`，presentation 模块也无此类测试依赖，无法直接做 JVM 渲染断言；
- 2026-12-22 04:40 第三轮续跑重新执行 `./gradlew test`：BUILD SUCCESSFUL，当前工作区 JVM 门禁仍全绿（代码自 00:33 后无改动；新增的 `hardware/` 为独立 3D 打印件目录，不影响构建）。

#### 目标硬件基线（来自 `hardware/openscad/config.scad` 与 `hardware/preview/`）

- 真机：**Redmi Note 14 Pro**（裸机 162.33×74.42×8.4mm，2712×1220），横屏 dp 约 **904–986 × 407–443dp**，高度 `<480dp` 必然走 `LocalElderlyCompact` 紧凑布局——真机回归按此尺寸核对，不能只看预览；
- 结构姿态：顶部 U 形摇臂 + 手机夹框在**扫描姿态下横置、摄像头朝下**对准 176×98mm 扫描台（含 Φ25 NFC 标签位），与 App「固定横屏 + 全屏相机 + ROI 引导框」设计一致；前斜面楔形托为朝向老人的另一装配姿态；
- 回归时重点用 `uiautomator dump` 的 bounds 核对：紧凑高度下采集浮层顶栏（返回 64 + 标题 + 阶段胶囊 + 状态 chips + 补光灯预留 60dp）是否在 904dp 宽内不溢出，以及结果/药箱双栏在 ≥720dp 阈值正确启用。

### 8.3 收尾验证方案（需选择，批准后执行）

- **路径 A（推荐，证据最强）**：用户用 USB/无线 ADB 连接药箱真机并停在桌面 → 执行 `android-adb-capture` 技能流程：安装 `app-debug.apk` → 依次截取 ①录入页双栏+软键盘 ②实时采集引导（含 chips/动态文案）③识别结果双栏+内联编辑+日期选择器 ④药箱详情双栏+快捷编辑+重写引导 ⑤扫码面板 → Read 截图做几何核对，发现遮挡/溢出立即修复并重跑 `test + assembleDebug`。相机/NFC/AI 实时链路按技能约定由用户操作配合连续截图验证。
- **路径 B（仅布局冒烟）**：批准用 sdkmanager 安装 `emulator` + `system-images;android-34;google_apis;arm64-v8a`（约 1–1.5GB，写入 SDK 目录，仓库外），创建横屏 AVD 跑截图冒烟；相机/NFC/真实 AI 仍无法端到端验证。
- **路径 C（可重复自动化）**：给 presentation 增加 Robolectric + `androidx.compose.ui:ui-test-junit4` test 依赖，新增横屏 904×407dp 下 Entry/Inventory/Result 弹层的组合渲染冒烟测试（断言节点存在、无 measure 异常），不产出真实像素。
- 审计中发现的两个低成本加固项（随下次代码修改一起做）：`ElderlyDatePicker` 的 `"%04d-%02d".format()` 显式使用 `Locale.US`；如真机截图发现紧凑高度仍紧张，再按 adaptive skill 复核 `HealthOverlayPanel` 头部/底栏高度。

### 8.4 真机回归与追加修复（2026-12-22 07:23–07:55，Redmi 24115RA8EC / 2712×1220@480）

用户连接真机后执行路径 A，截图存于 `/tmp/meditag_*.png`（仓库外）。实测与追加修复：

| 场景 | 真机证据 | 结果/追加修复 |
|------|----------|---------------|
| 首页/挖孔 | `meditag_01_launch.png`：左侧 130px 系统挖孔黑边；`dumpsys` 显示 `AppBounds=Rect(130,0-2712,1172)`、未设 cutout 模式 | MainActivity 增加 `LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES`；复测 `meditag_fix_01_home.png` 黑边变为背景安全区，终版 `meditag_final_home.png` 正常 |
| 录入页 | `meditag_02_entry.png`：双栏完整、日期日历入口可见、确认入库常驻 | 通过 |
| 采集浮层 | `meditag_03_capture.png` 发现底部提示背景被撑成整条大黑胶囊、实时转圈过小像杂点；`meditag_fix_09_capture.png` 复测：提示按内容包裹贴右、新增「识别中」胶囊、药名/效期 chips 与阶段胶囊不溢出 | 已修（Box weight + CenterEnd、识别中带文字胶囊） |
| 实时/最终识别链路 | 视频录制→自动收尾→多帧识别成功返回「盐酸小檗碱片」（`meditag_04_capture_late.png`，AI 标注来自第 4 帧/13.0s）；相册选图→识别成功返回「莲芝消炎滴丸」并加载 AI 说明书（`meditag_verify_result.png`） | 真机端到端通过（含真实 AI Key/网络）；空画面时正确降级为「没有识别出药品信息，请重拍」（`meditag_fix_10_result.png`） |
| 结果页双栏/内联编辑 | `meditag_verify_result.png`：固定 Tab（问答/识别依据/药品说明）+ 关键信息左栏 + 帧依据横滑；`meditag_verify_edit.png`：内联编辑可用；发现编辑态标注横幅挤占表单 | 已修：编辑态隐藏标注横幅（`RecognitionResultPanel`） |
| 日期选择器 | `meditag_07_datepicker_open.png` 发现横屏仅显示 1–9 月、10–12 月与操作行溢出；`meditag_fix_05_datepicker_fit.png` 复测：4 列×3 行 12 个月 + 选日期/清除/取消完整可见 | 已修（紧凑尺寸、整窗滚动兜底、`Locale.US`）；「选具体日期」截断文案改为「选日期」 |
| 药箱/快捷编辑 | `meditag_10_inventory.png` 首屏药品卡被压底；紧凑化筛选/搜索后 `meditag_fix_02_quickedit.png` 快捷编辑首屏即见药名+效期；`meditag_fix_06_detail_footer.png` 详情底栏常驻「编辑/删除」 | 已修：筛选 52dp/24sp、编辑表单效期前置并紧凑化；批次主操作从滚动区上移到固定底栏 |
| 扫码面板 | `meditag_fix_08_scan.png`：取景框在中部弹性区居中，提示与「重新扫/手动输入」底部流式排列，无重叠 | 通过 |
| 质量门禁 | 终版 `./gradlew test :app:assembleDebug` BUILD SUCCESSFUL；domain 205、presentation 108 测试 0 失败；GetDiagnostics 0；APK 57,980,395B 安装成功，冷启动无 FATAL | 通过 |

未覆盖的真机项（需 NFC 标签/更长操作）：效期变更后的逐板 NFC 重写队列未用真实标签走一遍；实时引擎「药名+效期集齐自动收尾」在真实镜头前的完整迁移未专门摆拍（引擎逻辑由 11 个 JVM 单测覆盖，真机已验证送帧/状态 chips/识别链路与手动收尾）。

### 8.5 结论

计划第二~四节全部完成，且第五节验收项除 NFC 实卡重写外均已有真机截图/UI dump/单测/构建证据；NFC 逐板重写复用原有已验证的写入+回读链路，新增的只是队列推进（含 ViewModel 单测）。目标达成，代码仍未提交 git。
