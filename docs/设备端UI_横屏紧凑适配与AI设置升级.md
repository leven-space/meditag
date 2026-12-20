# 设备端 UI：横屏紧凑适配 + AI 设置升级（DashScope 模型列表 / 连通性测试 / 参数）

> 日期：2026-12-20 · 状态：已实现 · 范围：`device/presentation`、`device/domain`、`device/data`
> 触发：红米 Note 14 Pro（1220×2712 @480dpi，横屏）实测首页/录入/识别上下可滑动、标题被裁切；AI 设置弹窗宽度不足、输入框极小、无连通性测试与模型列表。
> 关联：`docs/设备端单机模式_直连AI与NFC.md` · `docs/设备端UI_Health风格重构.md`

---

## 1. 真机屏幕与可用空间

| 项 | 数值（px） | 换算（dp，density=3.0） |
|----|-----------|--------------------------|
| 横屏物理分辨率 | 2712 × 1220 | 904 × 407 |
| 状态栏（顶部） | 130 | ~43 |
| 导航栏/手势条（底部） | 48 | ~16 |
| 挖孔安全区（左侧） | 130 | ~43 |
| **可用内容区** | 约 2582 × 1042 | **约 860 × 347** |

旧实现的问题：
1. `ElderlyScreen` 只用 `safeDrawing` 的 Horizontal+Top，**没扣底部导航栏**；各页按平板高度（≥600dp）设计，固定 `CapturePanel=300dp`、卡片 20dp 内边距、16dp 间距，整页 > 347dp → 必须上下滑动，滑动后标题被裁。
2. `AiSettingsDialog` 用 Material3 默认 `AlertDialog` 宽度（约 320dp），三行「左标签 + 右输入」把输入压到 ~120dp；没有测试/模型列表能力。
3. 首页日期副标题、卡片长说明、底部口号占用垂直空间。

---

## 2. 全局适配策略（`ElderlyScreen`）

- 安全区：`WindowInsets.systemBars.union(WindowInsets.displayCutout)` + `imePadding()`（键盘弹出仍避让）；**不再把底部导航栏留给内容覆盖**。
- 紧凑判定：`BoxWithConstraints` 的 `maxHeight < 480.dp` → `LocalElderlyCompact = true`（红米横屏 347dp 命中；平板/大屏保持原宽松布局）。
- 紧凑模式：
  - `Column(fillMaxSize)`、**不放 `verticalScroll`**，页面必须一屏排布；页级垂直内边距 8dp、块间距 8dp；
  - 子页面用 `Modifier.weight(1f)` 吃满剩余高度（录入页左/右栏）。
- 非紧凑模式保留 `verticalScroll` 兜底（兼容极小分屏）。
- 适老化红线不变：正文字号 ≥24sp，**主操作按钮 / 输入行高 ≥64dp**（`ElderlySizesTest` 守门）；紧凑模式只压缩留白、装饰与冗余文案，不压字号。

## 3. 页面布局规格（紧凑模式，可用 347dp 高）

### 3.1 首页 `HomeScreen`
- 删除日期副标题与长句说明；TopBar 仅「安心药盒」+ 右上角 64dp 设置圆钮（64dp）。
- 两张并排入口卡（各约 400dp 宽）：图标 52dp + 标题 28sp + 一行短说明（24sp，最多 2 行）+ 行动文字 24sp；内边距 14dp。
- 底部一条短提示（已配置：`先录入并贴好标签，以后碰一碰就能查`；未配置：`还没有填写 AI 密钥，点右上角设置填写`）。
- 高度预算：64（顶栏）+ 8 + ~190（卡片）+ 8 + ~48（提示条）+ 16（上下内边距）≈ 334 ≤ 347。

