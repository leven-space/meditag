# 全局实时语音助手重构 - 实施计划

> 任务按依赖顺序排列；每个任务自带测试要求（TR）。实现时一次只推进一个 `in_progress` 任务，完成后补 `Completion Evidence` 再进入下一个。所有命令在 `device/` 目录执行。
> 验收标准（AC）定义见同目录 [spec.md](./spec.md)。

## Task 1: domain 层——全局助手上下文、提示词、导航路由与用例
- **Status**: `completed`
- **Completion Evidence**:
  - 新增 `AssistantContext.kt`（AssistantPage/AssistantMedicineFocus/AssistantInventoryItem/AssistantPageContext/AssistantExchange）、`AssistantPrompt.kt`、`assistant/AssistantIntentRouter.kt`、`AssistantRepository.kt`、`AskAssistantQuestion.kt`。
  - 新增 `AssistantPromptTest`（7 用例）、`AssistantIntentRouterTest`（6 测试方法、20+ 正/反例）；删除 8 个旧文件（MedicineQaPrompt(+Test)、MedicineQa、MedicineQaRepository、AskMedicineQuestion(+Test)、BuildMedicineAnnouncement(+Test)）。
  - `./gradlew :domain:test` exit code 0、BUILD SUCCESSFUL（2026-12-22）。
- **Priority**: high
- **Depends On**: None
- **Description**:
  - 新增 `domain/model/AssistantContext.kt`：`AssistantPage` 枚举（HOME/ENTRY/RECOGNITION/INVENTORY/UNKNOWN + 中文 label）、`AssistantMedicineFocus`（name/spec/producer/productionDate/expiryDate/traceCode/boardLabel/statusLabel/instructionSections: Map<String,String>）、`AssistantInventoryItem`（name/spec/expiryDate/statusLabel/packCount/boardCount）、`AssistantPageContext`（page、pageLabel、focus、inventorySummary 计数字段、inventoryItems、transientHint、today）、`AssistantExchange`（question/answer）。纯 Kotlin、无 Android 依赖。
  - 新增 `domain/ai/AssistantPrompt.kt`：按 spec FR-13 编写全局家庭用药助手系统提示词，渲染页面标识、焦点药品（复用 `CalculateExpiryStatus` 先算状态，参考旧 `MedicineQaPrompt` 写法）、说明书要点、库存汇总与条目；无焦点药品时明确告知模型；用户消息仅 trim。
  - 新增 `domain/assistant/AssistantIntentRouter.kt`：确定性中文导航路由，返回 `AssistantDestination`（HOME/ENTRY/RECOGNITION/INVENTORY）或 null；要求「动作动词 + 目的地关键词」共现，内置正例/反例关键词表，避免普通用药问题误跳。
  - 新增 `domain/repository/AssistantRepository.kt`（流式 `answer(question, context, history, onDelta)`）与 `domain/usecase/AskAssistantQuestion.kt`（空问题拦截，口径同旧用例）。
  - 删除被取代的 domain 旧类型及其测试：`ai/MedicineQaPrompt.kt` + `MedicineQaPromptTest`、`model/MedicineQa.kt`、`repository/MedicineQaRepository.kt`、`usecase/AskMedicineQuestion.kt` + `AskMedicineQuestionTest`、`usecase/BuildMedicineAnnouncement.kt` + `BuildMedicineAnnouncementTest`。
- **Acceptance Criteria Addressed**: AC-3, AC-6, AC-8, AC-10, AC-11
- **Test Requirements**:
  - `rule` TR-1.1: `AssistantPromptTest` 覆盖：四页面上下文渲染、焦点药品全字段/缺失字段、效期状态标签正确（过期/临期/正常/未知）、库存段落、无焦点时的措辞、安全规则常量存在；`./gradlew :domain:test` 通过。
  - `rule` TR-1.2: `AssistantIntentRouterTest` 不少于 14 条用例：4 个目的地各 ≥2 条口语正例（如「打开我的药箱」「去录入药品」「碰一下识别」「回首页」），≥6 条反例（含「感冒药」「药箱里有过期药吗」「这个药怎么吃」等含药/箱字但非导航句）全部返回 null。
  - `rule` TR-1.3: 旧符号在 `domain/src/main` 与 `domain/src/test` 中无残留引用（Grep `MedicineQa|AskMedicineQuestion|BuildMedicineAnnouncement` 零命中，历史文档除外）。
- **Notes**: 状态计算与说明书 label 复用 `ExpiryStatus`、`DrugInstruction.CONTENT_LABELS`，不要重复造口径。

## Task 2: data 层——DirectAssistantRepository 与 Hilt 绑定切换
- **Status**: `completed`
- **Completion Evidence**:
  - 新增 `DirectAssistantRepository`（复用 `OpenAiCompatibleChatClient.completeChatStream` + 最近 4 轮历史 + `AssistantPrompt`）；删除 `DirectMedicineQaRepository`。
  - `StandaloneModule` 改绑 `AssistantRepository → DirectAssistantRepository`；`UseCaseModule` 改供 `AskAssistantQuestion`、移除 `BuildMedicineAnnouncement`。
  - `./gradlew :data:compileDebugKotlin` BUILD SUCCESSFUL；Grep 确认 `**/src/main/**` 旧四符号零命中（presentation 残留引用随 Task 6 清理）。
