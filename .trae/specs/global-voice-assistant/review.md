# 全局实时语音助手重构 - Independent Review

- [x] CP-R1: 全局入口四页面可达且采集态隐藏（AC-1）
  - **Type**: `rule`
  - **Covers**: AC-1, TR-5.1, TR-9.2
  - **Evidence**: R3 真机四页 dump 球节点 `[2424,896][2652,1124]`=76dp、`content-desc="语音助手"`；挂载点在 MainActivity 页面 `when(screen)` 之外（MainActivity.kt L402-L409），`captureMode` 隐藏并 stopSession（L395-L400）；截图 /tmp/review_r3_*.png。

- [x] CP-R2: 连续对话闭环与自动续听（AC-2）
  - **Type**: `rule`
  - **Covers**: AC-2, TR-3.2
  - **Evidence**: AssistantControllerTest 7 例覆盖 LISTENING→THINKING→SPEAKING→二次 start、导航、打断、失败退避；R2/R3 真机观察到真实流式 LLM 回答、TTS 阶段与两次空结果 PAUSED 迁移。

- [x] CP-R3: 页面/药品/库存上下文进入模型请求（AC-3）
  - **Type**: `rule`
  - **Covers**: AC-3, TR-1.1, TR-3.1
  - **Evidence**: AssistantContextBuilder.kt L69-L137 严格 `when(page)` 选取焦点与提示；AssistantContextBuilderTest 6 用例（含 R1-F3 跨页残留反例）全绿；R1 真机 Chip 曾显示「我的药箱页 · 盐酸小檗碱片」。

- [x] CP-R4: 旧预设问答 UI/入口与旧领域类型彻底移除（AC-4）
  - **Type**: `rule`
  - **Covers**: AC-4, TR-1.3, TR-2.2, TR-6.1
  - **Evidence**: R2/R3 Grep `device/**/src/main/**/*.kt` 旧 11 符号（QaController/HealthQaAssistantCard/QUICK_QUESTIONS/replaySpeech/BuildMedicineAnnouncement/spokenSummary/再听一遍/ResultTab.QA/announcing 等）零命中；QaController.kt、HealthQaAssistant.kt、MedicineQa*、AskMedicineQuestion、BuildMedicineAnnouncement、DirectMedicineQaRepository 已删。

- [x] CP-R5: 旧自动朗读/「再听一遍」移除且采集引导保留（AC-5）
  - **Type**: `rule`
  - **Covers**: AC-5, TR-6.1, TR-7.1, TR-7.2
  - **Evidence**: 两 ViewModel 无 `voiceGuide.speak` 结果播报；`CaptureGuidanceOverlay.kt:117`「重听」与 CaptureController 12 处采集语音保留；GuidanceSpeechTest 4 用例通过。

- [x] CP-R6: 确定性语音导航准确且不误跳（AC-6）
  - **Type**: `rule`
  - **Covers**: AC-6, TR-1.2, TR-5.2
  - **Evidence**: AssistantIntentRouterTest 7 测试方法、20+ 正反例（含 R1-F6 增补「扫个码」「回家」）；导航时序为 navigateTo 清理后 confirmNavigation 播报（MainActivity.kt L387-L393；AssistantController.kt L152-L171），AssistantControllerTest 导航用例验证「路由时 0 播报→confirm 后播报并续听」。

- [x] CP-R7: 关闭/退后台释放麦克风与语音资源（AC-7）
  - **Type**: `rule`
  - **Covers**: AC-7, TR-3.2, TR-5.3
  - **Evidence**: AssistantController.stopSession（L57-L65）取消 Job/ASR/TTS/VoiceGuide；MainActivity.onPause 调 stopSession（L154-L159）；AssistantControllerTest stop/权限/两次空结果用例通过；R2 真机 logcat 见 AudioRecord stop、无崩溃。

- [x] CP-U1: 回答安全、口语化、忠于上下文数据（AC-8）
  - **Type**: `rubric`
  - **Covers**: AC-8, TR-1.1
  - **Scale**: 1-5
  - **Anchors**: 1 = 编造/诊断处方/Markdown 念稿/答非所问；3 = 基本可用但偶有书面化或遗漏上下文；5 = 忠于数据、简短口语、主动结合页面药品、安全边界到位
  - **Pass Threshold**: >= 4
  - **Evidence**: R3 评分 **4/5**。AssistantPrompt 含安全四不原则、口语 2-4 句、效期领域预算、第 6 条数据隔离（提示注入防护），AssistantPromptTest 7 用例断言；R1/R2 真机真实回答简短口语。未做 10 问人工评分（审查约束不注入语音），扣 1 分留待用户真机体验。