### 3.2 录入页 `EntryScreen`
- 顶栏 64dp（返回「主页」胶囊 + 「录入药品」32sp）。
- 主区 `Row(weight(1f))`，左右约 40% / 60%（左约 330dp、右约 490dp）：
  - **左栏 = 取景/识别卡，占满剩余高度（~250dp）**
    - 取景模式：引导框几何按紧凑高度收缩（框高 80dp、提示条上移到 132dp、底部控制行贴底），`手动拍照 / 跳过这面 / 重听` 仍为 64dp 按钮。
    - 非取景：标题行（图标 48dp + 「AI 识别」26sp，去掉长说明）+ 主按钮 64dp + 「条码识别」次按钮 64dp；反馈/错误以单行横幅贴在卡底。
  - **右栏 = 表单卡**（内边距 12dp、项间距 6dp）：
    - 第 1 行：药品名称（行高 64dp，标签左置、输入框加宽）；
    - 第 2 行：生产日期 + 有效期至 **并排**（各约 230dp，输入内边距收紧到 8dp，仍 64dp 高）；
    - 反馈行：AI/条码识别结果或错误提示（单行 24sp，超长省略，完整文案仍语音播报）；
    - 主按钮「确认入库」64dp；保存后切换为「已保存 + 写入标签」卡片（同样占满右栏高度）。
- 高度预算：64 + 8 + 250 + 16 ≈ 338 ≤ 347。

### 3.3 识别页 `RecognitionScreen`
- 顶栏 64dp。
- 左结果卡：状态圆环 96dp（原 112dp）+ 药名 34sp + 有效期 24sp + 语义条；卡片内边距 16dp。
- 右栏：仅在「正在朗读/语音错误」时显示提示条（删除常驻说明），「再听一遍」「返回主页」两个 64dp 按钮。
- 高度预算：64 + 8 + ~220 + 16 ≈ 308 ≤ 347。

---

## 4. AI 设置弹窗改版（`AiSettingsDialog`）

- 改为**应用内全屏遮罩层**（不再用独立 `Dialog` 窗口，避免横屏窗口被系统 panned 裁切、IME 焦点异常）：`fillMaxSize` + 半透明遮罩 + `systemBars ∪ displayCutout` + `imePadding()` + 12/8dp 留白 → 实际可用约 **836 × 331dp**；白底 24dp 圆角；遮罩独立一层只吃空白点击，不包裹主体，输入框/按钮/列表点击不受影响；`BackHandler` 优先收起键盘、无键盘时关闭弹窗。
- **顶栏（64dp）**：标题「AI 识别设置」30sp + 右侧三个 64dp 胶囊按钮：`测试连接`（次主色）、`取消`、`保存`（主色）。
- **键盘适配（单一组合树）**：软键盘弹出可用高度 < 300dp 时，弹窗主体改为纵向滚动（固定还原两栏 245dp 高度，不拆树、不丢焦点），并按当前聚焦字段的纵向偏移自动 `scrollTo`，把正在编辑的输入行滚到键盘上方相关可视区。
- **主体两栏**（间距 12dp）：
  - **左栏（约 48%，~380dp）配置项**，字段行高 56dp、标签左置固定 100dp、输入框占满其余（~270dp，**宽输入框**）：
    1. AI 密钥（密码掩码）
    2. 接口地址（`https://.../compatible-mode/v1`）
    3. 模型名称（`qwen-vl-max`）
    4. 高级参数行：`温度`（0~2，默认 0）+ `最大输出`（tokens，默认 1200）
  - **右栏（约 52%，~420dp）模型与连通性**：
    1. 头行（52dp）：标题「模型与连通性」+ 次按钮 `获取模型`（52dp，紧凑次操作）；
    2. 状态条（自适应 1~2 行）：测试结果（成功：`连接成功 · 820ms · qwen-vl-max · 回复…`；失败：红色原因）或当前选中模型参数摘要（`上下文 128K · 最大输出 8K · 支持图像`）或空态提示；
    3. 模型列表（`LazyColumn`，占满剩余）：每行 48dp，显示 model ID + 徽标（`图像` / `推理`）+ 上下文长度；当前模型高亮勾选；点选即回填模型输入框并显示参数摘要。
- 校验错误（密钥空/地址非法/温度或输出越界）显示在左栏底部固定一行红色 24sp。

## 5. AI 参数模型

默认模型由 `qwen-vl-max` 调整为 **`qwen3-vl-plus`**：2026-12 真机拉取百炼模型目录确认 `qwen-vl-max` 已不在售（调用返回 404），`qwen3-vl-plus` 在目录中（上下文 256K / 最大输出 32K / 支持图像与推理）且实测连通约 415–430ms。本地历史配置若为旧默认 `qwen-vl-max`，读取时自动迁移到 `qwen3-vl-plus`（不覆盖用户自选的其它模型）。