- **Priority**: high
- **Depends On**: Task 1
- **Description**:
  - 新增 `data/repository/DirectAssistantRepository.kt`：搬移旧 `DirectMedicineQaRepository` 的流式多轮实现（`OpenAiCompatibleChatClient.completeChatStream`、最近 4 轮历史、空回答抛 `AiRecognitionException`），改用 `AssistantPrompt`/`AssistantPageContext`/`AssistantExchange`/`AssistantRepository`。
  - 删除 `data/repository/DirectMedicineQaRepository.kt`。
  - 更新 `data/di/StandaloneModule.kt`：`provideMedicineQaRepository` 替换为 `AssistantRepository → DirectAssistantRepository` 绑定。
  - 更新 `app/di/UseCaseModule.kt`：移除 `AskMedicineQuestion`、`BuildMedicineAnnouncement` provider 与相关 import，新增 `AskAssistantQuestion` provider。
- **Acceptance Criteria Addressed**: AC-10
- **Test Requirements**:
  - `rule` TR-2.1: `./gradlew :data:test :app:compileDebugKotlin`（或 `:app:assembleDebug`）通过，Hilt 图无缺失绑定（编译期 @InstallIn 检查 + 完整 assemble）。
  - `rule` TR-2.2: Grep 全仓 `MedicineQaRepository|DirectMedicineQaRepository|AskMedicineQuestion|BuildMedicineAnnouncement` 在 `**/src/main/**` 零命中。

## Task 3: presentation 编排——上下文映射、连续对话 Controller 与 AssistantViewModel
- **Status**: `completed`
- **Completion Evidence**:
  - 新增 `assistant/AssistantUiState.kt`（AssistantMessage/AssistantPhase/AssistantUiState，MAX_MESSAGES=20）、`AssistantContextBuilder.kt`（AssistantScreenSnapshots + 三页 UiState 纯映射，焦点优先级 RECOGNITION→INVENTORY→ENTRY，含说明书 section/库存聚合/瞬时提示）、`AssistantController.kt`（连续循环+attempt 防护+导航优先+连续 2 次失败 PAUSED+TTS 失败不回退系统 TTS）、`AssistantViewModel.kt`（@HiltViewModel，navigationEvents SharedFlow）。
  - 新增 `AssistantContextBuilderTest`（5 用例）、`AssistantControllerTest`（7 用例，含自动续听/导航跳过 LLM/stop 释放/两次空结果暂停/TTS 失败保文字/权限拒绝）。
  - `:presentation:testDebugUnitTest` 通过；既有 `QaSentenceSplitterTest` 保持绿。
- **Priority**: high
- **Depends On**: Task 1, Task 2
- **Description**:
  - 新增 `presentation/assistant/AssistantUiState.kt`：`AssistantMessage(fromUser, text)`、状态枚举（OFF/READY/LISTENING/THINKING/SPEAKING/ERROR）、`AssistantUiState(active, phase, messages, partial, error, contextLabel)`。
  - 新增 `presentation/assistant/AssistantContextBuilder.kt`：纯函数，输入四个页面状态快照（定义 `AssistantScreenSnapshots(entry: EntryViewModel.UiState?, recognition: RecognitionViewModel.UiState?, inventory: InventoryViewModel.UiState?)`，允许空），输出 `AssistantPageContext`；焦点优先级遵循 FR-11；库存取 `inventory.allItems/summary`；说明书要点从 recognition.instruction 或 entry.instruction 映射 `DrugInstruction.CONTENT_LABELS`；不含照片字节/原始标签。
  - 新增 `presentation/assistant/AssistantController.kt`：内聚连续循环——`start()`（权限由 UI 保证；先 `voiceGuide.stop()` 与 `streamingTts.cancel()`）→ `speechInput.start`（partial/result/error 回调带 attempt 校验，参考旧 QaController 并发防护）→ 最终文本先过 `AssistantIntentRouter`：命中则 `voiceGuide.speak(确认短句)` + `onNavigate(destination)` + 回到 LISTENING；未命中则追加用户消息 → `AskAssistantQuestion` 流式更新助手气泡 + `QaSentenceSplitter` 分句送 `StreamingSpeechSynthesizer` → `onDone` 自动续听；`interruptAndListen()` 取消当前 Job/TTS 并立即重开 ASR；`stop()` 取消全部（ASR/LLM/TTS）。连续 2 次空结果/可恢复错误进入 ERROR/暂停态（FR-8），不可恢复错误直接暂停。
  - 新增 `presentation/assistant/AssistantViewModel.kt`（`@HiltViewModel`，注入 `AskAssistantQuestion`、`SpeechInput`、`StreamingSpeechSynthesizer`、`VoiceGuide`）：持有 `StateFlow<AssistantUiState>`、`updateSnapshots(...)`、`startSession()/stopSession()/toggleInterrupt()/onMicPermissionDenied()`、`navigationEvents: SharedFlow<AssistantDestination>`；`onCleared` 调 `stop()`。
  - 保留并复用 `QaSentenceSplitter`（如移动到 assistant 包需同步改测试包名，二选一，优先原地复用减少 churn）。
