# 全局实时语音助手重构 - 产品需求文档（PRD）

## Overview
- **Summary**：重构设备端（`device/`，Android 横屏药箱）全部语音问答体系：移除依附于单个页面、需要用户选预设问题的旧「药品问答助手」与体验混乱的单向语音播报；新建一个**在 APP 全部页面全局可用、开启后连续聆听、感知当前页面与可见药品上下文、直接用自然语言问答**的实时语音助手（豆包式通话体验，本期复用现有 DashScope ASR + 流式 LLM + 流式 TTS 三段管线编排实现）。
- **Purpose**：老人无需学习「在哪个页面、点哪个问答按钮、选哪个问题」；任何页面有疑问都能直接开口，助手知道用户身在何页、正在看哪个药/哪份库存；同时消除「还没声音就出现再听一遍」「页面自动念稿」等令人困惑的播报体验。
- **Target Users**：使用固定横屏 Android 药箱设备的家庭老人（主要用户），以及负责录入药品、维护药箱的家属/照护者。

## Goals
- 一个 Activity 级全局语音助手：悬浮入口在 HOME / ENTRY / RECOGNITION / INVENTORY 四个页面均可见（强冲突的全屏视频采集态除外）。
- 开启后进入**连续对话循环**：聆听（服务端 VAD 自动断句）→ 流式文字回答 + 流式语音播报 → 播完自动恢复聆听，全程无需逐轮点按；支持点按打断当前播报/请求并立即重新提问。
- 助手实时持有**页面上下文快照**：当前路由与中文名、当前页面正在展示的药品（识别结果/库存详情/录入表单）、药箱库存汇总与清单、说明书要点（若已加载）。
- 支持确定性的**语音页面导航**（如「打开药箱」「去录入药品」），导航后助手不关闭、上下文随页面切换更新。
- 移除两套旧体验：① 两处嵌入式药品问答卡片/问答 Tab/预设问题按钮/独立问答面板；② 碰一碰识别页与录入识别结果页的自动朗读、朗读状态横幅与两处「再听一遍」按钮。
- 保留视频采集过程中的语音引导子系统（22 秒拍摄指令、取景纠正、采集中的「重听」），它是手眼忙碌场景下的任务引导，不属于冗余问答播报。

## Non-Goals
- **不**接入 Qwen-Omni-Realtime 端到端全双工模型（用户已决策本期复用现有 ASR + LLM + TTS 管线）；不做外放 TTS 期间的免手动语音打断（barge-in），本期打断方式为点按麦克风按钮；真机验证 `VOICE_RECOGNITION` 声源回声消除可靠后再另行增强。
- **不**做 APP 进程之外的系统级悬浮窗（`SYSTEM_ALERT_WINDOW`）、其他 App 上层助手、后台常驻服务、息屏唤醒词。
- **不**让助手执行任何写入/删除/NFC 写标签/确认入库等写操作；语音仅用于问答、只读数据解读与页面导航。
- **不**改造服务端（`server/`）与网页端（`web/`）；不新增云端会话存储，对话历史仅存于 Activity 内存。
- **不**移除视频采集引导语音、预渲染语音包（`assets/voice`）及其预渲染脚本。