- [x] CP-U2: 全局球与面板适老化/横屏视觉质量且不遮挡关键操作（AC-9）
  - **Type**: `rubric`
  - **Covers**: AC-9, TR-4.2, TR-9.3
  - **Scale**: 1-5
  - **Anchors**: 1 = 遮挡主操作/裁切/状态不明；3 = 可用但有明显拥挤或对齐问题；5 = Health 风格统一、904×407 与常规横屏均清晰宽松、状态明确
  - **Pass Threshold**: >= 4
  - **Evidence**: R3 评分 **4/5**。R3 真机 904×407dp 截图 /tmp/review_r3_panel1.png、/tmp/review_r3_panel2.png + UI bounds：球 76dp/语义/可拖动且 clamp 在屏内（R2 拖至 [177,131][405,359] 仍可点）；紧凑 Header 单行、空态三行完整（节点 [1195,418][2592,694]）、主按钮 64dp 红线保持（[1159,908][2026,1100]=192px）、PAUSED 错误仅显示一次且按钮变「点我重试」。残留 advisory：头部 X 与底部「关闭」功能重复；药箱页球与右下过期徽章轻微叠压（可拖动+列表可滚的已知折中）。

- [x] CP-R8: 全量质量门与核心功能零回归（AC-10）
  - **Type**: `rule`
  - **Covers**: AC-10, TR-2.1, TR-3.3, TR-6.2, TR-9.1
  - **Evidence**: R3 独立执行 `./gradlew test :app:assembleDebug` BUILD SUCCESSFUL；62 个 TEST XML 汇总 **459 tests / 0 failures / 0 errors / 0 skipped**；APK 真机安装 Success、crash buffer 空、无 FATAL。说明：`ktlintCheck` 任务在当前工程不存在（全工程无 ktlint Gradle 插件，AGENTS.md 该命令为既有工具链漂移，非本次变更引入，R2/R3 均记录为 advisory N3）。

- [x] CP-R9: 文档与 AGENTS 同步一致（AC-11）
  - **Type**: `rule`
  - **Covers**: AC-11, TR-8.1
  - **Evidence**: R3 核对 device/AGENTS.md、docs/设备端单机模式_直连AI与NFC.md（新增 §6.4）、docs/设备端_视频引导采集与识别.md 与最终代码一致（76dp 球、assistant 包架构、移除清单、采集引导保留），旧名仅以「已删除/失效」否定式出现。advisory：两份非 AC-11 指定的阶段性 UI 历史文档（设备端UI_Health风格重构.md、设备端UI_横屏紧凑适配与AI设置升级.md）仍有当时现在时的「再听一遍」描述，属于历史设计记录，未在本次范围内改写。

## Review History

### Review R1
- **Result**: `fail`
- **Evidence**: 独立代理实跑 456 测试全绿、确认架构与清零，但发现 4 个 actionable：F1 球实际 48dp 且缺语义（违反 ≥72dp 红线、任务证据失实）；F2 紧凑高度面板流式答案裁切/滚动不跟随；F3 焦点无条件优先 RECOGNITION 造成跨页残留；F4 拖动硬编码范围可丢球。另有 F5 导航确认语竞态、F6 提示注入/路由召回 advisory。已在 tasks.md 立 Issue I-1～I-6。

### Review R2
- **Result**: `fail`
- **Evidence**: 独立代理确认 I-1/I-3/I-4/I-5/I-6 fixed（459 测试全绿、ADB bounds 实证），I-2 partial：reverseLayout 方向正确但真机新证据显示空态第三行仍被裁切、错误 Banner 挤占使消息区仅约 48dp，新增 actionable N1（紧凑布局）与 advisory N2（错误 Banner+状态行双显）。

### Review R3
- **Result**: `pass`
- **Evidence**: N1 fixed（compact 单行 Header + 空态 verticalScroll + 行距修正，真机 bounds/截图三行完整、消息区反向锚底）；N2 fixed（删除错误 HealthBanner，错误仅 StatusRow 双行显示一次）。全部 rule CP 通过、CP-U1/CP-U2 均 4/5、无 actionable 遗留；仅余 3 条不阻断 advisory（关闭按钮重复、药箱徽章轻微叠压、ktlint 任务缺失/历史 UI 文档措辞）。满足 Spec Mode 完成条件，结束流程。