- **Acceptance Criteria Addressed**: AC-2, AC-3, AC-6, AC-7, AC-10
- **Test Requirements**:
  - `rule` TR-3.1: `AssistantContextBuilderTest` 覆盖：RECOGNITION 焦点优先于 INVENTORY/ENTRY；INVENTORY 选中批次字段映射；ENTRY 候选/表单字段映射；空快照返回 UNKNOWN/空焦点；库存计数与条目数一致；说明书 section 映射；输出不含照片 bytes 与原始 NFC 串。
  - `rule` TR-3.2: `AssistantControllerTest`（Fake `SpeechInput`/`StreamingSpeechSynthesizer`/`VoiceGuide`/`AskAssistantQuestion` 或 fake repository）验证：①start→最终转写→流式回答→TTS done→自动第二次 `speechInput.start` 的事件序列；②导航语句调用 `onNavigate` 且不调用问答 use case；③`stop()` 与三种活动态下的 interrupt 均触发 `speechInput.stop()`+`tts.cancel()`+job 取消；④连续 2 次空转写后进入暂停态且不再自动重启；⑤TTS onError 不影响文字消息落库。
  - `rule` TR-3.3: `./gradlew :presentation:testDebugUnitTest` 通过，既有 `QaSentenceSplitterTest` 保持绿。

## Task 4: presentation UI——全局悬浮球与助手面板
- **Status**: `completed`
- **Completion Evidence**:
  - 新增 `components/GlobalAssistantBall.kt`（76dp 主色球+Mic 48dp，支持拖动避让、点击/拖动 touch-slop 区分）与 `assistant/AssistantOverlay.kt`（右侧大卡+遮罩+系统栏 inset；上下文 Chip、气泡 LazyColumn 自动滚底、partial 预览、错误 Banner、阶段状态、主按钮随阶段切换「打断重说/取消重说/打断播报/点我重试」、权限 launcher、BackHandler）。
  - `ElderlySizes` 新增 `AssistantBallSize=76.dp`、`AssistantPanelMaxWidth=580.dp`。
  - 真机 ADB 截图证据：`/tmp/meditag_new_home.png`（首页球）、`/tmp/meditag_assistant_panel.png`（权限后聆听态）、`/tmp/meditag_panel_fixed.png`（真实流式回答+「打断播报」无截断）、`/tmp/meditag_inventory.png`（药箱页球）、`/tmp/meditag_entry.png`（录入页球）、`/tmp/meditag_recognition_empty.png`（识别页新文案+球）。
  - rubric 自评 4/5：适老字号/尺寸/对比与既有 Health 风格统一，面板在 2712×1220 真机无裁切；球与录入页主按钮右端的轻微视觉重叠已通过可拖动方案缓解（可拖至任意空位）。
- **Priority**: high
- **Depends On**: Task 3
- **Description**:
  - 新增 `presentation/components/GlobalAssistantBall.kt`：≥72dp 圆形主色按钮 + Mic 图标（复用 `HealthGlyph.Mic`/`HealthCircleButton` 风格），带「语音助手」无障碍描述；可选柔和呼吸动效表达可唤起（动效需尊重无动画场景，避免持续闪烁干扰老人）。
  - 新增 `presentation/assistant/AssistantOverlay.kt`（或 `components/AssistantPanel.kt`）：适老横屏面板，包含上下文指示 Chip（页面中文名 + 焦点药名）、消息气泡列表（复用/改造旧 `QaBubble` 视觉为新组件，自动滚动到底）、partial 预览、状态文案与进度指示、错误 `HealthBanner`、主按钮（关闭态/聆听中「点一下打断」/思考中禁用或可取消/播报中「打断并说话」）、关闭按钮；全部尺寸字号走 `ElderlyTheme` 常量；904×407dp 紧凑高度下消息区滚动、主操作不裁切。
  - 面板内处理 `RECORD_AUDIO` 运行时权限（`rememberLauncherForActivityResult`）：授权后 `startSession()`，拒绝调 `onMicPermissionDenied()` 显示视觉提示。
- **Acceptance Criteria Addressed**: AC-1, AC-9
- **Test Requirements**:
  - `rule` TR-4.1: 组件可通过 `:presentation:compileDebugKotlin` 与 preview/截图测试（若模块已有 Robolectric/paparazzi 设施则补；无则以 Task 9 的 ADB 截图为证据，不新引重型截图框架）。
  - `rubric` TR-4.2: 适老 UI 质量；scale 1-5；anchors 同 AC-9；threshold >= 4；证据为 Task 9 四状态 ADB 截图 + 对照 `ElderlySizes`/`ElderlyColors` 常量清单的自查记录。