`AiSettings` 新增：
| 字段 | 默认 | 约束 | 用途 |
|------|------|------|------|
| `temperature` | `0f` | 0.0–2.0 | 识别请求 `temperature`（抽取任务用 0 最稳） |
| `maxTokens` | `1200` | 1–32768 | 识别请求 `max_tokens` |

保存时 `trimmed()` 规范化；`OpenAiCompatibleChatClient` 构造请求体时使用这两项（不再写死 0 / 1200），并对越界值做 clamp 兜底。

## 6. DashScope 模型列表与参数获取

参考千问 DashScope SDK 的 `models().list` / Chat Completions 协议，直接以 HTTP（OkHttp，设备已有）接入，避免在 APK 中引入 JVM 版 SDK 的重量依赖：

1. **原生模型列表（信息最全）**：`GET {modelApiHost}/api/v1/models?page_no=1&page_size=100`，`Authorization: Bearer <key>`。
   - 由 `baseUrl` 推导：`https://dashscope.aliyuncs.com/compatible-mode/v1` → `https://dashscope.aliyuncs.com/api/v1/models`；业务空间 `https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/compatible-mode/v1` → `https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/api/v1/models`（与官方当前文档一致）。
   - 解析 `output.models[]`：`model`(ID)、`name`、`description`、`capabilities`（含 `VU` → 支持图像；`Reasoning` → 推理）、`inference_metadata.request_modality`（含 `Image` → 支持图像）、`model_info.context_window`、`model_info.max_output_tokens`。
2. **OpenAI 兼容兜底**：原生接口返回 404/405 或非 DashScope 结构时，再试 `GET {baseUrl}/models`，解析 `data[].id`。
3. 结果去重排序：**支持图像能力**（能力含 `VU`/`Multimodal-Omni`，或输入含 `Image` 且输出含文本/未标注输出；纯生图输出仅 `Image` 不计）的模型优先，同组按 ID 字典序；模型参数摘要直接取 `contextWindow / maxOutputTokens / capabilities`。
4. 分页：原生接口每页 `page_size=100` 循环翻页（最多 10 页）直到不足一页，去重合并后再排序。
5. 列表结果只保存在 ViewModel 内存态（不落盘），避免陈旧数据。

## 7. 连通性测试

- `POST {chatEndpoint}`：`model=<当前草稿模型>`、`messages=[{"role":"user","content":"请回复 OK"}]`、`max_tokens=8`、`temperature=0`、`stream=false`。
- 结果 `AiConnectionTest(success, latencyMs, model, reply, message)`：
  - 成功：HTTP 2xx 且解析到 `choices[0].message.content` 非空 → 状态条绿色显示耗时、模型与回复片段；
  - 失败：复用统一中文错误映射（401/403 密钥无效、404 模型/地址不对、429 限流、超时、网络异常、响应异常）。
- 测试使用**当前草稿**（未保存也可测），不写日志明文密钥；错误日志只记状态码。

## 8. 删除/收缩的冗余文案

| 位置 | 原文 | 处理 |
|------|------|------|
| 首页顶栏 | 日期副标题「12月20日 · 周日」 | 删除 |
| 首页入口卡 | 「拍药盒 6 个面，AI 帮您把药名和有效期填好」「药盒碰一下手机，马上知道是什么药、还能不能吃」 | 缩短为「拍药盒，AI 帮您填好药名和有效期」「药盒碰一碰，马上知道是什么药、能不能吃」 |
| 首页底部提示 | 「先把药录入并贴好标签，以后碰一碰就能查」 | 缩短为「先录入并贴好标签，以后碰一碰就能查」 |
| 录入页 AI 卡 | 「语音一步步引导，对准药盒会自动拍照」 | 仅紧凑模式隐藏 |
| 录入页条码按钮 | 「有包装条码？直接识别」 | 改为「条码识别」 |
| 识别页右栏 | 常驻提示「碰一下自动朗读药名、有效期和能不能吃」 | 删除（仅朗读中/异常时显示） |
| AI 设置弹窗 | 底部多行说明 | 收缩为标题行/空态短提示，不再挤压输入区 |