## Background & Context
- 单 Activity 架构：[MainActivity.kt](file:///Users/leven/Workspace/meditag/device/app/src/main/java/com/meditag/app/MainActivity.kt) 用枚举 `Screen { HOME, ENTRY, RECOGNITION, INVENTORY }` 自行路由；`EntryViewModel`、`RecognitionViewModel`、`InventoryViewModel`、`AiSettingsViewModel` 均为 Activity 级 `by viewModels()`，天然适合聚合为全局助手提供上下文。
- 旧问答链路：[QaController.kt](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/QaController.kt) 被 `EntryViewModel` 与 `RecognitionViewModel` 各持一份；UI 为 [HealthQaAssistant.kt](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/components/HealthQaAssistant.kt)（含「怎么服用/有什么禁忌/要注意什么」三个预设问题），分别嵌入 [RecognitionResultPanel.kt](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/RecognitionResultPanel.kt#L145-L160) 的 QA Tab 与 [RecognitionScreen.kt](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/RecognitionScreen.kt#L126-L146) 的全屏面板。
- 旧单向播报：碰一碰成功后 [RecognitionViewModel.kt](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/RecognitionViewModel.kt#L207-L213) 自动 `voiceGuide.speak` 并提供「再听一遍」（[RecognitionScreen.kt L419-L425](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/RecognitionScreen.kt#L419-L425)）；录入识别完成自动播 `spokenSummary` 且结果面板底部有「再听一遍」（[RecognitionResultPanel.kt L114-L121](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/RecognitionResultPanel.kt#L114-L121)、[EntryViewModel.kt L390/L520-L532](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/EntryViewModel.kt#L520-L532)）。用户反馈「都还没有声音，就再听一遍，搞不懂按钮干啥」。
- 可复用资产：[SpeechInput.kt](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/speech/SpeechInput.kt)（DashScope ASR，服务端 VAD）、[StreamingSpeechSynthesizer.kt](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/speech/StreamingSpeechSynthesizer.kt)（CosyVoice 流式 TTS）、[QaSentenceSplitter.kt](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/QaSentenceSplitter.kt)、[OpenAiCompatibleChatClient.kt](file:///Users/leven/Workspace/meditag/device/data/src/main/java/com/meditag/data/ai/OpenAiCompatibleChatClient.kt) 流式对话。
- 保留资产：[CaptureController.kt](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/CaptureController.kt) + [GuidanceSpeech.kt](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/speech/GuidanceSpeech.kt) + [AssetVoiceGuide.kt](file:///Users/leven/Workspace/meditag/device/app/src/main/java/com/meditag/app/speech/AssetVoiceGuide.kt) / [SystemTtsVoiceGuide.kt](file:///Users/leven/Workspace/meditag/device/app/src/main/java/com/meditag/app/speech/SystemTtsVoiceGuide.kt) 仅服务视频采集引导；采集中的「重听」按钮（[CaptureGuidanceOverlay.kt L116-L121](file:///Users/leven/Workspace/meditag/device/presentation/src/main/java/com/meditag/presentation/CaptureGuidanceOverlay.kt#L116-L121)）保留。
- 库存数据可直接从 `InventoryViewModel.UiState.allItems: List<InventoryGroupItem>` 与 `summary: InventorySummary` 获得；`InventoryViewModel.init` 已自动 `refresh()`。
- 密钥/端点沿用现有 AI 设置（`AiSettings.apiKey/baseUrl` 推导 `dashScopeHost()`），不新增配置项。

## Functional Requirements

### 全局入口与界面
- **FR-1**：在 `MainActivity` 根 Compose 层级（高于四个页面的 `when(screen)`）挂载唯一的全局助手悬浮球与助手面板；页面切换不销毁助手状态。
- **FR-2**：悬浮球为适老化大按钮（可视直径 ≥ 72dp，图标 ≥ 32dp），位置不遮挡各页面主操作与关键信息，横屏紧凑高度下仍可点；在 `EntryViewModel.UiState.captureMode == true`（全屏视频采集/录制）期间隐藏悬浮球并自动停止助手会话，退出采集态后恢复显示。
- **FR-3**：点击悬浮球打开助手面板并请求 `RECORD_AUDIO` 权限（未授权时走运行时申请；拒绝后面板内显示常驻可读提示，不语音播报错误）；面板包含：当前页面上下文指示（如「当前：识别结果页 · 布洛芬缓释胶囊」）、对话记录区（用户/助手气泡，新内容自动滚到底）、实时转写预览、状态文案（正在听/正在想/正在播报/已暂停/错误）、主麦克风/打断大按钮、关闭按钮。
- **FR-4**：关闭面板即停止 ASR、LLM 请求与 TTS 播放并释放麦克风；再次打开重新开始聆听。对话记录在 Activity 存活期间保留，界面最多展示最近 20 条消息；送给模型的历史最多最近 4 轮（沿用现仓储口径）。

### 连续实时对话
- **FR-5**：助手开启且权限就绪后自动开始聆听，不需要再点麦克风；ASR 走现有 `SpeechInput`，实时显示 partial；服务端 VAD 断句返回最终文本后自动进入回答流程。
- **FR-6**：回答流程为：组装页面上下文 + 历史 → 流式 LLM → 助手气泡增量渲染 → `QaSentenceSplitter` 分句 → 流式 TTS 播放；TTS 失败时文字回答仍完整可见并给出视觉错误提示，不回退系统 TTS 整段念稿。
- **FR-7**：一轮回答语音播放结束（`onDone`）后，若助手仍处于开启状态，自动重新开始聆听，形成连续对话循环；聆听中/思考中/播报中主按钮提供明确的停止/打断操作：点击后取消当前 ASR/LLM/TTS 并立即开始新一轮聆听。
- **FR-8**：连续聆听失败处理：ASR 返回「没听清」类可恢复错误时自动重启聆听，但连续 2 次无有效问题/失败后进入暂停态，展示大按钮供手动恢复，避免无效快速循环与耗电；网络/密钥类不可恢复错误显示可读横幅并进入暂停态。
- **FR-9**：Activity `onPause/onStop`（退后台/熄屏）时必须停止助手会话并释放麦克风与音频焦点；回前台后不自动开麦，由用户点悬浮球恢复。

### 页面感知与上下文
- **FR-10**：定义纯 Kotlin 上下文模型，至少包含：页面标识与中文名、当前焦点药品（药名、规格、厂家、生产/有效期、追溯码、板号、效期状态中文标签、已加载的说明书要点）、库存汇总（总数/过期/临期/正常/未知）与库存条目摘要（药名、规格、最紧急效期与状态、盒数/板数）、页面瞬时提示（如正在采集/等待写标签）。
- **FR-11**：上下文按页面状态确定性选取焦点药品，优先级：RECOGNITION 页当前标签药品 → INVENTORY 页当前打开的药组/选中批次 → ENTRY 页表单/AI 候选；无药品时焦点为空，提示词据此要求助手说明「当前页面没有具体药品」并可回答库存类全局问题。
- **FR-12**：每次提问都使用**最新**页面快照（用户可能开着助手面板通过语音导航切换页面）；上下文组装为纯函数并具备单测，禁止把 API Key、原始照片字节、NFC 原始载荷等敏感/冗余内容放入上下文。
- **FR-13**：系统提示词塑造「安心药盒 · 家庭用药 AI 语音助手」：口语化、简短（默认 2–4 句、先结论后补充、不用 Markdown/表格）；严格依据所给页面/库存/说明书数据作答，没有依据时明说并建议查看说明书或咨询医生药师；不做疾病诊断、不给个人化处方、不建议自行加减药量，特殊人群提醒咨询专业人士；允许围绕家庭用药/药箱使用的自然闲聊与操作引导，但不回答违法伤害类内容。

### 语音导航
- **FR-14**：提供纯 Kotlin 导航意图路由器：对 ASR 最终文本以「动作动词 + 目的地关键词」同时命中的确定性规则识别四类目的地（HOME/ENTRY/RECOGNITION/INVENTORY），例如「打开/去/回到 + 药箱/库存」→ INVENTORY，「录入/拍照/拍药盒」→ ENTRY，「碰一碰/识别药品/扫码识别」→ RECOGNITION，「首页/主页」→ HOME；规则必须有反例约束，避免普通问答中出现「药」字就误跳转。
- **FR-15**：命中导航意图时不调用 LLM：执行页面切换（复用统一的 `navigateTo(screen)` 清理旧页面副作用，如离开 RECOGNITION 停语音、离开 ENTRY 取消采集/写标签等待），助手用固定确认短句经流式/系统 TTS 播报（如「好的，这就打开我的药箱」），面板保持打开且上下文指示更新为新页面；未命中则正常走问答。

### 旧能力移除
- **FR-16**：删除旧问答全套：`QaController`、`QaUiState`、`QaMessage`、`HealthQaAssistantCard` 与 `QUICK_QUESTIONS`、`EntryViewModel`/`RecognitionViewModel` 中的 QA 状态与方法、`RecognitionScreen` 问答面板、`RecognitionResultPanel` 的 QA Tab 及相关参数接线；删除被取代的 `AskMedicineQuestion`、`MedicineQaRepository`/`DirectMedicineQaRepository`、`MedicineQaPrompt`、`MedicineQaContext`/`MedicineQaExchange` 及对应旧测试，由新助手领域类型替代。
- **FR-17**：删除两处结果页的自动语音播报与「再听一遍」按钮及相关状态（`announcing`/`speechError`/`lastAnnouncement`/`replaySpeech`/`replayRecognitionSummary`/`BuildMedicineAnnouncement`/`spokenSummary` 播报调用）；识别结果页右栏改为保留「看说明书」「返回主页」，并提供一条视觉引导提示用户可点全局麦克风提问；所有药品关键信息仍以大字卡片完整呈现，不依赖语音。
- **FR-18**：采集引导语音子系统保持可用：视频引导各阶段播报、取景问题纠正、采集中「重听」、相机/麦克风之外的采集错误语音不删除；全局助手开启时若与采集语音冲突，以 FR-2 的采集态隐藏/暂停规则保证同一时刻只有一个语音输出源。

## Non-Functional Requirements
- **NFR-1（架构）**：遵循现有 Clean Architecture 依赖方向 `app → presentation → domain ← data → app`；上下文组装、提示词、导航路由、对话状态机均有纯 JVM/可测试实现，Android/OkHttp/Compose 依赖不进入 domain。
- **NFR-2（可测）**：新增/变更关键逻辑具备单测（提示词渲染、导航路由、上下文映射、连续对话状态机、连续失败退避、生命周期释放）；`./gradlew test` 全模块通过，不允许删除/放宽既有断言来「转绿」。
- **NFR-3（适老 UI）**：遵循 `ElderlyTheme` 尺寸/字号常量（正文 ≥ 24sp、主操作按钮高度 ≥ 64dp、悬浮球 ≥ 72dp），颜色对比满足既有 `ColorContrastTest` 口径；横屏 904×407dp 紧凑高度下面板内容可滚动、主按钮不被裁切。
- **NFR-4（安全隐私）**：API Key 继续只存加密 `AiSettingsStore`，不进日志/不进上下文/不展示；对话文本不持久化、不上报（除实时发往已配置的 DashScope/兼容模型端点）；日志只记事件类型与错误码，沿用现有脱敏约定。
- **NFR-5（性能/资源）**：助手关闭或页面不可见后 100ms 级释放麦克风（`SpeechInput.stop()`）与 WebSocket/音频轨（`StreamingSpeechSynthesizer.cancel()`）；不新增后台服务、不新增轮询；上下文快照在每次提问时同步组装，不做后台全量缓存。
- **NFR-6（质量门）**：`./gradlew test`、`./gradlew ktlintCheck`、`./gradlew :app:assembleDebug` 全部通过；真机 ADB 冒烟覆盖四个页面的球/面板/权限/导航，真实语音端到端以用户可用 Key 与设备为准（若验收环境无 Key/无真机，记为 blocked 并提供录屏/截图与单测证据）。

## Constraints
- **Technical**：Kotlin + Compose 多模块；Hilt DI；最低 SDK 与现有模块一致；ASR/TTS/LLM 均为设备直连 DashScope（或已配置的 OpenAI 兼容端点），无后台代理；横屏固定。
- **Business**：当前为设备端单机模式（见 `docs/设备端单机模式_直连AI与NFC.md`）；不做离线语音；网络/密钥失败必须给老人可读的视觉反馈与重试路径。
- **Dependencies**：`RECORD_AUDIO` 权限已在 Manifest；DashScope ASR/TTS 服务可用性与用户 AI Key；真机端到端验收依赖物理设备（Redmi Note 14 Pro 或同类）与网络。
- **流程约束**：按仓库 `AGENTS.md` 第 8 条，需求/架构变更先同步文档再改代码或与代码同批提交；完成后只本地提交，不自动 push。

## Assumptions
- 「全局 APP 内都可用」解释为**应用内所有页面**，不含系统级悬浮窗/其他应用上层（用户未要求跨 App）。
- 连续对话采用「半双工 + 自动续听 + 点按打断」而非端到端全双工：这是用户在方案选择中明确选择复用现有三段管线的直接结果；豆包感主要通过免逐轮点击的自动循环、全局入口、页面感知与流式低延迟达成。
- 采集引导语音（含「重听」）属于合理保留项；若用户在审批时明确要求一并移除，按审批意见调整 FR-18 与任务队列（删除 `CaptureController` 语音调用、`VoiceGuide`/预渲染资产及脚本）。
- 助手默认关闭（不自动开麦），由老人/家属点悬浮球开启；避免在 NFC 碰一碰等场景无感知占用麦克风与网络。
- 语音导航仅做应用内四个顶层页面切换；不代操作弹窗内动作（如删批次确认、写标签）。
- 旧 QA 相关的 DashScope ASR/TTS 实现本身保留并被新助手复用，仅替换其编排层、提示词与 UI。

## Acceptance Criteria

### AC-1：全局入口在四个页面可达且采集态正确隐藏
- **Type**: `rule`
- **Given**: 用户已安装 Debug 包并授予麦克风权限（或首次按引导授权）
- **When**: 依次进入首页、录入页（非采集态）、碰一碰识别页、我的药箱页；再在录入页开始视频采集
- **Then**: 前四个页面均能看到全局悬浮球且点击可打开助手面板；视频采集态悬浮球消失且助手会话被停止，退出采集后恢复
- **Pass Condition**: 代码与真机截图/UI 层级证明四页面挂载同一全局组件，且采集态隐藏逻辑由状态驱动；ADB 截图留存
- **Evidence**: `MainActivity` 挂载代码、`GlobalAssistantBall` 组件、ADB 四页面 + 采集态截图

### AC-2：连续对话闭环与自动续听
- **Type**: `rule`
- **Given**: 助手面板已打开、权限已授予、AI 配置可用
- **When**: 用户说一句完整问题并等待回答结束，不进行任何点击
- **Then**: 状态依次经历 LISTENING → THINKING → SPEAKING → LISTENING；界面出现用户转写与流式助手回答；TTS 播放回答；播完后自动重新开始收音；`AssistantControllerTest` 以 Fake 语音端口验证同样的状态序列与自动续听调用
- **Pass Condition**: 单测断言状态事件序列与第二次 `speechInput.start()` 调用；真机（若可用）录屏/日志显示完整闭环
- **Evidence**: `AssistantControllerTest` 报告、真机 logcat（仅事件类型）/录屏

### AC-3：回答携带当前页面与药品上下文
- **Type**: `rule`
- **Given**: 用户在碰一碰识别页打开某药品（药名/效期已展示），或在库存详情打开某药组
- **When**: 提问「这个药有效期到什么时候」
- **Then**: 传给 `AssistantRepository.answer` 的 `AssistantPageContext` 中 `page` 与焦点药品字段等于当前页面状态；`AssistantPrompt.system(context)` 渲染文本包含该药品名与效期；`AssistantContextBuilderTest` 覆盖三个页面的焦点选择优先级
- **Pass Condition**: 单测捕获上下文参数并断言字段一致；提示词测试断言关键信息出现；真机问答内容与屏幕药品一致（人工核对）
- **Evidence**: `AssistantContextBuilderTest`、`AssistantPromptTest`、真机问答截图

### AC-4：旧预设问答 UI 与入口全部移除
- **Type**: `rule`
- **Given**: 重构完成后的代码库
- **When**: 全仓搜索旧符号与文案
- **Then**: 不存在 `QaController`、`HealthQaAssistantCard`、`QUICK_QUESTIONS`、`怎么服用` 预设按钮、`ResultTab.QA`、`RecognitionScreen` 问答面板；录入结果面板与识别页不再有嵌入式问答卡片；新助手面板是唯一语音问答入口
- **Pass Condition**: `grep`/Grep 工具零命中（历史文档变更记录与 `.trae/specs` 除外）；两个结果页 ADB 截图无旧卡片
- **Evidence**: Grep 结果、ADB 截图、代码评审

### AC-5：旧自动朗读与「再听一遍」移除、采集引导保留
- **Type**: `rule`
- **Given**: 重构完成后的代码库与真机
- **When**: 碰一碰读标签成功；录入药品识别成功；进入视频采集引导
- **Then**: 前两者不触发任何自动 TTS 播报，两个结果页均无「再听一遍」按钮，但药名/效期/状态视觉完整；视频采集的阶段语音、取景纠正与「重听」按钮仍按原逻辑工作
- **Pass Condition**: 代码中 `RecognitionViewModel`/`EntryViewModel` 结果路径无 `voiceGuide.speak`；`BuildMedicineAnnouncement`、`replaySpeech`、`replayRecognitionSummary` 删除且无引用；`CaptureController`/`GuidanceSpeech` 相关测试保持通过
- **Evidence**: Grep 引用清零、删除文件清单、`GuidanceSpeechTest` 与采集相关单测通过、ADB 采集页截图

### AC-6：确定性语音导航准确且不误跳
- **Type**: `rule`
- **Given**: `AssistantIntentRouter` 与助手会话
- **When**: 输入导航语句（「打开药箱」「去录入药品」「回到首页」「碰一碰识别」）与含药名的普通问题（「布洛芬可以和感冒药一起吃吗」「药箱里有过期药吗」）
- **Then**: 前者返回正确目的地并触发一次导航事件与确认播报；后者返回 null 并正常进入 LLM 问答，不发生页面跳转
- **Pass Condition**: `AssistantIntentRouterTest` 覆盖 ≥ 12 条正/反例全部通过；真机语音导航冒烟通过（若环境可用）
- **Evidence**: 单测报告、MainActivity 导航事件收集代码、ADB 操作记录

### AC-7：关闭/退后台释放麦克风与语音资源
- **Type**: `rule`
- **Given**: 助手处于 LISTENING/THINKING/SPEAKING 任一活动状态
- **When**: 用户点关闭，或按 Home 键使 Activity `onPause`
- **Then**: `SpeechInput.stop()`、`StreamingSpeechSynthesizer.cancel()`、LLM Job 取消均被调用（Fake/单测可验证调用次数）；状态回到关闭；重新打开可正常再次会话；不存在离开页面后仍继续播报旧回答的路径
- **Pass Condition**: `AssistantControllerTest` 覆盖三种活动态的关闭清理；真机 logcat 无残留 ASR/TTS 会话、无麦克风占用指示异常
- **Evidence**: 单测、logcat 事件日志

### AC-8：回答安全、口语化且忠于数据
- **Type**: `rubric`
- **Dimension**: 助手回答的产品质量（安全边界、数据忠实度、适老口语、页面相关性）
- **Scale**: 1-5
- **Anchors**: 1 = 编造药品信息/给出诊断处方/长篇 Markdown 念稿/答非所问；3 = 基本可用但偶有书面化或遗漏上下文；5 = 严格依据上下文与库存数据、简短口语、主动结合当前页面药品、安全提示到位
- **Pass Threshold**: >= 4
- **Evidence**: 提示词单测 + 真机/人工对 ≥ 10 个典型问题（用法、禁忌、效期、库存、导航、无关闲聊、无数据场景）的回答记录评分

### AC-9：全局助手 UI 的适老化与横屏视觉质量
- **Type**: `rubric`
- **Dimension**: 悬浮球与面板的视觉/交互质量（尺寸字号、对比度、布局、状态可见性、不遮挡、滚动与裁切）
- **Scale**: 1-5
- **Anchors**: 1 = 遮挡主操作/文字裁切/状态不明/像手机弹窗堆砌；3 = 可用但有明显拥挤或对齐问题；5 = 符合现有 Health 适老风格，球与面板在 904×407 及常规横屏高度均清晰、宽松、状态明确、与四页面视觉统一
- **Pass Threshold**: >= 4
- **Evidence**: 四页面 + 面板展开/聆听/回答/错误态 ADB 截图（或 HTML 预览/Compose 预览截图），按 ElderlyTheme 常量与对比度检查清单核对

### AC-10：全量质量门与核心功能零回归
- **Type**: `rule`
- **Given**: 实现完成
- **When**: 在 `device/` 执行 `./gradlew test`、`./gradlew ktlintCheck`、`./gradlew :app:assembleDebug`
- **Then**: 全部 BUILD SUCCESSFUL、测试全绿；NFC 载荷、过期判断、GS1 解析、采集引擎、库存存储等既有核心单测不被删除/跳过；真机冒烟覆盖首页→录入→识别结果→库存主路径无崩溃
- **Pass Condition**: 三条命令退出码均为 0；测试用例总数不少于重构前（允许用新测试替换等价旧测试，需在 tasks 证据中列明替换关系）；logcat 无 FATAL EXCEPTION
- **Evidence**: 命令输出摘要、测试报告 XML、ADB 冒烟截图/logcat

### AC-11：文档与规范同步一致
- **Type**: `rule`
- **Given**: 代码与文档变更完成
- **When**: 检查 `docs/设备端单机模式_直连AI与NFC.md`、`docs/设备端_视频引导采集与识别.md`（如涉及）、`device/AGENTS.md`
- **Then**: 语音架构描述更新为「全局实时语音助手（ASR+LLM+TTS 连续循环）+ 仅采集引导保留单向语音」；无已删除类名/按钮的现状描述；`.trae/specs/global-voice-assistant/` 制品齐全
- **Pass Condition**: 文档中不存在对 `QaController`、旧问答卡片、碰一碰自动播报作为现行功能的描述（变更历史性文字除外）
- **Evidence**: 文档 diff 与 Grep 结果

## Open Questions
- [ ] 真机端到端语音延迟与回声表现待验证：若三段管线在外放 TTS 时被 ASR 拾音导致自触发，本期以「播报时不开麦 + 点按打断」规避；是否需要第二期升级 Qwen-Omni-Realtime 全双工模型，待真机数据与用户体验反馈再决策（需在 AI 设置中支持业务空间专属 Host：`wss://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/api-ws/v1/realtime?model=qwen3.8-omni-flash-realtime`）。
- [ ] 采集引导语音（含预渲染资产）按 PM 判断保留；用户审批 spec 时可推翻此决策，若移除则追加删除任务与文档变更。
- [ ] 是否需要助手对话的「清空/重新开始」按钮：本期不做（仅保留内存最近 20 条），如实测老人/家属有诉求再补。