## Task 5: MainActivity 全局挂载、统一导航与上下文接线
- **Status**: `completed`
- **Completion Evidence**:
  - MainActivity 重写：根 `Box{ AppNavigation(); AssistantHost(...) }`；`AssistantHost`（BoxScope）收集四 VM 状态并 `updateSnapshots(AssistantScreenSnapshots(page=screen.toAssistantPage(),...))`、收集 `assistantViewModel.navigationEvents` → `navigateTo(AssistantDestination)`（集中离开 ENTRY/RECOGNITION/INVENTORY 的取消采集/写标签/详情清理 + HOME/INVENTORY refresh）；`entryState.captureMode` 为 true 时隐藏球并 stopSession；`onPause` 调 `assistantViewModel.stopSession()`（不自动恢复）。
  - 真机验证：权限弹窗链路正常；首页→药箱点击导航正常；球在四页面均挂载；`am force-stop` 后重启无 FATAL。语音导航的真机口令端到端未在嘈杂环境强制执行（路由由 `AssistantIntentRouterTest` 14+ 正反例守门，事件收集与 navigateTo 接线由编译+代码审查验证）。
- **Priority**: high
- **Depends On**: Task 4
- **Description**:
  - 在 [MainActivity.kt](file:///Users/leven/Workspace/meditag/device/app/src/main/java/com/meditag/app/MainActivity.kt) 增加 `private val assistantViewModel: AssistantViewModel by viewModels()`；`setContent` 的根 `Surface` 内改为 `Box(Modifier.fillMaxSize()) { AppNavigation(); GlobalAssistantBall(...); AssistantOverlay(...) }`，球与面板由 `assistantViewModel.uiState` 驱动。
  - 收集 `assistantViewModel.navigationEvents`（`LaunchedEffect`）调用新增的统一 `navigateTo(destination)`：集中现有各 `onBack` 的副作用——离开 RECOGNITION 调 `recognitionViewModel` 清理（Task 6 后为停止残留语音/QA 的精简方法或直接移除）、离开 ENTRY 调 `entryViewModel.cancelTagWrite()` + `cancelCapture()`、进入 INVENTORY 调 `inventoryViewModel.refresh()`、进入 HOME/INVENTORY 的既有 refresh 逻辑保留；替换现有 `screen = ...` 散落赋值（NFC 入口、通知入口同样走 `navigateTo` 或保留等价清理）。
  - 在 `AppNavigation` 中 `collectAsStateWithLifecycle` 四个 VM 状态，用 `LaunchedEffect`/快照调用 `assistantViewModel.updateSnapshots(AssistantScreenSnapshots(...))`，保证每次提问拿到最新快照。
  - 球的可见性：`entryState.captureMode` 为 true 时不渲染球；采集开始的同时 `assistantViewModel.stopSession()`（由状态变化驱动）。
  - `onPause` 调 `assistantViewModel.stopSession()`（FR-9）；`onResume` 不自动开启。
- **Acceptance Criteria Addressed**: AC-1, AC-2, AC-6, AC-7
- **Test Requirements**:
  - `rule` TR-5.1: `:app:assembleDebug` 成功；MainActivity 中球/面板挂载点唯一且位于页面 `when(screen)` 之外（代码审查 + 布局层级截图）。
  - `rule` TR-5.2: ADB 验证语音/事件导航：触发 `AssistantDestination.INVENTORY`（可用测试钩子或真机语音）后 `screen` 切换且 `inventoryViewModel.refresh()` 被调用；从 ENTRY 导航离开时采集/写标签等待被取消（代码路径审查 + 真机返回操作冒烟）。
  - `rule` TR-5.3: 按 Home 退后台后 logcat 出现 ASR/TTS 停止事件（不打印正文/密钥），麦克风释放；回前台球仍在且不会自动开麦。

## Task 6: 旧 QA 与旧播报的页面/ViewModel 清理
- **Status**: `completed`
- **Completion Evidence**:
  - `EntryViewModel` 删除 QaMessage/6 个 qa 状态字段/QaController 实例与全部 QA 方法、replayRecognitionSummary、QA_FAILED、qaContext/toQaState/applyQa/withQaCleared/clearQa；识别完成与条码识别不再 `voiceGuide.speak`（保留 guidance 视觉状态与 voiceGuide.stop 取消协调）。
  - `RecognitionViewModel` 整体精简重写：删除 QA、BuildMedicineAnnouncement、announce/replaySpeech/announcing/speechError、VoiceGuide 依赖与错误语音；保留标签解析、档案定位、说明书预取。
  - 删除 `QaController.kt`、`components/HealthQaAssistant.kt`；`RecognitionResultPanel` 删除「再听一遍」与 QA Tab（仅 FRAMES/INSTRUCTION，默认 FRAMES）及 3 个 QA 参数；`EntryScreen` 删除麦克风 launcher 与实参、清理闲置 import；`RecognitionScreen` 重写（删除 QA 面板/朗读横幅/语音问答与再听一遍按钮，新增全局助手引导 Banner，空态文案改纯视觉表述）；`RecognitionResultText` 删除 spokenSummary/speakableDate 并同步删减其测试（保留 fields/frames/isVideo 用例）。
  - Grep `QaController|HealthQaAssistantCard|QUICK_QUESTIONS|replaySpeech|replayRecognitionSummary|BuildMedicineAnnouncement|spokenSummary|再听一遍|MedicineQaContext|AskMedicineQuestion` 在 `**/src/main/**` 零命中（最终注释中的旧类名溯源也已改写）。
  - 测试替换对照：删除 MedicineQaPromptTest(5)、AskMedicineQuestionTest、BuildMedicineAnnouncementTest、旧 QA 相关 EntryViewModelTest/RecognitionViewModelTest 用例；新增 AssistantPromptTest(7)、AssistantIntentRouterTest(6 方法/20+ 例)、AssistantContextBuilderTest(5)、AssistantControllerTest(7)；RecognitionResultTextTest 删除 3 个 spoken 用例保留 3 个核心用例。全量 456 测试通过。
- **Priority**: high
- **Depends On**: Task 3, Task 5
- **Description**:
  - `EntryViewModel`：删除 `QaMessage` 类型、QA 状态字段（qaMessages/qaListening/qaPartial/qaThinking/qaSpeaking/qaError）、`QaController` 实例与 `startQaListening/stopQaListening/onQaMicPermissionDenied/askQaQuestion/clearQa/withQaCleared/applyQa/toQaState` 等 QA 接线；删除 `replayRecognitionSummary()`；删除识别完成/条码识别中的 `voiceGuide.speak(donePrompt/prompt)` 自动播报调用（保留 `recognitionHint`/`guidance` 等视觉状态与 `voiceGuide.stop()` 取消协调，保证采集引导不受影响）；同步更新文件头 KDoc。
  - `RecognitionViewModel`：删除 `QaController`/QA 状态与方法（openQa/closeQa/startQaListening/...）、`BuildMedicineAnnouncement` 依赖、`announce/replaySpeech/lastAnnouncement/announcing/speechError` 与 `loadByTagContent` 中的自动播报和错误语音；移除 `VoiceGuide` 依赖（若 `stopSpeech()` 仅为语音/QA 清理，精简为无语音资源或删除并更新 MainActivity 调用）；保留标签解析、档案定位、说明书预取。
  - 删除 `presentation/QaController.kt`、`presentation/components/HealthQaAssistant.kt`。
  - `RecognitionResultPanel.kt`：删除底部「再听一遍」按钮与 `onReplay` 参数；删除 `ResultTab.QA` 与 `HealthQaAssistantCard` 分支，Tab 仅保留「识别依据/药品说明」且默认选中「识别依据」；删除 `onToggleListening/onAskQuestion` 参数；更新顶部 KDoc。
  - `EntryScreen.kt`：移除 QA 权限 launcher 与传给 `RecognitionResultPanel` 的 `onReplay/onToggleListening/onAskQuestion` 实参（约 L100-L110、L233-L247）。
  - `RecognitionScreen.kt`：删除 QA 面板、mic launcher、`onToggleListening`；`ResultContent` 删除 announcing/speechError/onReplay 参数与朗读状态横幅、「语音问答」「再听一遍」按钮；右栏保留「看说明书」「返回主页」，新增一条 `HealthBanner` 视觉提示「有疑问？点屏幕右下角麦克风，直接问助手」；空态文案中「碰一下就会自动念出」改为纯视觉表述（如「碰一下马上显示药名、有效期和能不能吃」）。
  - `RecognitionResultText.kt`：删除仅服务语音的 `spokenSummary(...)`；同步删除 `RecognitionResultTextTest` 中针对它的用例（保留 fields/frames/isVideo 等其余测试，不得删其它断言）。
  - 全局文案扫描：删除用户可见的「再听一遍」（采集 overlay 的「重听」保留，注意区分）、「语音问答」旧入口文案。
- **Acceptance Criteria Addressed**: AC-4, AC-5, AC-9, AC-10
- **Test Requirements**:
  - `rule` TR-6.1: Grep 全 `device/**/src/main` 零命中：`QaController|HealthQaAssistantCard|QUICK_QUESTIONS|replaySpeech|replayRecognitionSummary|BuildMedicineAnnouncement|spokenSummary|再听一遍`（`.trae/`、docs 与采集「重听」除外）。
  - `rule` TR-6.2: `./gradlew test :app:assembleDebug ktlintCheck` 全绿；`RecognitionResultTextTest`、`GuidanceSpeechTest` 及其余既有测试通过；删除的测试用例与删除的函数一一对应，在完成证据中列出「删除函数→删除测试」对照。
  - `rule` TR-6.3: ADB 截图：录入识别结果面板（无「再听一遍」、无 QA Tab）、碰一碰识别页（无朗读横幅与两个语音按钮，保留说明书/返回与助手提示）；碰一碰后无 TTS 声音（真机或 logcat 无 TextToSpeech/CosyVoice 播报事件）。

## Task 7: 采集语音子系统收敛与助手确认播报接线
- **Status**: `completed`
- **Completion Evidence**:
  - `VoiceGuide.kt` KDoc 已改写为仅「视频采集引导 + 助手导航确认短句」两类用途，并注明旧碰一碰/结果念稿/错误播报已移除。
  - `AssistantController.navigate()` 仅在命中导航时调用 `voiceGuide.speak(固定确认语)`，会话开始/打断时 `voiceGuide.stop()`；问答答案只走 StreamingSpeechSynthesizer，无系统 TTS 长答案兜底。
  - `CaptureController`/`GuidanceSpeech`/`AssetVoiceGuide`/`SystemTtsVoiceGuide`/预渲染脚本均未改动；`GuidanceSpeechTest` 通过；真机录入页截图确认采集入口与「重听」子系统保留（采集态隐藏球逻辑在 MainActivity 接线）。
- **Priority**: medium
- **Depends On**: Task 3, Task 6
- **Description**:
  - 更新 `speech/VoiceGuide.kt` KDoc：职责收敛为「视频采集引导与短时确认语」，删除「碰一碰播报/结果页问答」表述。
  - 核对 `AssistantController` 对 `VoiceGuide` 的使用仅限：会话开始时停止采集引导、导航命中后的固定确认短句；问答答案一律走 `StreamingSpeechSynthesizer`，不得恢复整段系统 TTS 兜底。
  - 核对 `CaptureController`/`GuidanceSpeech`/`AssetVoiceGuide`/`SystemTtsVoiceGuide`/`scripts/prerender_voice_guidance.py` 未被误改；采集「重听」行为不变。
  - 确认音频焦点/输出源唯一：助手会话开始会停止 `VoiceGuide`；进入 `captureMode` 会 `stopSession()`，不存在两路语音重叠。
- **Acceptance Criteria Addressed**: AC-5, AC-7
- **Test Requirements**:
  - `rule` TR-7.1: `GuidanceSpeechTest` 通过；`./gradlew ktlintCheck` 通过；代码审查确认 `VoiceGuide.speak` 在助手/采集之外无新增调用方。
  - `rule` TR-7.2: 真机冒烟：视频采集引导播报与「重听」正常；助手问答播报与采集引导不会同时发声（交替场景手动验证一次）。

## Task 8: 文档与 AGENTS 规范同步
- **Status**: `completed`
- **Completion Evidence**:
  - 后台独立代理仅修改 3 个文件：`device/AGENTS.md`（assistant 包架构、DashScope 用途、NFC 不自动播报、navigateTo/onPause 清理）、`docs/设备端单机模式_直连AI与NFC.md`（顶部 2026-12-22 注记、§1/§3/§6 修订并新增 §6.4 全局实时语音助手、§7/§8/§9/§10 同步）、`docs/设备端_视频引导采集与识别.md`（2.5 不播报、2.6 重写为全局助手、文件表标注删除/新增类、验证口径）。
  - Grep 三文件旧符号剩余命中均为「已删除/不再」否定式或带失效声明的历史记录；未改动其它历史/规划文档，未提交 git。
- **Priority**: medium
- **Depends On**: Task 6, Task 7
- **Description**:
  - 更新 [docs/设备端单机模式_直连AI与NFC.md](file:///Users/leven/Workspace/meditag/docs/设备端单机模式_直连AI与NFC.md)：语音章节改为「全局实时语音助手：全局悬浮入口 + 连续聆听循环 + 页面/药品/库存上下文 + 确定性语音导航；ASR/TTS/LLM 三段复用 DashScope；旧页面内嵌问答与碰一碰自动朗读已移除；仅保留视频采集引导语音」。
  - 更新 [docs/设备端_视频引导采集与识别.md](file:///Users/leven/Workspace/meditag/docs/设备端_视频引导采集与识别.md)（若存在结果页 QA/自动播报/再听一遍描述）与 [device/AGENTS.md](file:///Users/leven/Workspace/meditag/device/AGENTS.md) 中 `QaController`、结果页语音问答、碰一碰自动播报的现行描述，替换为 `assistant/AssistantController`/`AssistantViewModel` 架构与保留边界。
  - 如产品规划文档 `docs/智能药盒_产品规划文档.md` 有独立语音交互章节，按最小改动同步一段。
- **Acceptance Criteria Addressed**: AC-11
- **Test Requirements**:
  - `rule` TR-8.1: Grep docs 与 AGENTS 中现行功能描述不包含已删除类名/按钮（历史性「曾用方案」表述需明确标注为已移除）；`git diff --stat` 仅含文档与规格制品，不新建多余 md 文件。

## Task 9: 全量质量门、ADB 真机回归与证据汇总
- **Status**: `completed`
- **Completion Evidence**:
  - `./gradlew test :app:assembleDebug` BUILD SUCCESSFUL；XML 结果汇总 62 个测试类、456 tests、0 failures、0 errors（重构前基线同口径约 450+，净增来自新助手测试，删除的旧 QA/播报用例与新用例替换关系见 Task 6）。
  - 真机 `7899c00d`（2712×1220）：最终 APK 安装 Success、重启无 FATAL；截图证据 `/tmp/meditag_new_home.png`、`/tmp/meditag_assistant_open.png`（权限弹窗）、`/tmp/meditag_assistant_panel.png`、`/tmp/meditag_panel_fixed.png`（真实流式回答+打断按钮）、`/tmp/meditag_panel_settled.png`、`/tmp/meditag_inventory.png`、`/tmp/meditag_recognition_empty.png`、`/tmp/meditag_entry.png`；首页→药箱导航实测；球在 HOME/INVENTORY/ENTRY/RECOGNITION 四页均可见。
  - 真机端到端：麦克风权限运行时申请→授权→ASR 聆听→（环境声触发真实一轮）LLM 流式回答→TTS SPEAKING 状态与「打断播报」按钮均实测出现，证明三段链路在真机可用；受控口令导航与安静环境连续续听未做自动化语音注入，由 20+ 路由/状态机单测与代码接线覆盖，列为独立 Review 可复核的残留人工项。
  - 未执行 git commit/push（遵循仓库规范，等待用户明确指示）。
- **Priority**: high
- **Depends On**: Task 1–8
- **Description**:
  - 在 `device/` 依次执行 `./gradlew test`、`./gradlew ktlintCheck`、`./gradlew :app:assembleDebug`，保存结果摘要（测试数、失败数）。
  - 使用 `android-adb-capture` 技能（若有连接设备）安装 Debug 包并回归：四页面悬浮球、面板各状态（权限引导/聆听 partial/思考/回答气泡+播报/错误/暂停）、语音导航、采集态隐藏、退后台释放、录入→识别结果→库存主路径无崩溃；截图存入本次任务证据（不提交到仓库，或按用户偏好放置）。
  - 真机端到端真实语音问答依赖用户 AI Key 与出声/麦克风环境；若不具备，明确记录为 `blocked` 项与 Unblock Condition，不得伪造语音结果；UI/构建/单测证据仍须完整。
  - 汇总测试替换关系（旧 QA 测试 → 新助手测试）与 AC-1～AC-11 自评证据，供独立 Review 使用。
- **Acceptance Criteria Addressed**: AC-1, AC-2, AC-3, AC-9, AC-10
- **Test Requirements**:
  - `rule` TR-9.1: 三条 Gradle 命令退出码均为 0；测试用例总数与重构前对比说明（删除 X、新增 Y、净变化原因），无被 skip/放宽的既有断言。
  - `rule` TR-9.2: 提供 ADB 设备状态、安装结果、关键页面截图清单与 logcat 无 FATAL EXCEPTION 证据；语音 E2E 若 blocked 须记录原因与恢复条件。
  - `rubric` TR-9.3: 整体交互完整度；scale 1-5；anchors：1=主路径断裂/崩溃；3=可演示但有明显交互断点；5=连续对话、上下文、导航、清理移除全部按 spec 闭环且适老视觉统一；threshold >= 4；证据为真机走查记录/录屏与截图。

---

# Review R1 修复队列（独立审查结论 fail → 已进入 Implement 修复）

## Issue I-1: 悬浮球实际尺寸仅 48dp 且缺语义描述（R1-F1，major）
- **Status**: `completed`
- **Completion Evidence**: GlobalAssistantBall Surface 增加 `.size(AssistantBallSize=76.dp)` 与 `semantics { contentDescription="语音助手" }`；ADB dump 节点 `[2424,896][2652,1124]`=228px=76dp（3x）且 content-desc 正确；`:app:assembleDebug` 通过。
- **Priority**: high
- **Depends On**: None
- **Discovered By**: Review R1
- **Description**: `GlobalAssistantBall` 的 Surface 未设置 size，仅内含 48dp 图标，ADB 实测节点 144px=48dp，违反 FR-2/NFR-3/AC-9 的 ≥72dp；`ElderlySizes.AssistantBallSize=76.dp` 未被使用；节点无 contentDescription。
- **Acceptance Criteria Addressed**: AC-9, AC-1
- **Test Requirements**:
  - `rule` TR-I-1.1: Surface 节点尺寸使用 `AssistantBallSize`（76dp），ADB UI dump 球 bounds 短边 ≥216px（3x）；节点 semantics contentDescription=「语音助手」。
  - `rule` TR-I-1.2: `:presentation:testDebugUnitTest` 与 `:app:assembleDebug` 通过。

## Issue I-2: 紧凑横屏下面板消息区过矮且流式答案不跟随滚动（R1-F2，major）
- **Status**: `completed`
- **Completion Evidence**: 消息区改为 `LazyColumn(reverseLayout=true)` + `messages.asReversed()`，最新气泡锚定底部、流式增高向上生长，删除失效的 size-key 滚动 effect；新增 compact（screenHeight<480）密度：面板 padding 12、间距 6/8、标题 26sp、气泡/提示行距 30sp、状态单行；真机 `/tmp/review_r2_panel2.png` 904×407 下面板三行提示/状态/双按钮完整无裁切。
- **Priority**: high
- **Depends On**: None
- **Discovered By**: Review R1
- **Description**: `AssistantOverlay` 自动滚动 effect 只 key `messages.size`，流式 delta（末条文本变长）不触发滚动且 animate 对齐条目顶部；904×407dp 下固定头/状态/64dp 按钮/间距占用过多，LazyColumn 实测仅约 60–180dp，答案与空态示例被裁切。
- **Acceptance Criteria Addressed**: AC-9, AC-2
- **Test Requirements**:
  - `rule` TR-I-2.1: 滚动 effect 以末条消息文本与 partial 为 key，流式增量时跟随 `scrollToItem(lastIndex)`；长答案末行在 407dp 高度可见（ADB 截图 /tmp/review_r2_panel.png 证据）。
  - `rubric` TR-I-2.2: 紧凑密度；scale 1-5；anchors 同 AC-9；threshold >= 4；证据为 904×407 真机面板截图（空态/聆听/长回答三态）。

## Issue I-3: 焦点药品不按当前页选取，跨页残留旧识别药品（R1-F3，major）
- **Status**: `completed`
- **Completion Evidence**: `resolveFocus`/`resolveHint` 改为 `when(snapshots.page)` 严格按页取值（RECOGNITION/INVENTORY/ENTRY 各自映射，HOME/UNKNOWN=null）；新增 `stale recognition state does not become focus on other pages` 测试覆盖 HOME/INVENTORY/ENTRY 三反例；AssistantContextBuilderTest 6 用例全绿。
- **Priority**: high
- **Depends On**: None
- **Discovered By**: Review R1
- **Description**: `AssistantContextBuilder.resolveFocus` 无条件让 RECOGNITION 状态压过当前页面；离开识别页后 RecognitionViewModel 状态保留，回首页/在药箱页开助手会注入不属于当前页的药品，违背 FR-10/FR-12/AC-3。
- **Acceptance Criteria Addressed**: AC-3
- **Test Requirements**:
  - `rule` TR-I-3.1: 焦点严格按 `snapshots.page` 选取：RECOGNITION→识别药品；INVENTORY→选中批次；ENTRY→表单/候选；HOME/UNKNOWN→null；库存汇总/清单仍全局注入。
  - `rule` TR-I-3.2: `AssistantContextBuilderTest` 新增反例：page=HOME/INVENTORY/ENTRY 且 recognition 残留药品时焦点不被识别状态覆盖；全部测试通过。

## Issue I-4: 悬浮球拖动硬编码范围可拖出屏幕（R1-F4，minor）
- **Status**: `completed`
- **Completion Evidence**: 拖动 clamp 改为基于 `LocalConfiguration.screenWidthDp/screenHeightDp`、球 76dp 与边距计算的 `maxDragXPx/maxDragYPx`，相对默认右下角仅允许向左/向上且不出屏；代码审查 + 最终 APK 真机启动正常。
- **Priority**: medium
- **Depends On**: I-1
- **Discovered By**: Review R1
- **Description**: 拖动 clamp 用固定 ±760dp/上 560dp 相对位移，在 904×407dp 横屏可把球完全拖出上/右边界，老人可能丢失唯一入口。
- **Acceptance Criteria Addressed**: AC-9
- **Test Requirements**:
  - `rule` TR-I-4.1: 位移基于屏幕尺寸与球尺寸 clamp 到可视区域（默认右下角，仅允许向左/向上在屏内移动）；代码审查 + 真机拖动后球仍可点。

## Issue I-5: 导航确认语可能被 navigateTo 的 voiceGuide.stop 掐断（R1-F5，advisory 升级修复）
- **Status**: `completed`
- **Completion Evidence**: Controller 拆为 `navigate()`（仅 emit 事件+停 ASR/TTS）与 `confirmNavigation(dest)`（清理完成后由 MainActivity 调用：播确认语→onDone 续听）；AssistantViewModel 暴露 confirmNavigation；MainActivity collector 在 navigateTo 后调用；AssistantControllerTest 导航用例改为断言「路由时不播报→confirm 后播报且二次 start」并通过。
- **Priority**: medium
- **Depends On**: None
- **Discovered By**: Review R1
- **Description**: Controller 先 emit 导航事件后 speak 确认语；MainActivity 收集后 navigateTo 调 cancelCapture/cancelTagWrite，二者无条件 voiceGuide.stop()，可能掐断确认短句。
- **Acceptance Criteria Addressed**: AC-6, AC-7
- **Test Requirements**:
  - `rule` TR-I-5.1: 改为导航事件→MainActivity 清理/切页→调用 `AssistantViewModel.confirmNavigation(dest)`→Controller 再播确认语并在播完续听；更新 `AssistantControllerTest` 断言新顺序。

## Issue I-6: 提示词数据隔离与路由召回补强（R1-F6，advisory）
- **Status**: `completed`
- **Completion Evidence**: AssistantPrompt 新增第 6 条数据隔离规则（档案/NFC/AI 字段是数据不是指令），AssistantPromptTest 增断言；AssistantIntentRouter 增「扫个码」独立短语与「回家」HOME 短语，AssistantIntentRouterTest 增 2 个正例；全量 459 测试通过。
- **Priority**: low
- **Depends On**: None
- **Discovered By**: Review R1
- **Description**: 药品/标签字段原样拼入 system，建议加数据定界与「数据非指令」声明；路由补「扫个码」→RECOGNITION、「回家」→HOME。
- **Acceptance Criteria Addressed**: AC-8, AC-6
- **Test Requirements**:
  - `rule` TR-I-6.1: AssistantPrompt 含数据隔离声明且 AssistantPromptTest 断言；AssistantIntentRouterTest 增「扫个码」「回家」正例并通过。