## 9. 文件清单

| 模块 | 文件 | 变更 |
|------|------|------|
| domain | `config/AiSettings.kt` | temperature / maxTokens、`modelsEndpoint` / `openAiModelsEndpoint` 推导、校验范围常量 |
| domain | `model/AiModelInfo.kt`、`model/AiConnectionTest.kt` | 新增模型信息与连通性结果模型 |
| domain | `ai/AiModelsResponseParser.kt` | 新增：DashScope 原生 / OpenAI 兼容列表解析 |
| domain | `repository/AiDiagnosticsRepository.kt` | 新增端口：`listModels` / `testConnection` + `AiDiagnosticsException` |
| data | `ai/DashScopeDiagnosticsRepository.kt` | 新增：模型列表（原生优先、兼容兜底）+ 连通性测试 |
| data | `ai/OpenAiCompatibleChatClient.kt` | 请求体使用 settings.temperature / maxTokens |
| data | `di/StandaloneModule.kt` | 绑定 `AiDiagnosticsRepository` |
| presentation | `AiSettingsViewModel.kt` / `AiSettingsDialog.kt` | 应用内全屏遮罩两栏弹窗、模型获取/选择、连通性测试、高级参数、键盘弹出滚动定位 |
| presentation | `components/ElderlyScreen.kt` / `HealthComponents.kt` | 安全区、紧凑模式/视口高度 CompositionLocal、键盘滚动、表单行聚焦回调 |
| presentation | `build.gradle.kts` | 增加 `androidx.activity.compose`（BackHandler 收起键盘/关闭弹窗） |
| presentation | `HomeScreen.kt` / `EntryScreen.kt` / `RecognitionScreen.kt` | 紧凑布局与文案精简 |
| 测试 | `AiSettingsTest` / `AiModelsResponseParserTest` / `AiSettingsViewModelTest` | 新增/更新单测 |

## 10. 验证（红米 Note 14 Pro 真机，1220×2712@480 横屏）

**自动化**：`:domain:test` + `:presentation:testDebugUnitTest` 174 tests / 0 failures（含 AI 参数/模型解析/分页迁移相关更新）；`:app:assembleDebug` BUILD SUCCESSFUL。

**真机逐页截图核对**：
| 页面/场景 | 结果 |
|----------|------|
| 首页 | 标题完整、不再显示日期副标题；两张入口卡与底部短提示完整；一屏无滚动 |
| 录入页（非取景） | 左 AI 识别卡（标题 + 开始拍照识别 + 条码识别）与右表单（名称、生产日期/有效期并排、确认入库）完整；一屏无滚动 |
| 录入页（取景态） | 顶部单胶囊「正面 · 已拍 0 / 6」、引导框、两行提示、底部「拍照 / 跳过这面 / 重听」均完整不重叠 |
| 录入页（键盘态） | 聚焦名称/日期字段时页面自动滚到该行，输入框显示在键盘上方 |
| 录入页（已保存态） | 「已保存 + 写入标签 + 继续录入下一个」紧凑卡完整不溢出（测试数据已清理） |
| 识别页（空态） | 返回主页 + 标题 + 圆环提示卡完整，无裁切 |
| AI 设置弹窗 | 全宽两栏：左 5 个宽输入（密钥 824px 宽、地址、模型、温度、最大输出），右「获取模型」+ 状态条 + 模型列表（图像/推理标签 + 上下文）；一屏无滚动 |
| AI 设置键盘态 | 聚焦字段后弹窗整体滚动，正在编辑行滚到键盘上方可见 |

**真实接口实测（设备内已存密钥）**：
- 获取模型：DashScope 原生 `GET /api/v1/models` 成功返回并展示（原生分页，含视觉模型标签与 262K/1M 上下文等参数）；
- 测试连接：旧默认 `qwen-vl-max` 已下线因而返回 404 并给出「模型或接口地址不对」可读提示；改用 `qwen3-vl-plus` 后显示「连接成功 · 415ms · qwen3-vl-plus · 回复「OK」」，此后默认模型与历史配置迁移均指向 `qwen3-vl-plus`；
- 保存后弹窗关闭并回到首页，重新打开为规范化保存值。
